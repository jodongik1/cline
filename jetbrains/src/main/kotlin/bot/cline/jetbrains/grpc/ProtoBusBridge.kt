package bot.cline.jetbrains.grpc

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Translates the webview's `grpc_request` / `grpc_request_cancel` JSON envelopes
 * into [DynamicGrpcCaller] invocations and emits matching `grpc_response`
 * envelopes back through [emit].
 *
 * The envelope shape mirrors `webview-ui/src/services/grpc-client-base.ts`:
 *
 * ```jsonc
 * // Webview → host
 * { "type": "grpc_request",
 *   "grpc_request": { "service": ..., "method": ..., "message": {...},
 *                     "request_id": "uuid", "is_streaming": false } }
 *
 * // Host → webview (one for unary, many for streaming, last has is_streaming=false)
 * { "type": "grpc_response",
 *   "grpc_response": { "request_id": "uuid", "message": {...},
 *                      "error": "string?", "is_streaming": bool } }
 * ```
 *
 * The bridge owns a small thread pool — gRPC blocking calls cannot run on the
 * EDT, and JBCefJSQuery hands us the envelope on the IO thread anyway.
 */
class ProtoBusBridge(
    private val caller: DynamicGrpcCaller,
    private val emit: (String) -> Unit,
    private val executor: java.util.concurrent.Executor =
        Executors.newCachedThreadPool { r ->
            Thread(r, "cline-protobus-bridge").apply { isDaemon = true }
        },
) {

    private val activeStreams = ConcurrentHashMap<String, () -> Unit>()

    /** Entry point for envelopes arriving from the webview. */
    fun dispatch(envelopeJson: String) {
        val parsed = runCatching { JsonParser.parseString(envelopeJson).asJsonObject }.getOrNull()
        if (parsed == null) {
            emit(errorEnvelope(requestId = "", message = "Malformed envelope JSON"))
            return
        }
        when (parsed["type"]?.asString) {
            "grpc_request" -> handleRequest(parsed.getAsJsonObject("grpc_request"))
            "grpc_request_cancel" -> handleCancel(parsed.getAsJsonObject("grpc_request_cancel"))
            else -> emit(errorEnvelope(requestId = "", message = "Unknown envelope type"))
        }
    }

    private fun handleRequest(req: JsonObject) {
        val service = req["service"]?.asString ?: return emit(errorEnvelope("", "Missing service"))
        val method = req["method"]?.asString ?: return emit(errorEnvelope("", "Missing method"))
        val requestId = req["request_id"]?.asString ?: return emit(errorEnvelope("", "Missing request_id"))
        val streaming = req["is_streaming"]?.asBoolean == true
        val message = req["message"]?.toString() ?: "{}"

        executor.execute {
            try {
                if (streaming) runStreaming(service, method, requestId, message)
                else runUnary(service, method, requestId, message)
            } catch (t: Throwable) {
                emit(errorEnvelope(requestId, t.message ?: t.javaClass.simpleName))
            }
        }
    }

    private fun runUnary(service: String, method: String, requestId: String, message: String) {
        val responseJson = caller.unary(service, method, message, requestId)
        emit(responseEnvelope(requestId = requestId, messageJson = responseJson, isStreaming = false))
    }

    private fun runStreaming(service: String, method: String, requestId: String, message: String) {
        // No retry/backoff here. Recovery from cline-core restarts is handled
        // by [ClineWebviewPanel] reloading the JCEF browser on orchestrator
        // RUNNING transitions, which makes the React app remount and re-issue
        // every subscription with fresh request_ids — same path VSCode takes
        // when its webview reloads. Errors flow straight through to the
        // webview's onError callback as a single envelope.
        val cancel = caller.serverStreaming(
            service = service,
            method = method,
            requestJson = message,
            onResponse = { msgJson ->
                emit(responseEnvelope(requestId = requestId, messageJson = msgJson, isStreaming = true))
            },
            onError = { t ->
                activeStreams.remove(requestId)
                emit(errorEnvelope(requestId, t.message ?: t.javaClass.simpleName))
            },
            onComplete = {
                activeStreams.remove(requestId)
                emit(closingEnvelope(requestId))
            },
            requestId = requestId,
        )
        activeStreams[requestId] = cancel
    }

    private fun handleCancel(req: JsonObject) {
        val requestId = req["request_id"]?.asString ?: return
        activeStreams.remove(requestId)?.invoke()
    }

    // -- Envelope builders -----------------------------------------------------

    private fun responseEnvelope(requestId: String, messageJson: String, isStreaming: Boolean): String =
        """{"type":"grpc_response","grpc_response":{"request_id":${q(requestId)},"message":$messageJson,"is_streaming":$isStreaming}}"""

    private fun errorEnvelope(requestId: String, message: String): String =
        """{"type":"grpc_response","grpc_response":{"request_id":${q(requestId)},"error":${q(message)},"is_streaming":false}}"""

    private fun closingEnvelope(requestId: String): String =
        """{"type":"grpc_response","grpc_response":{"request_id":${q(requestId)},"is_streaming":false}}"""

    private fun q(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        for (c in s) when (c) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (c.code < 0x20) sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
        }
        return sb.append('"').toString()
    }
}
