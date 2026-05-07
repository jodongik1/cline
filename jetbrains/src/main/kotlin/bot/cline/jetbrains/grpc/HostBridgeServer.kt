package bot.cline.jetbrains.grpc

import bot.cline.jetbrains.host.HostServiceProvider
import io.grpc.Server
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import io.grpc.protobuf.services.HealthStatusManager
import io.grpc.protobuf.services.ProtoReflectionService
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

/**
 * In-process gRPC server hosting the five HostBridge services plus
 * `grpc.health.v1.Health` and reflection. This is the server side of the
 * channel that cline-core (the client) calls into.
 *
 * The server is host-agnostic: services are supplied via [HostServiceProvider]
 * so unit tests can wire in fakes and production wires in IntelliJ-backed
 * implementations later.
 */
class HostBridgeServer(
    private val host: String,
    private val port: Int,
    private val providers: List<HostServiceProvider>,
    private val enableReflection: Boolean = true,
) : AutoCloseable {

    private val healthManager = HealthStatusManager()
    private var server: Server? = null

    /** Start serving. Idempotent — calling start twice is an error. */
    fun start(): HostBridgeServer {
        check(server == null) { "HostBridgeServer already started" }

        val builder = NettyServerBuilder.forAddress(InetSocketAddress(host, port))
            .addService(healthManager.healthService)

        providers.forEach { builder.addService(it.service()) }
        if (enableReflection) builder.addService(ProtoReflectionService.newInstance())

        server = builder.build().start()
        // Mark all services SERVING; we do not attempt fine-grained per-service
        // health here because cline-core checks the empty-string default service.
        healthManager.setStatus("", io.grpc.health.v1.HealthCheckResponse.ServingStatus.SERVING)
        return this
    }

    val isRunning: Boolean get() = server?.isShutdown == false

    val boundPort: Int get() = server?.port ?: port

    fun awaitTermination() = server?.awaitTermination()

    override fun close() {
        val s = server ?: return
        healthManager.enterTerminalState()
        s.shutdown()
        if (!s.awaitTermination(5, TimeUnit.SECONDS)) s.shutdownNow()
        server = null
    }
}
