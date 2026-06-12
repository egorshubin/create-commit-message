package ru.openide.claudecommit

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

/**
 * The CLI backend used to generate the commit message. The selected provider is
 * persisted (see [ClaudeCommitSettings.State.provider]) so it survives restarts.
 */
enum class CommitMessageProvider(val displayName: String, val defaultExecutable: String) {
    CLAUDE("Claude Code", "claude"),
    CODEX("Codex", "codex"),
}

/**
 * Application-wide settings: which provider/executable to call, the prompt used,
 * and how long to wait for a response. State is persisted, so the provider choice
 * and paths are remembered between sessions.
 */
@State(name = "ClaudeCommitSettings", storages = [Storage("claude-commit-message.xml")])
class ClaudeCommitSettings : PersistentStateComponent<ClaudeCommitSettings.State> {

    data class State(
        var provider: CommitMessageProvider = CommitMessageProvider.CLAUDE,
        var claudePath: String = "claude",
        var codexPath: String = "codex",
        var promptTemplate: String = DEFAULT_PROMPT,
        var timeoutSeconds: Int = 120,
    )

    private var myState = State()

    override fun getState(): State = myState

    override fun loadState(state: State) {
        myState = state
    }

    var provider: CommitMessageProvider
        get() = myState.provider
        set(value) { myState.provider = value }

    var claudePath: String
        get() = myState.claudePath.ifBlank { CommitMessageProvider.CLAUDE.defaultExecutable }
        set(value) { myState.claudePath = value.trim() }

    var codexPath: String
        get() = myState.codexPath.ifBlank { CommitMessageProvider.CODEX.defaultExecutable }
        set(value) { myState.codexPath = value.trim() }

    /** The executable to run for the currently selected [provider]. */
    val activeExecutable: String
        get() = when (provider) {
            CommitMessageProvider.CLAUDE -> claudePath
            CommitMessageProvider.CODEX -> codexPath
        }

    var promptTemplate: String
        get() = myState.promptTemplate.ifBlank { DEFAULT_PROMPT }
        set(value) { myState.promptTemplate = value }

    var timeoutSeconds: Int
        get() = if (myState.timeoutSeconds <= 0) 120 else myState.timeoutSeconds
        set(value) { myState.timeoutSeconds = value }

    companion object {
        // Used only if the application service isn't registered (e.g. a stale or
        // partially-loaded install). Keeps the feature working with in-memory
        // defaults instead of crashing the action with "getService must not be null".
        private val fallback: ClaudeCommitSettings by lazy { ClaudeCommitSettings() }

        fun getInstance(): ClaudeCommitSettings =
            ApplicationManager.getApplication()?.getService(ClaudeCommitSettings::class.java)
                ?: fallback

        const val DEFAULT_PROMPT: String =
            "You are a senior engineer writing a Git commit message.\n" +
            "Provided via stdin is the output of `git status` and `git diff HEAD` for the " +
            "staged and unstaged uncommitted changes (plus any untracked files).\n\n" +
            "Write a single, short commit message that:\n" +
            "- Is exactly ONE sentence on a single line (no body, no bullet points).\n" +
            "- Uses the Conventional Commits format (feat:, fix:, refactor:, docs:, chore:, test:, etc.).\n" +
            "- Is at most 72 characters.\n\n" +
            "Output ONLY the commit message text itself. Do not wrap it in markdown code fences, " +
            "do not add a preamble such as \"The commit message:\" or \"Here is...\", and do not " +
            "add any explanation before or after it.\n" +
            "Do NOT output your reasoning, thinking, self-corrections, or any meta commentary " +
            "(e.g. \"Wait\", \"Let me\", \"I need to\"). Your entire response must be the commit " +
            "message and nothing else."
    }
}
