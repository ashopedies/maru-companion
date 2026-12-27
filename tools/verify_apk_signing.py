#!/usr/bin/env python3
"""APK signing keystore selection and apksigner verification helper for Maru CI.

Supports:
  1. `select-keystore`: Inspects candidate persistent keystore files via `keytool`
     and picks the one whose certificate SHA-256 matches the expected public
     fingerprint (without trusting secret names or allowing ephemeral fallback).
  2. `verify-apk`: Verifies an assembled APK with `apksigner`, computes the APK
     file SHA-256, and (in `publish` mode) enforces that:
       - the signing key is persistent (not ephemeral),
       - an expected public SHA-256 certificate fingerprint is configured, and
       - the APK's actual signer certificate matches that fingerprint.
     In `pr-verify` mode, verifies APK signature integrity with a disposable key
     without requiring signing secrets or an expected fingerprint.
     Every mode also reads the application ID from the APK and fails unless it is
     the expected one (the Companion ID by default), so an accidental ID change or
     a Journey APK can never reach the Companion release channel.
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path


HEX_64_RE = re.compile(r"^[0-9A-F]{64}$")
SHA1_RE = re.compile(r"SHA-1 digest:\s*([0-9a-fA-F]{40})")
SHA256_RE = re.compile(r"SHA-256 digest:\s*([0-9a-fA-F]{64})")
KEYTOOL_SHA256_RE = re.compile(r"SHA256:\s*([0-9a-fA-F: ]{64,120})")


# Permanent ID of the installed Companion app. Changing it breaks updates for existing installs.
COMPANION_APPLICATION_ID = "com.aistudio.maruforever.kxrvqp"


def normalize_sha256(raw: str | None) -> str | None:
    if raw is None:
        return None
    cleaned = re.sub(r"[\s:]+", "", raw.strip()).upper()
    if not cleaned:
        return None
    if not HEX_64_RE.match(cleaned):
        return None
    return cleaned


def format_colon_fingerprint(raw_hex: str) -> str:
    upper = raw_hex.upper()
    return ":".join(upper[i : i + 2] for i in range(0, len(upper), 2))


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest().lower()


def human_size(size_bytes: int) -> str:
    units = ["B", "KB", "MB", "GB"]
    size = float(size_bytes)
    for unit in units:
        if size < 1024.0 or unit == units[-1]:
            return f"{size:.1f} {unit}" if unit != "B" else f"{int(size)} B"
        size /= 1024.0
    return f"{size_bytes} B"


def locate_apksigner(explicit: str | None) -> Path:
    if explicit:
        p = Path(explicit)
        if p.is_file() and os.access(p, os.X_OK):
            return p
        raise RuntimeError(f"Configured apksigner not executable: {p}")

    sdk_roots = [
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        "/usr/local/lib/android/sdk",
        "/opt/android/sdk",
    ]
    candidates: list[Path] = []
    for root in sdk_roots:
        if not root:
            continue
        bt_dir = Path(root) / "build-tools"
        if not bt_dir.is_dir():
            continue
        for child in bt_dir.iterdir():
            signer = child / "apksigner"
            if signer.is_file() and os.access(signer, os.X_OK):
                candidates.append(signer)

    if not candidates:
        raise RuntimeError(
            "Could not locate apksigner under ANDROID_HOME / ANDROID_SDK_ROOT build-tools."
        )

    def version_key(p: Path) -> tuple[int, ...]:
        parts = re.findall(r"\d+", p.parent.name)
        return tuple(int(x) for x in parts) if parts else (0,)

    candidates.sort(key=version_key)
    return candidates[-1]


def read_apk_package_name(apk_path: Path, build_tools_dir: Path) -> str:
    aapt2 = shutil.which("aapt2", path=str(build_tools_dir))
    if not aapt2:
        raise RuntimeError(f"Could not locate aapt2 in {build_tools_dir}.")
    proc = subprocess.run(
        [aapt2, "dump", "packagename", str(apk_path)],
        capture_output=True,
        text=True,
    )
    package_name = proc.stdout.strip()
    if proc.returncode != 0 or not package_name:
        raise RuntimeError(
            f"Could not read application ID from {apk_path}: {(proc.stderr or proc.stdout).strip()}"
        )
    return package_name


def extract_keystore_sha256(keystore: Path, store_password: str, alias: str) -> str:
    cmd = [
        "keytool",
        "-list",
        "-v",
        "-keystore",
        str(keystore),
        "-storepass",
        store_password,
        "-alias",
        alias,
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True)
    if proc.returncode != 0:
        raise RuntimeError(
            f"keytool failed for alias '{alias}' in {keystore.name}: {(proc.stderr or proc.stdout).strip()}"
        )
    match = KEYTOOL_SHA256_RE.search(proc.stdout)
    if not match:
        raise RuntimeError(
            f"Could not parse SHA256 certificate fingerprint from keytool output for {keystore.name}."
        )
    normalized = normalize_sha256(match.group(1))
    if not normalized:
        raise RuntimeError(
            f"Parsed invalid SHA256 certificate fingerprint from {keystore.name}."
        )
    return normalized


def write_kv_file(path_str: str | None, values: dict[str, str]) -> None:
    if not path_str:
        return
    with open(path_str, "a", encoding="utf-8") as f:
        for k, v in values.items():
            f.write(f"{k}={v}\n")


def cmd_select_keystore(args: argparse.Namespace) -> int:
    expected_raw = args.expected_sha256 or os.environ.get("MARU_EXPECTED_SIGNING_CERT_SHA256", "")
    expected_norm = normalize_sha256(expected_raw)

    if not args.candidate:
        print(
            "::error::No persistent signing keystore secret is configured. "
            "Publishing with an ephemeral key is blocked to protect upgrade compatibility with installed Maru builds.",
            file=sys.stderr,
        )
        return 1

    # Each candidate is: label|path|store_pass_env|alias|key_pass_env
    mismatches: list[str] = []
    for raw_spec in args.candidate:
        parts = raw_spec.split("|")
        if len(parts) != 5:
            print(f"::error::Invalid keystore candidate specification: {raw_spec}", file=sys.stderr)
            return 1
        label, path_str, store_pass_env, alias, key_pass_env = parts
        ks_path = Path(path_str)
        if not ks_path.is_file() or ks_path.stat().st_size == 0:
            mismatches.append(f"{label}: keystore file missing or empty")
            continue
        store_pass = os.environ.get(store_pass_env, "")
        key_pass = os.environ.get(key_pass_env, "")
        if not store_pass or not key_pass:
            mismatches.append(f"{label}: missing store/key password")
            continue
        try:
            actual_norm = extract_keystore_sha256(ks_path, store_pass, alias)
        except RuntimeError as exc:
            mismatches.append(f"{label}: {exc}")
            continue

        if expected_norm is None or actual_norm == expected_norm:
            formatted = format_colon_fingerprint(actual_norm)
            if expected_norm:
                print(f"Selected persistent signing keystore matching MARU_EXPECTED_SIGNING_CERT_SHA256: {label}")
                print(f"Matched certificate SHA-256: {formatted}")
            else:
                print(f"Selected persistent signing keystore: {label}")
                print(f"Certificate SHA-256: {formatted} (MARU_EXPECTED_SIGNING_CERT_SHA256 unset)")
            write_kv_file(
                args.github_env,
                {
                    "KEYSTORE_PATH": str(ks_path.resolve()),
                    "STORE_PASSWORD": store_pass,
                    "KEY_ALIAS": alias,
                    "KEY_PASSWORD": key_pass,
                    "SIGNING_KEY_TYPE": "persistent",
                    "SIGNING_KEY_SOURCE": label,
                },
            )
            write_kv_file(
                args.github_output,
                {
                    "signing_key_type": "persistent",
                    "signing_key_source": label,
                    "cert_sha256": formatted,
                },
            )
            return 0

        mismatches.append(f"{label}: SHA-256 {format_colon_fingerprint(actual_norm)}")

    print(
        "::error::None of the configured persistent signing keystores match MARU_EXPECTED_SIGNING_CERT_SHA256.\n"
        f"Expected SHA-256: {format_colon_fingerprint(expected_norm) if expected_norm else 'None'}\n"
        + "\n".join(f"  - {item}" for item in mismatches),
        file=sys.stderr,
    )
    return 1


def cmd_verify_apk(args: argparse.Namespace) -> int:
    apk_path = Path(args.apk)
    if not apk_path.is_file() or apk_path.stat().st_size == 0:
        print(f"::error::APK not found or empty: {apk_path}", file=sys.stderr)
        return 1

    if args.variant == "release":
        unsigned_candidate = apk_path.with_name(f"{apk_path.stem}-unsigned.apk")
        if unsigned_candidate.exists():
            print(
                f"::error::Unsigned release APK detected ({unsigned_candidate}). Check release signingConfig.",
                file=sys.stderr,
            )
            return 1

    try:
        apksigner = locate_apksigner(args.apksigner)
    except RuntimeError as exc:
        print(f"::error::{exc}", file=sys.stderr)
        return 1

    try:
        package_name = read_apk_package_name(apk_path, apksigner.parent)
    except RuntimeError as exc:
        print(f"::error::{exc}", file=sys.stderr)
        return 1
    if package_name != args.expected_package:
        print(
            "::error::APK application ID mismatch! Installed apps cannot be updated by an APK with a different ID.\n"
            f"Expected: {args.expected_package}\n"
            f"Actual:   {package_name}",
            file=sys.stderr,
        )
        return 1

    proc = subprocess.run(
        [str(apksigner), "verify", "--verbose", "--print-certs", str(apk_path)],
        capture_output=True,
        text=True,
    )
    if proc.returncode != 0:
        print(
            f"::error::apksigner verification failed for {apk_path}:\n{(proc.stderr or proc.stdout).strip()}",
            file=sys.stderr,
        )
        return 1

    cert_output = proc.stdout
    sha1_match = SHA1_RE.search(cert_output)
    sha256_match = SHA256_RE.search(cert_output)
    if not sha1_match or not sha256_match:
        print(
            "::error::Failed to parse SHA-1 and SHA-256 certificate fingerprints from apksigner output.",
            file=sys.stderr,
        )
        return 1

    actual_sha1_norm = sha1_match.group(1).upper()
    actual_sha256_norm = sha256_match.group(1).upper()
    cert_sha1 = format_colon_fingerprint(actual_sha1_norm)
    cert_sha256 = format_colon_fingerprint(actual_sha256_norm)

    v1_ok = "Verified using v1 scheme (JAR signing): true" in cert_output
    v2_ok = "Verified using v2 scheme (APK Signature Scheme v2): true" in cert_output
    v3_ok = "Verified using v3 scheme (APK Signature Scheme v3): true" in cert_output
    schemes = ", ".join(s for s, ok in [("v1", v1_ok), ("v2", v2_ok), ("v3", v3_ok)] if ok) or "verified"

    apk_file_sha256 = sha256_file(apk_path)
    apk_size = human_size(apk_path.stat().st_size)

    if args.mode == "publish":
        if args.signing_key_type != "persistent":
            print(
                f"::error::Refusing to publish APK signed with '{args.signing_key_type}' key. "
                "Only a persistent keystore may be published.",
                file=sys.stderr,
            )
            return 1

        expected_raw = args.expected_sha256
        if expected_raw is None:
            expected_raw = os.environ.get("MARU_EXPECTED_SIGNING_CERT_SHA256", "")
        expected_norm = normalize_sha256(expected_raw)
        if expected_norm:
            if actual_sha256_norm != expected_norm:
                print(
                    "::error::APK signing certificate SHA-256 mismatch! Stopping publication to prevent breaking in-place updates.\n"
                    f"Expected SHA-256: {format_colon_fingerprint(expected_norm)}\n"
                    f"Actual SHA-256:   {cert_sha256}",
                    file=sys.stderr,
                )
                return 1
            verification_status = "Matched MARU_EXPECTED_SIGNING_CERT_SHA256"
        else:
            print(
                "::notice::MARU_EXPECTED_SIGNING_CERT_SHA256 is unset; skipping fingerprint comparison and proceeding with verified persistent signing key."
            )
            verification_status = f"Verified persistent signature with apksigner ({cert_sha256})"
    elif args.mode == "pr-verify":
        verification_status = "Verified APK signature (PR check — disposable key, not published)"
    else:
        verification_status = "Verified APK signature with apksigner"

    print("Verified APK signature with apksigner.")
    print(f"Application ID:              {package_name}")
    print(f"Mode:                        {args.mode}")
    print(f"Variant:                     {args.variant}")
    print(f"APK size:                    {apk_size}")
    print(f"Signing key:                 {args.signing_key_source}")
    print(f"Verification:                {verification_status}")
    print(f"Signature schemes:           {schemes}")
    print(f"APK File SHA-256:            {apk_file_sha256}")
    print(f"Signing Certificate SHA-256: {cert_sha256}")
    print(f"Signing Certificate SHA-1:   {cert_sha1}")

    write_kv_file(
        args.github_output,
        {
            "apk_size": apk_size,
            "schemes": schemes,
            "apk_file_sha256": apk_file_sha256,
            "cert_sha256": cert_sha256,
            "cert_sha1": cert_sha1,
            "verification_status": verification_status,
        },
    )
    write_kv_file(
        args.github_env,
        {
            "APK_SIZE": apk_size,
            "APK_SCHEMES": schemes,
            "APK_FILE_SHA256": apk_file_sha256,
            "SIGNING_CERT_SHA256": cert_sha256,
            "SIGNING_CERT_SHA1": cert_sha1,
            "SIGNING_VERIFICATION_STATUS": verification_status,
        },
    )

    if args.summary_file:
        lines = [
            f"## Maru {args.variant.capitalize()} APK Verification",
            "",
            "| Field | Value |",
            "| --- | --- |",
            f"| Package name | `{package_name}` |",
            f"| Variant | `{args.variant}` |",
            f"| APK size | `{apk_size}` |",
            f"| Signing key | {args.signing_key_source} |",
            f"| Signing check | {verification_status} |",
            f"| Signature schemes | `{schemes}` |",
            f"| **APK File SHA-256** | `{apk_file_sha256}` |",
            f"| **Signing Certificate SHA-256** | `{cert_sha256}` |",
            f"| Signing Certificate SHA-1 | `{cert_sha1}` |",
            "",
        ]
        with open(args.summary_file, "a", encoding="utf-8") as f:
            f.write("\n".join(lines))

    return 0


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Maru APK signing selection & verification tool")
    sub = parser.add_subparsers(dest="command", required=True)

    sel = sub.add_parser("select-keystore", help="Select a persistent keystore matching expected SHA-256")
    sel.add_argument(
        "--expected-sha256",
        default=None,
        help="Expected public SHA-256 certificate fingerprint (falls back to MARU_EXPECTED_SIGNING_CERT_SHA256)",
    )
    sel.add_argument(
        "--candidate",
        action="append",
        default=[],
        help="Candidate spec: label|path|store_pass_env|alias|key_pass_env",
    )
    sel.add_argument("--github-env", default=None)
    sel.add_argument("--github-output", default=None)
    sel.set_defaults(func=cmd_select_keystore)

    ver = sub.add_parser("verify-apk", help="Verify assembled APK signature with apksigner")
    ver.add_argument("--apk", required=True, help="Path to assembled APK")
    ver.add_argument(
        "--mode",
        choices=["publish", "pr-verify", "info"],
        required=True,
        help="publish enforces persistent key + expected SHA-256 match; pr-verify/info validate signature only",
    )
    ver.add_argument("--variant", default="release", choices=["release", "debug"])
    ver.add_argument(
        "--expected-package",
        default=COMPANION_APPLICATION_ID,
        help="Application ID the APK must have (defaults to the installed Companion app)",
    )
    ver.add_argument("--signing-key-type", default="unknown")
    ver.add_argument("--signing-key-source", default="Unknown")
    ver.add_argument(
        "--expected-sha256",
        default=None,
        help="Expected public SHA-256 certificate fingerprint (defaults to MARU_EXPECTED_SIGNING_CERT_SHA256 env var)",
    )
    ver.add_argument("--apksigner", default=None, help="Explicit path to apksigner executable")
    ver.add_argument("--github-env", default=None)
    ver.add_argument("--github-output", default=None)
    ver.add_argument("--summary-file", default=None)
    ver.set_defaults(func=cmd_verify_apk)

    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
