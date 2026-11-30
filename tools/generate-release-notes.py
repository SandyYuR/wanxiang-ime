#!/usr/bin/env python3
"""Render the Android changelog from the previous published release to the target tag."""

import argparse
import html
from pathlib import Path
import re
import subprocess
import sys

TAG = re.compile(r"v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)")
FIRST_RELEASE_LIMIT = 50
SECTIONS = ("功能与改进", "问题修复", "构建与其他变更")


def git(*args):
    return subprocess.check_output(["git", *args], encoding="utf-8").strip()


def previous_release(tag, target, published_tags):
    version = tuple(map(int, TAG.fullmatch(tag).groups()))
    merged = set(git("tag", "--merged", target).splitlines())
    versions = {}
    for candidate in merged.intersection(published_tags):
        match = TAG.fullmatch(candidate)
        if match:
            earlier = tuple(map(int, match.groups()))
            if earlier < version:
                versions[candidate] = earlier
    return max(versions, key=versions.get, default=None)


def describe_change(subject):
    title = re.match(r"^(feat|perf|refactor|fix|revert)(?:\(([^)]+)\))?!?:\s+(.+)$", subject)
    if title is None:
        return SECTIONS[2], subject
    kind, scope, description = title.groups()
    section = SECTIONS[1] if kind in {"fix", "revert"} else SECTIONS[0]
    return section, f"{description}（{scope}）" if scope else description


def markdown_text(text):
    # Commit subjects are plain text even when they contain Markdown or mentions.
    escaped = re.sub(r"([\\\x60*_[\]~])", r"\\\1", html.escape(text, quote=False))
    return escaped.replace("@", "&#64;")


def generate_notes(repository, tag, published_tags):
    if TAG.fullmatch(tag) is None:
        raise ValueError(f"Invalid release tag: {tag}")
    target = f"refs/tags/{tag}"
    previous = previous_release(tag, target, published_tags)
    if previous:
        revisions = [f"refs/tags/{previous}..{target}"]
    else:
        revisions = [f"--max-count={FIRST_RELEASE_LIMIT}", target]
    base_url = f"https://github.com/{repository}"
    sections = {section: [] for section in SECTIONS}
    for entry in git("log", "--no-merges", "--format=%H%x09%s", *revisions).splitlines():
        sha, _, subject = entry.partition("\t")
        section, description = describe_change(subject.strip() or "无标题提交")
        sections[section].append(f"- {markdown_text(description)} ([{sha[:8]}]({base_url}/commit/{sha}))")

    notes = ["## 更新内容", ""]
    if previous:
        notes.extend([f"相较于 `{previous}` 的变更。", ""])
    else:
        notes.extend([f"当前发布线没有可比较的正式版，列出最近最多 {FIRST_RELEASE_LIMIT} 项变更。", ""])
    for section, entries in sections.items():
        if entries:
            notes.extend([f"### {section}", "", *entries, ""])
    if not any(sections.values()):
        notes.extend(["此版本没有新的代码提交。", ""])
    if previous:
        notes.append(f"[查看完整差异]({base_url}/compare/{previous}...{tag})")
    else:
        notes.append(f"[查看提交历史]({base_url}/commits/{tag})")
    return "\n".join(notes) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", required=True, help="GitHub owner/repository")
    parser.add_argument("--tag", required=True)
    parser.add_argument("--published-tags", required=True, type=Path, help="One published stable release tag per line")
    args = parser.parse_args()
    try:
        tags = args.published_tags.read_text(encoding="utf-8").splitlines()
        sys.stdout.write(generate_notes(args.repository, args.tag, tags))
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print(f"Release notes generation failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
