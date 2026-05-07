package bot.cline.jetbrains.grpc

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class DescriptorPoolTest {

    private val pool = DescriptorPool.fromClasspath("proto/descriptor_set.pb")

    @Test
    fun `looks up known cline service methods`() {
        val info = pool.lookupMethod("cline.UiService", "scrollToSettings")

        assertThat(info.serviceName).isEqualTo("cline.UiService")
        assertThat(info.methodName).isEqualTo("scrollToSettings")
        assertThat(info.requestType.fullName).isEqualTo("cline.StringRequest")
        assertThat(info.responseType.fullName).isEqualTo("cline.KeyValuePair")
        assertThat(info.isClientStreaming).isFalse
        assertThat(info.isServerStreaming).isFalse
    }

    @Test
    fun `flags server-streaming methods`() {
        val info = pool.lookupMethod("cline.UiService", "subscribeToAddToInput")

        assertThat(info.isServerStreaming).isTrue
        assertThat(info.responseType.fullName).isEqualTo("cline.String")
    }

    @Test
    fun `host services are loaded too`() {
        val info = pool.lookupMethod("host.WindowService", "showMessage")
        assertThat(info.requestType.fullName).isEqualTo("host.ShowMessageRequest")
        assertThat(info.responseType.fullName).isEqualTo("host.SelectedResponse")
    }

    @Test
    fun `unknown service throws`() {
        assertThatThrownBy { pool.lookupMethod("cline.NoSuchService", "x") }
            .isInstanceOf(NoSuchElementException::class.java)
            .hasMessageContaining("cline.NoSuchService")
    }

    @Test
    fun `unknown method throws`() {
        assertThatThrownBy { pool.lookupMethod("cline.UiService", "noSuchMethod") }
            .isInstanceOf(NoSuchElementException::class.java)
            .hasMessageContaining("noSuchMethod")
    }

    @Test
    fun `descriptor pool reports the loaded services`() {
        val names = pool.serviceNames()
        assertThat(names).contains("cline.UiService", "cline.StateService", "host.WindowService")
        assertThat(names).doesNotContain("cline.NoSuchService")
    }
}
