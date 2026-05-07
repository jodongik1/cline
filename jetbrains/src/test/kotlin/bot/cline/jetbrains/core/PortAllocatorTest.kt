package bot.cline.jetbrains.core

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.ServerSocket

class PortAllocatorTest {

    @Test
    fun `allocates two distinct loopback ports`() {
        val allocation = PortAllocator.allocate()

        assertThat(allocation.protoBus).isNotEqualTo(allocation.hostBridge)
        assertThat(allocation.protoBus).isBetween(1024, 65535)
        assertThat(allocation.hostBridge).isBetween(1024, 65535)
    }

    @Test
    fun `allocated ports are bindable on loopback`() {
        val allocation = PortAllocator.allocate()
        val loopback = InetAddress.getLoopbackAddress()

        // Bind succeeds → port is genuinely free at allocation time.
        ServerSocket(allocation.protoBus, 0, loopback).use { /* ok */ }
        ServerSocket(allocation.hostBridge, 0, loopback).use { /* ok */ }
    }

    @Test
    fun `repeated allocations do not collide within the same process`() {
        // Sanity: PortAllocator should not return the same pair twice in a row.
        // This is probabilistic but extremely safe with ephemeral port range.
        val first = PortAllocator.allocate()
        val second = PortAllocator.allocate()

        val firstSet = setOf(first.protoBus, first.hostBridge)
        val secondSet = setOf(second.protoBus, second.hostBridge)

        assertThat(firstSet).isNotEqualTo(secondSet)
    }

    @Test
    fun `allocateFor honors the requested count and returns distinct ports`() {
        val ports = PortAllocator.allocateFor(5)

        assertThat(ports).hasSize(5).doesNotHaveDuplicates()
        ports.forEach { port -> assertThat(port).isBetween(1024, 65535) }
    }

    @Test
    fun `allocateFor rejects non-positive counts`() {
        assertThatThrownBy { PortAllocator.allocateFor(0) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { PortAllocator.allocateFor(-1) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
