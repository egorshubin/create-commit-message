package ru.openide.claudecommit

import com.intellij.openapi.options.Configurable
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.FormBuilder
import javax.swing.JComponent

/** Settings UI under Settings | Tools | Claude Commit Message. */
class ClaudeCommitConfigurable : Configurable {

    private val pathField = JBTextField()
    private val timeoutField = JBTextField()
    private val promptArea = JBTextArea(10, 60).apply { lineWrap = true; wrapStyleWord = true }

    override fun getDisplayName(): String = "Claude Commit Message"

    override fun createComponent(): JComponent {
        reset()
        return FormBuilder.createFormBuilder()
            .addLabeledComponent("Claude executable:", pathField)
            .addLabeledComponent("Timeout (seconds):", timeoutField)
            .addComponent(JBLabel("Prompt sent to Claude (the git diff is piped via stdin):"))
            .addComponentFillVertically(JBScrollPane(promptArea), 0)
            .panel
    }

    override fun isModified(): Boolean {
        val s = ClaudeCommitSettings.getInstance()
        return pathField.text.trim() != s.claudePath ||
            timeoutField.text.trim() != s.timeoutSeconds.toString() ||
            promptArea.text != s.promptTemplate
    }

    override fun apply() {
        val s = ClaudeCommitSettings.getInstance()
        s.claudePath = pathField.text
        s.timeoutSeconds = timeoutField.text.trim().toIntOrNull() ?: s.timeoutSeconds
        s.promptTemplate = promptArea.text
        // Reflect any normalization back into the fields.
        reset()
    }

    override fun reset() {
        val s = ClaudeCommitSettings.getInstance()
        pathField.text = s.claudePath
        timeoutField.text = s.timeoutSeconds.toString()
        promptArea.text = s.promptTemplate
    }
}
