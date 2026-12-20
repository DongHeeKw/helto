# Continuous Codex project runner

`tools/codex-auto-run.py` runs one Codex supervisor across these workspaces:

- `/home/donghee/Workspace/helto`
- `/home/donghee/Workspace/Aina`
- `/home/donghee/Workspace/LandBuild`
- `/home/donghee/Workspace/paynship-dh2`

It round-robins through them, resuming a separate Codex session for each project.
Every repository must already be on its local `main` branch; the runner refuses
to start or continue if that changes. It edits each existing worktree directly,
so no agent branches or merges are created. Existing uncommitted changes are
preserved, and Codex is instructed not to commit or push.

## Start

From the HELTO repository root:

```sh
python3 tools/codex-auto-run.py
```

The default task is “keep going further”: Codex inspects each project, chooses a
focused improvement, implements it, and runs relevant checks. It then rotates to
the other projects and resumes each prior session on later turns. To run a
different shared task, use `--task "..."` or `--prompt-file /path/to/task.txt`.
The runner defaults to the supported `gpt-6.2-sol` model to avoid an unsupported
model configured in the user's global Codex settings; override it with
`--model MODEL`.

The supervisor runs continuously until Ctrl-C or all projects are blocked. It
can also be bounded with `--max-turns N`. Codex runs with automatic approval
review in its workspace-write sandbox.

To keep it running after closing the terminal without `tmux`, start a transient
user service:

```sh
systemd-run --user --unit=codex-project-runner --collect \
  --working-directory=/home/donghee/Workspace/helto \
  /usr/bin/python3 /home/donghee/Workspace/helto/tools/codex-auto-run.py \
  --poll-minutes 5 --max-poll-minutes 5
```

Follow its output with `journalctl --user -fu codex-project-runner`. The
computer must remain awake and connected.

## Quota reset detection

The installed Codex CLI does not expose a documented account-usage/reset-status
command. The runner does not inspect authentication files or call private
account APIs. Instead, it watches normal Codex CLI responses for a usage-limit
error. If the error includes a structured or human-readable reset time or retry delay,
it waits until then. Otherwise, it probes again with exponential backoff,
starting at 5 minutes and capped at 60 minutes. The first successful CLI request
confirms that usage is available and the same session continues automatically.
This detects availability, not an exact account-dashboard reset timestamp.

This uses normal Codex authentication and account limits; it does not bypass
them. Other failures are reported, and that repository is paused for the current
run so the supervisor can keep working on other projects. A repository that
needs a human decision is also paused until the runner is restarted.

Logs and resumable session IDs are stored with owner-only permissions under
`~/.local/state/codex-auto-run/` by default. Override paths with `--log` and
`--state`. Use `--help` for polling and scheduling options.

## Test

```sh
python3 -m unittest discover -s tools -p 'test_*.py'
```
