package bot.cline.jetbrains.host.intellij

import bot.cline.jetbrains.host.spi.IdeEnvironment
import com.intellij.ide.BrowserUtil
import com.intellij.ide.DataManager
import com.intellij.openapi.application.ApplicationInfo
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.ide.CopyPasteManager
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

class IntellijIdeEnvironment(private val pluginVersion: String) : IdeEnvironment {

    private val log = Logger.getInstance(IntellijIdeEnvironment::class.java)

    override fun hostVersion(): IdeEnvironment.HostVersion {
        val info = ApplicationInfo.getInstance()
        return IdeEnvironment.HostVersion(
            platform = info.fullApplicationName,
            version = info.fullVersion,
            clineType = "Cline for JetBrains",
            clineVersion = pluginVersion,
            remoteName = null,
        )
    }

    override fun clipboardWriteText(text: String) {
        CopyPasteManager.getInstance().setContents(StringSelection(text))
    }

    override fun clipboardReadText(): String {
        // Use the system clipboard directly to avoid having to round-trip
        // through CopyPasteManager's modal-dialog blocking on macOS.
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        return runCatching {
            (clipboard.getData(DataFlavor.stringFlavor) as? String) ?: ""
        }.getOrDefault("")
    }

    override fun openExternal(url: String): Boolean = runCatching {
        BrowserUtil.browse(url); true
    }.getOrElse { log.warn("openExternal failed for $url", it); false }

    override fun debugLog(message: String) {
        log.info(message)
    }

    /**
     * IntelliJ does not surface a per-plugin telemetry toggle, so we report
     * UNSUPPORTED — cline-core then falls back to its own setting.
     */
    override fun telemetrySetting(): IdeEnvironment.TelemetrySetting =
        IdeEnvironment.TelemetrySetting.UNSUPPORTED

    override fun observeTelemetrySetting(onChange: (IdeEnvironment.TelemetrySetting) -> Unit): () -> Unit {
        // Emit current state once and stay quiet — there is nothing to subscribe to.
        onChange(IdeEnvironment.TelemetrySetting.UNSUPPORTED)
        return { /* no-op */ }
    }
}
