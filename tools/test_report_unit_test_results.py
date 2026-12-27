#!/usr/bin/env python3
"""Unit tests for tools/report_unit_test_results.py."""

from __future__ import annotations

from pathlib import Path
import sys
import tempfile
import unittest

TOOLS_DIR = Path(__file__).resolve().parent
REPO_ROOT = TOOLS_DIR.parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import report_unit_test_results as reporter  # noqa: E402


class ReportUnitTestResultsTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.tmp_path = Path(self.tmp.name)
        self.xml_dir = self.tmp_path / "xml"
        self.xml_dir.mkdir()
        # Use a synthetic workspace containing actual repo relative paths if available,
        # falling back to the real repository root for stack-frame resolution tests.
        self.repo_root = REPO_ROOT

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def test_passing_junit_xml_reports_counts_and_pass_status(self) -> None:
        (self.xml_dir / "TEST-com.example.AlphaTest.xml").write_text(
            """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.AlphaTest" tests="3" skipped="1" failures="0" errors="0">
  <testcase name="passingOne" classname="com.example.AlphaTest" time="0.01"/>
  <testcase name="passingTwo" classname="com.example.AlphaTest" time="0.02"/>
  <testcase name="skippedOne" classname="com.example.AlphaTest" time="0.00">
    <skipped/>
  </testcase>
</testsuite>
""",
            encoding="utf-8",
        )
        ctx, md = reporter.generate_report(
            xml_dir=self.xml_dir,
            log_file=None,
            exit_code=0,
            step_outcome="success",
            repo_root=self.repo_root,
            repo="owner/maru-companion",
            commit_sha="0123456789abcdef0123456789abcdef01234567",
            run_id="999",
            run_number="42",
            ref_name="main",
        )
        self.assertEqual(ctx.classification, "passed")
        self.assertEqual((ctx.xml_result.total, ctx.xml_result.passed, ctx.xml_result.failed, ctx.xml_result.skipped), (3, 2, 0, 1))
        self.assertIn("Passed **2** · Failed **0** · Skipped **1** · Total **3**", md)
        self.assertIn("All unit tests passed.", md)

    def test_failing_junit_xml_extracts_location_links_expected_actual_and_escapes_safely(self) -> None:
        # Resolve against a known file in this repository so commit URL linking is exercised end-to-end.
        sample_test = next((REPO_ROOT / "app" / "src" / "test").rglob("*.kt"))
        sample_rel = sample_test.relative_to(REPO_ROOT).as_posix()
        sample_name = sample_test.name
        sample_main = next((REPO_ROOT / "app" / "src" / "main").rglob("GuildChronicle.kt"))
        sample_main_rel = sample_main.relative_to(REPO_ROOT).as_posix()

        (self.xml_dir / "TEST-com.example.GuildChroniclePhase4A1CorrectnessTest.xml").write_text(
            f"""<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.GuildChroniclePhase4A1CorrectnessTest" tests="2" skipped="0" failures="1" errors="0">
  <testcase name="okTest" classname="com.example.GuildChroniclePhase4A1CorrectnessTest" time="0.01"/>
  <testcase name="staleSnapshotGuard" classname="com.example.GuildChroniclePhase4A1CorrectnessTest" time="0.05">
    <failure message="org.opentest4j.AssertionFailedError: Roster corrupted &lt;script&gt;alert(1)&lt;/script&gt; with ```fence``` ghp_1234567890abcdefghijklmnop ==> expected:&lt;2&gt; but was:&lt;1&gt;" type="org.opentest4j.AssertionFailedError">org.opentest4j.AssertionFailedError: Roster corrupted &lt;script&gt;alert(1)&lt;/script&gt; with ```fence``` ghp_1234567890abcdefghijklmnop ==&gt; expected:&lt;2&gt; but was:&lt;1&gt;
\tat org.junit.Assert.assertEquals(Assert.java:117)
\tat com.example.data.GuildChronicle.observeRosterSnapshot(GuildChronicle.kt:142)
\tat com.example.{sample_test.stem}.staleSnapshotGuard({sample_name}:88)
</failure>
  </testcase>
</testsuite>
""",
            encoding="utf-8",
        )
        sha = "deadbeefdeadbeefdeadbeefdeadbeefdeadbeef"
        ctx, md = reporter.generate_report(
            xml_dir=self.xml_dir,
            log_file=None,
            exit_code=1,
            step_outcome="failure",
            repo_root=self.repo_root,
            repo="owner/maru-companion",
            commit_sha=sha,
            run_id="1001",
            run_number="43",
            ref_name="feature/test",
        )
        self.assertEqual(ctx.classification, "test_failure")
        self.assertEqual((ctx.xml_result.total, ctx.xml_result.passed, ctx.xml_result.failed), (2, 1, 1))
        self.assertEqual(len(ctx.xml_result.failures), 1)
        f = ctx.xml_result.failures[0]
        self.assertEqual(f.exception_type, "AssertionFailedError")
        self.assertEqual(f.expected, "2")
        self.assertEqual(f.actual, "1")
        self.assertIsNotNone(f.primary_location)
        self.assertEqual(f.primary_location.rel_path, sample_main_rel)
        self.assertEqual(f.primary_location.url, f"https://github.com/owner/maru-companion/blob/{sha}/{sample_main_rel}#L142")
        self.assertIsNotNone(f.test_location)
        self.assertEqual(f.test_location.rel_path, sample_rel)

        # Ensure secrets are scrubbed everywhere and raw HTML tags are escaped outside fenced code blocks.
        self.assertNotIn("ghp_1234567890", md)
        self.assertIn("[REDACTED_GH_TOKEN]", md)
        prose, diag = md.split("### Copyable Diagnostic Block", 1)
        self.assertNotIn("<script>", prose)
        self.assertIn(r"\<script\>", prose)
        self.assertIn("Copyable Diagnostic Block", md)
        # Ensure copyable diagnostic block cannot be prematurely closed by embedded triple backticks.
        self.assertIn("````text", diag)

    def test_limits_detailed_failures_to_15_and_deduplicates(self) -> None:
        cases = []
        # 18 distinct failures + 2 duplicates of failure 0
        for idx in list(range(18)) + [0, 0]:
            cases.append(
                f"""  <testcase name="testCase{idx}" classname="com.example.BulkTest" time="0.01">
    <failure message="boom {idx}" type="java.lang.AssertionError">java.lang.AssertionError: boom {idx}
\tat com.example.BulkTest.testCase{idx}(BulkTest.kt:{10 + idx})
</failure>
  </testcase>"""
            )
        (self.xml_dir / "TEST-com.example.BulkTest.xml").write_text(
            f'<testsuite name="com.example.BulkTest" tests="20" failures="20" errors="0" skipped="0">\n'
            + "\n".join(cases)
            + "\n</testsuite>\n",
            encoding="utf-8",
        )
        ctx, md = reporter.generate_report(
            xml_dir=self.xml_dir,
            log_file=None,
            exit_code=1,
            step_outcome="failure",
            repo_root=self.repo_root,
        )
        self.assertEqual(ctx.classification, "test_failure")
        self.assertEqual(len(ctx.xml_result.failures), 15)
        self.assertEqual(ctx.xml_result.omitted_failures, 3)
        self.assertIn("Showing first 15 of 18 unique failures (3 omitted)", md)
        self.assertIn("... +3 more failure(s) omitted", md)

    def test_missing_xml_with_kotlin_compilation_errors_extracts_errors_and_links(self) -> None:
        sample_main = next((REPO_ROOT / "app" / "src" / "main").rglob("GuildChronicle.kt"))
        sample_rel = sample_main.relative_to(REPO_ROOT).as_posix()
        log_file = self.tmp_path / "gradle.log"
        # Include ANSI color codes, duplicate error line, and runner prefix.
        log_file.write_text(
            f"""\x1b[31m> Task :app:compileCompanionDebugUnitTestKotlin FAILED\x1b[0m
e: file:///home/runner/work/maru/maru/{sample_rel}:77:19 Unresolved reference: missingHelper
e: file:///home/runner/work/maru/maru/{sample_rel}:77:19 Unresolved reference: missingHelper
e: file:///home/runner/work/maru/maru/app/src/test/java/com/example/NonExistent.kt:12:5 Type mismatch: inferred type is Int
FAILURE: Build failed with an exception.
* What went wrong:
Execution failed for task ':app:compileCompanionDebugUnitTestKotlin'.
""",
            encoding="utf-8",
        )
        sha = "abcdef0123456789abcdef0123456789abcdef01"
        ctx, md = reporter.generate_report(
            xml_dir=self.xml_dir,  # empty, no XML files
            log_file=log_file,
            exit_code=1,
            step_outcome="failure",
            repo_root=self.repo_root,
            repo="owner/maru-companion",
            commit_sha=sha,
        )
        self.assertEqual(ctx.classification, "compilation_failure")
        self.assertEqual(len(ctx.log_analysis.compile_errors), 2)
        self.assertIn(":app:compileCompanionDebugUnitTestKotlin", ctx.log_analysis.failed_tasks)
        self.assertIn(f"https://github.com/owner/maru-companion/blob/{sha}/{sample_rel}#L77", md)
        self.assertNotIn("/home/runner/work/", md)
        self.assertIn("COMPILATION FAILURE", md)
        self.assertIn("Unresolved reference: missingHelper", md)

    def test_missing_xml_with_infrastructure_failure_and_skipped_step(self) -> None:
        log_file = self.tmp_path / "infra.log"
        log_file.write_text(
            """Downloading https://services.gradle.org/distributions/gradle-8.9-bin.zip
java.lang.OutOfMemoryError: Java heap space
Gradle build daemon disappeared unexpectedly (it may have been killed or may have crashed)
Could not GET https://repo.example/artifactory Authorization: Bearer secret_abc_12345 password=supersecret
""",
            encoding="utf-8",
        )
        ctx, md = reporter.generate_report(
            xml_dir=self.xml_dir,
            log_file=log_file,
            exit_code=137,
            step_outcome="failure",
            repo_root=self.repo_root,
        )
        self.assertEqual(ctx.classification, "infrastructure_failure")
        self.assertIn("INFRASTRUCTURE FAILURE", md)
        self.assertIn("JVM/Gradle ran out of memory", md)
        self.assertNotIn("secret_abc_12345", md)
        self.assertNotIn("supersecret", md)
        self.assertIn("[REDACTED]", md)

        # Also test skipped run_unit_tests step (e.g. JDK setup failed upstream).
        ctx_skip, md_skip = reporter.generate_report(
            xml_dir=self.xml_dir,
            log_file=None,
            exit_code=None,
            step_outcome="skipped",
            repo_root=self.repo_root,
        )
        self.assertEqual(ctx_skip.classification, "infrastructure_failure")
        self.assertIn("Step Skipped", md_skip)

    def test_malformed_xml_and_exit_zero_without_xml_are_handled_gracefully(self) -> None:
        (self.xml_dir / "TEST-broken.xml").write_text("<testsuite><unclosed>", encoding="utf-8")
        summary_file = self.tmp_path / "GITHUB_STEP_SUMMARY.md"
        rc = reporter.main(
            [
                "--xml-dir",
                str(self.xml_dir),
                "--exit-code",
                "0",
                "--step-outcome",
                "success",
                "--repo-root",
                str(self.repo_root),
                "--summary-file",
                str(summary_file),
            ]
        )
        self.assertEqual(rc, 0)
        written = summary_file.read_text(encoding="utf-8")
        self.assertIn("XML Warning", written)
        self.assertIn("NO TESTS RECORDED", written)


if __name__ == "__main__":
    unittest.main()
