package bot.cline.jetbrains.core

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ClineCoreOrchestratorTest {

    private var orchestrator: ClineCoreOrchestrator? = null

    @AfterEach
    fun tearDown() {
        orchestrator?.stop()
    }

    @Test
    fun `start in host-only mode brings up HostBridge and reports RUNNING`(@TempDir dir: Path) {
        orchestrator = ClineCoreOrchestrator(config = config(dir, command = null))

        val snap = orchestrator!!.start()

        assertThat(snap.state).isEqualTo(ClineCoreOrchestrator.State.RUNNING)
        assertThat(snap.coreSpawned).isFalse
        assertThat(snap.protoBusPort).isNotNull
        assertThat(snap.hostBridgePort).isNotNull
        assertThat(snap.protoBusPort).isNotEqualTo(snap.hostBridgePort)
    }

    @Test
    fun `start with a command spawns the child and injects env`(@TempDir dir: Path) {
        val script = writeScript(
            dir,
            """
            #!/usr/bin/env bash
            echo "ports=${'$'}PROTOBUS_ADDRESS / ${'$'}HOST_BRIDGE_ADDRESS / ${'$'}CLINE_DIR"
            sleep 0.3
            """.trimIndent(),
        )
        orchestrator = ClineCoreOrchestrator(config = config(dir, command = listOf(script.toString())))

        val snap = orchestrator!!.start()

        assertThat(snap.state).isEqualTo(ClineCoreOrchestrator.State.RUNNING)
        assertThat(snap.coreSpawned).isTrue

        // Wait for the script to finish so the log is flushed.
        Thread.sleep(700)
        val log = Files.readString(dir.resolve("logs").resolve("cline-core.log"))
        assertThat(log).contains("127.0.0.1:${snap.protoBusPort}")
        assertThat(log).contains("127.0.0.1:${snap.hostBridgePort}")
        assertThat(log).contains(dir.resolve("data").toString())
    }

    @Test
    fun `start cannot be called twice without stop`(@TempDir dir: Path) {
        orchestrator = ClineCoreOrchestrator(config = config(dir, command = null))
        orchestrator!!.start()

        assertThatThrownBy { orchestrator!!.start() }
            .isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `stop is idempotent and returns to STOPPED`(@TempDir dir: Path) {
        orchestrator = ClineCoreOrchestrator(config = config(dir, command = null))
        orchestrator!!.start()

        orchestrator!!.stop()
        orchestrator!!.stop() // no-op

        assertThat(orchestrator!!.current.state).isEqualTo(ClineCoreOrchestrator.State.STOPPED)
    }

    @Test
    fun `start failure rolls back and reports FAILED`(@TempDir dir: Path) {
        orchestrator = ClineCoreOrchestrator(
            config = config(dir, command = null),
            hostBridgeFactory = { throw RuntimeException("boom") },
        )

        assertThatThrownBy { orchestrator!!.start() }.hasMessageContaining("boom")
        assertThat(orchestrator!!.current.state).isEqualTo(ClineCoreOrchestrator.State.FAILED)
        assertThat(orchestrator!!.current.errorMessage).contains("boom")
    }

    @Test
    fun `start uses the supplied port allocator exactly once`(@TempDir dir: Path) {
        val calls = AtomicInteger()
        val captured = AtomicReference<PortAllocator.Allocation>()
        orchestrator = ClineCoreOrchestrator(
            config = config(dir, command = null),
            portAllocator = {
                calls.incrementAndGet()
                PortAllocator.allocate().also { captured.set(it) }
            },
        )

        val snap = orchestrator!!.start()

        assertThat(calls.get()).isEqualTo(1)
        assertThat(snap.hostBridgePort).isEqualTo(captured.get().hostBridge)
        assertThat(snap.protoBusPort).isEqualTo(captured.get().protoBus)
    }

    @Test
    fun `addListener fires on every snapshot transition with the new value`(@TempDir dir: Path) {
        orchestrator = ClineCoreOrchestrator(config = config(dir, command = null))
        val received = mutableListOf<ClineCoreOrchestrator.Snapshot>()
        orchestrator!!.addListener { received += it }

        orchestrator!!.start()
        orchestrator!!.stop()

        // Expect at least: STARTING, RUNNING, STOPPING, STOPPED.
        val states = received.map { it.state }
        assertThat(states).containsSequence(
            ClineCoreOrchestrator.State.STARTING,
            ClineCoreOrchestrator.State.RUNNING,
            ClineCoreOrchestrator.State.STOPPING,
            ClineCoreOrchestrator.State.STOPPED,
        )
    }

    @Test
    fun `addListener returns an unsubscribe handle that stops further notifications`(@TempDir dir: Path) {
        orchestrator = ClineCoreOrchestrator(config = config(dir, command = null))
        val count = AtomicInteger()
        val unsubscribe = orchestrator!!.addListener { count.incrementAndGet() }

        orchestrator!!.start()
        val afterStart = count.get()
        unsubscribe()
        orchestrator!!.stop()

        // No notifications after unsubscribe — the count is frozen at the
        // post-start value.
        assertThat(count.get()).isEqualTo(afterStart)
    }

    @Test
    fun `addListener exceptions in one callback do not block siblings`(@TempDir dir: Path) {
        orchestrator = ClineCoreOrchestrator(config = config(dir, command = null))
        val sibling = AtomicInteger()
        orchestrator!!.addListener { error("boom") }
        orchestrator!!.addListener { sibling.incrementAndGet() }

        orchestrator!!.start()

        assertThat(sibling.get()).isGreaterThan(0)
    }

    private fun config(dir: Path, command: List<String>?): CoreLaunchConfig = CoreLaunchConfig(
        command = command,
        dataDir = dir.resolve("data"),
        workingDir = dir,
        logFile = dir.resolve("logs").resolve("cline-core.log"),
        healthTimeoutMillis = 3_000,
        pollIntervalMillis = 50,
    )

    private fun writeScript(dir: Path, body: String): Path {
        val script = dir.resolve("run.sh")
        Files.writeString(script, body)
        script.toFile().setExecutable(true, true)
        return script
    }
}
