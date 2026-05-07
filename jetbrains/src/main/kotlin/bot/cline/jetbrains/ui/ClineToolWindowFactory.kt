package bot.cline.jetbrains.ui

import bot.cline.jetbrains.core.ClineCoreOrchestrator
import bot.cline.jetbrains.core.ClineCoreService
import bot.cline.jetbrains.ui.webview.ClineWebviewPanel
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * Tool window content. By default the user sees a single embedded webview
 * (the chat UI); a second **Status** tab exposing orchestrator state, ports,
 * and a `Restart core` button is hidden behind the `-Dcline.devtools=true`
 * system property.
 *
 * Rationale for hiding it:
 *  - Configuration moved to `Settings → Tools → Cline`, which already
 *    restarts cline-core on Apply.
 *  - Stream re-subscription on cline-core restart is automated by
 *    [ClineWebviewPanel]'s lifecycle listener, so users don't need a manual
 *    Restart button.
 *  - Adding a second tab forces IntelliJ to render its content tab strip,
 *    duplicating "Cline" in the header (`Cline | Cline | Status`).
 *
 * The Status panel is still useful for plugin developers; toggling the flag
 * brings it back without code changes.
 */
class ClineToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val parent: Disposable = toolWindow.disposable
        val cm = toolWindow.contentManager

        val webview = ClineWebviewPanel(parent, ClineWebviewPanel.defaultCacheRoot())
        Disposer.register(parent, webview)

        // Empty content displayName collapses IntelliJ's content-tab strip so
        // the header shows just the tool-window title ("Cline"). When the
        // dev-mode Status tab is on we restore real names so the user can
        // distinguish the two.
        val devtools = System.getProperty("cline.devtools", "false").toBoolean()
        val webviewLabel = if (devtools) "Cline" else ""
        cm.addContent(cm.factory.createContent(webview, webviewLabel, false).apply { isCloseable = false })

        if (devtools) {
            val status = StatusPanel().also { it.beginPolling(parent) }
            cm.addContent(cm.factory.createContent(status, "Status", false).apply { isCloseable = false })
        }
    }

    private class StatusPanel : JBPanel<StatusPanel>() {

        private val statusLabel = JBLabel().apply { font = font.deriveFont(font.size + 2f) }
        private val protoBusLabel = JBLabel()
        private val hostBridgeLabel = JBLabel()
        private val errorLabel = JBLabel().apply { foreground = UIUtil.getErrorForeground() }
        private val restartButton = JButton("Restart core").apply {
            addActionListener {
                ClineCoreService.get().stop()
                ClineCoreService.get().ensureStarted()
            }
        }

        init {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = BorderFactory.createEmptyBorder(JBUI.scale(12), JBUI.scale(12), JBUI.scale(12), JBUI.scale(12))
            add(JBLabel("Cline core"))
            add(statusLabel)
            add(JBLabel(" "))
            add(protoBusLabel)
            add(hostBridgeLabel)
            add(errorLabel)
            add(JBLabel(" "))
            add(restartButton)
            refresh(ClineCoreService.get().snapshot)
        }

        fun beginPolling(parent: Disposable) {
            val timer = Timer(1_000) {
                SwingUtilities.invokeLater { refresh(ClineCoreService.get().snapshot) }
            }.apply { isRepeats = true; start() }
            Disposer.register(parent) { timer.stop() }
        }

        private fun refresh(snap: ClineCoreOrchestrator.Snapshot) {
            statusLabel.text = "Status: ${snap.state}"
            protoBusLabel.text = "ProtoBus: ${snap.protoBusPort?.let { "127.0.0.1:$it" } ?: "—"}"
            hostBridgeLabel.text = "HostBridge: ${snap.hostBridgePort?.let { "127.0.0.1:$it" } ?: "—"}"
            errorLabel.text = snap.errorMessage?.let { "Error: $it" } ?: ""
        }
    }
}
