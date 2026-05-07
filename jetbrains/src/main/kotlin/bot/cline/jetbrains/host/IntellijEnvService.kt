package bot.cline.jetbrains.host

import bot.cline.host.proto.EnvServiceGrpc
import bot.cline.host.proto.GetHostVersionResponse
import bot.cline.host.proto.GetTelemetrySettingsResponse
import bot.cline.host.proto.Setting as ProtoSetting
import bot.cline.host.proto.TelemetrySettingsEvent
import bot.cline.jetbrains.host.spi.IdeEnvironment
import bot.cline.jetbrains.host.spi.IdeEnvironment.TelemetrySetting
import bot.cline.proto.Empty
import bot.cline.proto.EmptyRequest
import bot.cline.proto.String as ProtoString
import bot.cline.proto.StringRequest
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver

class IntellijEnvService(private val env: IdeEnvironment) : EnvServiceGrpc.EnvServiceImplBase() {

    override fun getHostVersion(req: EmptyRequest, obs: StreamObserver<GetHostVersionResponse>) {
        val v = env.hostVersion()
        val builder = GetHostVersionResponse.newBuilder()
            .setPlatform(v.platform)
            .setVersion(v.version)
            .setClineType(v.clineType)
            .setClineVersion(v.clineVersion)
        v.remoteName?.let(builder::setRemoteName)
        obs.respondWith(builder.build())
    }

    override fun clipboardWriteText(req: StringRequest, obs: StreamObserver<Empty>) {
        env.clipboardWriteText(req.value)
        obs.respondWith(Empty.getDefaultInstance())
    }

    override fun clipboardReadText(req: EmptyRequest, obs: StreamObserver<ProtoString>) {
        obs.respondWith(ProtoString.newBuilder().setValue(env.clipboardReadText()).build())
    }

    override fun openExternal(req: StringRequest, obs: StreamObserver<Empty>) {
        env.openExternal(req.value)
        obs.respondWith(Empty.getDefaultInstance())
    }

    override fun getIdeRedirectUri(req: EmptyRequest, obs: StreamObserver<ProtoString>) {
        obs.respondWith(ProtoString.newBuilder().setValue(env.ideRedirectUri()).build())
    }

    override fun shutdown(req: EmptyRequest, obs: StreamObserver<Empty>) {
        // No-op, matching VSCode. Standalone cline-core uses this to ask
        // its host bridge process to exit; for an IDE-embedded host the
        // lifecycle is owned by the IDE itself, so we just ack.
        obs.respondWith(Empty.getDefaultInstance())
    }

    override fun debugLog(req: StringRequest, obs: StreamObserver<Empty>) {
        env.debugLog(req.value)
        obs.respondWith(Empty.getDefaultInstance())
    }

    override fun getTelemetrySettings(req: EmptyRequest, obs: StreamObserver<GetTelemetrySettingsResponse>) {
        obs.respondWith(
            GetTelemetrySettingsResponse.newBuilder()
                .setIsEnabled(env.telemetrySetting().toProto())
                .build(),
        )
    }

    override fun subscribeToTelemetrySettings(req: EmptyRequest, obs: StreamObserver<TelemetrySettingsEvent>) {
        val cancel = env.observeTelemetrySetting { setting ->
            obs.onNext(TelemetrySettingsEvent.newBuilder().setIsEnabled(setting.toProto()).build())
        }
        // Tear down the subscription if the gRPC call gets cancelled.
        if (obs is ServerCallStreamObserver<*>) {
            obs.setOnCancelHandler { cancel() }
        }
    }

    private fun TelemetrySetting.toProto(): ProtoSetting = when (this) {
        TelemetrySetting.UNSUPPORTED -> ProtoSetting.UNSUPPORTED
        TelemetrySetting.ENABLED -> ProtoSetting.ENABLED
        TelemetrySetting.DISABLED -> ProtoSetting.DISABLED
    }
}
