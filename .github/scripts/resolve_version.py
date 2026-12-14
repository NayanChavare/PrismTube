#!/usr/bin/env python3
"""Resolves monotonic Android versionCode, Gradle properties, and release tag for PrismTube.

Supports:
  - Standard releases: v3.5.2
  - Prereleases: v3.5.2-beta1, v3.5.2-rc1, v3.5.2-alpha1
  - Hotfix releases (either 4-part or -hotfixN): v3.5.2.1, v3.5.2-hotfix1, v3.5.2-hf1
  - Prerelease hotfixes: v3.5.2.1-beta1, v3.5.2-hotfix1-beta1
"""

import argparse
import os
import re
import sys

HOTFIX_RE = re.compile(r"^(?:hotfix|hf|patch)(\d+)?$", re.IGNORECASE)
PRERELEASE_RE = re.compile(r"^[A-Za-z0-9._-]+$")
BASE_VER_RE = re.compile(r"^\d+(?:\.\d+){1,3}$")


def prerelease_offset(token: str) -> int:
    m = re.search(r"(\d+)$", token)
    num = int(m.group(1)) if m else 1
    low = token.lower()
    if low.startswith("rc"):
        return 80 + min(num, 18)
    if low.startswith("beta"):
        return 20 + min(num, 59)
    if low.startswith("alpha"):
        return min(num, 19)
    return 10 + min(num, 69)


def normalize_hotfix(raw_hotfix: str) -> tuple[int, str]:
    cleaned = raw_hotfix.strip().lstrip("-.")
    if not cleaned:
        return 0, ""
    if cleaned.isdigit():
        num = int(cleaned)
        if not 1 <= num <= 9:
            raise ValueError(f"Hotfix number '{cleaned}' must be between 1 and 9.")
        return num, f"hotfix{num}"
    m = HOTFIX_RE.match(cleaned)
    if not m:
        raise ValueError(
            f"Invalid hotfix_version '{raw_hotfix}'. Expected e.g. '1', 'hotfix1', or 'hf1'."
        )
    num = int(m.group(1)) if m.group(1) else 1
    if not 1 <= num <= 9:
        raise ValueError(f"Hotfix number in '{raw_hotfix}' must be between 1 and 9.")
    return num, cleaned.lower()


def resolve_release(
    raw_version: str,
    is_hotfix: bool = False,
    raw_hotfix: str = "",
    is_prerelease: bool = False,
    raw_prerelease: str = "",
) -> dict[str, str | int | bool]:
    ver = raw_version.strip().lstrip("vV")
    if not BASE_VER_RE.match(ver):
        raise ValueError(
            f"Invalid version '{raw_version}'. Expected format like '3.5.2' or 4-part hotfix '3.5.2.1'."
        )

    parts = [int(p) for p in ver.split(".")]
    while len(parts) < 3:
        parts.append(0)

    major, minor, patch = parts[0], parts[1], parts[2]
    if not (0 <= minor <= 99 and 0 <= patch <= 99):
        raise ValueError(f"Minor ({minor}) and patch ({patch}) must each be within 0..99.")

    if len(parts) == 4:
        if not is_hotfix:
            raise ValueError("4-part hotfix version requires is_hotfix to be checked.")
        if raw_hotfix.strip():
            raise ValueError("Specify either a 4-part app_version (e.g. 3.5.2.1) OR hotfix_version, not both.")
        hotfix_num = parts[3]
        if not 1 <= hotfix_num <= 9:
            raise ValueError(f"4th version segment '{hotfix_num}' must be between 1 and 9.")
        hotfix_label = ""
        version_name = ".".join(str(p) for p in parts)
    elif is_hotfix:
        hotfix_num, hotfix_label = normalize_hotfix(raw_hotfix) if raw_hotfix.strip() else (1, "hotfix1")
        version_name = f"{major}.{minor}.{patch}" if len(raw_version.strip().lstrip("vV").split(".")) >= 3 else ver
    else:
        hotfix_num, hotfix_label = 0, ""
        version_name = f"{major}.{minor}.{patch}" if len(raw_version.strip().lstrip("vV").split(".")) >= 3 else ver

    suffix_tokens: list[str] = []
    if hotfix_label:
        suffix_tokens.append(hotfix_label)

    if is_prerelease:
        pre = raw_prerelease.strip().lstrip("-.")
        if not pre or not PRERELEASE_RE.match(pre):
            raise ValueError(
                "Pre-release is enabled; provide a valid prerelease_version (e.g. beta1, rc1)."
            )
        offset = prerelease_offset(pre)
        suffix_tokens.append(pre)
    else:
        offset = 99

    version_code = max(
        10,
        major * 10_000_000 + minor * 100_000 + patch * 1_000 + hotfix_num * 100 + offset,
    )
    beta_suffix = "-".join(suffix_tokens)
    tag = f"v{version_name}-{beta_suffix}" if beta_suffix else f"v{version_name}"
    return {
        "version_name": version_name,
        "version_code": version_code,
        "beta_suffix": beta_suffix,
        "tag": tag,
        "is_hotfix": is_hotfix,
        "is_prerelease": is_prerelease,
    }


def resolve_from_tag(raw_tag: str) -> dict[str, str | int | bool]:
    tag = raw_tag.strip()
    without_v = tag.lstrip("vV")
    if "-" in without_v:
        base_str, rest = without_v.split("-", 1)
    else:
        base_str, rest = without_v, ""

    tokens = [t for t in rest.split("-") if t] if rest else []
    hotfix_token = ""
    pre_tokens: list[str] = []
    for tok in tokens:
        if HOTFIX_RE.match(tok) and not hotfix_token:
            hotfix_token = tok
        else:
            pre_tokens.append(tok)

    is_hotfix = bool(hotfix_token) or len([p for p in base_str.split(".") if p]) == 4
    resolved = resolve_release(
        raw_version=base_str,
        is_hotfix=is_hotfix,
        raw_hotfix=hotfix_token,
        is_prerelease=bool(pre_tokens),
        raw_prerelease="-".join(pre_tokens),
    )
    resolved["tag"] = tag if tag.startswith(("v", "V")) else f"v{tag}"
    return resolved


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--tag", help="Resolve directly from a git tag like v3.5.2-hotfix1 or v3.5.2.1")
    args = parser.parse_args()

    try:
        if args.tag:
            meta = resolve_from_tag(args.tag)
        else:
            meta = resolve_release(
                raw_version=os.environ.get("INPUT_VERSION", ""),
                is_hotfix=os.environ.get("INPUT_IS_HOTFIX", "").strip().lower() == "true",
                raw_hotfix=os.environ.get("INPUT_HOTFIX", ""),
                is_prerelease=os.environ.get("INPUT_IS_PRE", "").strip().lower() == "true",
                raw_prerelease=os.environ.get("INPUT_PRE_VERSION", ""),
            )
    except ValueError as err:
        print(str(err), file=sys.stderr)
        return 1

    gh_out = os.environ.get("GITHUB_OUTPUT")
    lines = [
        f"version_name={meta['version_name']}",
        f"version_code={meta['version_code']}",
        f"beta_suffix={meta['beta_suffix']}",
        f"tag={meta['tag']}",
        f"is_hotfix={'true' if meta['is_hotfix'] else 'false'}",
        f"is_prerelease={'true' if meta['is_prerelease'] else 'false'}",
    ]
    if gh_out:
        with open(gh_out, "a", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
    print(
        f"Resolved tag={meta['tag']}, versionName={meta['version_name']}, "
        f"versionCode={meta['version_code']}, betaSuffix='{meta['beta_suffix']}', "
        f"hotfix={meta['is_hotfix']}, prerelease={meta['is_prerelease']}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
