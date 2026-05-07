package bot.cline.jetbrains.core

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Spawns the cline-core Node process and exposes a [CoreProcessHandle] for
 * lifecycle control. Stdout and stderr are merged into [logFile] for diagnosis.
 *
 * The launcher is intentionally a plain class (no IntelliJ dependency) so it is
 * unit-testable with a fake shell script in place of the real cline-core binary.
 */
class ClineCoreLauncher(
    private val command: List<String>,
    private val environment: Map<String, String>,
    private val workingDir: Path,
    private val logFile: Path,
) {

    fun launch(): CoreProcessHandle {
        require(command.isNotEmpty()) { "command must not be empty" }

        Files.createDirectories(logFile.parent ?: workingDir)
        Files.createDirectories(workingDir)

        val builder = ProcessBuilder(command)
            .directory(workingDir.toFile())
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()))
            .apply {
                // Inherit by default, then overlay our entries — keep PATH etc. intact.
                environment().putAll(environment)
            }

        val process = try {
            builder.start()
        } catch (e: IOException) {
            throw ClineCoreLaunchException("Failed to spawn cline-core: ${command.first()}", e)
        }
        return CoreProcessHandle(process)
    }
}

/** Thin wrapper over [Process] with predictable termination semantics. */
class CoreProcessHandle internal constructor(private val process: Process) {

    val isAlive: Boolean get() = process.isAlive
    val pid: Long get() = process.pid()
    val exitCode: Int get() = process.exitValue()

    fun waitFor(timeout: Long, unit: TimeUnit): Boolean = process.waitFor(timeout, unit)

    /**
     * Send SIGTERM, wait, then SIGKILL if necessary. Idempotent.
     */
    fun terminate(timeout: Long = 5, unit: TimeUnit = TimeUnit.SECONDS) {
        if (!process.isAlive) return
        process.destroy()
        if (!process.waitFor(timeout, unit)) {
            process.destroyForcibly().waitFor(timeout, unit)
        }
    }
}

class ClineCoreLaunchException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
