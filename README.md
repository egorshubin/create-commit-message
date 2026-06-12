# Claude Commit Message — OpenIDE / IntelliJ plugin

Adds a button to the commit interface that reads **all staged and unstaged uncommitted
changes** and generates a commit message using a locally installed AI CLI. Supports
[Claude Code](https://docs.claude.com/en/docs/claude-code) (default) and
[Codex](https://github.com/openai/codex); the provider is chosen in settings and
remembered between sessions.

OpenIDE is built on the IntelliJ IDEA Platform, so this is a standard IntelliJ
plugin and installs in OpenIDE, IntelliJ IDEA, and other IntelliJ-based IDEs.

## How it works

1. The button appears next to the commit message box (the icon row in the **Commit**
   tool window, registered in `Vcs.MessageActionGroup`).
2. On click it runs, in the project's git root:
   - `git status --short`
   - `git diff HEAD` — staged **and** unstaged tracked changes
   - the contents of any new/untracked files
3. That snapshot is sent to the selected provider:
   - **Claude Code** — piped via stdin to `claude -p "<prompt>"` (headless print mode).
   - **Codex** — the prompt and diff are piped via stdin to
     `codex exec --output-last-message <file> -`, and the final assistant message is
     read back from `<file>` (so Codex's session-log output is ignored).
4. The reply is written into the commit message field.

## Requirements

- The selected provider's CLI installed, on `PATH`, and authenticated
  (`claude` or `codex` works in a terminal).
- `git` available on `PATH`.
- OpenIDE / any IntelliJ-based IDE, build 233 (2023.3) or newer.

## Build

```bash
gradle wrapper          # once, to fetch the Gradle wrapper jar
./gradlew buildPlugin    # Windows: .\gradlew.bat buildPlugin
```

The installable zip is written to `build/distributions/claude-commit-message-1.0.0.zip`.

To try it in a sandbox IDE without installing:

```bash
./gradlew runIde
```

## Install in OpenIDE

`Settings | Plugins | ⚙ | Install Plugin from Disk…` → select the zip from
`build/distributions/`, then restart.

## Configure

`Settings | Tools | Claude Commit Message`:

- **Provider** — `Claude Code` (default) or `Codex`. The choice is persisted across
  sessions.
- **Claude executable** — path or command name (default `claude`; on Windows
  `claude.cmd` is resolved automatically via `PATH`).
- **Codex executable** — path or command name (default `codex`).
- **Timeout (seconds)** — how long to wait for the provider (default 120).
- **Prompt** — the instruction sent to the provider. The git diff is always piped via stdin.

## Notes

- Large diffs are truncated to 200k characters before being sent.
- Untracked files larger than 64 KB (or binary) are listed but not inlined.
