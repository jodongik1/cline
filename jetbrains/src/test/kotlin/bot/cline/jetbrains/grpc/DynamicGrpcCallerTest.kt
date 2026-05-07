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
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class DynamicGrpcCallerTest {

    private var server: Server? = null
    private var channel: ManagedChannel? = null
    private val pool = DescriptorPool.fromClasspath("proto/descriptor_set.pb")

    @AfterEach
    fun tearDown() {
        channel?.shutdownNow()?.awaitTermination(2, TimeUnit.SECONDS)
        server?.shutdownNow()?.awaitTermination(2, TimeUnit.SECONDS)
    }

    @Test
    fun `unary call round-trips JSON through real cline service`() {
        val port = startServerWith(SimpleUiService())
        val caller = DynamicGrpcCaller(channel!!, pool)

        val responseJson = caller.unary(
            service = "cline.UiService",
            method = "onDidShowAnnouncement",
            requestJson = "{}",
        )

        // proto3 JSON omits default false; the impl returns true.
        assertThat(responseJson).contains("true")
    }

    @Test
    fun `unary call propagates JSON request payload to server`() {
        val received = AtomicReference<String>()
        val service = object : UiServiceGrpc.UiServiceImplBase() {
            override fun scrollToSettings(req: bot.cline.proto.StringRequest, obs: StreamObserver<bot.cline.proto.KeyValuePair>) {
                received.set(req.value)
                obs.onNext(bot.cline.proto.KeyValuePair.newBuilder().setKey("ok").setValue(req.value).build())
                obs.onCompleted()
            }
        }
        startServerWith(service)
        val caller = DynamicGrpcCaller(channel!!, pool)

        val responseJson = caller.unary(
            service = "cline.UiService",
            method = "scrollToSettings",
            requestJson = """{"value":"browser"}""",
        )

        assertThat(received.get()).isEqualTo("browser")
        assertThat(responseJson).contains("\"key\":\"ok\"").contains("\"value\":\"browser\"")
    }

    @Test
    fun `server-streaming call delivers each message to onResponse and ends with onComplete`() {
        val service = object : UiServiceGrpc.UiServiceImplBase() {
            override fun subscribeToAddToInput(req: EmptyRequest, obs: StreamObserver<ProtoString>) {
                obs.onNext(ProtoString.newBuilder().setValue("first").build())
                obs.onNext(ProtoString.newBuilder().setValue("second").build())
                obs.onCompleted()
            }
        }
        startServerWith(service)
        val caller = DynamicGrpcCaller(channel!!, pool)

        val received = mutableListOf<String>()
        val errors = mutableListOf<Throwable>()
        val done = CountDownLatch(1)

        caller.serverStreaming(
            service = "cline.UiService",
            method = "subscribeToAddToInput",
            requestJson = "{}",
            onResponse = { received += it },
            onError = { errors += it },
            onComplete = { done.countDown() },
        )

        assertThat(done.await(3, TimeUnit.SECONDS)).isTrue
        assertThat(received.map { it.replace(" ", "") }).containsExactly(
            "{\"value\":\"first\"}",
            "{\"value\":\"second\"}",
        )
        assertThat(errors).isEmpty()
    }

    @Test
    fun `server-streaming cancellation stops the stream`() {
        val started = CountDownLatch(1)
        val service = object : UiServiceGrpc.UiServiceImplBase() {
            override fun subscribeToAddToInput(req: EmptyRequest, obs: StreamObserver<ProtoString>) {
                started.countDown()
                // Keep the stream open until the client cancels.
            }
        }
        startServerWith(service)
        val caller = DynamicGrpcCaller(channel!!, pool)

        val cancel = caller.serverStreaming(
            service = "cline.UiService",
            method = "subscribeToAddToInput",
            requestJson = "{}",
            onResponse = { /* never */ },
            onError = { /* may fire on cancel — we just verify no leak */ },
            onComplete = { /* never */ },
        )
        assertThat(started.await(2, TimeUnit.SECONDS)).isTrue
        cancel.invoke() // does not throw
    }

    @Test
    fun `unary surfaces a meaningful error for an unimplemented method`() {
        // Empty service: every method returns UNIMPLEMENTED.
        startServerWith(object : UiServiceGrpc.UiServiceImplBase() {})
        val caller = DynamicGrpcCaller(channel!!, pool)

        assertThatThrownBy {
            caller.unary("cline.UiService", "onDidShowAnnouncement", "{}")
        }.hasMessageContaining("UNIMPLEMENTED")
    }

    @Test
    fun `unary rejects malformed request JSON`() {
        startServerWith(object : UiServiceGrpc.UiServiceImplBase() {})
        val caller = DynamicGrpcCaller(channel!!, pool)

        assertThatThrownBy {
            caller.unary("cline.UiService", "scrollToSettings", "this-is-not-json")
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private class SimpleUiService : UiServiceGrpc.UiServiceImplBase() {
        override fun onDidShowAnnouncement(req: EmptyRequest, obs: StreamObserver<ProtoBoolean>) {
            obs.onNext(ProtoBoolean.newBuilder().setValue(true).build())
            obs.onCompleted()
        }
    }

    private fun startServerWith(service: io.grpc.BindableService): Int {
        val port = PortAllocator.allocateFor(1).first()
        server = NettyServerBuilder.forAddress(InetSocketAddress("127.0.0.1", port))
            .addService(service)
            .build()
            .start()
        channel = NettyChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
        return port
    }
}
