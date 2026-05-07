package bot.cline.jetbrains.core

import java.nio.file.Path
import java.nio.file.Paths

/**
 * Settings consumed by [ClineCoreOrchestrator]. All fields are required so the
 * orchestrator never has to invent defaults at runtime.
 *
 * @property command the OS command line to spawn cline-core, e.g.
 *           `["node", "/usr/local/share/cline/cline-core.js"]`.
 *           Pass `null` to run in host-only mode (HostBridge starts, no child
 *           process). Useful for the very first IDE session before cline-core
 *           is bundled.
 * @property dataDir injected as `CLINE_DIR`. Mirrors `~/.cline/data` on disk.
 * @property workingDir cwd of the spawned process.
 * @property logFile merged stdout/stderr is appended here.
 * @property healthTimeoutMillis HostBridge readiness deadline.
 * @property pollIntervalMillis HostBridge readiness poll cadence.
 */
data class CoreLaunchConfig(
    val command: List<String>?,
    val dataDir: Path,
    val workingDir: Path,
    val logFile: Path,
    val healthTimeoutMillis: Long = 30_000,
    val pollIntervalMillis: Long = 250,
) {
    companion object {
        /**
         * Reasonable default for development. The user's real config will be
         * built by the IntelliJ application service from
         * [bot.cline.jetbrains.settings.ClineSettings].
         */
        fun defaultForDev(homeDir: Path = Paths.get(System.getProperty("user.home"))): CoreLaunchConfig {
            val clineDir = homeDir.resolve(".cline")
            return CoreLaunchConfig(
                command = null,
                dataDir = clineDir.resolve("data"),
                workingDir = clineDir,
                logFile = clineDir.resolve("logs").resolve("cline-core.log"),
            )
        }
    }
}
