import importlib.util
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("release_notes", Path(__file__).with_name("generate-release-notes.py"))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

REPOSITORY = "amzxyz/wanxiang-ime"


class ReleaseNotesTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.repo = temporary.name
        self.git("init", "-b", "main", "-q")
        self.git("config", "user.name", "Release Notes")
        self.git("config", "user.email", "release-notes@example.invalid")
        git_fixture = patch.object(module, "git", self.git)
        git_fixture.start()
        self.addCleanup(git_fixture.stop)

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.repo, encoding="utf-8").strip()

    def commit(self, title):
        self.git("commit", "--allow-empty", "-q", "-m", title)
        return self.git("rev-parse", "HEAD")

    def test_uses_previous_published_reachable_version(self):
        self.commit("feat: 上一版的功能")
        self.git("tag", "v0.1.9")
        self.git("switch", "-q", "-c", "other")
        self.commit("fix: 其他发布线")
        self.git("tag", "v0.1.11")
        self.git("switch", "-q", "main")

        feature = self.commit("feat: 部署期间支持英文")
        self.git("tag", "v0.1.10")
        self.commit("fix(keyboard): 修正退格 [#1]")
        self.commit("ci: 跟随内核主分支")
        self.git("tag", "-a", "v0.1.12", "-m", "Release")

        published = ["v0.1.9", "v0.1.11", "v0.1.12", "v0.1.13", "v0.1.12-rc"]
        notes = module.generate_notes(REPOSITORY, "v0.1.12", published)

        self.assertIn("### 功能与改进\n\n- 部署期间支持英文", notes)
        self.assertIn(f"/commit/{feature}", notes)
        self.assertIn(r"### 问题修复" + "\n\n" + r"- 修正退格 \[#1\]（keyboard）", notes)
        self.assertIn("### 构建与其他变更\n\n- ci: 跟随内核主分支", notes)
        self.assertIn("/compare/v0.1.9...v0.1.12", notes)
        self.assertNotIn("上一版的功能", notes)
        self.assertNotIn("其他发布线", notes)

    def test_first_release_lists_recent_commits_as_plain_text(self):
        self.commit("feat: older")
        self.commit("fix: <tag> @team [text]")
        self.git("tag", "v1.0.0")
        with patch.object(module, "FIRST_RELEASE_LIMIT", 1):
            notes = module.generate_notes(REPOSITORY, "v1.0.0", [])
        self.assertIn(r"&lt;tag&gt; &#64;team \[text\]", notes)
        self.assertIn("/commits/v1.0.0", notes)
        self.assertNotIn("older", notes)

    def test_same_commit_has_an_explicit_empty_changelog(self):
        self.commit("feat: initial")
        self.git("tag", "v1.0.0")
        self.git("tag", "v1.0.1")
        notes = module.generate_notes(REPOSITORY, "v1.0.1", ["v1.0.0"])
        self.assertIn("此版本没有新的代码提交", notes)
        self.assertIn("/compare/v1.0.0...v1.0.1", notes)

    def test_rejects_non_release_tag(self):
        with self.assertRaisesRegex(ValueError, "Invalid release tag"):
            module.generate_notes(REPOSITORY, "v1.0.0-rc", [])
