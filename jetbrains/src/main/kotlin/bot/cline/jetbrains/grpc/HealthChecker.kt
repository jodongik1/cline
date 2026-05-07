package bot.cline.jetbrains.grpc

import io.grpc.ManagedChannel
import io.grpc.Status
import io.grpc.StatusRuntimeException
import io.grpc.health.v1.HealthCheckRequest
import io.grpc.health.v1.HealthCheckResponse
import io.grpc.health.v1.HealthGrpc
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder
import java.util.concurrent.TimeUnit

/**
 * Polls a gRPC `grpc.health.v1.Health/Check` endpoint until it reports SERVING
 * or [totalTimeoutMillis] elapses.
 *
 * Mirrors the behavior of `src/standalone/hostbridge-client.ts#waitForHostBridgeReady`
 * so the JetBrains plugin and the Node CLI share the same readiness contract.
 */
class HealthChecker(
    private val host: String,
    private val port: Int,
    private val totalTimeoutMillis: Long,
    private val pollIntervalMillis: Long = 250,
    private val perCallDeadlineMillis: Long = 1_000,
    private val service: String = "",
    private val onPoll: (attempt: Int) -> Unit = {},
    private val channelFactory: (String, Int) -> ManagedChannel = ::defaultChannel,
) {

    /** Block until the target reports SERVING. Throws [HealthCheckTimeoutException] otherwise. */
    fun awaitServing() {
        require(totalTimeoutMillis > 0) { "totalTimeoutMillis must be positive" }
        require(pollIntervalMillis > 0) { "pollIntervalMillis must be positive" }

        val deadline = System.currentTimeMillis() + totalTimeoutMillis
        val channel = channelFactory(host, port)
        try {
            val stub = HealthGrpc.newBlockingStub(channel)
            var attempt = 0
            while (true) {
                attempt++
                onPoll(attempt)
                if (probeOnce(stub)) return
                if (System.currentTimeMillis() >= deadline) {
                    throw HealthCheckTimeoutException(host, port, totalTimeoutMillis, attempt)
                }
                Thread.sleep(pollIntervalMillis)
            }
        } finally {
            channel.shutdown()
            if (!channel.awaitTermination(2, TimeUnit.SECONDS)) channel.shutdownNow()
        }
    }

    private fun probeOnce(stub: HealthGrpc.HealthBlockingStub): Boolean = try {
        val resp = stub
            .withDeadlineAfter(perCallDeadlineMillis, TimeUnit.MILLISECONDS)
            .check(HealthCheckRequest.newBuilder().setService(service).build())
        resp.status == HealthCheckResponse.ServingStatus.SERVING
    } catch (e: StatusRuntimeException) {
        // UNAVAILABLE / DEADLINE_EXCEEDED — server not up yet, keep polling.
        when (e.status.code) {
            Status.Code.UNAVAILABLE,
            Status.Code.DEADLINE_EXCEEDED,
            Status.Code.UNIMPLEMENTED -> false
            else -> throw e
        }
    }

    private companion object {
        fun defaultChannel(host: String, port: Int): ManagedChannel =
            NettyChannelBuilder.forAddress(host, port)
                .usePlaintext()
                .build()
    }
}

class HealthCheckTimeoutException(
    val host: String,
    val port: Int,
    val timeoutMillis: Long,
    val attempts: Int,
) : RuntimeException(
    "Health check at $host:$port did not report SERVING within ${timeoutMillis}ms ($attempts attempts)",
)
