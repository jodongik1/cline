package bot.cline.jetbrains.core

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

class ClineCoreLauncherTest {

    @Test
    fun `spawns the configured executable with environment and writes logs`(@TempDir dir: Path) {
        val script = writeShellScript(
            dir,
            """
            #!/usr/bin/env bash
            echo "stdout from cline-core"
            echo "stderr from cline-core" 1>&2
            echo "PROTOBUS_ADDRESS=${'$'}PROTOBUS_ADDRESS"
            echo "HOST_BRIDGE_ADDRESS=${'$'}HOST_BRIDGE_ADDRESS"
            echo "CLINE_DIR=${'$'}CLINE_DIR"
            sleep 0.2
            """.trimIndent(),
        )
        val logFile = dir.resolve("core.log")

        val handle = ClineCoreLauncher(
            command = listOf(script.toString()),
            environment = mapOf(
                "PROTOBUS_ADDRESS" to "127.0.0.1:9001",
                "HOST_BRIDGE_ADDRESS" to "127.0.0.1:9002",
                "CLINE_DIR" to dir.toString(),
            ),
            workingDir = dir,
            logFile = logFile,
        ).launch()

        try {
            assertThat(handle.waitFor(2, TimeUnit.SECONDS)).isTrue()
            assertThat(handle.exitCode).isEqualTo(0)
        } finally {
            handle.terminate()
        }

        val log = Files.readString(logFile)
        assertThat(log).contains("stdout from cline-core")
        assertThat(log).contains("stderr from cline-core")
        assertThat(log).contains("PROTOBUS_ADDRESS=127.0.0.1:9001")
        assertThat(log).contains("HOST_BRIDGE_ADDRESS=127.0.0.1:9002")
        assertThat(log).contains("CLINE_DIR=$dir")
    }

    @Test
    fun `terminate stops a long-running process`(@TempDir dir: Path) {
        val script = writeShellScript(dir, "#!/usr/bin/env bash\nsleep 30\n")
        val handle = ClineCoreLauncher(
            command = listOf(script.toString()),
            environment = emptyMap(),
            workingDir = dir,
            logFile = dir.resolve("core.log"),
        ).launch()

        assertThat(handle.isAlive).isTrue()
        handle.terminate(timeout = 2, unit = TimeUnit.SECONDS)
        assertThat(handle.isAlive).isFalse()
    }

    @Test
    fun `surfaces non-zero exit codes through the handle`(@TempDir dir: Path) {
        val script = writeShellScript(dir, "#!/usr/bin/env bash\nexit 7\n")
        val handle = ClineCoreLauncher(
            command = listOf(script.toString()),
            environment = emptyMap(),
            workingDir = dir,
            logFile = dir.resolve("core.log"),
        ).launch()

        handle.waitFor(2, TimeUnit.SECONDS)
        assertThat(handle.exitCode).isEqualTo(7)
    }

    @Test
    fun `fails fast when the executable cannot be started`(@TempDir dir: Path) {
        assertThatThrownBy {
            ClineCoreLauncher(
                command = listOf(dir.resolve("does-not-exist").toString()),
                environment = emptyMap(),
                workingDir = dir,
                logFile = dir.resolve("core.log"),
            ).launch()
        }.isInstanceOf(ClineCoreLaunchException::class.java)
    }

    @Test
    fun `requires a non-empty command`(@TempDir dir: Path) {
        assertThatThrownBy {
            ClineCoreLauncher(
                command = emptyList(),
                environment = emptyMap(),
                workingDir = dir,
                logFile = dir.resolve("core.log"),
            ).launch()
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun writeShellScript(dir: Path, body: String): Path {
        val script = dir.resolve("run.sh")
        Files.writeString(script, body)
        script.toFile().setExecutable(true, true)
        return script
    }
}
