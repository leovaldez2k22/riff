#!/usr/bin/env python3
"""Report Android commits since each registered desktop port (advisory unless --strict)."""
import argparse
import json
from pathlib import Path, PurePosixPath
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]


def git(root, *args):
    result = subprocess.run(["git", "--literal-pathspecs", *args], cwd=root,
                            capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=30)
    if result.returncode:
        raise ValueError(result.stderr.strip() or "git failed")
    return result.stdout.strip()


def read_entries(root):
    data = json.loads((root / "docs/desktop/ported-files.json").read_text(encoding="utf-8"))
    if not isinstance(data, dict) or data.get("version") != 1 or not isinstance(data.get("entries"), list):
        raise ValueError("expected version 1 and an entries array")
    entries = data["entries"]
    commits = set()
    for number, entry in enumerate(entries, 1):
        if not isinstance(entry, dict):
            raise ValueError(f"entry {number}: expected an object")
        for key in ("desktop", "android"):
            value = entry.get(key)
            if not isinstance(value, str) or not value:
                raise ValueError(f"entry {number}: missing {key} path")
            path = PurePosixPath(value)
            if path.is_absolute() or ".." in path.parts or "\\" in value or ":" in value:
                raise ValueError(f"entry {number}: {key} must be repository-relative")
            target = (root / value).resolve()
            if not target.is_relative_to(root.resolve()) or not target.is_file():
                raise ValueError(f"entry {number}: missing {key} file: {value}")
        commit = entry.get("portedFrom")
        if not isinstance(commit, str) or not re.fullmatch(r"[0-9a-fA-F]{40}", commit):
            raise ValueError(f"entry {number}: portedFrom must be a full commit hash")
        if commit not in commits:
            git(root, "rev-parse", "--verify", f"{commit}^{{commit}}")
            commits.add(commit)
    return entries


def report(root):
    entries = read_entries(root)
    drift, histories = [], {}
    for entry in entries:
        key = (entry["portedFrom"], entry["android"])
        if key not in histories:
            histories[key] = git(root, "log", "--format=%H%x09%s", f"{key[0]}..HEAD", "--", key[1]).splitlines()
        changes = histories[key]
        if changes:
            commit, subject = changes[0].split("\t", 1)
            drift.append(dict(desktop=entry["desktop"], android=entry["android"],
                              portedFrom=entry["portedFrom"], commitsSincePort=len(changes),
                              newestCommit=commit, newestSubject=subject))
    return dict(version=1, watchedEntries=len(entries), drift=drift)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--strict", action="store_true", help="exit 1 if any Android original changed")
    parser.add_argument("--json", type=Path, metavar="FILE", help="write the report as JSON")
    args = parser.parse_args(argv)
    try:
        result = report(ROOT)
        if args.json:
            args.json.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        print("Desktop file | Android file | Commits since port | Newest subject")
        print("--- | --- | --- | ---")
        for row in result["drift"]:
            print(f"{row['desktop']} | {row['android']} | {row['commitsSincePort']} | {row['newestSubject']}")
        print(f"{len(result['drift'])} drifted / {result['watchedEntries']} watched file pairs.")
        return 1 if args.strict and result["drift"] else 0
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        print(f"Drift report error: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
