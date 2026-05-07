package bot.cline.jetbrains.core

import bot.cline.jetbrains.grpc.HealthChecker
import bot.cline.jetbrains.grpc.HostBridgeServer
import bot.cline.jetbrains.host.HostServiceProvider
import bot.cline.jetbrains.host.UnimplementedHostServices
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Pure (no IntelliJ dependency) orchestration of the cline-core lifecycle.
 *
 * Sequence on [start]:
 *   1. Allocate two loopback ports — ProtoBus (cline-core listens) and
 *      HostBridge (we listen).
 *   2. Bind and start the HostBridge gRPC server on its port.
 *   3. Optionally spawn cline-core, injecting both ports as env vars.
 *   4. Wait until our own HostBridge reports SERVING (sanity health check).
 *
 * Sequence on [stop]:
 *   1. Terminate cline-core (SIGTERM → SIGKILL fallback).
 *   2. Shut down the HostBridge server.
 *
 * The orchestrator is safe to call [start] and [stop] from multiple threads:
 * state transitions are serialized by an internal lock, and concurrent starts
 * after a successful start are rejected with [IllegalStateException].
 */
class ClineCoreOrchestrator(
    private val config: CoreLaunchConfig,
    private val hostProviders: List<HostServiceProvider> = UnimplementedHostServices.all(),
    private val portAllocator: () -> PortAllocator.Allocation = PortAllocator::allocate,
    private val hostBridgeFactory: (Int) -> HostBridgeServer = { port ->
        HostBridgeServer(host = "127.0.0.1", port = port, providers = hostProviders)
    },
    private val launcherFactory: (List<String>, Map<String, String>) -> ClineCoreLauncher = { cmd, env ->
        ClineCoreLauncher(
            command = cmd,
            environment = env,
            workingDir = config.workingDir,
            logFile = config.logFile,
        )
    },
    private val healthCheckerFactory: (port: Int) -> HealthChecker = { port ->
        HealthChecker(
            host = "127.0.0.1",
            port = port,
            totalTimeoutMillis = config.healthTimeoutMillis,
            pollIntervalMillis = config.pollIntervalMillis,
        )
    },
) {

    enum class State { STOPPED, STARTING, RUNNING, FAILED, STOPPING }

    /**
     * Snapshot returned to the UI/caller. Immutable so it can be safely shared
     * across threads.
     */
    data class Snapshot(
        val state: State,
        val protoBusPort: Int? = null,
        val hostBridgePort: Int? = null,
        val coreSpawned: Boolean = false,
        val errorMessage: String? = null,
    )

    private val lock = Any()
    private val snapshot = AtomicReference(Snapshot(State.STOPPED))
    private val listeners = CopyOnWriteArrayList<(Snapshot) -> Unit>()
    private var hostBridge: HostBridgeServer? = null
    private var coreProcess: CoreProcessHandle? = null

    val current: Snapshot get() = snapshot.get()

    /**
     * Subscribe to lifecycle transitions. The callback fires every time the
     * snapshot changes (set inside [start] / [stop] / failure paths) — never
     * for unchanged writes. Callbacks run on whichever thread triggered the
     * transition; route to the EDT in UI code.
     *
     * @return unsubscribe handle.
     */
    fun addListener(listener: (Snapshot) -> Unit): () -> Unit {
        listeners += listener
        return { listeners.remove(listener) }
    }

    private fun setSnapshot(next: Snapshot) {
        val previous = snapshot.getAndSet(next)
        if (previous == next) return
        listeners.forEach { runCatching { it(next) } }
    }

    fun start(): Snapshot {
        synchronized(lock) {
            check(snapshot.get().state == State.STOPPED) {
                "Orchestrator already in state ${snapshot.get().state}"
            }
            setSnapshot(Snapshot(State.STARTING))

            try {
                val ports = portAllocator()
                val server = hostBridgeFactory(ports.hostBridge).start()
                hostBridge = server

                healthCheckerFactory(ports.hostBridge).awaitServing()

                val cmd = config.command
                if (cmd != null) {
                    val env = mapOf(
                        "PROTOBUS_ADDRESS" to "127.0.0.1:${ports.protoBus}",
                        "HOST_BRIDGE_ADDRESS" to "127.0.0.1:${ports.hostBridge}",
                        "CLINE_DIR" to config.dataDir.toString(),
                    )
                    coreProcess = launcherFactory(cmd, env).launch()
                }

                val next = Snapshot(
                    state = State.RUNNING,
                    protoBusPort = ports.protoBus,
                    hostBridgePort = ports.hostBridge,
                    coreSpawned = cmd != null,
                )
                setSnapshot(next)
                return next
            } catch (t: Throwable) {
                rollback()
                val failed = Snapshot(State.FAILED, errorMessage = t.message ?: t.javaClass.simpleName)
                setSnapshot(failed)
                throw t
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            val current = snapshot.get().state
            if (current == State.STOPPED || current == State.STOPPING) return
            setSnapshot(snapshot.get().copy(state = State.STOPPING))
            rollback()
            setSnapshot(Snapshot(State.STOPPED))
        }
    }

    private fun rollback() {
        coreProcess?.runCatching { terminate(timeout = 5, unit = TimeUnit.SECONDS) }
        coreProcess = null
        hostBridge?.runCatching { close() }
        hostBridge = null
    }
}
