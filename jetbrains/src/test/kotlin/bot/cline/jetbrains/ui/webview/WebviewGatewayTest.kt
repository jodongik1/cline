package bot.cline.jetbrains.ui.webview

import bot.cline.jetbrains.core.PortAllocator
import bot.cline.jetbrains.grpc.DescriptorPool
import bot.cline.proto.Boolean as ProtoBoolean
import bot.cline.proto.EmptyRequest
import bot.cline.proto.UiServiceGrpc
import io.grpc.Server
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class WebviewGatewayTest {

    private val pool = DescriptorPool.fromClasspath("proto/descriptor_set.pb")
    private val servers = mutableListOf<Server>()
    private var gateway: WebviewGateway? = null

    @AfterEach
    fun tearDown() {
        gateway?.close()
        servers.forEach { runCatching { it.shutdownNow().awaitTermination(2, TimeUnit.SECONDS) } }
        servers.clear()
    }

    @Test
    fun `responds with cline-core-not-running error when port provider returns null`() {
        val sink = LinkedBlockingQueue<String>()
        gateway = WebviewGateway(pool, { null }, sink::put)

        gateway!!.dispatch(
            """{"type":"grpc_request","grpc_request":{"service":"cline.UiService","method":"onDidShowAnnouncement","message":{},"request_id":"r1","is_streaming":false}}""",
        )

        val env = sink.poll(2, TimeUnit.SECONDS)
        assertThat(env).contains("\"error\"").contains("cline-core is not running").contains("\"request_id\":\"r1\"")
    }

    @Test
    fun `dispatches to a real cline-core ProtoBus on the provided port`() {
        val port = startServerWith(object : UiServiceGrpc.UiServiceImplBase() {
            override fun onDidShowAnnouncement(req: EmptyRequest, obs: StreamObserver<ProtoBoolean>) {
                obs.onNext(ProtoBoolean.newBuilder().setValue(true).build())
                obs.onCompleted()
            }
        })
        val sink = LinkedBlockingQueue<String>()
        gateway = WebviewGateway(pool, { port }, sink::put)

        gateway!!.dispatch(
            """{"type":"grpc_request","grpc_request":{"service":"cline.UiService","method":"onDidShowAnnouncement","message":{},"request_id":"r2","is_streaming":false}}""",
        )

        val env = sink.poll(3, TimeUnit.SECONDS)
        assertThat(env).contains("\"value\":true").contains("\"request_id\":\"r2\"")
    }

    @Test
    fun `rebinds when the ProtoBus port changes`() {
        val firstPort = startServerWith(impl("first"))
        val secondPort = startServerWith(impl("second"))

        val sink = LinkedBlockingQueue<String>()
        val port = java.util.concurrent.atomic.AtomicInteger(firstPort)
        gateway = WebviewGateway(pool, { port.get() }, sink::put)

        gateway!!.dispatch(req("a"))
        assertThat(sink.poll(3, TimeUnit.SECONDS)).contains("\"key\":\"first\"")

        port.set(secondPort)
        gateway!!.dispatch(req("b"))
        assertThat(sink.poll(3, TimeUnit.SECONDS)).contains("\"key\":\"second\"")
    }

    private fun impl(label: String) = object : UiServiceGrpc.UiServiceImplBase() {
        override fun scrollToSettings(
            request: bot.cline.proto.StringRequest,
            obs: StreamObserver<bot.cline.proto.KeyValuePair>,
        ) {
            obs.onNext(bot.cline.proto.KeyValuePair.newBuilder().setKey(label).setValue(request.value).build())
            obs.onCompleted()
        }
    }

    private fun req(rid: String) =
        """{"type":"grpc_request","grpc_request":{"service":"cline.UiService","method":"scrollToSettings","message":{"value":"x"},"request_id":"$rid","is_streaming":false}}"""

    private fun startServerWith(impl: io.grpc.BindableService): Int {
        val port = PortAllocator.allocateFor(1).first()
        val s = NettyServerBuilder.forAddress(InetSocketAddress("127.0.0.1", port))
            .addService(impl).build().start()
        servers += s
        return port
    }
}
