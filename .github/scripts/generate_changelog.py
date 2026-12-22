#!/usr/bin/env python3
"""Generate a clean Markdown changelog for a PrismTube GitHub release.

Uses the official GitHub Copilot CLI (`@github/copilot -p ... -s`) when
`COPILOT_GITHUB_TOKEN` is set. Exits non-zero on any failure, timeout, missing
token, or quota/credit error so the caller falls back cleanly to GitHub's
native `--generate-notes`.
"""

from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys

MAX_COMMIT_CHARS = 16_000
MAX_BODY_CHARS = 450
MAX_COMMITS = 120
IGNORED_SUBJECT_PREFIXES = (
    "chore: release",
    "chore(release)",
    "chore: bump version",
    "chore: update translations",
    "style:",
    "docs:",
    "ci:",
    "test:",
)

# Clauses/commits strictly about repo tooling, CI, or changelog generation — never user-facing.
INTERNAL_NOISE_PATTERNS = (
    "copilot",
    "changelog",
    "release notes",
    "github action",
    "manual-release",
    "workflow",
    "resolve_version",
    "generate_changelog",
    "unit test",
    "parser unit test",
    "with unit tests",
    "gradle",
    "crowdin",
    "hotfix suffix",
    "hotfix release",
    "label hotfix",
)


def _is_internal_noise(text: str) -> bool:
    low = text.lower()
    return any(tok in low for tok in INTERNAL_NOISE_PATTERNS)


def git_output(*args: str) -> str:
    res = subprocess.run(
        ["git", *args],
        check=False,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    return res.stdout.strip() if res.returncode == 0 else ""


def find_previous_tag(current_tag: str) -> str:
    # Prefer the nearest reachable ancestor tag on HEAD (skips current_tag if already tagged).
    tags_raw = git_output("tag", "--merged", "HEAD", "--sort=-v:refname")
    for tag in tags_raw.splitlines():
        tag = tag.strip()
        if tag and tag != current_tag:
            return tag
    # Fallback to creatordate if version sort yields nothing.
    fallback_raw = git_output("tag", "--sort=-creatordate", "--merged", "HEAD")
    for tag in fallback_raw.splitlines():
        tag = tag.strip()
        if tag and tag != current_tag:
            return tag
    return ""


def _trim_body(body: str) -> str:
    lines = []
    for raw in body.splitlines():
        line = raw.strip()
        if not line:
            continue
        low = line.lower()
        if low.startswith(("co-authored-by:", "signed-off-by:", "change-id:")):
            continue
        if _is_internal_noise(line):
            continue
        lines.append(line)
    cleaned = " ".join(lines)
    if len(cleaned) > MAX_BODY_CHARS:
        cleaned = cleaned[:MAX_BODY_CHARS].rsplit(" ", 1)[0] + "…"
    return cleaned


def collect_commits(prev_tag: str) -> str:
    rev_range = f"{prev_tag}..HEAD" if prev_tag else "HEAD"
    sep = "\x1e"
    field_sep = "\x1f"
    raw = git_output(
        "log",
        rev_range,
        "--no-merges",
        f"--max-count={MAX_COMMITS}",
        f"--pretty=format:%s{field_sep}%b{sep}",
    )
    if not raw:
        return ""

    entries: list[str] = []
    total = 0
    for chunk in raw.split(sep):
        chunk = chunk.strip()
        if not chunk:
            continue
        subject, _, body = chunk.partition(field_sep)
        subject = subject.strip()
        if not subject:
            continue
        if any(subject.lower().startswith(p) for p in IGNORED_SUBJECT_PREFIXES):
            continue
        trimmed_body = _trim_body(body)
        if _is_internal_noise(subject) and not trimmed_body:
            continue
        entry = f"- {subject}" + (f"\n  Details: {trimmed_body}" if trimmed_body else "")
        if total + len(entry) + 1 > MAX_COMMIT_CHARS:
            entries.append("- …(additional commits omitted)")
            break
        entries.append(entry)
        total += len(entry) + 1

    return "\n".join(entries)


def build_prompt(tag: str, prev_tag: str, commits: str, is_hotfix: bool) -> str:
    kind = "hotfix release" if is_hotfix else "release"
    span = f"since {prev_tag}" if prev_tag else "in this release"
    return (
        f"Write crisp, specific, user-facing Markdown release notes for PrismTube {kind} {tag} "
        f"based strictly on the git commits {span}.\n\n"
        "Rules:\n"
        "- Group changes under only the non-empty headings from: "
        "`### New Features`, `### Improvements`, `### Performance & Battery`, `### Fixes`.\n"
        "- Use concrete, specific details from each commit's subject and `Details:` line "
        "(name the actual screen, button, player action, or bug users notice — never write vague filler).\n"
        "- Keep each bullet to one clear sentence, concise and natural for Android app users.\n"
        "- Do NOT mention internal Kotlin/file/class names, commit hashes, PR numbers, tests, Gradle, "
        "GitHub Actions, workflows, CI, Copilot, changelog generation, or hotfix release labeling — "
        "only changes an app user can see or feel on their phone or tablet.\n"
        "- Do NOT invent features, metrics, or claims that are not supported by the commits below.\n"
        "- Do NOT include a `Full Changelog` line, top-level `#` title, hotfix banner, preamble, or outer code fence.\n\n"
        f"Commits:\n{commits}\n"
    )


def looks_valid(text: str) -> bool:
    cleaned = text.strip()
    if len(cleaned) < 25:
        return False
    lines = [ln.strip() for ln in cleaned.splitlines() if ln.strip()]
    first_line = lines[0].lower()
    error_prefixes = ("error:", "failed", "unauthorized", "rate limit", "quota", "insufficient", "i cannot", "i'm sorry")
    if any(first_line.startswith(prefix) for prefix in error_prefixes):
        return False
    has_bullet = any(ln.startswith(("- ", "* ")) for ln in lines)
    return has_bullet


def strip_outer_fence(text: str) -> str:
    cleaned = text.strip()
    if cleaned.startswith("```") and cleaned.endswith("```"):
        lines = cleaned.splitlines()
        if len(lines) >= 3:
            cleaned = "\n".join(lines[1:-1]).strip()
    return cleaned


def clean_notes(text: str) -> str:
    """Drop preamble, internal tooling bullets, empty headings, and duplicate Full Changelog lines."""
    lines = text.strip().splitlines()
    filtered: list[str] = []
    started = False
    for line in lines:
        stripped = line.strip()
        if not started:
            if stripped.startswith(("### ", "## ", "- ", "* ")):
                started = True
            else:
                continue
        if stripped.lower().startswith(("**full changelog**:", "full changelog:")):
            continue
        if stripped.startswith(("- ", "* ")) and _is_internal_noise(stripped):
            continue
        filtered.append(line.rstrip())

    # Remove any heading that no longer has a bullet beneath it.
    out: list[str] = []
    i = 0
    while i < len(filtered):
        line = filtered[i]
        if line.strip().startswith(("#")):
            j = i + 1
            while j < len(filtered) and not filtered[j].strip():
                j += 1
            if j >= len(filtered) or filtered[j].strip().startswith("#"):
                i = j
                continue
        out.append(line)
        i += 1

    cleaned = "\n".join(out).strip()
    while "\n\n\n" in cleaned:
        cleaned = cleaned.replace("\n\n\n", "\n\n")
    return cleaned


def run_copilot_cli(prompt: str, token: str) -> str | None:
    if not token:
        print("COPILOT_GITHUB_TOKEN not set; falling back.", file=sys.stderr)
        return None
    copilot = shutil.which("copilot")
    if not copilot:
        print("Copilot CLI not installed; falling back.", file=sys.stderr)
        return None
    env = os.environ.copy()
    env["COPILOT_GITHUB_TOKEN"] = token
    try:
        res = subprocess.run(
            [copilot, "-p", prompt, "-s"],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            timeout=120,
            check=False,
        )
    except (subprocess.TimeoutExpired, OSError) as exc:
        print(f"Copilot CLI failed ({exc}); falling back.", file=sys.stderr)
        return None
    if res.returncode != 0:
        detail = (res.stderr or res.stdout or "").strip().splitlines()
        summary = detail[0] if detail else f"exit code {res.returncode}"
        print(f"Copilot CLI returned error ({summary}); falling back.", file=sys.stderr)
        return None
    text = clean_notes(strip_outer_fence(res.stdout))
    if not looks_valid(text):
        print("Copilot CLI returned empty or invalid notes; falling back.", file=sys.stderr)
        return None
    return text


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate release changelog via GitHub Copilot CLI.")
    parser.add_argument("--tag", required=True)
    parser.add_argument("--output", required=True)
    parser.add_argument("--is-hotfix", default="false")
    args = parser.parse_args()

    prev_tag = find_previous_tag(args.tag)
    commits = collect_commits(prev_tag)
    if not commits:
        print("No commits found for changelog generation; falling back.", file=sys.stderr)
        return 1

    is_hotfix = args.is_hotfix.lower() == "true"
    prompt = build_prompt(args.tag, prev_tag, commits, is_hotfix)
    copilot_token = os.environ.get("COPILOT_GITHUB_TOKEN", "").strip()

    notes = run_copilot_cli(prompt, copilot_token)
    if notes is None:
        print("Falling back to GitHub generated notes.", file=sys.stderr)
        return 1

    footer = ""
    repo = os.environ.get("GITHUB_REPOSITORY", "").strip()
    if repo and prev_tag:
        footer = f"\n\n**Full Changelog**: https://github.com/{repo}/compare/{prev_tag}...{args.tag}"

    with open(args.output, "w", encoding="utf-8") as fh:
        fh.write(notes.strip() + footer + "\n")

    print(f"Generated changelog via copilot-cli ({prev_tag or 'initial'}..{args.tag}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
