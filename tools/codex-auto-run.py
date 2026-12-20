#!/usr/bin/env python3
"""Continuously rotate resumable Codex work across repositories on main."""

import argparse
import json
import math
import os
import re
import subprocess
import sys
import time
from datetime import datetime, timedelta
from pathlib import Path

DEFAULT_REPOS = (
    Path("/home/donghee/Workspace/helto"),
    Path("/home/donghee/Workspace/Aina"),
    Path("/home/donghee/Workspace/LandBuild"),
    Path("/home/donghee/Workspace/paynship-dh2"),
)
BLOCKED_MARKER = "CODEX_AUTO_RUN_BLOCKED"
DEFAULT_MODEL = "gpt-6.2-sol"
TASK = """Keep going further on this project. Read and follow its repository instructions. Inspect the current state, choose the next highest-value, focused improvement, implement it, and run relevant checks. Do not stop after making a plan. When this turn is complete, report what changed and leave the session ready to continue with the next useful improvement.

Work directly in this repository's existing main worktree. Never create or switch branches or worktrees. Do not commit, push, publish, deploy, delete user files, or change global/system configuration. Preserve unrelated existing changes and never overwrite them. If a necessary decision or permission requires the user, explain the blocker and end with CODEX_AUTO_RUN_BLOCKED on its own line."""
CONTINUE = """Keep going further from the current state of this same project. Pick the next highest-value, focused improvement, implement it, and run relevant checks. Do not repeat completed work or switch to unrelated cleanup.

Stay in this repository's existing main worktree. Never create or switch branches or worktrees. Do not commit, push, publish, deploy, delete user files, or change global/system configuration. Preserve unrelated existing changes. If a necessary decision or permission requires the user, explain the blocker and end with CODEX_AUTO_RUN_BLOCKED on its own line."""


def looks_rate_limited(output):
    text = output.lower().replace("_", " ")
    phrases = (
        "rate limit",
        "usage limit",
        "usage cap",
        "quota exceeded",
        "too many requests",
        "try again after",
        "retry after",
        "limit has been reached",
        "exceeded your usage",
    )
    return any(phrase in text for phrase in phrases) or re.search(r"\b429\b", text) is not None


def looks_transient(output):
    text = output.lower()
    markers = (
        "connection reset",
        "connection refused",
        "connection timed out",
        "temporarily unavailable",
        "temporary failure",
        "network is unreachable",
        "timed out",
        "timeout",
        "dns",
        "502",
        "503",
        "504",
    )
    return any(marker in text for marker in markers)


def looks_auth_failure(output):
    text = output.lower()
    return any(marker in text for marker in ("401", "unauthorized", "not logged in", "authentication failed", "login required"))


def looks_model_config_failure(output):
    text = output.lower()
    return any(marker in text for marker in ("model is not supported", "model not supported", "unknown model", "invalid model"))


def retry_time_from_error(output, now, fallback_seconds):
    for line in output.splitlines():
        try:
            event = json.loads(line)
        except json.JSONDecodeError:
            continue
        pending = [event]
        while pending:
            value = pending.pop()
            if isinstance(value, dict):
                for key, child in value.items():
                    normalized = key.lower().replace("-", "_")
                    if normalized in ("retry_after", "retry_after_seconds") and isinstance(child, (int, float)):
                        candidate = now + timedelta(seconds=max(0, child))
                        if candidate > now:
                            return candidate
                    if normalized in ("reset_at", "resets_at", "retry_at"):
                        if isinstance(child, (int, float)):
                            timestamp = child / 1000 if child > 10**12 else child
                            candidate = datetime.fromtimestamp(timestamp, now.tzinfo)
                            if candidate > now:
                                return candidate
                        if isinstance(child, str):
                            try:
                                candidate = datetime.fromisoformat(child.replace("Z", "+00:00")).astimezone()
                            except ValueError:
                                continue
                            if candidate > now:
                                return candidate
                    pending.append(child)
            elif isinstance(value, list):
                pending.extend(value)

    iso_timestamp = re.search(
        r"\b\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?(?:Z|[+-]\d{2}:\d{2})\b",
        output,
    )
    if iso_timestamp:
        try:
            candidate = datetime.fromisoformat(iso_timestamp.group().replace("Z", "+00:00")).astimezone()
        except ValueError:
            candidate = now
        if candidate > now:
            return candidate

    human_timestamp = re.search(
        r"(?:reset|retry|available|try again)[^\n]*?\b(?:at|by)\s+"
        r"([A-Za-z]{3,9}\s+\d{1,2}(?:st|nd|rd|th)?,?\s+\d{4},?\s+\d{1,2}:\d{2}\s*(?:AM|PM))",
        output,
        re.IGNORECASE,
    )
    if human_timestamp:
        value = re.sub(r"(?i)(\d{1,2})(st|nd|rd|th)\b", r"\1", human_timestamp.group(1))
        value = re.sub(r"\s+", " ", value.replace(",", " "))
        value = re.sub(r"(?i)(\d)(am|pm)\b", r"\1 \2", value)
        for date_format in ("%b %d %Y %I:%M %p", "%B %d %Y %I:%M %p"):
            try:
                candidate = datetime.strptime(value, date_format).replace(tzinfo=now.tzinfo)
            except ValueError:
                continue
            if candidate > now:
                return candidate

    text = output.lower()
    match = re.search(
        r"(?:retry|reset|available)(?:\s+again)?\s+(?:in|after)\s+(\d+(?:\.\d+)?)\s*(seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h)\b",
        text,
    )
    if match:
        amount = float(match.group(1))
        unit = match.group(2)
        factor = 3600 if unit.startswith(("h", "hr")) else 60 if unit.startswith(("m", "min")) else 1
        return now + timedelta(seconds=amount * factor)
    return now + timedelta(seconds=fallback_seconds)


def has_marker(text, marker):
    return re.search(rf"(?m)^\s*{re.escape(marker)}\s*$", text) is not None


def make_parser():
    parser = argparse.ArgumentParser(
        description="Continuously run Codex in a round-robin across the configured main-branch repositories."
    )
    parser.add_argument("--repo", dest="repos", action="append", type=Path, help="Repository to include; repeatable. Defaults to the four configured workspaces.")
    task = parser.add_mutually_exclusive_group()
    task.add_argument("--task", help="Task to repeat in each repository (default: keep going further)")
    task.add_argument("--prompt-file", type=Path, help="Read a shared task from a local UTF-8 file")
    parser.add_argument("--codex-bin", default="codex", help="Codex CLI executable (default: codex)")
    parser.add_argument("--model", default=DEFAULT_MODEL, help=f"Codex model (default: {DEFAULT_MODEL})")
    parser.add_argument("--poll-minutes", type=float, default=5, help="Initial quota retry interval (default: 5)")
    parser.add_argument("--max-poll-minutes", type=float, default=60, help="Maximum quota retry interval (default: 60)")
    parser.add_argument("--max-turns", type=int, help="Optional total Codex invocation cap; unlimited by default")
    parser.add_argument("--log", type=Path, help="Log path (default: ~/.local/state/codex-auto-run/...)")
    parser.add_argument("--state", type=Path, help="Session state file (default: ~/.local/state/codex-auto-run/sessions.json)")
    return parser


def display_event(line, thread_state):
    try:
        event = json.loads(line)
    except json.JSONDecodeError:
        return line.rstrip()

    event_type = event.get("type", "event")
    if event_type == "thread.started":
        thread_state["id"] = event.get("thread_id", thread_state.get("id"))
        return f"[Codex] session {thread_state.get('id', 'started')}"
    if event_type == "item.completed":
        item = event.get("item", {})
        if item.get("type") == "agent_message":
            message = item.get("text", "")
            thread_state["last_message"] = message
            return message.rstrip()
        return f"[Codex] completed {item.get('type', 'item')}"
    if event_type == "item.started":
        item = event.get("item", {})
        if item.get("type") == "command_execution":
            return f"[Codex] running command: {item.get('command', '')}"
        return f"[Codex] started {item.get('type', 'item')}"
    if event_type == "turn.completed":
        return "[Codex] turn completed"
    if event_type == "turn.failed":
        return f"[Codex] turn failed: {event.get('error', event)}"
    return f"[Codex] {event_type}"


def build_command(codex_bin, model, session_id, prompt):
    if session_id:
        return [codex_bin, "exec", "resume", "--model", model, "--json", session_id, prompt]
    return [codex_bin, "exec", "--model", model, "--json", "--approve-for-me", prompt]


def run_codex(command, cwd, log, on_session):
    thread_state = {}
    output = []
    with subprocess.Popen(
        command,
        cwd=cwd,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        bufsize=1,
    ) as process:
        for line in process.stdout:
            log.write(line)
            log.flush()
            output.append(line)
            shown = display_event(line, thread_state)
            if shown:
                print(shown, flush=True)
            session_id = thread_state.get("id")
            if session_id:
                on_session(session_id)
        return_code = process.wait()
    return return_code, thread_state, "".join(output)


def default_paths():
    root = Path.home() / ".local" / "state" / "codex-auto-run"
    stamp = datetime.now().astimezone().strftime("%Y%m%d-%H%M%S")
    return root / f"{stamp}.log", root / "sessions.json"


def load_sessions(state_path):
    if not state_path.exists():
        return {}
    try:
        data = json.loads(state_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise RuntimeError(f"cannot read session state {state_path}: {exc}") from exc
    if not isinstance(data, dict) or any(not isinstance(key, str) or not isinstance(value, str) for key, value in data.items()):
        raise RuntimeError(f"invalid session state format in {state_path}")
    return data


def save_sessions(state_path, sessions):
    state_path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    temporary_path = state_path.with_name(state_path.name + ".tmp")
    temporary_path.write_text(json.dumps(sessions, indent=2) + "\n", encoding="utf-8")
    os.chmod(temporary_path, 0o600)
    temporary_path.replace(state_path)


def resolve_repositories(paths):
    resolved = []
    for path in paths:
        repo = path.expanduser().resolve()
        if not repo.is_dir():
            raise RuntimeError(f"repository directory does not exist: {repo}")
        try:
            root = subprocess.check_output(
                ["git", "-C", str(repo), "rev-parse", "--show-toplevel"],
                text=True,
                stderr=subprocess.PIPE,
            ).strip()
            branch = subprocess.check_output(
                ["git", "-C", str(repo), "branch", "--show-current"],
                text=True,
                stderr=subprocess.PIPE,
            ).strip()
        except subprocess.CalledProcessError as exc:
            raise RuntimeError(f"not a usable Git worktree: {repo}: {exc.stderr.strip()}") from exc
        if Path(root).resolve() != repo:
            raise RuntimeError(f"repository path must be its Git worktree root: {repo}")
        if branch != "main":
            raise RuntimeError(f"{repo} is on '{branch}', not 'main'; refusing to run")
        resolved.append(repo)
    if len(set(resolved)) != len(resolved):
        raise RuntimeError("the repository list contains duplicates")
    return resolved


def main(argv=None):
    parser = make_parser()
    args = parser.parse_args(argv)
    if (
        not math.isfinite(args.poll_minutes)
        or not math.isfinite(args.max_poll_minutes)
        or args.poll_minutes <= 0
        or args.max_poll_minutes < args.poll_minutes
    ):
        parser.error("--poll-minutes must be positive and --max-poll-minutes must be at least that value")
    if args.max_turns is not None and args.max_turns < 1:
        parser.error("--max-turns must be at least 1")

    task = args.task or TASK
    if args.prompt_file:
        try:
            task = args.prompt_file.read_text(encoding="utf-8")
        except OSError as exc:
            parser.error(f"cannot read prompt file: {exc}")
    if not task.strip():
        parser.error("task instructions must not be empty")

    try:
        repos = resolve_repositories(args.repos or DEFAULT_REPOS)
    except RuntimeError as exc:
        print(f"Configuration error: {exc}", file=sys.stderr)
        return 2
    log_default, state_default = default_paths()
    log_path = args.log.expanduser() if args.log else log_default
    state_path = args.state.expanduser() if args.state else state_default
    try:
        sessions = load_sessions(state_path)
        log_path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        with log_path.open("a", encoding="utf-8") as log:
            os.chmod(log_path, 0o600)
            log.write(f"Started {datetime.now().astimezone().isoformat()}\n")
            log.write("Repositories:\n" + "".join(f"  {repo}\n" for repo in repos) + "\n")
            log.flush()
            print(f"Continuous Codex runner; log: {log_path}", flush=True)
            print("Quota is checked by retrying the normal Codex CLI request; Ctrl-C stops the runner.", flush=True)
            active = list(repos)
            current_index = 0
            total_turns = 0
            base_poll = args.poll_minutes * 60
            max_poll = args.max_poll_minutes * 60
            poll_delay = base_poll

            while active:
                repo = active[current_index]
                try:
                    confirmed = resolve_repositories([repo])
                    if not confirmed:
                        raise RuntimeError(f"repository validation failed: {repo}")
                except RuntimeError as exc:
                    print(f"Stopping because the main-branch invariant changed: {exc}", file=sys.stderr)
                    return 2

                repo_key = str(repo)
                session_id = sessions.get(repo_key)
                prompt = task if session_id is None else CONTINUE
                command = build_command(args.codex_bin, args.model, session_id, prompt)

                total_turns += 1
                print(f"\n[{repo.name}] Codex turn {total_turns}", flush=True)
                log.write(f"\n--- {repo} | turn {total_turns} ---\n")
                log.flush()

                def remember_session(new_session_id):
                    sessions[repo_key] = new_session_id
                    save_sessions(state_path, sessions)

                try:
                    return_code, thread_state, output = run_codex(command, repo, log, remember_session)
                except FileNotFoundError:
                    print(f"Codex executable not found: {args.codex_bin}", file=sys.stderr)
                    return 1
                if thread_state.get("id"):
                    sessions[repo_key] = thread_state["id"]
                    save_sessions(state_path, sessions)

                if return_code and looks_rate_limited(output):
                    now = datetime.now().astimezone()
                    retry_at = retry_time_from_error(output, now, poll_delay)
                    wait_seconds = max(0, (retry_at - now).total_seconds())
                    print(
                        f"Codex reports a usage limit. Checking again at {retry_at.isoformat()} "
                        f"(or continuing after its reported reset).",
                        flush=True,
                    )
                    log.write(f"Usage limit; next probe at {retry_at.isoformat()}\n")
                    log.flush()
                    while wait_seconds > 0:
                        time.sleep(min(wait_seconds, 60))
                        wait_seconds = max(0, (retry_at - datetime.now().astimezone()).total_seconds())
                    poll_delay = min(max_poll, max(base_poll, poll_delay * 2))
                    continue

                if return_code:
                    if looks_model_config_failure(output):
                        print(
                            f"Codex rejected model '{args.model}'. Choose one from `codex debug models` with --model.",
                            file=sys.stderr,
                        )
                        return 1
                    if looks_auth_failure(output):
                        print("Codex authentication failed; resolve it with `codex login`, then restart the runner.", file=sys.stderr)
                        return 1
                    if looks_transient(output):
                        retry_at = datetime.now().astimezone() + timedelta(seconds=poll_delay)
                        print(
                            f"[{repo.name}] Temporary CLI/network failure; retrying at {retry_at.isoformat()}.",
                            flush=True,
                        )
                        log.write(f"Temporary failure; next probe at {retry_at.isoformat()}\n")
                        log.flush()
                        while datetime.now().astimezone() < retry_at:
                            time.sleep(min(60, (retry_at - datetime.now().astimezone()).total_seconds()))
                        poll_delay = min(max_poll, max(base_poll, poll_delay * 2))
                        continue
                    reason = f"Codex exited with status {return_code}"
                    print(f"[{repo.name}] {reason}; skipping this repository for this run.", file=sys.stderr)
                    log.write(f"{reason}; repository paused for this process.\n")
                    active.pop(current_index)
                    if not active:
                        break
                    current_index %= len(active)
                    continue

                poll_delay = base_poll
                final_message = thread_state.get("last_message", "")
                if has_marker(final_message, BLOCKED_MARKER):
                    print(f"[{repo.name}] Codex is blocked; skipping it until the runner is restarted.", flush=True)
                    active.pop(current_index)
                    if not active:
                        break
                    current_index %= len(active)
                    continue
                if not sessions.get(repo_key):
                    print(f"[{repo.name}] No resumable session ID was returned; skipping it.", file=sys.stderr)
                    active.pop(current_index)
                    if not active:
                        break
                    current_index %= len(active)
                    continue

                if args.max_turns and total_turns >= args.max_turns:
                    print("Maximum turn count reached.", flush=True)
                    return 0
                current_index = (current_index + 1) % len(active)

            print("No runnable repositories remain. Resolve their blockers and restart.", file=sys.stderr)
            return 2
    except OSError as exc:
        print(f"Cannot create or write runner state/log: {exc}", file=sys.stderr)
        return 1
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        return 1
    except KeyboardInterrupt:
        print("\nRunner stopped by user.", flush=True)
        return 130


if __name__ == "__main__":
    raise SystemExit(main())
