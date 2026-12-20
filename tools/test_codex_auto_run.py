import importlib.util
import json
import subprocess
import tempfile
import unittest
from datetime import datetime
from pathlib import Path

SCRIPT = Path(__file__).with_name("codex-auto-run.py")
SPEC = importlib.util.spec_from_file_location("codex_auto_run", SCRIPT)
codex_auto_run = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(codex_auto_run)


class CodexAutoRunTest(unittest.TestCase):
    def test_detects_usage_limit_messages(self):
        self.assertTrue(codex_auto_run.looks_rate_limited("You have hit your usage limit"))
        self.assertTrue(codex_auto_run.looks_rate_limited("HTTP 429"))
        self.assertFalse(codex_auto_run.looks_rate_limited("Could not compile the project"))
        self.assertTrue(codex_auto_run.looks_transient("connection timed out"))
        self.assertTrue(codex_auto_run.looks_auth_failure("401 Unauthorized"))
        self.assertTrue(codex_auto_run.looks_model_config_failure("model is not supported"))

    def test_initial_command_uses_compatible_automatic_approval_flag(self):
        command = codex_auto_run.build_command("codex", "gpt-6.2-sol", None, "Keep going further")
        self.assertIn("--approve-for-me", command)
        self.assertNotIn("--sandbox", command)
        self.assertIn("--model", command)
        self.assertEqual(
            codex_auto_run.build_command("codex", "gpt-6.2-sol", "session-1", "Continue"),
            ["codex", "exec", "resume", "--model", "gpt-6.2-sol", "--json", "session-1", "Continue"],
        )

    def test_reads_reset_time_from_structured_cli_error(self):
        now = datetime.fromisoformat("2026-12-13T22:00:00+09:00")
        output = json.dumps({"type": "error", "error": {"resets_at": "2026-12-14T02:44:00+09:00"}})
        reset = codex_auto_run.retry_time_from_error(output, now, 300)
        self.assertEqual(reset.isoformat(), "2026-12-14T02:44:00+09:00")

    def test_reads_human_reset_time_from_cli_error(self):
        now = datetime.fromisoformat("2026-12-13T22:00:00+09:00")
        reset = codex_auto_run.retry_time_from_error(
            "You’ve hit your usage limit. Try again at Dec 14th, 2026 2:44 AM.",
            now,
            300,
        )
        self.assertEqual(reset.isoformat(), "2026-12-14T02:44:00+09:00")

    def test_uses_poll_interval_when_cli_has_no_reset_status(self):
        now = datetime.fromisoformat("2026-12-13T22:00:00+09:00")
        reset = codex_auto_run.retry_time_from_error("usage limit", now, 300)
        self.assertEqual((reset - now).total_seconds(), 300)

    def test_rejects_repositories_not_on_main(self):
        with tempfile.TemporaryDirectory() as directory:
            subprocess.run(["git", "init", "-b", "feature", directory], check=True, capture_output=True)
            with self.assertRaisesRegex(RuntimeError, "not 'main'"):
                codex_auto_run.resolve_repositories([Path(directory)])

    def test_one_fake_codex_turn_is_enough_for_a_bounded_run(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            repo = root / "repo"
            repo.mkdir()
            subprocess.run(["git", "init", "-b", "main", str(repo)], check=True, capture_output=True)
            fake_codex = root / "fake-codex"
            fake_codex.write_text(
                "#!/usr/bin/env python3\n"
                "import json\n"
                "print(json.dumps({'type':'thread.started','thread_id':'test-session'}))\n"
                "print(json.dumps({'type':'item.completed','item':{'type':'agent_message','text':'Made progress.'}}))\n",
                encoding="utf-8",
            )
            fake_codex.chmod(0o700)
            log = root / "runner.log"
            state = root / "sessions.json"
            result = codex_auto_run.main(
                [
                    "--repo",
                    str(repo),
                    "--task",
                    "Keep going further",
                    "--codex-bin",
                    str(fake_codex),
                    "--log",
                    str(log),
                    "--state",
                    str(state),
                    "--max-turns",
                    "1",
                ]
            )
            self.assertEqual(result, 0)
            self.assertEqual(json.loads(state.read_text(encoding="utf-8"))[str(repo)], "test-session")
            self.assertIn("Made progress.", log.read_text(encoding="utf-8"))

    def test_recovers_from_usage_limit_and_resumes_existing_session(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            repo = root / "repo"
            repo.mkdir()
            subprocess.run(["git", "init", "-b", "main", str(repo)], check=True, capture_output=True)
            invocation_file = root / "invocations"
            fake_codex = root / "fake-codex"
            fake_codex.write_text(
                "#!/usr/bin/env python3\n"
                "import json, pathlib, sys\n"
                f"count_file = pathlib.Path({str(invocation_file)!r})\n"
                "count = int(count_file.read_text()) + 1 if count_file.exists() else 1\n"
                "count_file.write_text(str(count))\n"
                "if count == 1:\n"
                " print(json.dumps({'type':'thread.started','thread_id':'same-session'}))\n"
                " print(json.dumps({'type':'error','error':'usage limit'}))\n"
                " sys.exit(1)\n"
                "assert 'resume' in sys.argv and 'same-session' in sys.argv\n"
                "print(json.dumps({'type':'thread.started','thread_id':'same-session'}))\n"
                "print(json.dumps({'type':'item.completed','item':{'type':'agent_message','text':'Resumed.'}}))\n",
                encoding="utf-8",
            )
            fake_codex.chmod(0o700)
            result = codex_auto_run.main(
                [
                    "--repo",
                    str(repo),
                    "--task",
                    "Keep going further",
                    "--codex-bin",
                    str(fake_codex),
                    "--poll-minutes",
                    "0.0001",
                    "--max-poll-minutes",
                    "0.0001",
                    "--log",
                    str(root / "runner.log"),
                    "--state",
                    str(root / "sessions.json"),
                    "--max-turns",
                    "2",
                ]
            )
            self.assertEqual(result, 0)
            self.assertEqual(invocation_file.read_text(), "2")


if __name__ == "__main__":
    unittest.main()
