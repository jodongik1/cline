package bot.cline.jetbrains.host

import bot.cline.host.proto.Setting as ProtoSetting
import bot.cline.host.proto.TelemetrySettingsEvent
import bot.cline.jetbrains.host.spi.IdeEnvironment
import bot.cline.jetbrains.host.spi.IdeEnvironment.TelemetrySetting
import bot.cline.proto.EmptyRequest
import bot.cline.proto.StringRequest
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicReference

class IntellijEnvServiceTest {

    @Test
    fun `getHostVersion returns the platform metadata`() {
        val env = object : FakeIdeEnvironment() {
            override fun hostVersion() = IdeEnvironment.HostVersion(
                platform = "IntelliJ IDEA Community",
                version = "2024.2.4",
                clineType = "Cline for JetBrains",
                clineVersion = "0.0.1",
                remoteName = null,
            )
        }
        val service = IntellijEnvService(env)
        val response = unary { obs -> service.getHostVersion(EmptyRequest.getDefaultInstance(), obs) }
        assertThat(response.platform).isEqualTo("IntelliJ IDEA Community")
        assertThat(response.version).isEqualTo("2024.2.4")
        assertThat(response.clineType).isEqualTo("Cline for JetBrains")
        assertThat(response.clineVersion).isEqualTo("0.0.1")
        assertThat(response.hasRemoteName()).isFalse
    }

    @Test
    fun `clipboardWriteText and clipboardReadText round-trip`() {
        val sink = AtomicReference<String>("")
        val env = object : FakeIdeEnvironment() {
            override fun clipboardWriteText(text: String) { sink.set(text) }
            override fun clipboardReadText() = sink.get()
        }
        val service = IntellijEnvService(env)
        unary { obs ->
            service.clipboardWriteText(StringRequest.newBuilder().setValue("hello").build(), obs)
        }
        val read = unary { obs ->
            service.clipboardReadText(EmptyRequest.getDefaultInstance(), obs)
        }
        assertThat(read.value).isEqualTo("hello")
    }

    @Test
    fun `openExternal forwards URL`() {
        val captured = AtomicReference<String>()
        val env = object : FakeIdeEnvironment() {
            override fun openExternal(url: String): Boolean { captured.set(url); return true }
        }
        val service = IntellijEnvService(env)
        unary { obs -> service.openExternal(StringRequest.newBuilder().setValue("https://cline.bot").build(), obs) }
        assertThat(captured.get()).isEqualTo("https://cline.bot")
    }

    @Test
    fun `debugLog forwards the message`() {
        val captured = AtomicReference<String>()
        val env = object : FakeIdeEnvironment() {
            override fun debugLog(message: String) { captured.set(message) }
        }
        val service = IntellijEnvService(env)
        unary { obs -> service.debugLog(StringRequest.newBuilder().setValue("trace").build(), obs) }
        assertThat(captured.get()).isEqualTo("trace")
    }

    @Test
    fun `getTelemetrySettings reports current setting`() {
        val env = object : FakeIdeEnvironment() {
            override fun telemetrySetting() = TelemetrySetting.ENABLED
        }
        val service = IntellijEnvService(env)
        val response = unary { obs -> service.getTelemetrySettings(EmptyRequest.getDefaultInstance(), obs) }
        assertThat(response.isEnabled).isEqualTo(ProtoSetting.ENABLED)
    }

    @Test
    fun `subscribeToTelemetrySettings emits the initial value plus updates`() {
        var emitter: ((TelemetrySetting) -> Unit)? = null
        val env = object : FakeIdeEnvironment() {
            override fun observeTelemetrySetting(onChange: (TelemetrySetting) -> Unit): () -> Unit {
                emitter = onChange
                return { emitter = null }
            }
        }
        val service = IntellijEnvService(env)
        val received = mutableListOf<ProtoSetting>()
        var completed = false
        val obs = object : StreamObserver<TelemetrySettingsEvent> {
            override fun onNext(value: TelemetrySettingsEvent) { received += value.isEnabled }
            override fun onError(t: Throwable) { throw t }
            override fun onCompleted() { completed = true }
        }
        service.subscribeToTelemetrySettings(EmptyRequest.getDefaultInstance(), obs)

        emitter!!.invoke(TelemetrySetting.ENABLED)
        emitter!!.invoke(TelemetrySetting.DISABLED)

        assertThat(received).containsExactly(ProtoSetting.ENABLED, ProtoSetting.DISABLED)
        assertThat(completed).isFalse
    }

    @Test
    fun `getIdeRedirectUri returns the configured deep-link URI`() {
        val env = object : FakeIdeEnvironment() { override fun ideRedirectUri() = "vscode://example" }
        val response = unary { obs ->
            IntellijEnvService(env).getIdeRedirectUri(EmptyRequest.getDefaultInstance(), obs)
        }
        assertThat(response.value).isEqualTo("vscode://example")
    }

    @Test
    fun `getIdeRedirectUri default is empty so cline-core falls back to HTTP loopback`() {
        // FakeIdeEnvironment uses the interface default, which is "" — that
        // tells cline-core to start an AuthHandler on a loopback port. Any
        // change to that contract should fail this test.
        val response = unary { obs ->
            IntellijEnvService(FakeIdeEnvironment()).getIdeRedirectUri(EmptyRequest.getDefaultInstance(), obs)
        }
        assertThat(response.value).isEmpty()
    }

    @Test
    fun `shutdown is a no-op that still responds successfully`() {
        // The IDE owns its own lifecycle; shutdown is a contract from
        // standalone cline-core that simply needs an Empty back.
        val response = unary<bot.cline.proto.Empty> { obs ->
            IntellijEnvService(FakeIdeEnvironment()).shutdown(EmptyRequest.getDefaultInstance(), obs)
        }
        assertThat(response).isNotNull
    }

    private fun <T> unary(call: (StreamObserver<T>) -> Unit): T {
        val ref = AtomicReference<T>()
        call(object : StreamObserver<T> {
            override fun onNext(value: T) { ref.set(value) }
            override fun onError(t: Throwable) { throw t }
            override fun onCompleted() {}
        })
        return ref.get() ?: error("No response observed")
    }

    private open class FakeIdeEnvironment : IdeEnvironment {
        override fun hostVersion() = IdeEnvironment.HostVersion("Fake", "0", clineVersion = "0")
        override fun clipboardWriteText(text: String) = Unit
        override fun clipboardReadText() = ""
        override fun openExternal(url: String) = false
        override fun debugLog(message: String) = Unit
        override fun telemetrySetting() = TelemetrySetting.UNSUPPORTED
        override fun observeTelemetrySetting(onChange: (TelemetrySetting) -> Unit): () -> Unit = { /* no-op */ }
    }
}
