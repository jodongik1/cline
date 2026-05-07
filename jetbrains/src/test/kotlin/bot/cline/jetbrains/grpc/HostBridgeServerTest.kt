package bot.cline.jetbrains.grpc

import bot.cline.host.proto.SelectedResponse
import bot.cline.host.proto.ShowMessageRequest
import bot.cline.host.proto.WindowServiceGrpc
import bot.cline.jetbrains.core.PortAllocator
import bot.cline.jetbrains.host.HostServiceProvider
import bot.cline.jetbrains.host.UnimplementedHostServices
import io.grpc.Status
import io.grpc.StatusRuntimeException
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class HostBridgeServerTest {

    private var server: HostBridgeServer? = null

    @AfterEach
    fun tearDown() {
        server?.close()
        server = null
    }

    @Test
    fun `starts and reports SERVING via health check`() {
        val port = PortAllocator.allocateFor(1).first()
        server = HostBridgeServer(
            host = "127.0.0.1",
            port = port,
            providers = UnimplementedHostServices.all(),
        ).start()

        // Reuse our own HealthChecker — proves the integration end-to-end.
        HealthChecker(host = "127.0.0.1", port = port, totalTimeoutMillis = 2_000, pollIntervalMillis = 50)
            .awaitServing()

        assertThat(server!!.isRunning).isTrue
    }

    @Test
    fun `unimplemented host services return UNIMPLEMENTED for unwired methods`() {
        val port = PortAllocator.allocateFor(1).first()
        server = HostBridgeServer(
            host = "127.0.0.1",
            port = port,
            providers = UnimplementedHostServices.all(),
        ).start()

        val channel = NettyChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
        try {
            val stub = WindowServiceGrpc.newBlockingStub(channel)
                .withDeadlineAfter(2, TimeUnit.SECONDS)
            assertThatThrownBy {
                stub.showMessage(ShowMessageRequest.newBuilder().build())
            }
                .isInstanceOf(StatusRuntimeException::class.java)
                .matches { (it as StatusRuntimeException).status.code == Status.Code.UNIMPLEMENTED }
        } finally {
            channel.shutdown().awaitTermination(2, TimeUnit.SECONDS)
        }
    }

    @Test
    fun `custom HostServiceProvider replaces the default behavior`() {
        val customWindow = HostServiceProvider {
            object : WindowServiceGrpc.WindowServiceImplBase() {
                override fun showMessage(
                    request: ShowMessageRequest,
                    responseObserver: StreamObserver<SelectedResponse>,
                ) {
                    responseObserver.onNext(
                        SelectedResponse.newBuilder().setSelectedOption("OK").build(),
                    )
                    responseObserver.onCompleted()
                }
            }
        }

        val port = PortAllocator.allocateFor(1).first()
        server = HostBridgeServer(
            host = "127.0.0.1",
            port = port,
            providers = listOf(customWindow),
        ).start()

        val channel = NettyChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
        try {
            val response = WindowServiceGrpc.newBlockingStub(channel)
                .withDeadlineAfter(2, TimeUnit.SECONDS)
                .showMessage(ShowMessageRequest.newBuilder().setMessage("hi").build())
            assertThat(response.selectedOption).isEqualTo("OK")
        } finally {
            channel.shutdown().awaitTermination(2, TimeUnit.SECONDS)
        }
    }

    @Test
    fun `close stops the server`() {
        val port = PortAllocator.allocateFor(1).first()
        server = HostBridgeServer(
            host = "127.0.0.1",
            port = port,
            providers = UnimplementedHostServices.all(),
        ).start()

        assertThat(server!!.isRunning).isTrue
        server!!.close()
        assertThat(server!!.isRunning).isFalse
    }

    @Test
    fun `start cannot be called twice`() {
        val port = PortAllocator.allocateFor(1).first()
        val s = HostBridgeServer(
            host = "127.0.0.1",
            port = port,
            providers = UnimplementedHostServices.all(),
        ).start()
        server = s
        assertThatThrownBy { s.start() }.isInstanceOf(IllegalStateException::class.java)
    }
}
