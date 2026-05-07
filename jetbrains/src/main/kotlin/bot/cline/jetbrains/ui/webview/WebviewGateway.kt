package bot.cline.jetbrains.ui.webview

import bot.cline.jetbrains.grpc.DescriptorPool
import bot.cline.jetbrains.grpc.DynamicGrpcCaller
import bot.cline.jetbrains.grpc.ProtoBusBridge
import com.google.gson.JsonParser
import io.grpc.ManagedChannel
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Wires a single webview instance to cline-core's ProtoBus.
 *
 * - Resolves the current ProtoBus port lazily so we can survive cline-core
 *   restarts (`PortAllocator` hands out a fresh pair each time).
 * - Holds one [ManagedChannel] per port and rebuilds it when the port changes.
 * - Delegates envelope handling to [ProtoBusBridge].
 *
 * `sendToWebview` is invoked from a worker thread; pass a callback that
 * marshals onto the EDT or the JCEF dispatch thread as appropriate.
 */
class WebviewGateway(
    private val pool: DescriptorPool,
    private val protoBusPortProvider: () -> Int?,
    private val sendToWebview: (String) -> Unit,
) : AutoCloseable {

    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "cline-webview-gateway").apply { isDaemon = true }
    }

    @Volatile private var binding: Binding? = null

    fun dispatch(envelope: String) {
        val port = protoBusPortProvider()
        if (port == null) {
            sendToWebview(coreNotRunningEnvelope(envelope))
            return
        }
        ensureBinding(port).bridge.dispatch(envelope)
    }

    @Synchronized
    private fun ensureBinding(port: Int): Binding {
        val current = binding
        if (current != null && current.port == port) return current
        current?.channel?.shutdown()
        val channel = NettyChannelBuilder.forAddress("127.0.0.1", port).usePlaintext().build()
        val caller = DynamicGrpcCaller(channel, pool)
        val bridge = ProtoBusBridge(caller, sendToWebview, executor)
        return Binding(port, channel, bridge).also { binding = it }
    }

    override fun close() {
        binding?.channel?.shutdown()?.awaitTermination(2, TimeUnit.SECONDS)
        binding = null
        executor.shutdownNow()
    }

    private data class Binding(val port: Int, val channel: ManagedChannel, val bridge: ProtoBusBridge)

    private fun coreNotRunningEnvelope(envelope: String): String {
        val requestId = runCatching {
            val root = JsonParser.parseString(envelope).asJsonObject
            (root["grpc_request"]?.asJsonObject ?: root["grpc_request_cancel"]?.asJsonObject)
                ?.get("request_id")?.asString.orEmpty()
        }.getOrDefault("")
        return """{"type":"grpc_response","grpc_response":{"request_id":"$requestId","error":"cline-core is not running","is_streaming":false}}"""
    }
}
