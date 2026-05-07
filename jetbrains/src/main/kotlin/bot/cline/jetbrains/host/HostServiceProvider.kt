package bot.cline.jetbrains.host

import io.grpc.BindableService

/**
 * Producer of one [BindableService] for the HostBridge gRPC server.
 *
 * Each of the five host-side services (Window, Diff, Workspace, Env, Testing)
 * has a [HostServiceProvider]. A provider is bound to a concrete implementation
 * at runtime — in production, IntelliJ-backed implementations; in tests, fakes.
 *
 * Keeping the provider as a one-method interface lets us:
 *   - Wire fakes in unit tests (no IntelliJ classpath required).
 *   - Replace real impls per IDE flavor (e.g. PyCharm needs a different
 *     editor adapter than IDEA Ultimate).
 *   - Re-bind impls without restarting the gRPC server, by holding the
 *     provider in a [java.util.concurrent.atomic.AtomicReference] in M3+.
 */
fun interface HostServiceProvider {
    fun service(): BindableService
}
