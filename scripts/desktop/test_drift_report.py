"""Exercise the real drift CLI in isolated Git repositories; no network or Android edits."""
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).with_name("drift-report.py")


class DriftReportTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="riff-drift-")
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.git("init", "-q")
        self.git("config", "user.name", "Drift test")
        self.git("config", "user.email", "drift@example.invalid")
        # Never invoke the user's signing key or hooks in these throwaway repositories.
        self.git("config", "commit.gpgsign", "false")
        self.git("config", "core.hooksPath", str(self.root / "no-hooks"))
        script = self.root / "scripts/desktop/drift-report.py"
        script.parent.mkdir(parents=True)
        shutil.copyfile(SCRIPT, script)
        (self.root / "docs/desktop").mkdir(parents=True)
        (self.root / "android.kt").write_text("original", encoding="utf-8")
        (self.root / "desktop.kt").write_text("port", encoding="utf-8")
        self.git("add", "android.kt", "desktop.kt")
        self.git("commit", "-qm", "Port original")
        self.baseline = self.git("rev-parse", "HEAD")
        self.entries = [dict(desktop="desktop.kt", android="android.kt", portedFrom=self.baseline)]
        self.write_map()

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, text=True, encoding="utf-8").strip()

    def write_map(self):
        (self.root / "docs/desktop/ported-files.json").write_text(
            json.dumps(dict(version=1, entries=self.entries)), encoding="utf-8")

    def run_report(self, *args):
        return subprocess.run([sys.executable, "scripts/desktop/drift-report.py", *args],
                              cwd=self.root, capture_output=True, text=True, encoding="utf-8")

    def change(self, path, subject):
        with (self.root / path).open("a", encoding="utf-8") as out:
            out.write(" changed")
        self.git("add", path)
        self.git("commit", "-qm", subject)

    def test_changed_android_file_is_listed_with_count_and_newest_subject(self):
        self.change("android.kt", "First Android change")
        self.change("android.kt", "Newest Android change")
        result = self.run_report("--json", "report.json")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("desktop.kt | android.kt | 2 | Newest Android change", result.stdout)
        data = json.loads((self.root / "report.json").read_text(encoding="utf-8"))
        self.assertEqual(1, data["watchedEntries"])
        self.assertEqual([dict(self.entries[0], commitsSincePort=2,
                               newestCommit=self.git("rev-parse", "HEAD"), newestSubject="Newest Android change")],
                         data["drift"])
        self.assertEqual(1, self.run_report("--strict").returncode)

    def test_unchanged_original_is_not_listed_even_when_desktop_changes(self):
        self.change("desktop.kt", "Desktop only")
        result = self.run_report("--strict", "--json", "report.json")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertNotIn("desktop.kt | android.kt", result.stdout)
        self.assertEqual([], json.loads((self.root / "report.json").read_text())["drift"])

    def test_either_missing_path_exits_two(self):
        for key in ("desktop", "android"):
            with self.subTest(key=key):
                self.entries = [dict(desktop="desktop.kt", android="android.kt", portedFrom=self.baseline)]
                self.entries[0][key] = "missing.kt"
                self.write_map()
                result = self.run_report()
                self.assertEqual(2, result.returncode)
                self.assertIn(f"missing {key} file", result.stderr)

    def test_unknown_commit_exits_two(self):
        self.entries[0]["portedFrom"] = "f" * 40
        self.write_map()
        self.assertEqual(2, self.run_report().returncode)

    def test_invalid_map_and_non_commit_revision_exit_two(self):
        for value in ([], dict(version=2, entries=[]), dict(version=1, entries=[{}]),
                      dict(version=1, entries=[dict(self.entries[0], portedFrom="HEAD")])):
            with self.subTest(value=value):
                (self.root / "docs/desktop/ported-files.json").write_text(json.dumps(value))
                self.assertEqual(2, self.run_report().returncode)

    def test_paths_outside_repository_are_rejected(self):
        self.entries[0]["android"] = "../outside.kt"
        self.write_map()
        self.assertEqual(2, self.run_report().returncode)

    def test_one_desktop_file_can_watch_several_android_originals(self):
        (self.root / "second.kt").write_text("second", encoding="utf-8")
        self.git("add", "second.kt")
        self.git("commit", "-qm", "Add second original")
        self.entries.append(dict(desktop="desktop.kt", android="second.kt", portedFrom=self.git("rev-parse", "HEAD")))
        self.write_map()
        self.change("android.kt", "Only first changed")
        result = self.run_report("--json", "report.json")
        self.assertEqual(0, result.returncode, result.stderr)
        data = json.loads((self.root / "report.json").read_text())
        self.assertEqual(2, data["watchedEntries"])
        self.assertEqual(["android.kt"], [row["android"] for row in data["drift"]])


if __name__ == "__main__":
    unittest.main()
