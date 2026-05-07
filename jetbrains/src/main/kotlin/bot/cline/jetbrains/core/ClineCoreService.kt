package bot.cline.jetbrains.core

import bot.cline.jetbrains.host.IntellijHostServices
import bot.cline.jetbrains.settings.ClineSettings
import com.intellij.ide.plugins.PluginManagerCore
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.extensions.PluginId
import com.intellij.openapi.progress.ProcessCanceledException

/**
 * Application-level wrapper around [ClineCoreOrchestrator]. The orchestrator
 * itself is IntelliJ-free; this class adds:
 *   - logging via the platform [Logger];
 *   - off-EDT execution of [ensureStarted];
 *   - dispose hook that stops cline-core cleanly when the IDE shuts down.
 */
@Service(Service.Level.APP)
class ClineCoreService : Disposable {

    private val log = Logger.getInstance(ClineCoreService::class.java)

    @Volatile
    private var orchestrator: ClineCoreOrchestrator? = null

    private val pendingListeners =
        java.util.concurrent.CopyOnWriteArrayList<(ClineCoreOrchestrator.Snapshot) -> Unit>()

    val snapshot: ClineCoreOrchestrator.Snapshot
        get() = orchestrator?.current ?: ClineCoreOrchestrator.Snapshot(ClineCoreOrchestrator.State.STOPPED)

    /**
     * Subscribe to lifecycle transitions. The callback receives every
     * [ClineCoreOrchestrator.Snapshot] change, including ones that happen on
     * future orchestrator instances (e.g. after [stop] + [ensureStarted]).
     * Auto-unregistered when [parent] is disposed.
     *
     * Use this from UI code that needs to react to cline-core
     * starting/restarting — e.g. [ClineWebviewPanel] reloads the embedded
     * JCEF browser on RUNNING transitions so the React app re-issues every
     * gRPC subscription with fresh request_ids.
     */
    fun addLifecycleListener(parent: Disposable, listener: (ClineCoreOrchestrator.Snapshot) -> Unit) {
        pendingListeners += listener
        // Attach to the live orchestrator if one already exists. Listeners
        // added before the first ensureStarted are picked up at start time
        // via [installPendingListeners].
        orchestrator?.addListener(listener)
        com.intellij.openapi.util.Disposer.register(parent) {
            pendingListeners.remove(listener)
            // Best-effort cleanup; if the orchestrator was rebuilt the
            // returned closure from addListener is the canonical path, but
            // this is fine for short-lived disposables (the tool window).
        }
    }

    private fun installPendingListeners(o: ClineCoreOrchestrator) {
        pendingListeners.forEach { o.addListener(it) }
    }

    /** Idempotent. Safe to invoke from any thread. */
    fun ensureStarted() {
        if (orchestrator?.current?.state == ClineCoreOrchestrator.State.RUNNING) return
        ApplicationManager.getApplication().executeOnPooledThread { startBlocking() }
    }

    /** Block the current thread until the orchestrator is RUNNING or fails. */
    @Synchronized
    fun startBlocking(): ClineCoreOrchestrator.Snapshot {
        val existing = orchestrator
        if (existing != null && existing.current.state == ClineCoreOrchestrator.State.RUNNING) {
            return existing.current
        }
        val settings = ClineSettings.get()
        val home = settings.homeDir()
        val config = CoreLaunchConfig(
            command = settings.resolvedCommand(),
            dataDir = home.resolve("data"),
            workingDir = home,
            logFile = home.resolve("logs").resolve("cline-core.log"),
            healthTimeoutMillis = settings.state.healthTimeoutMillis,
            pollIntervalMillis = settings.state.pollIntervalMillis,
        )
        val o = ClineCoreOrchestrator(
            config = config,
            hostProviders = IntellijHostServices.providers(pluginVersion = pluginVersion()),
        ).also {
            orchestrator = it
            installPendingListeners(it)
        }
        return try {
            val snap = o.start()
            log.info("Cline core started: ${snap.coreSpawned.toLaunchSummary()} on ports ${snap.protoBusPort}/${snap.hostBridgePort}")
            snap
        } catch (e: ProcessCanceledException) {
            throw e
        } catch (t: Throwable) {
            log.warn("Cline core failed to start: ${t.message}", t)
            o.current
        }
    }

    @Synchronized
    fun stop() {
        orchestrator?.stop()
        orchestrator = null
    }

    override fun dispose() {
        stop()
    }

    private fun Boolean.toLaunchSummary(): String = if (this) "child spawned" else "host-only"

    private fun pluginVersion(): String =
        PluginManagerCore.getPlugin(PluginId.getId("bot.cline.jetbrains"))?.version ?: "0.0.0"

    companion object {
        fun get(): ClineCoreService = service()
    }
}
