package bot.cline.jetbrains.grpc

import com.google.protobuf.DynamicMessage
import com.google.protobuf.InvalidProtocolBufferException
import com.google.protobuf.util.JsonFormat
import io.grpc.CallOptions
import io.grpc.Channel
import io.grpc.ClientCall
import io.grpc.ClientInterceptors
import io.grpc.Metadata
import io.grpc.MethodDescriptor
import io.grpc.Status
import io.grpc.StatusRuntimeException
import io.grpc.protobuf.ProtoUtils
import io.grpc.stub.ClientCalls
import io.grpc.stub.MetadataUtils
import io.grpc.stub.StreamObserver
import java.util.concurrent.TimeUnit

/**
 * Generic gRPC client that resolves the proto descriptor at call time.
 *
 * Used by [ProtoBusBridge] to forward webview-originated requests to cline-core
 * without static knowledge of the protobuf classes — the same pattern Cline
 * itself uses for its standalone bridge.
 */
class DynamicGrpcCaller(
    private val channel: Channel,
    private val pool: DescriptorPool,
    private val callDeadlineMillis: Long = 30_000,
) {

    private val jsonParser = JsonFormat.parser().ignoringUnknownFields()
    private val jsonPrinter = JsonFormat.printer().includingDefaultValueFields().omittingInsignificantWhitespace()

    /**
     * Blocking unary RPC. Returns the response body as JSON.
     *
     * [requestId] is forwarded to the server as the `request-id` gRPC metadata
     * header so cline-core can correlate it with its [GrpcRequestRegistry] —
     * the same way `src/standalone/protobus-service.ts` reads it via
     * `call.metadata.get("request-id")`. Pass an empty string when there is no
     * webview envelope (e.g. internal calls from tests).
     */
    fun unary(service: String, method: String, requestJson: String, requestId: String = ""): String {
        val info = pool.lookupMethod(service, method)
        require(!info.isClientStreaming && !info.isServerStreaming) {
            "Method ${info.serviceName}/${info.methodName} is not unary"
        }
        val request = decodeRequest(info, requestJson)
        val descriptor = methodDescriptor(info)
        try {
            val response = ClientCalls.blockingUnaryCall(
                attachRequestId(channel, requestId).newCall(descriptor, unaryCallOptions()),
                request,
            )
            return jsonPrinter.print(response)
        } catch (e: StatusRuntimeException) {
            throw RuntimeException("gRPC ${info.serviceName}/${info.methodName} failed: ${e.status.code} ${e.status.description ?: ""}", e)
        }
    }

    /**
     * Server-streaming RPC. Each message arrives via [onResponse]; [onComplete]
     * fires once and only once when the server closes; [onError] fires for
     * non-OK status. Returns a cancel handle.
     *
     * Streams are long-lived by design (state subscriptions, button-click
     * channels, MCP catalog watches…) so we deliberately do NOT apply
     * [callDeadlineMillis] here. Doing so caused every subscription to die
     * after 30s with `DEADLINE_EXCEEDED`, leaving the webview unable to
     * refresh state — e.g. switching API providers wouldn't redraw the form.
     */
    fun serverStreaming(
        service: String,
        method: String,
        requestJson: String,
        onResponse: (String) -> Unit,
        onError: (Throwable) -> Unit,
        onComplete: () -> Unit,
        requestId: String = "",
    ): () -> Unit {
        val info = pool.lookupMethod(service, method)
        require(!info.isClientStreaming && info.isServerStreaming) {
            "Method ${info.serviceName}/${info.methodName} is not server-streaming"
        }
        val request = decodeRequest(info, requestJson)
        val descriptor = methodDescriptor(info)
        val call: ClientCall<DynamicMessage, DynamicMessage> =
            attachRequestId(channel, requestId).newCall(descriptor, streamingCallOptions())

        ClientCalls.asyncServerStreamingCall(call, request, object : StreamObserver<DynamicMessage> {
            override fun onNext(value: DynamicMessage) {
                runCatching { onResponse(jsonPrinter.print(value)) }
                    .onFailure { onError(it) }
            }
            override fun onError(t: Throwable) { onError(t) }
            override fun onCompleted() { onComplete() }
        })

        return { call.cancel("Cancelled by webview", null) }
    }

    private fun decodeRequest(info: DescriptorPool.MethodInfo, json: String): DynamicMessage {
        val builder = DynamicMessage.newBuilder(info.requestType)
        try {
            jsonParser.merge(json, builder)
        } catch (e: InvalidProtocolBufferException) {
            throw IllegalArgumentException("Invalid JSON for ${info.requestType.fullName}: ${e.message}", e)
        }
        return builder.build()
    }

    private fun methodDescriptor(info: DescriptorPool.MethodInfo): MethodDescriptor<DynamicMessage, DynamicMessage> {
        val type = when {
            info.isClientStreaming && info.isServerStreaming -> MethodDescriptor.MethodType.BIDI_STREAMING
            info.isClientStreaming -> MethodDescriptor.MethodType.CLIENT_STREAMING
            info.isServerStreaming -> MethodDescriptor.MethodType.SERVER_STREAMING
            else -> MethodDescriptor.MethodType.UNARY
        }
        val requestProto = DynamicMessage.getDefaultInstance(info.requestType)
        val responseProto = DynamicMessage.getDefaultInstance(info.responseType)
        return MethodDescriptor.newBuilder<DynamicMessage, DynamicMessage>()
            .setType(type)
            .setFullMethodName("${info.serviceName}/${info.methodName}")
            .setRequestMarshaller(ProtoUtils.marshaller(requestProto))
            .setResponseMarshaller(ProtoUtils.marshaller(responseProto))
            .build()
    }

    private fun unaryCallOptions(): CallOptions = CallOptions.DEFAULT
        .withDeadlineAfter(callDeadlineMillis, TimeUnit.MILLISECONDS)

    private fun streamingCallOptions(): CallOptions = CallOptions.DEFAULT

    /**
     * Wrap [channel] so that every call carries the webview's `request_id` as
     * the gRPC `request-id` metadata header. cline-core's standalone ProtoBus
     * server reads this via `call.metadata.get("request-id")` and threads it
     * into handlers as the 4th argument — handlers like `subscribeToState`
     * use it to register cleanup hooks against the global request registry.
     *
     * If [requestId] is blank we fall back to the bare channel: an empty
     * string still attaches but adds noise to logs, so prefer the no-op path.
     */
    private fun attachRequestId(channel: Channel, requestId: String): Channel {
        if (requestId.isEmpty()) return channel
        val metadata = Metadata().apply {
            put(Metadata.Key.of("request-id", Metadata.ASCII_STRING_MARSHALLER), requestId)
        }
        return ClientInterceptors.intercept(
            channel,
            MetadataUtils.newAttachHeadersInterceptor(metadata),
        )
    }
}
