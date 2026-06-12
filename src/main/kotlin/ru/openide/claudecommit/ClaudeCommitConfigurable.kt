package ru.openide.claudecommit

import com.intellij.openapi.options.Configurable
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.FormBuilder
import javax.swing.JComponent

/** Settings UI under Settings | Tools | Claude Commit Message. */
class ClaudeCommitConfigurable : Configurable {

    private val providerCombo = ComboBox(CommitMessageProvider.entries.toTypedArray())
    private val claudePathField = JBTextField()
    private val codexPathField = JBTextField()
    private val timeoutField = JBTextField()
    private val promptArea = JBTextArea(10, 60).apply { lineWrap = true; wrapStyleWord = true }

    override fun getDisplayName(): String = "Claude Commit Message"

    override fun createComponent(): JComponent {
        providerCombo.renderer = com.intellij.ui.SimpleListCellRenderer.create("") { it.displayName }
        reset()
        return FormBuilder.createFormBuilder()
            .addLabeledComponent("Provider:", providerCombo)
            .addLabeledComponent("Claude executable:", claudePathField)
            .addLabeledComponent("Codex executable:", codexPathField)
            .addLabeledComponent("Timeout (seconds):", timeoutField)
            .addComponent(JBLabel("Prompt sent to the provider (the git diff is piped via stdin):"))
            .addComponentFillVertically(JBScrollPane(promptArea), 0)
            .panel
    }

    override fun isModified(): Boolean {
        val s = ClaudeCommitSettings.getInstance()
        return providerCombo.selectedItem != s.provider ||
            claudePathField.text.trim() != s.claudePath ||
            codexPathField.text.trim() != s.codexPath ||
            timeoutField.text.trim() != s.timeoutSeconds.toString() ||
            promptArea.text != s.promptTemplate
    }

    override fun apply() {
        val s = ClaudeCommitSettings.getInstance()
        s.provider = providerCombo.selectedItem as? CommitMessageProvider ?: s.provider
        s.claudePath = claudePathField.text
        s.codexPath = codexPathField.text
        s.timeoutSeconds = timeoutField.text.trim().toIntOrNull() ?: s.timeoutSeconds
        s.promptTemplate = promptArea.text
        // Reflect any normalization back into the fields.
        reset()
    }

    override fun reset() {
        val s = ClaudeCommitSettings.getInstance()
        providerCombo.selectedItem = s.provider
        claudePathField.text = s.claudePath
        codexPathField.text = s.codexPath
        timeoutField.text = s.timeoutSeconds.toString()
        promptArea.text = s.promptTemplate
    }
}
