package bot.cline.jetbrains.core

import java.net.InetAddress
import java.net.ServerSocket

/**
 * Allocates ephemeral TCP ports on the loopback interface for the cline-core
 * ProtoBus and HostBridge gRPC channels.
 *
 * The OS chooses each port (port 0 → kernel assigns), then we close the socket
 * before returning the number. There is an inherent race window between close
 * and the caller binding the port — callers should bind quickly. For the cline
 * lifecycle (allocate → spawn child within seconds) this is acceptable and
 * matches the pattern used by VS Code's standalone host launcher.
 */
object PortAllocator {

    /** A port pair to hand to cline-core via env vars. */
    data class Allocation(val protoBus: Int, val hostBridge: Int)

    /** Allocate the canonical pair: ProtoBus + HostBridge. */
    fun allocate(): Allocation {
        val (a, b) = allocateFor(2)
        return Allocation(protoBus = a, hostBridge = b)
    }

    /**
     * Allocate [count] distinct loopback ports.
     *
     * Sockets are opened in parallel before any are closed, guaranteeing the
     * returned numbers are unique within this call.
     */
    fun allocateFor(count: Int): List<Int> {
        require(count > 0) { "count must be positive, got $count" }
        val loopback = InetAddress.getLoopbackAddress()
        val sockets = ArrayList<ServerSocket>(count)
        try {
            repeat(count) { sockets += ServerSocket(0, 1, loopback) }
            return sockets.map { it.localPort }
        } finally {
            sockets.forEach { runCatching { it.close() } }
        }
    }
}
