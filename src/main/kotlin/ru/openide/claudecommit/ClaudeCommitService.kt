package ru.openide.claudecommit

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.execution.process.ProcessOutput
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread

/**
 * Collects the working-tree changes for a project and asks the local Claude Code
 * CLI to turn them into a commit message. All methods are blocking and meant to
 * run on a background thread.
 */
object ClaudeCommitService {

    private val LOG = logger<ClaudeCommitService>()

    class ClaudeCommitException(message: String) : RuntimeException(message)

    /** Maximum number of characters of diff we send to Claude, to keep the call sane. */
    private const val MAX_DIFF_CHARS = 200_000

    /**
     * Builds a textual snapshot of all uncommitted changes: `git status`,
     * `git diff HEAD` (staged + unstaged tracked changes) and the contents of any
     * untracked files. Returns an empty string when there is nothing to commit.
     */
    fun collectChanges(project: Project): String {
        val base = project.basePath
            ?: throw ClaudeCommitException("Project has no base path.")

        val root = runGit(base, listOf("rev-parse", "--show-toplevel"))
            .stdout.trim()
            .ifBlank { base }

        val status = runGit(root, listOf("status", "--short")).stdout
        if (status.isBlank()) return ""

        val sb = StringBuilder()
        sb.append("=== git status ===\n").append(status).append('\n')

        val diff = runGit(root, listOf("diff", "HEAD")).stdout
        if (diff.isNotBlank()) {
            sb.append("\n=== git diff HEAD (staged + unstaged) ===\n").append(diff)
        }

        // Untracked files won't appear in `git diff HEAD`; include their content so
        // brand-new files are reflected in the message.
        val untracked = runGit(root, listOf("ls-files", "--others", "--exclude-standard"))
            .stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (untracked.isNotEmpty()) {
            sb.append("\n=== new (untracked) files ===\n")
            for (rel in untracked) {
                val file = File(root, rel)
                sb.append("\n--- $rel ---\n")
                if (file.isFile && file.length() <= 64 * 1024) {
                    runCatching { file.readText(StandardCharsets.UTF_8) }
                        .onSuccess { sb.append(it) }
                        .onFailure { sb.append("(binary or unreadable)") }
                } else {
                    sb.append("(skipped: large or binary file)")
                }
                sb.append('\n')
            }
        }

        var result = sb.toString()
        if (result.length > MAX_DIFF_CHARS) {
            result = result.substring(0, MAX_DIFF_CHARS) +
                "\n\n[... diff truncated to ${MAX_DIFF_CHARS} characters ...]"
        }
        return result
    }

    /**
     * Runs the selected provider's CLI ([CommitMessageProvider]) over [changes] and
     * returns the trimmed message.
     *
     * - **Claude Code**: `claude -p "<prompt>"` with the diff piped to stdin.
     * - **Codex**: `codex exec --output-last-message <file> -` with the prompt and diff
     *   combined on stdin; the final assistant message is read back from the temp file so
     *   Codex's session-log chatter on stdout is ignored.
     */
    fun generateMessage(project: Project, changes: String): String {
        val settings = ClaudeCommitSettings.getInstance()
        return when (settings.provider) {
            CommitMessageProvider.CLAUDE -> runClaude(project, settings, changes)
            CommitMessageProvider.CODEX -> runCodex(project, settings, changes)
        }
    }

    private fun runClaude(project: Project, settings: ClaudeCommitSettings, changes: String): String {
        val cmd = baseCommand(project, settings.claudePath, "-p", settings.promptTemplate)
        val output = exec(cmd, stdin = changes, timeoutMs = settings.timeoutSeconds * 1000)
        checkOutput(output, settings)
        return cleanMessage(output.stdout)
    }

    private fun runCodex(project: Project, settings: ClaudeCommitSettings, changes: String): String {
        val lastMessageFile = File.createTempFile("claude-commit-codex", ".txt").apply { deleteOnExit() }
        try {
            // `-` makes `codex exec` read the prompt from stdin; the diff is appended to it.
            val cmd = baseCommand(
                project,
                settings.codexPath,
                "exec",
                "--output-last-message", lastMessageFile.absolutePath,
                "-",
            )
            val stdin = settings.promptTemplate + "\n\n=== CHANGES (git status + diff) ===\n" + changes
            val output = exec(cmd, stdin = stdin, timeoutMs = settings.timeoutSeconds * 1000)
            checkOutput(output, settings)

            // Codex writes only the final assistant message to the requested file; fall
            // back to stdout if the file is empty (e.g. an older CLI ignored the flag).
            val lastMessage = runCatching { lastMessageFile.readText(StandardCharsets.UTF_8) }
                .getOrDefault("")
                .ifBlank { output.stdout }
            return cleanMessage(lastMessage)
        } finally {
            lastMessageFile.delete()
        }
    }

    private fun baseCommand(project: Project, exe: String, vararg args: String): GeneralCommandLine =
        GeneralCommandLine(listOf(exe) + args)
            .withWorkDirectory(project.basePath)
            .withCharset(StandardCharsets.UTF_8)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)

    private fun checkOutput(output: ProcessOutput, settings: ClaudeCommitSettings) {
        val name = settings.provider.displayName
        if (output.isTimeout) {
            throw ClaudeCommitException(
                "$name timed out after ${settings.timeoutSeconds}s. " +
                    "Increase the timeout in Settings | Tools | Claude Commit Message."
            )
        }
        if (output.exitCode != 0) {
            val detail = output.stderr.ifBlank { output.stdout }.trim()
            throw ClaudeCommitException(
                "$name exited with code ${output.exitCode}.\n" +
                    (if (detail.isNotBlank()) detail else "No output. Is `${settings.activeExecutable}` installed and authenticated?")
            )
        }
    }

    /** Strips stray markdown fences, preamble lines and surrounding whitespace from Claude's output. */
    private fun cleanMessage(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.substringAfter('\n', "").trim()
            if (text.endsWith("```")) {
                text = text.substringBeforeLast("```").trim()
            }
        }
        // Claude sometimes prefixes the message with a preamble like
        // "The commit message:" or "Here's the commit message:". Drop a leading
        // line that ends with a colon and is clearly not the message itself.
        val lines = text.lines()
        if (lines.size > 1 && lines.first().trim().let { it.endsWith(":") && !it.contains("\n") }) {
            text = lines.drop(1).joinToString("\n").trim()
        }
        return text
    }

    private fun runGit(workDir: String, args: List<String>): ProcessOutput {
        val cmd = GeneralCommandLine(listOf("git") + args)
            .withWorkDirectory(File(workDir))
            .withCharset(StandardCharsets.UTF_8)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
        val output = exec(cmd, stdin = null, timeoutMs = 60_000)
        // Don't let a failed git call masquerade as "no changes": collectChanges only
        // looks at stdout, but git reports errors on stderr with an empty stdout, which
        // would otherwise be misread as an empty working tree.
        if (output.isTimeout) {
            throw ClaudeCommitException("`git ${args.joinToString(" ")}` timed out.")
        }
        if (output.exitCode != 0) {
            val detail = output.stderr.ifBlank { output.stdout }.trim()
            throw ClaudeCommitException(
                "`git ${args.joinToString(" ")}` failed with exit code ${output.exitCode}." +
                    (if (detail.isNotBlank()) "\n$detail" else "")
            )
        }
        return output
    }

    private fun exec(cmd: GeneralCommandLine, stdin: String?, timeoutMs: Int): ProcessOutput {
        LOG.debug("Running: ${cmd.commandLineString}")
        val process = try {
            cmd.createProcess()
        } catch (t: Throwable) {
            throw ClaudeCommitException("Could not start `${cmd.exePath}`: ${t.message}")
        }

        // Feed stdin on a separate thread so a large diff can't deadlock the pipe
        // while the process is still starting up.
        if (stdin != null) {
            thread(name = "claude-commit-stdin", isDaemon = true) {
                runCatching {
                    process.outputStream.use { it.write(stdin.toByteArray(StandardCharsets.UTF_8)) }
                }
            }
        } else {
            runCatching { process.outputStream.close() }
        }

        val handler = CapturingProcessHandler(process, StandardCharsets.UTF_8, cmd.commandLineString)
        return handler.runProcess(timeoutMs)
    }
}
