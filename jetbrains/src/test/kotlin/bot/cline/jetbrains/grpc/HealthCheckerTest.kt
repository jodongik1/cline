package bot.cline.jetbrains.grpc

import io.grpc.Server
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import io.grpc.protobuf.services.HealthStatusManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HealthCheckerTest {

    private var server: Server? = null

    @AfterEach
    fun tearDown() {
        server?.shutdownNow()?.awaitTermination(2, TimeUnit.SECONDS)
        server = null
    }

    private fun startServer(port: Int, status: HealthStatusManager.() -> Unit): HealthStatusManager {
        val health = HealthStatusManager()
        status(health)
        server = NettyServerBuilder.forAddress(InetSocketAddress("127.0.0.1", port))
            .addService(health.healthService)
            .build()
            .start()
        return health
    }

    @Test
    fun `succeeds immediately when target reports SERVING`() {
        val port = freePort()
        startServer(port) { setStatus("", io.grpc.health.v1.HealthCheckResponse.ServingStatus.SERVING) }

        HealthChecker(host = "127.0.0.1", port = port, totalTimeoutMillis = 2_000, pollIntervalMillis = 50)
            .awaitServing() // does not throw
    }

    @Test
    fun `polls until status flips to SERVING`() {
        val port = freePort()
        val health = startServer(port) {
            setStatus("", io.grpc.health.v1.HealthCheckResponse.ServingStatus.NOT_SERVING)
        }
        // Flip after 250ms.
        Thread {
            Thread.sleep(250)
            health.setStatus("", io.grpc.health.v1.HealthCheckResponse.ServingStatus.SERVING)
        }.start()

        HealthChecker(host = "127.0.0.1", port = port, totalTimeoutMillis = 3_000, pollIntervalMillis = 50)
            .awaitServing()
    }

    @Test
    fun `times out when target never becomes SERVING`() {
        val port = freePort()
        startServer(port) { setStatus("", io.grpc.health.v1.HealthCheckResponse.ServingStatus.NOT_SERVING) }

        assertThatThrownBy {
            HealthChecker(host = "127.0.0.1", port = port, totalTimeoutMillis = 250, pollIntervalMillis = 50)
                .awaitServing()
        }
            .isInstanceOf(HealthCheckTimeoutException::class.java)
            .hasMessageContaining("250")
    }

    @Test
    fun `times out when target is unreachable`() {
        val port = freePort() // nothing listening
        assertThatThrownBy {
            HealthChecker(host = "127.0.0.1", port = port, totalTimeoutMillis = 200, pollIntervalMillis = 50)
                .awaitServing()
        }
            .isInstanceOf(HealthCheckTimeoutException::class.java)
    }

    @Test
    fun `invokes onPoll callback for each attempt`() {
        val port = freePort()
        startServer(port) { setStatus("", io.grpc.health.v1.HealthCheckResponse.ServingStatus.SERVING) }

        val pollCount = AtomicInteger()
        HealthChecker(
            host = "127.0.0.1",
            port = port,
            totalTimeoutMillis = 1_000,
            pollIntervalMillis = 50,
            onPoll = { pollCount.incrementAndGet() },
        ).awaitServing()

        assertThat(pollCount.get()).isGreaterThanOrEqualTo(1)
    }

    private fun freePort(): Int = bot.cline.jetbrains.core.PortAllocator.allocateFor(1).first()
}
