package bot.cline.jetbrains.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.util.xmlb.XmlSerializerUtil
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Persisted application settings for the Cline plugin.
 *
 * Storage lives in `cline.xml` under the IDE's options dir; this is unrelated
 * to the file-backed `~/.cline/data/` storage that cline-core itself manages.
 */
@Service(Service.Level.APP)
@State(name = "ClineSettings", storages = [Storage("cline.xml")])
class ClineSettings : PersistentStateComponent<ClineSettings.State> {

    /** Mutable container — `XmlSerializerUtil` requires public properties. */
    data class State(
        var clineCorePath: String = "",
        var nodeBinaryPath: String = "node",
        var clineHomeDir: String = defaultClineHome().toString(),
        var healthTimeoutMillis: Long = 30_000,
        var pollIntervalMillis: Long = 250,
    )

    private var state = State()

    override fun getState(): State = state
    override fun loadState(loaded: State) {
        XmlSerializerUtil.copyBean(loaded, state)
    }

    /**
     * Resolved cline-core command, or `null` when no bundle is available.
     *
     * Resolution order:
     *   1. The path the user typed in `Settings → Tools → Cline`, if set.
     *   2. The cline-core bundled inside the plugin distribution
     *      (`<plugin>/cline-core/cline-core.js`) — populated by
     *      `build.gradle.kts:copyClineCore`. This is the zero-config path
     *      that ships with a published plugin.
     */
    fun resolvedCommand(): List<String>? {
        val core = state.clineCorePath.trim().ifEmpty { detectBundledCore() }
        if (core.isNullOrEmpty()) return null
        return listOf(state.nodeBinaryPath.ifBlank { "node" }, core)
    }

    fun homeDir(): Path = Paths.get(state.clineHomeDir)

    private fun detectBundledCore(): String? {
        val url = ClineSettings::class.java.classLoader.getResource("cline-core/cline-core.js")
            ?: return null
        return when (url.protocol) {
            "file" -> Paths.get(url.toURI()).toString()
            // When the plugin is loaded from a jar, `cline-core/` is unpacked
            // by IntelliJ's plugin classloader into the IDE's plugin dir; the
            // URL still resolves to a real file on disk, so handle the
            // jar-wrapped form too.
            "jar" -> runCatching {
                val conn = url.openConnection() as java.net.JarURLConnection
                conn.jarFile.name
            }.getOrNull()?.let {
                // jar URL points at the containing jar; the file we want is
                // unpacked alongside. Walk up to the plugin dir and look.
                val pluginDir = Paths.get(it).parent?.parent ?: return@let null
                val candidate = pluginDir.resolve("cline-core").resolve("cline-core.js")
                if (Files.exists(candidate)) candidate.toString() else null
            }
            else -> null
        }
    }

    companion object {
        fun get(): ClineSettings = service()

        private fun defaultClineHome(): Path =
            Paths.get(System.getProperty("user.home"), ".cline")
    }
}
