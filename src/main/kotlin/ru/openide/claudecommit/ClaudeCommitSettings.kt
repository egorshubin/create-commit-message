package ru.openide.claudecommit

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

/**
 * Application-wide settings: which `claude` executable to call, the prompt used,
 * and how long to wait for a response.
 */
@State(name = "ClaudeCommitSettings", storages = [Storage("claude-commit-message.xml")])
class ClaudeCommitSettings : PersistentStateComponent<ClaudeCommitSettings.State> {

    data class State(
        var claudePath: String = "claude",
        var promptTemplate: String = DEFAULT_PROMPT,
        var timeoutSeconds: Int = 120,
    )

    private var myState = State()

    override fun getState(): State = myState

    override fun loadState(state: State) {
        myState = state
    }

    var claudePath: String
        get() = myState.claudePath.ifBlank { "claude" }
        set(value) { myState.claudePath = value.trim() }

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
            "add any explanation before or after it."
    }
}
