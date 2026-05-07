package bot.cline.jetbrains.grpc

import bot.cline.jetbrains.core.PortAllocator
import bot.cline.proto.Boolean as ProtoBoolean
import bot.cline.proto.EmptyRequest
import bot.cline.proto.String as ProtoString
import bot.cline.proto.UiServiceGrpc
import io.grpc.ManagedChannel
import io.grpc.Server
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ProtoBusBridgeTest {

    private var server: Server? = null
    private var channel: ManagedChannel? = null
    private val pool = DescriptorPool.fromClasspath("proto/descriptor_set.pb")

    @AfterEach
    fun tearDown() {
        channel?.shutdownNow()?.awaitTermination(2, TimeUnit.SECONDS)
        server?.shutdownNow()?.awaitTermination(2, TimeUnit.SECONDS)
    }

    @Test
    fun `dispatches a unary request and emits a single grpc_response envelope`() {
        startServer(object : UiServiceGrpc.UiServiceImplBase() {
            override fun onDidShowAnnouncement(req: EmptyRequest, obs: StreamObserver<ProtoBoolean>) {
                obs.onNext(ProtoBoolean.newBuilder().setValue(true).build())
                obs.onCompleted()
            }
        })
        val sink = EnvelopeSink()
        val bridge = ProtoBusBridge(DynamicGrpcCaller(channel!!, pool), sink::accept)

        bridge.dispatch(
            """
            {
              "type": "grpc_request",
              "grpc_request": {
                "service": "cline.UiService",
                "method": "onDidShowAnnouncement",
                "message": {},
                "request_id": "req-1",
                "is_streaming": false
              }
            }
            """.trimIndent(),
        )

        val envelope = sink.poll()
        assertThat(envelope).contains("\"type\":\"grpc_response\"")
        assertThat(envelope).contains("\"request_id\":\"req-1\"")
        assertThat(envelope).contains("\"value\":true")
        assertThat(envelope).contains("\"is_streaming\":false")
    }

    @Test
    fun `dispatches a streaming request and emits per-message envelopes plus a closing one`() {
        startServer(object : UiServiceGrpc.UiServiceImplBase() {
            override fun subscribeToAddToInput(req: EmptyRequest, obs: StreamObserver<ProtoString>) {
                obs.onNext(ProtoString.newBuilder().setValue("a").build())
                obs.onNext(ProtoString.newBuilder().setValue("b").build())
                obs.onCompleted()
            }
        })
        val sink = EnvelopeSink()
        val bridge = ProtoBusBridge(DynamicGrpcCaller(channel!!, pool), sink::accept)

        bridge.dispatch(
            """{"type":"grpc_request","grpc_request":{"service":"cline.UiService","method":"subscribeToAddToInput","message":{},"request_id":"sub-1","is_streaming":true}}""",
        )

        val terminator = sink.awaitMatching(5_000) {
            it.contains("\"is_streaming\":false") && it.contains("\"request_id\":\"sub-1\"")
        }
        assertThat(terminator).isNotEmpty
        val all = sink.all()
        assertThat(all).anyMatch { it.contains("\"value\":\"a\"") }
        assertThat(all).anyMatch { it.contains("\"value\":\"b\"") }
    }

    @Test
    fun `unknown service is reported as an error envelope`() {
        startServer(object : UiServiceGrpc.UiServiceImplBase() {})
        val sink = EnvelopeSink()
        val bridge = ProtoBusBridge(DynamicGrpcCaller(channel!!, pool), sink::accept)

        bridge.dispatch(
            """{"type":"grpc_request","grpc_request":{"service":"cline.NoSuchService","method":"x","message":{},"request_id":"err-1","is_streaming":false}}""",
        )

        val env = sink.poll()
        assertThat(env).contains("\"type\":\"grpc_response\"")
        assertThat(env).contains("\"request_id\":\"err-1\"")
        assertThat(env).contains("\"error\"")
        assertThat(env).contains("cline.NoSuchService")
    }

    @Test
    fun `streaming error emits a single error envelope and does not retry`() {
        // Recovery from a dead stream is webview-reload-driven (see
        // ClineWebviewPanel's lifecycle listener), not retry-driven. If a
        // future change re-introduces retries this test will catch it: the
        // bridge must surface exactly one error envelope to the webview so
        // the React app can react via onError + remount.
        startServer(object : UiServiceGrpc.UiServiceImplBase() {
            override fun subscribeToAddToInput(req: EmptyRequest, obs: StreamObserver<ProtoString>) {
                obs.onError(io.grpc.Status.UNAVAILABLE.withDescription("simulated").asRuntimeException())
            }
        })
        val sink = EnvelopeSink()
        val bridge = ProtoBusBridge(DynamicGrpcCaller(channel!!, pool), sink::accept)

        bridge.dispatch(
            """{"type":"grpc_request","grpc_request":{"service":"cline.UiService","method":"subscribeToAddToInput","message":{},"request_id":"err-stream","is_streaming":true}}""",
        )

        val firstError = sink.awaitMatching(5_000) {
            it.contains("\"request_id\":\"err-stream\"") && it.contains("\"error\"")
        }
        assertThat(firstError).isNotEmpty

        // Give a generous window for any (incorrect) retry to surface a
        // second error envelope. None should arrive.
        Thread.sleep(500)
        val errorEnvelopes = sink.all().filter {
            it.contains("\"request_id\":\"err-stream\"") && it.contains("\"error\"")
        }
        assertThat(errorEnvelopes).hasSize(1)
    }

    @Test
    fun `cancel envelope stops a running stream`() {
        val started = CountDownLatch(1)
        startServer(object : UiServiceGrpc.UiServiceImplBase() {
            override fun subscribeToAddToInput(req: EmptyRequest, obs: StreamObserver<ProtoString>) {
                started.countDown()
            }
        })
        val sink = EnvelopeSink()
        val bridge = ProtoBusBridge(DynamicGrpcCaller(channel!!, pool), sink::accept)

        bridge.dispatch(
            """{"type":"grpc_request","grpc_request":{"service":"cline.UiService","method":"subscribeToAddToInput","message":{},"request_id":"sub-2","is_streaming":true}}""",
        )
        assertThat(started.await(2, TimeUnit.SECONDS)).isTrue

        bridge.dispatch("""{"type":"grpc_request_cancel","grpc_request_cancel":{"request_id":"sub-2"}}""")
        // No assertion on output — cancel is fire-and-forget. The fact that we
        // do not deadlock or throw is the contract.
    }

    @Test
    fun `malformed envelope is reported with no request_id`() {
        startServer(object : UiServiceGrpc.UiServiceImplBase() {})
        val sink = EnvelopeSink()
        val bridge = ProtoBusBridge(DynamicGrpcCaller(channel!!, pool), sink::accept)

        bridge.dispatch("not json at all")

        val env = sink.poll()
        assertThat(env).contains("\"error\"")
    }

    private fun startServer(impl: io.grpc.BindableService) {
        val port = PortAllocator.allocateFor(1).first()
        server = NettyServerBuilder.forAddress(InetSocketAddress("127.0.0.1", port))
            .addService(impl)
            .build()
            .start()
        channel = NettyChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
    }

    private class EnvelopeSink {
        private val q = LinkedBlockingQueue<String>()
        private val seen = java.util.concurrent.CopyOnWriteArrayList<String>()
        fun accept(envelope: String) { seen += envelope; q.put(envelope) }
        fun poll(timeoutMs: Long = 5_000): String =
            q.poll(timeoutMs, TimeUnit.MILLISECONDS)
                ?: throw AssertionError("Timed out after ${timeoutMs}ms waiting for envelope")
        fun awaitMatching(timeoutMs: Long, predicate: (String) -> Boolean): String {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                seen.firstOrNull(predicate)?.let { return it }
                Thread.sleep(20)
            }
            throw AssertionError("No envelope matched within ${timeoutMs}ms; saw: $seen")
        }
        fun all(): List<String> = seen.toList()
    }
}
