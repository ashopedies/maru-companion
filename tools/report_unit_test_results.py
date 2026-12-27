#!/usr/bin/env python3
"""Parse Maru Android unit test JUnit XML and Gradle output into a GitHub Step Summary.

Designed for mobile readability, strict secret/output sanitization, and accurate
distinction between test failures, compilation failures, and infrastructure failures.
Uses only the Python standard library.
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass, field
import html
import os
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET


MAX_DETAILED_FAILURES = 15
MAX_STACK_LINES = 6
MAX_MESSAGE_CHARS = 380
MAX_EXPECTED_ACTUAL_CHARS = 240
MAX_INFRA_LINES = 18

ANSI_ESCAPE_RE = re.compile(r"\x1b(?:[@-Z\\-_]|\[[0-?]*[ -/]*[@-~])")
BACKTICK_RUN_RE = re.compile(r"`+")

# Common secret / credential patterns to redact from CI logs and error messages.
SECRET_PATTERNS: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(r"\b(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9_]{16,}\b"), "[REDACTED_GH_TOKEN]"),
    (re.compile(r"\bgithub_pat_[A-Za-z0-9_]{20,}\b"), "[REDACTED_GH_PAT]"),
    (re.compile(r"\bAIza[0-9A-Za-z_-]{20,}\b"), "[REDACTED_API_KEY]"),
    (re.compile(r"\bAKIA[0-9A-Z]{16}\b"), "[REDACTED_AWS_KEY]"),
    (re.compile(r"(?i)(Authorization\s*:\s*(?:Bearer|Basic|Token)\s+)\S+"), r"\1[REDACTED]"),
    (
        re.compile(
            r"-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----"
        ),
        "[REDACTED_PRIVATE_KEY]",
    ),
    (
        re.compile(
            r"(?i)((?:store[-_]?pass(?:word)?|key[-_]?pass(?:word)?|keystore[-_]?password|"
            r"signing[-_]?password|api[-_]?key|access[-_]?token|client[-_]?secret|password)\s*[=:]\s*)\S+"
        ),
        r"\1[REDACTED]",
    ),
)

# Stack frame regex: "at pkg.Class.method(File.kt:123)" or "at pkg.Class.method(Unknown Source)"
STACK_FRAME_RE = re.compile(
    r"^\s*at\s+([A-Za-z0-9_.$]+)\(([^():\s]+)(?::(\d+))?\)\s*$"
)
EXCEPTION_HEADER_RE = re.compile(
    r"^([A-Za-z0-9_$.]+(?:Exception|Error|Throwable|Failure))(?::\s*(.*))?$"
)

# Expected / actual assertion extractors.
EXPECTED_ANGLE_RE = re.compile(
    r"expected:\s*<(.*?)>\s*but was:\s*<(.*?)>(?:\s|$)", re.DOTALL | re.IGNORECASE
)
EXPECTED_COLON_MULTILINE_RE = re.compile(
    r"(?:^|\n)\s*Expected\s*:\s*(.+?)\s*\n\s*Actual\s*:\s*(.+?)(?:\n|$)", re.DOTALL
)
EXPECTED_INLINE_RE = re.compile(
    r"expected:\s*(.+?)\s+but\s+(?:was|found):\s*(.+?)(?:\n|$)", re.IGNORECASE
)
COMPOSE_COUNT_RE = re.compile(
    r"Expected\s+'([^']+)'\s+node[^.]*?\.\s*Found\s+'([^']+)'", re.IGNORECASE
)

# Kotlin / Java / AAPT compilation error extractors.
KOTLIN_FILE_URI_ERR_RE = re.compile(
    r"^e:\s*file://(/[^:\s]+):(\d+):(\d+)\s+(.+)$"
)
KOTLIN_PATH_COLON_ERR_RE = re.compile(
    r"^e:\s*(/[^:\s]+\.(?:kt|kts|java)):(\d+):(\d+):?\s+(.+)$"
)
KOTLIN_PAREN_ERR_RE = re.compile(
    r"^e:\s*(/[^:\s]+\.(?:kt|kts|java)):\s*\((\d+),\s*(\d+)\):\s*(.+)$"
)
KOTLIN_GENERIC_ERR_RE = re.compile(r"^e:\s+(.+)$")
JAVA_COMPILER_ERR_RE = re.compile(
    r"^(/[^:\s]+\.java):(\d+):\s*(?:error|fatal error):\s*(.+)$"
)
AAPT_ERR_RE = re.compile(
    r"^(?:ERROR|AAPT:\s*error):\s*(?:(/[^:\s]+\.(?:xml|png|webp)):(\d+):(?:\d+:)?\s*)?(.+)$"
)
GRADLE_TASK_FAILED_RE = re.compile(r"^>\s*Task\s+(:[^\s]+)\s+FAILED\s*$")

FRAMEWORK_PREFIXES = (
    "java.",
    "javax.",
    "jdk.",
    "sun.",
    "kotlin.test.",
    "kotlin.coroutines.",
    "kotlinx.coroutines.",
    "org.junit.",
    "junit.",
    "org.robolectric.",
    "androidx.test.",
    "androidx.compose.ui.test.",
    "org.mockito.",
    "io.mockk.",
    "com.google.common.truth.",
    "org.hamcrest.",
)

COMPILE_TASK_HINTS = (
    "compile",
    "ksp",
    "kapt",
    "process",
    "merge",
    "lint",
)
COMPILE_LOG_SIGNALS = (
    "Compilation error",
    "Unresolved reference",
    "Type mismatch",
    "Kotlin: ",
    "e: file://",
    "AAPT: error:",
)
# Matches any variant, e.g. :compileCompanionDebugKotlin or :kspJourneyDebugUnitTestKotlin.
COMPILE_TASK_FAILED_RE = re.compile(r":(?:compile|ksp)\w*(?:Kotlin|JavaWithJavac) FAILED")
INFRA_LOG_SIGNALS: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(r"OutOfMemoryError|Java heap space|GC overhead limit exceeded|Metaspace", re.I),
     "JVM/Gradle ran out of memory"),
    (re.compile(r"Gradle build daemon disappeared unexpectedly|Daemon disappeared", re.I),
     "Gradle daemon terminated unexpectedly (possible OOM/SIGKILL)"),
    (re.compile(r"\bSIGKILL\b|exit(?:ed)? with (?:exit )?code (?:137|143)\b", re.I),
     "Process killed by OS/runner signal"),
    (re.compile(r"No space left on device", re.I),
     "Runner ran out of disk space"),
    (re.compile(r"Could not resolve|Could not GET|UnknownHostException|Connection timed out|Read timed out|SSLHandshakeException", re.I),
     "Network or dependency resolution error"),
    (re.compile(r"JAVA_HOME is not set|No Java runtime present", re.I),
     "Java runtime configuration error"),
)


@dataclass(frozen=True)
class SourceLocation:
    display: str
    rel_path: str | None
    line: int | None
    url: str | None


@dataclass(frozen=True)
class TestFailure:
    classname: str
    method: str
    exception_type: str
    message: str
    expected: str | None = None
    actual: str | None = None
    primary_location: SourceLocation | None = None
    test_location: SourceLocation | None = None
    excerpt_frames: tuple[str, ...] = ()

    @property
    def dedupe_key(self) -> tuple[str, str, str, str]:
        return (
            self.classname,
            self.method,
            self.exception_type,
            truncate(self.message, 160),
        )


@dataclass(frozen=True)
class CompileError:
    message: str
    location: SourceLocation | None = None
    column: int | None = None

    @property
    def dedupe_key(self) -> tuple[str, int | None, str]:
        loc = self.location.rel_path if self.location and self.location.rel_path else (
            self.location.display if self.location else ""
        )
        line = self.location.line if self.location else None
        return (loc, line, truncate(self.message, 160))


@dataclass
class XmlParseResult:
    xml_files: int = 0
    total: int = 0
    passed: int = 0
    failed: int = 0
    skipped: int = 0
    failures: list[TestFailure] = field(default_factory=list)
    omitted_failures: int = 0
    parse_warnings: list[str] = field(default_factory=list)


@dataclass
class LogAnalysis:
    failed_tasks: list[str] = field(default_factory=list)
    compile_errors: list[CompileError] = field(default_factory=list)
    omitted_compile_errors: int = 0
    infra_reasons: list[str] = field(default_factory=list)
    tail_lines: list[str] = field(default_factory=list)


@dataclass
class ReportContext:
    classification: str  # passed | test_failure | compilation_failure | infrastructure_failure | no_tests_found
    classification_label: str
    exit_code: int | None
    step_outcome: str
    xml_result: XmlParseResult
    log_analysis: LogAnalysis
    commit_sha: str
    repo: str
    server_url: str
    run_id: str
    run_number: str
    run_attempt: str
    ref_name: str


def strip_ansi(text: str) -> str:
    return ANSI_ESCAPE_RE.sub("", text)


def redact_secrets(text: str) -> str:
    cleaned = strip_ansi(text)
    for pattern, replacement in SECRET_PATTERNS:
        cleaned = pattern.sub(replacement, cleaned)
    return cleaned


def strip_runner_paths(text: str, workspace_roots: tuple[str, ...] = ()) -> str:
    cleaned = text
    for root in workspace_roots:
        if root:
            normalized = root.rstrip("/") + "/"
            cleaned = cleaned.replace(normalized, "")
            cleaned = cleaned.replace("file://" + normalized, "")
    # Common GitHub Actions / local workspace path prefixes.
    cleaned = re.sub(r"(?:file://)?/home/runner/work/[^/\s]+/[^/\s]+/", "", cleaned)
    cleaned = re.sub(r"(?:file://)?/__w/[^/\s]+/[^/\s]+/", "", cleaned)
    cleaned = re.sub(r"(?:file://)?/app/applet/", "", cleaned)
    cleaned = re.sub(r"(?:file://)?/workspace/", "", cleaned)
    return cleaned


def sanitize_text(text: str, workspace_roots: tuple[str, ...] = ()) -> str:
    return strip_runner_paths(redact_secrets(text), workspace_roots)


def truncate(text: str, max_chars: int) -> str:
    single = re.sub(r"\s+", " ", text).strip()
    if len(single) <= max_chars:
        return single
    return single[: max(0, max_chars - 3)].rstrip() + "..."


def code_span(text: str) -> str:
    """Safely wrap arbitrary text in a Markdown inline code span."""
    cleaned = text.replace("\r", " ").replace("\n", " ").strip()
    if not cleaned:
        return "``"
    runs = BACKTICK_RUN_RE.findall(cleaned)
    max_run = max((len(r) for r in runs), default=0)
    fence = "`" * (max_run + 1)
    if cleaned.startswith("`") or cleaned.endswith("`"):
        return f"{fence} {cleaned} {fence}"
    return f"{fence}{cleaned}{fence}"


def fenced_block(text: str, lang: str = "text") -> str:
    """Safely wrap multi-line text in a Markdown code fence that cannot be broken."""
    cleaned = text.rstrip("\n")
    runs = BACKTICK_RUN_RE.findall(cleaned)
    max_run = max((len(r) for r in runs), default=0)
    fence = "`" * max(3, max_run + 1)
    return f"{fence}{lang}\n{cleaned}\n{fence}"


def md_escape(text: str) -> str:
    """Escape Markdown special characters for safe inline prose rendering."""
    cleaned = text.replace("\r\n", "\n").replace("\r", "\n")
    for ch in ("\\", "`", "*", "_", "[", "]", "<", ">", "|"):
        cleaned = cleaned.replace(ch, "\\" + ch)
    cleaned = re.sub(r"(?m)^(#+)", lambda m: "\\" + m.group(1), cleaned)
    return cleaned


class SourceIndex:
    """Maps Java/Kotlin stack frames and file paths to verified repository files."""

    def __init__(self, repo_root: Path, server_url: str, repo: str, commit_sha: str) -> None:
        self.repo_root = repo_root.resolve()
        self.server_url = server_url.rstrip("/")
        self.repo = repo.strip()
        self.commit_sha = commit_sha.strip()
        self.rel_paths: set[str] = set()
        self.by_pkg_and_file: dict[tuple[str, str], list[str]] = {}
        self.by_file: dict[str, list[str]] = {}
        self._index_sources()

    def _index_sources(self) -> None:
        src_root = self.repo_root / "app" / "src"
        if not src_root.is_dir():
            return
        for path in sorted(src_root.rglob("*")):
            if not path.is_file() or path.suffix not in {".kt", ".kts", ".java"}:
                continue
            rel = path.relative_to(self.repo_root).as_posix()
            self.rel_paths.add(rel)
            self.by_file.setdefault(path.name, []).append(rel)
            # Extract package path after /java/ or /kotlin/.
            pkg_dir = ""
            parts = path.relative_to(src_root).parts
            for marker in ("java", "kotlin"):
                if marker in parts:
                    idx = parts.index(marker)
                    if idx + 1 < len(parts) - 1:
                        pkg_dir = "/".join(parts[idx + 1 : -1])
                    break
            self.by_pkg_and_file.setdefault((pkg_dir, path.name), []).append(rel)

    def make_url(self, rel_path: str | None, line: int | None) -> str | None:
        if not rel_path or not self.repo or not self.commit_sha:
            return None
        if rel_path not in self.rel_paths:
            return None
        base = f"{self.server_url}/{self.repo}/blob/{self.commit_sha}/{rel_path}"
        if line is not None and line > 0:
            return f"{base}#L{line}"
        return base

    def resolve_path(self, raw_path: str, line: int | None = None) -> SourceLocation:
        cleaned = strip_runner_paths(raw_path.strip(), (str(self.repo_root),))
        cleaned = cleaned.replace("\\", "/")
        if cleaned in self.rel_paths:
            disp = f"{cleaned}:{line}" if line else cleaned
            return SourceLocation(
                display=disp,
                rel_path=cleaned,
                line=line,
                url=self.make_url(cleaned, line),
            )
        # Try stripping leading subpaths until a known repo relative path matches.
        for marker in ("app/src/",):
            if marker in cleaned:
                candidate = cleaned[cleaned.index(marker) :]
                if candidate in self.rel_paths:
                    disp = f"{candidate}:{line}" if line else candidate
                    return SourceLocation(
                        display=disp,
                        rel_path=candidate,
                        line=line,
                        url=self.make_url(candidate, line),
                    )
        name = Path(cleaned).name
        candidates = self.by_file.get(name, [])
        if len(candidates) == 1:
            rel = candidates[0]
            disp = f"{rel}:{line}" if line else rel
            return SourceLocation(
                display=disp,
                rel_path=rel,
                line=line,
                url=self.make_url(rel, line),
            )
        disp = f"{cleaned}:{line}" if line else cleaned
        return SourceLocation(display=disp, rel_path=None, line=line, url=None)

    def resolve_stack_frame(self, fqcn_and_method: str, filename: str, line: int | None) -> SourceLocation | None:
        # fqcn_and_method looks like "com.example.data.GuildChronicle.observe" or "...ScreenKt$Foo.invoke"
        class_part = fqcn_and_method.rsplit(".", 1)[0] if "." in fqcn_and_method else fqcn_and_method
        outer_class = class_part.split("$", 1)[0]
        pkg = outer_class.rsplit(".", 1)[0] if "." in outer_class else ""
        pkg_dir = pkg.replace(".", "/")

        candidates = self.by_pkg_and_file.get((pkg_dir, filename), [])
        rel: str | None = None
        if len(candidates) == 1:
            rel = candidates[0]
        elif len(candidates) > 1:
            is_test_name = "Test" in outer_class or "Test" in filename
            preferred = [
                c for c in candidates if ("/src/test/" in c) == is_test_name
            ]
            rel = preferred[0] if preferred else candidates[0]
        else:
            file_candidates = self.by_file.get(filename, [])
            if len(file_candidates) == 1 and (
                not pkg_dir or pkg_dir.startswith("com/example")
            ):
                rel = file_candidates[0]

        if rel is None:
            return None
        disp = f"{rel}:{line}" if line else rel
        return SourceLocation(
            display=disp,
            rel_path=rel,
            line=line,
            url=self.make_url(rel, line),
        )


def short_class_name(classname: str) -> str:
    return classname.rsplit(".", 1)[-1] if "." in classname else classname


def parse_expected_actual(text: str, workspace_roots: tuple[str, ...]) -> tuple[str | None, str | None]:
    cleaned = sanitize_text(text, workspace_roots)
    for pattern in (
        EXPECTED_ANGLE_RE,
        EXPECTED_COLON_MULTILINE_RE,
        EXPECTED_INLINE_RE,
        COMPOSE_COUNT_RE,
    ):
        match = pattern.search(cleaned)
        if match:
            exp = truncate(match.group(1), MAX_EXPECTED_ACTUAL_CHARS)
            act = truncate(match.group(2), MAX_EXPECTED_ACTUAL_CHARS)
            if exp or act:
                return exp, act
    return None, None


def extract_exception_and_message(
    raw_type: str,
    raw_message: str,
    raw_trace: str,
    workspace_roots: tuple[str, ...],
) -> tuple[str, str]:
    exc_type = sanitize_text(raw_type.strip(), workspace_roots)
    message = sanitize_text(raw_message.strip(), workspace_roots)

    lines = [line.strip() for line in sanitize_text(raw_trace, workspace_roots).splitlines() if line.strip()]
    if lines:
        header_match = EXCEPTION_HEADER_RE.match(lines[0])
        if header_match:
            if not exc_type:
                exc_type = header_match.group(1)
            header_msg = (header_match.group(2) or "").strip()
            if not message and header_msg:
                message = header_msg

    if exc_type:
        short_exc = exc_type.rsplit(".", 1)[-1]
        for prefix in (f"{exc_type}:", f"{short_exc}:"):
            if message.startswith(prefix):
                message = message[len(prefix) :].strip()
        exc_type = short_exc
    else:
        exc_type = "AssertionError"

    if not message:
        message = "(no assertion message)"
    return exc_type, truncate(message, MAX_MESSAGE_CHARS)


def analyze_stack_trace(
    raw_trace: str,
    source_index: SourceIndex,
    workspace_roots: tuple[str, ...],
) -> tuple[SourceLocation | None, SourceLocation | None, tuple[str, ...]]:
    primary: SourceLocation | None = None
    test_loc: SourceLocation | None = None
    excerpt: list[str] = []

    for raw_line in sanitize_text(raw_trace, workspace_roots).splitlines():
        match = STACK_FRAME_RE.match(raw_line)
        if not match:
            continue
        fqcn_method, filename, line_str = match.groups()
        line_num = int(line_str) if line_str else None
        if fqcn_method.startswith(FRAMEWORK_PREFIXES):
            continue

        resolved = source_index.resolve_stack_frame(fqcn_method, filename, line_num)
        if resolved is not None:
            if primary is None:
                primary = resolved
            if (
                test_loc is None
                and resolved.rel_path
                and "/src/test/" in resolved.rel_path
                and (primary is None or resolved.rel_path != primary.rel_path or resolved.line != primary.line)
            ):
                test_loc = resolved

        if resolved is not None or fqcn_method.startswith("com.example."):
            if len(excerpt) < MAX_STACK_LINES:
                loc_text = f"{filename}:{line_num}" if line_num else filename
                excerpt.append(f"at {fqcn_method}({loc_text})")

    return primary, test_loc, tuple(excerpt)


def parse_junit_xml_dir(
    xml_dir: Path,
    source_index: SourceIndex,
    workspace_roots: tuple[str, ...],
) -> XmlParseResult:
    result = XmlParseResult()
    if not xml_dir.is_dir():
        return result

    xml_files = sorted(xml_dir.glob("*.xml"))
    result.xml_files = len(xml_files)
    if not xml_files:
        return result

    seen_failures: dict[tuple[str, str, str, str], TestFailure] = {}
    ordered_failures: list[TestFailure] = []

    for xml_file in xml_files:
        try:
            tree = ET.parse(xml_file)
            root = tree.getroot()
        except (ET.ParseError, OSError) as exc:
            result.parse_warnings.append(f"Could not parse {xml_file.name}: {truncate(str(exc), 120)}")
            continue

        suites: list[ET.Element]
        if root.tag == "testsuite":
            suites = [root]
        elif root.tag == "testsuites":
            suites = list(root.findall("testsuite"))
        else:
            result.parse_warnings.append(f"Unexpected root tag <{root.tag}> in {xml_file.name}")
            continue

        for suite in suites:
            testcases = suite.findall("testcase")
            if testcases:
                for tc in testcases:
                    result.total += 1
                    failure_el = tc.find("failure")
                    error_el = tc.find("error")
                    skipped_el = tc.find("skipped")
                    diag_el = failure_el if failure_el is not None else error_el
                    if diag_el is not None:
                        result.failed += 1
                        classname = (tc.attrib.get("classname") or suite.attrib.get("name") or "UnknownClass").strip()
                        method = (tc.attrib.get("name") or "unknownTest").strip()
                        raw_type = diag_el.attrib.get("type") or ""
                        raw_msg = diag_el.attrib.get("message") or ""
                        raw_trace = diag_el.text or ""
                        exc_type, message = extract_exception_and_message(
                            raw_type, raw_msg, raw_trace, workspace_roots
                        )
                        combined_for_ea = f"{raw_msg}\n{raw_trace}"
                        expected, actual = parse_expected_actual(combined_for_ea, workspace_roots)
                        primary_loc, test_loc, excerpt = analyze_stack_trace(
                            raw_trace, source_index, workspace_roots
                        )
                        failure = TestFailure(
                            classname=classname,
                            method=method,
                            exception_type=exc_type,
                            message=message,
                            expected=expected,
                            actual=actual,
                            primary_location=primary_loc,
                            test_location=test_loc,
                            excerpt_frames=excerpt,
                        )
                        key = failure.dedupe_key
                        if key not in seen_failures:
                            seen_failures[key] = failure
                            ordered_failures.append(failure)
                    elif skipped_el is not None:
                        result.skipped += 1
                    else:
                        result.passed += 1
            else:
                # Fallback to suite attributes when no <testcase> elements exist.
                tests_attr = _safe_int(suite.attrib.get("tests"))
                failures_attr = _safe_int(suite.attrib.get("failures"))
                errors_attr = _safe_int(suite.attrib.get("errors"))
                skipped_attr = _safe_int(suite.attrib.get("skipped"))
                failed_count = failures_attr + errors_attr
                result.total += tests_attr
                result.failed += failed_count
                result.skipped += skipped_attr
                result.passed += max(0, tests_attr - failed_count - skipped_attr)

    if len(ordered_failures) > MAX_DETAILED_FAILURES:
        result.omitted_failures = len(ordered_failures) - MAX_DETAILED_FAILURES
        result.failures = ordered_failures[:MAX_DETAILED_FAILURES]
    else:
        result.failures = ordered_failures
    return result


def _safe_int(val: str | None) -> int:
    if not val:
        return 0
    try:
        return max(0, int(val))
    except ValueError:
        return 0


def parse_gradle_log(
    log_path: Path | None,
    source_index: SourceIndex,
    workspace_roots: tuple[str, ...],
) -> LogAnalysis:
    analysis = LogAnalysis()
    if log_path is None or not log_path.is_file():
        return analysis

    try:
        raw_text = log_path.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return analysis

    seen_errors: set[tuple[str, int | None, str]] = set()
    all_compile_errors: list[CompileError] = []
    seen_infra: set[str] = set()
    non_empty_lines: list[str] = []

    for raw_line in raw_text.splitlines():
        clean_line = sanitize_text(raw_line, workspace_roots).strip()
        if clean_line:
            non_empty_lines.append(clean_line)

        task_match = GRADLE_TASK_FAILED_RE.match(clean_line)
        if task_match:
            task = task_match.group(1)
            if task not in analysis.failed_tasks:
                analysis.failed_tasks.append(task)

        # Match structured Kotlin / Java / AAPT errors.
        err = _match_compile_error(raw_line, clean_line, source_index, workspace_roots)
        if err is not None:
            key = err.dedupe_key
            if key not in seen_errors:
                seen_errors.add(key)
                all_compile_errors.append(err)

        for pattern, reason in INFRA_LOG_SIGNALS:
            if pattern.search(clean_line) and reason not in seen_infra:
                seen_infra.add(reason)
                analysis.infra_reasons.append(reason)

    if len(all_compile_errors) > MAX_DETAILED_FAILURES:
        analysis.omitted_compile_errors = len(all_compile_errors) - MAX_DETAILED_FAILURES
        analysis.compile_errors = all_compile_errors[:MAX_DETAILED_FAILURES]
    else:
        analysis.compile_errors = all_compile_errors

    analysis.tail_lines = _select_relevant_tail(non_empty_lines)
    return analysis


def _match_compile_error(
    raw_line: str,
    clean_line: str,
    source_index: SourceIndex,
    workspace_roots: tuple[str, ...],
) -> CompileError | None:
    stripped_raw = redact_secrets(raw_line).strip()
    for pattern in (KOTLIN_FILE_URI_ERR_RE, KOTLIN_PATH_COLON_ERR_RE, KOTLIN_PAREN_ERR_RE):
        match = pattern.match(stripped_raw)
        if match:
            raw_file, line_s, col_s, msg = match.groups()
            loc = source_index.resolve_path(raw_file, int(line_s))
            return CompileError(
                message=truncate(sanitize_text(msg, workspace_roots), MAX_MESSAGE_CHARS),
                location=loc,
                column=int(col_s),
            )

    java_match = JAVA_COMPILER_ERR_RE.match(stripped_raw)
    if java_match:
        raw_file, line_s, msg = java_match.groups()
        loc = source_index.resolve_path(raw_file, int(line_s))
        return CompileError(
            message=truncate(sanitize_text(msg, workspace_roots), MAX_MESSAGE_CHARS),
            location=loc,
        )

    aapt_match = AAPT_ERR_RE.match(stripped_raw)
    if aapt_match:
        raw_file, line_s, msg = aapt_match.groups()
        loc = (
            source_index.resolve_path(raw_file, int(line_s) if line_s else None)
            if raw_file
            else None
        )
        return CompileError(
            message=truncate(sanitize_text(msg, workspace_roots), MAX_MESSAGE_CHARS),
            location=loc,
        )

    # Generic fallback Kotlin error like "e: Compilation failed" without file path.
    generic_match = KOTLIN_GENERIC_ERR_RE.match(clean_line)
    if generic_match:
        msg = truncate(generic_match.group(1), MAX_MESSAGE_CHARS)
        # Try extracting relative path if strip_runner_paths already made it relative.
        rel_match = re.match(
            r"^(app/src/[^:\s]+\.(?:kt|kts|java)):(\d+):(\d+):?\s+(.+)$", msg
        )
        if rel_match:
            rel_file, line_s, col_s, inner_msg = rel_match.groups()
            loc = source_index.resolve_path(rel_file, int(line_s))
            return CompileError(message=truncate(inner_msg, MAX_MESSAGE_CHARS), location=loc, column=int(col_s))
        return CompileError(message=msg, location=None)

    return None


def _select_relevant_tail(lines: list[str]) -> list[str]:
    if not lines:
        return []
    # Prefer error/exception lines plus the final few lines while stripping stacktrace noise.
    highlighted: list[str] = []
    seen: set[str] = set()
    for line in lines:
        if line.startswith("at "):
            continue
        if any(
            token in line
            for token in (
                "FAILURE:",
                "* What went wrong:",
                "Execution failed for task",
                "> Task :",
                "ERROR:",
                "Exception",
                "OutOfMemoryError",
                "Could not ",
                "daemon disappeared",
                "BUILD FAILED",
            )
        ):
            short = truncate(line, 200)
            if short not in seen:
                seen.add(short)
                highlighted.append(short)
    if not highlighted:
        highlighted = [truncate(line, 200) for line in lines[-MAX_INFRA_LINES:]]
    return highlighted[:MAX_INFRA_LINES]


def classify_run(
    exit_code: int | None,
    step_outcome: str,
    xml_result: XmlParseResult,
    log_analysis: LogAnalysis,
    log_raw_text: str,
) -> tuple[str, str]:
    outcome = (step_outcome or "").strip().lower()
    if outcome == "skipped":
        return "infrastructure_failure", "INFRASTRUCTURE FAILURE (Test Step Skipped)"

    if xml_result.failed > 0:
        return "test_failure", "TEST FAILURE"

    if exit_code == 0:
        if xml_result.xml_files > 0 and xml_result.total > 0:
            return "passed", "PASSED"
        if xml_result.xml_files > 0 and xml_result.total == 0:
            return "no_tests_found", "NO TESTS RECORDED"
        return "no_tests_found", "NO XML TEST RESULTS FOUND"

    # Non-zero exit (or unknown non-success outcome) with no failed XML test cases:
    has_compile_task = any(
        any(hint in task.lower() for hint in COMPILE_TASK_HINTS)
        for task in log_analysis.failed_tasks
    )
    has_compile_signal = bool(log_analysis.compile_errors) or any(
        sig in log_raw_text for sig in COMPILE_LOG_SIGNALS
    ) or bool(COMPILE_TASK_FAILED_RE.search(log_raw_text))

    if (has_compile_task or has_compile_signal) and not log_analysis.infra_reasons:
        return "compilation_failure", "COMPILATION FAILURE"

    if has_compile_task and log_analysis.compile_errors:
        return "compilation_failure", "COMPILATION FAILURE"

    if log_analysis.infra_reasons or exit_code in (137, 143):
        return "infrastructure_failure", "INFRASTRUCTURE FAILURE"

    if has_compile_signal:
        return "compilation_failure", "COMPILATION FAILURE"

    return "infrastructure_failure", "INFRASTRUCTURE OR BUILD FAILURE"


def format_location_md(loc: SourceLocation | None) -> str:
    if loc is None:
        return "Unavailable"
    if loc.url:
        return f"[{md_escape(loc.display)}]({loc.url})"
    return code_span(loc.display)


def build_diagnostic_block(ctx: ReportContext) -> str:
    short_sha = ctx.commit_sha[:7] if ctx.commit_sha else "unknown"
    lines: list[str] = []
    exit_str = str(ctx.exit_code) if ctx.exit_code is not None else "n/a"
    lines.append(f"Maru Unit Tests: {ctx.classification_label} (exit {exit_str})")
    meta = f"Commit: {short_sha}"
    if ctx.ref_name:
        meta += f" ({ctx.ref_name})"
    if ctx.run_number:
        meta += f" | Run #{ctx.run_number}"
        if ctx.run_attempt and ctx.run_attempt != "1":
            meta += f" (attempt {ctx.run_attempt})"
    lines.append(meta)

    xml = ctx.xml_result
    if xml.xml_files > 0:
        lines.append(
            f"Counts: total={xml.total} passed={xml.passed} failed={xml.failed} skipped={xml.skipped}"
        )
    else:
        lines.append("Counts: XML test results not generated")

    if ctx.log_analysis.failed_tasks:
        lines.append("Failed tasks: " + ", ".join(ctx.log_analysis.failed_tasks[:5]))

    if ctx.classification == "test_failure" and xml.failures:
        lines.append("")
        for idx, failure in enumerate(xml.failures, start=1):
            lines.append(f"{idx}. {failure.classname}#{failure.method}")
            if failure.primary_location:
                lines.append(f"   Source: {failure.primary_location.display}")
            if failure.test_location:
                lines.append(f"   Test: {failure.test_location.display}")
            lines.append(f"   Error: {failure.exception_type}: {failure.message}")
            if failure.expected is not None or failure.actual is not None:
                if failure.expected is not None:
                    lines.append(f"   Expected: {failure.expected}")
                if failure.actual is not None:
                    lines.append(f"   Actual: {failure.actual}")
        if xml.omitted_failures > 0:
            lines.append(f"... +{xml.omitted_failures} more failure(s) omitted")
    elif ctx.classification == "compilation_failure" and ctx.log_analysis.compile_errors:
        lines.append("")
        for idx, err in enumerate(ctx.log_analysis.compile_errors, start=1):
            loc = err.location.display if err.location else "(unknown location)"
            lines.append(f"{idx}. {loc} - {err.message}")
        if ctx.log_analysis.omitted_compile_errors > 0:
            lines.append(
                f"... +{ctx.log_analysis.omitted_compile_errors} more error(s) omitted"
            )
    else:
        if ctx.log_analysis.infra_reasons:
            lines.append("Indicators: " + "; ".join(ctx.log_analysis.infra_reasons))
        if ctx.log_analysis.tail_lines:
            lines.append("")
            for line in ctx.log_analysis.tail_lines[:10]:
                lines.append(line)

    return "\n".join(lines)


def render_markdown_report(ctx: ReportContext) -> str:
    lines: list[str] = []
    short_sha = ctx.commit_sha[:7] if ctx.commit_sha else "unknown"
    commit_md = (
        f"[`{short_sha}`]({ctx.server_url.rstrip('/')}/{ctx.repo}/commit/{ctx.commit_sha})"
        if ctx.repo and ctx.commit_sha
        else code_span(short_sha)
    )
    run_md = ""
    if ctx.repo and ctx.run_id:
        run_label = f"Run #{ctx.run_number}" if ctx.run_number else f"Run {ctx.run_id}"
        run_md = f" · [{run_label}]({ctx.server_url.rstrip('/')}/{ctx.repo}/actions/runs/{ctx.run_id})"

    lines.append(f"## Maru Unit Tests — {ctx.classification_label}")
    lines.append("")
    lines.append(f"- **Category:** `{ctx.classification_label}`")
    if ctx.xml_result.xml_files > 0:
        xml = ctx.xml_result
        lines.append(
            f"- **Counts:** Passed **{xml.passed}** · Failed **{xml.failed}** · Skipped **{xml.skipped}** · Total **{xml.total}**"
        )
    else:
        lines.append("- **Counts:** Unavailable (no JUnit XML files produced)")

    exit_display = f"`{ctx.exit_code}`" if ctx.exit_code is not None else "`n/a`"
    ref_part = f" on {code_span(ctx.ref_name)}" if ctx.ref_name else ""
    lines.append(f"- **Commit:** {commit_md}{ref_part}{run_md} · Exit {exit_display}")

    if ctx.log_analysis.failed_tasks:
        tasks_md = ", ".join(code_span(t) for t in ctx.log_analysis.failed_tasks[:5])
        lines.append(f"- **Failed Tasks:** {tasks_md}")

    for warning in ctx.xml_result.parse_warnings[:5]:
        lines.append(f"- **XML Warning:** {md_escape(warning)}")

    lines.append("")

    if ctx.classification == "passed":
        lines.append("All unit tests passed.")
        return "\n".join(lines) + "\n"

    if ctx.classification == "no_tests_found":
        lines.append(
            "Gradle exited `0`, but no JUnit XML test results were found in `app/build/test-results/testCompanionDebugUnitTest`."
        )
        lines.append("")

    if ctx.classification == "test_failure" and ctx.xml_result.failures:
        total_unique = len(ctx.xml_result.failures) + ctx.xml_result.omitted_failures
        lines.append(f"### Failed Tests ({total_unique})")
        lines.append("")
        for idx, failure in enumerate(ctx.xml_result.failures, start=1):
            short_cls = short_class_name(failure.classname)
            lines.append(f"#### {idx}. {code_span(f'{short_cls}.{failure.method}')}")
            lines.append(f"- **Class:** {code_span(failure.classname)}")
            if failure.primary_location:
                lines.append(f"- **Source:** {format_location_md(failure.primary_location)}")
            if failure.test_location:
                lines.append(f"- **Test Call Site:** {format_location_md(failure.test_location)}")
            lines.append(
                f"- **Error:** {code_span(failure.exception_type)} — {md_escape(failure.message)}"
            )
            if failure.expected is not None or failure.actual is not None:
                if failure.expected is not None:
                    lines.append(f"- **Expected:** {code_span(failure.expected)}")
                if failure.actual is not None:
                    lines.append(f"- **Actual:** {code_span(failure.actual)}")
            if failure.excerpt_frames:
                frame_count = len(failure.excerpt_frames)
                escaped_frames = "\n".join(html.escape(f) for f in failure.excerpt_frames)
                lines.append(
                    f"<details><summary>Relevant stack trace ({frame_count} frame"
                    f"{'s' if frame_count != 1 else ''})</summary>\n\n"
                    f"<pre>{escaped_frames}</pre>\n\n</details>"
                )
            lines.append("")

        if ctx.xml_result.omitted_failures > 0:
            lines.append(
                f"_Showing first {MAX_DETAILED_FAILURES} of {total_unique} unique failures "
                f"({ctx.xml_result.omitted_failures} omitted)._"
            )
            lines.append("")

    elif ctx.classification == "compilation_failure":
        total_errors = (
            len(ctx.log_analysis.compile_errors) + ctx.log_analysis.omitted_compile_errors
        )
        lines.append(
            f"### Compilation Errors ({total_errors})"
            if total_errors > 0
            else "### Compilation Failure Details"
        )
        lines.append("")
        lines.append(
            "Build failed before unit test execution completed; JUnit XML results were not generated."
        )
        lines.append("")
        if ctx.log_analysis.compile_errors:
            for idx, err in enumerate(ctx.log_analysis.compile_errors, start=1):
                loc_md = format_location_md(err.location) if err.location else "`(unknown location)`"
                col_part = f" (col {err.column})" if err.column is not None else ""
                lines.append(f"{idx}. {loc_md}{col_part} — {md_escape(err.message)}")
            lines.append("")
            if ctx.log_analysis.omitted_compile_errors > 0:
                lines.append(
                    f"_Showing first {MAX_DETAILED_FAILURES} of {total_errors} unique errors "
                    f"({ctx.log_analysis.omitted_compile_errors} omitted)._"
                )
                lines.append("")
        elif ctx.log_analysis.tail_lines:
            lines.append(fenced_block("\n".join(ctx.log_analysis.tail_lines), "text"))
            lines.append("")

    else:
        lines.append("### Infrastructure / Runner Failure Details")
        lines.append("")
        if (ctx.step_outcome or "").strip().lower() == "skipped":
            lines.append(
                "The `Run unit tests` step did not execute because an earlier step in the job failed."
            )
        else:
            lines.append(
                "Gradle failed without producing JUnit test failures or recognized compiler errors."
            )
        if ctx.log_analysis.infra_reasons:
            lines.append(
                "- **Indicators:** "
                + "; ".join(md_escape(r) for r in ctx.log_analysis.infra_reasons)
            )
        lines.append("")
        if ctx.log_analysis.tail_lines:
            lines.append(fenced_block("\n".join(ctx.log_analysis.tail_lines), "text"))
            lines.append("")

    diag = build_diagnostic_block(ctx)
    lines.append("### Copyable Diagnostic Block")
    lines.append("")
    lines.append(fenced_block(diag, "text"))
    lines.append("")
    return "\n".join(lines)


def generate_report(
    *,
    xml_dir: Path,
    log_file: Path | None,
    exit_code: int | None,
    step_outcome: str,
    repo_root: Path,
    repo: str = "",
    commit_sha: str = "",
    server_url: str = "https://github.com",
    run_id: str = "",
    run_number: str = "",
    run_attempt: str = "",
    ref_name: str = "",
) -> tuple[ReportContext, str]:
    workspace_roots = tuple(r for r in (str(repo_root), str(repo_root.resolve())) if r)
    source_index = SourceIndex(
        repo_root=repo_root,
        server_url=server_url,
        repo=repo,
        commit_sha=commit_sha,
    )
    xml_result = parse_junit_xml_dir(xml_dir, source_index, workspace_roots)

    log_raw_text = ""
    if log_file is not None and log_file.is_file():
        try:
            log_raw_text = sanitize_text(
                log_file.read_text(encoding="utf-8", errors="replace"),
                workspace_roots,
            )
        except OSError:
            log_raw_text = ""

    log_analysis = parse_gradle_log(log_file, source_index, workspace_roots)
    classification, label = classify_run(
        exit_code=exit_code,
        step_outcome=step_outcome,
        xml_result=xml_result,
        log_analysis=log_analysis,
        log_raw_text=log_raw_text,
    )

    ctx = ReportContext(
        classification=classification,
        classification_label=label,
        exit_code=exit_code,
        step_outcome=step_outcome,
        xml_result=xml_result,
        log_analysis=log_analysis,
        commit_sha=commit_sha,
        repo=repo,
        server_url=server_url,
        run_id=run_id,
        run_number=run_number,
        run_attempt=run_attempt,
        ref_name=ref_name,
    )
    return ctx, render_markdown_report(ctx)


def _parse_optional_int(raw: str | None) -> int | None:
    if raw is None or not raw.strip():
        return None
    try:
        return int(raw.strip())
    except ValueError:
        return None


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Generate GitHub Actions Markdown report from Maru unit test XML and Gradle logs."
    )
    parser.add_argument(
        "--xml-dir",
        default="app/build/test-results/testCompanionDebugUnitTest",
        help="Directory containing JUnit XML files.",
    )
    parser.add_argument("--log-file", default="", help="Captured Gradle output log file.")
    parser.add_argument("--exit-code", default="", help="Gradle exit status code.")
    parser.add_argument("--step-outcome", default="", help="Outcome of the Run unit tests step.")
    parser.add_argument("--repo-root", default=".", help="Repository root directory.")
    parser.add_argument("--repo", default="", help="GitHub repository (owner/name).")
    parser.add_argument("--commit-sha", default="", help="Tested commit SHA for source links.")
    parser.add_argument("--server-url", default="https://github.com", help="GitHub server URL.")
    parser.add_argument("--run-id", default="", help="GitHub Actions run ID.")
    parser.add_argument("--run-number", default="", help="GitHub Actions run number.")
    parser.add_argument("--run-attempt", default="", help="GitHub Actions run attempt.")
    parser.add_argument("--ref-name", default="", help="Git branch or ref name.")
    parser.add_argument(
        "--summary-file",
        default=os.environ.get("GITHUB_STEP_SUMMARY", ""),
        help="Path to GITHUB_STEP_SUMMARY (prints to stdout if empty).",
    )
    args = parser.parse_args(argv)

    log_path = Path(args.log_file) if args.log_file.strip() else None
    ctx, markdown = generate_report(
        xml_dir=Path(args.xml_dir),
        log_file=log_path,
        exit_code=_parse_optional_int(args.exit_code),
        step_outcome=args.step_outcome,
        repo_root=Path(args.repo_root),
        repo=args.repo,
        commit_sha=args.commit_sha,
        server_url=args.server_url or "https://github.com",
        run_id=args.run_id,
        run_number=args.run_number,
        run_attempt=args.run_attempt,
        ref_name=args.ref_name,
    )

    if args.summary_file:
        summary_path = Path(args.summary_file)
        summary_path.parent.mkdir(parents=True, exist_ok=True)
        with summary_path.open("a", encoding="utf-8") as fh:
            fh.write(markdown)
            if not markdown.endswith("\n"):
                fh.write("\n")

    print(
        f"Unit test report: {ctx.classification_label} "
        f"(total={ctx.xml_result.total}, passed={ctx.xml_result.passed}, "
        f"failed={ctx.xml_result.failed}, skipped={ctx.xml_result.skipped})"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
