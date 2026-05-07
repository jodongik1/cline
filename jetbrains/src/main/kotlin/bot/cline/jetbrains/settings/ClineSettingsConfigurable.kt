package bot.cline.jetbrains.settings

import bot.cline.jetbrains.core.ClineCoreService
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * Surfaces [ClineSettings] under `Settings → Tools → Cline`. Without this UI
 * the only way to point the plugin at a `cline-core.js` was to hand-edit
 * `cline.xml` in the config directory — a no-go for end users.
 *
 * Apply restarts cline-core so the new paths take effect immediately.
 */
class ClineSettingsConfigurable : Configurable {

    private val clineCoreField = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(
            "Cline Core JavaScript Bundle",
            "Path to dist-standalone/cline-core.js",
            null,
            FileChooserDescriptorFactory.createSingleFileDescriptor("js"),
        )
    }
    private val nodeBinaryField = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(
            "Node.js Binary",
            "Path to the node executable used to launch cline-core",
            null,
            FileChooserDescriptorFactory.createSingleFileDescriptor(),
        )
    }
    private val clineHomeField = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(
            "Cline Home Directory",
            "Where Cline stores tasks, settings, and logs (defaults to ~/.cline)",
            null,
            FileChooserDescriptorFactory.createSingleFolderDescriptor(),
        )
    }
    private val healthTimeoutField = JBTextField().apply { columns = 8 }
    private val pollIntervalField = JBTextField().apply { columns = 8 }

    private var panel: JPanel? = null

    override fun getDisplayName(): String = "Cline"

    override fun createComponent(): JComponent {
        val builder = FormBuilder.createFormBuilder()
            .addLabeledComponent("&cline-core.js path:", clineCoreField, true)
            .addTooltip("Built by 'npm run compile-standalone' in the cline repo (dist-standalone/cline-core.js).")
            .addLabeledComponent("&Node binary:", nodeBinaryField, true)
            .addTooltip("Node 18+ recommended. Leave 'node' to use the version on your PATH.")
            .addLabeledComponent("&Cline home directory:", clineHomeField, true)
            .addLabeledComponent("&Health timeout (ms):", healthTimeoutField)
            .addLabeledComponent("&Poll interval (ms):", pollIntervalField)
            .addComponent(JBLabel("<html><i>Changes take effect on Apply — cline-core will restart.</i></html>"))
            .panel
        builder.border = JBUI.Borders.empty(12)
        panel = builder
        reset()
        return builder
    }

    override fun isModified(): Boolean {
        val s = ClineSettings.get().state
        return clineCoreField.text != s.clineCorePath ||
            nodeBinaryField.text != s.nodeBinaryPath ||
            clineHomeField.text != s.clineHomeDir ||
            (healthTimeoutField.text.toLongOrNull() ?: -1L) != s.healthTimeoutMillis ||
            (pollIntervalField.text.toLongOrNull() ?: -1L) != s.pollIntervalMillis
    }

    override fun apply() {
        val validation = doValidate()
        if (validation != null) {
            throw com.intellij.openapi.options.ConfigurationException(validation.message)
        }
        val s = ClineSettings.get().state
        s.clineCorePath = clineCoreField.text.trim()
        s.nodeBinaryPath = nodeBinaryField.text.trim().ifBlank { "node" }
        s.clineHomeDir = clineHomeField.text.trim().ifBlank { defaultHome() }
        s.healthTimeoutMillis = healthTimeoutField.text.toLongOrNull() ?: 30_000
        s.pollIntervalMillis = pollIntervalField.text.toLongOrNull() ?: 250

        // Restart cline-core so it picks up the new binary/data paths.
        val core = ClineCoreService.get()
        core.stop()
        core.ensureStarted()
    }

    override fun reset() {
        val s = ClineSettings.get().state
        clineCoreField.text = s.clineCorePath
        nodeBinaryField.text = s.nodeBinaryPath
        clineHomeField.text = s.clineHomeDir
        healthTimeoutField.text = s.healthTimeoutMillis.toString()
        pollIntervalField.text = s.pollIntervalMillis.toString()
    }

    override fun disposeUIResources() {
        panel = null
    }

    private fun doValidate(): ValidationInfo? {
        val core = clineCoreField.text.trim()
        if (core.isNotEmpty() && !java.io.File(core).isFile) {
            return ValidationInfo("File does not exist: $core", clineCoreField)
        }
        val node = nodeBinaryField.text.trim()
        if (node.isNotEmpty() && node != "node" && !java.io.File(node).isFile) {
            return ValidationInfo("Node binary not found: $node", nodeBinaryField)
        }
        if (healthTimeoutField.text.toLongOrNull() == null) {
            return ValidationInfo("Must be a number", healthTimeoutField)
        }
        if (pollIntervalField.text.toLongOrNull() == null) {
            return ValidationInfo("Must be a number", pollIntervalField)
        }
        return null
    }

    private fun defaultHome(): String =
        java.nio.file.Paths.get(System.getProperty("user.home"), ".cline").toString()
}
