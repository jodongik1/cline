package bot.cline.jetbrains.host

import bot.cline.host.proto.DiffServiceGrpc
import bot.cline.host.proto.EnvServiceGrpc
import bot.cline.host.proto.TestingServiceGrpc
import bot.cline.host.proto.WindowServiceGrpc
import bot.cline.host.proto.WorkspaceServiceGrpc
/**
 * M1 stubs that just inherit from each generated `*ImplBase`. Every method
 * returns gRPC `UNIMPLEMENTED` automatically — exactly what we want for the
 * health-check milestone. M3 will replace each provider with an IntelliJ-backed
 * implementation; the wiring through [HostServiceProvider] does not change.
 */
object UnimplementedHostServices {

    val window: HostServiceProvider = HostServiceProvider {
        object : WindowServiceGrpc.WindowServiceImplBase() {}    }
    val diff: HostServiceProvider = HostServiceProvider {
        object : DiffServiceGrpc.DiffServiceImplBase() {}    }
    val workspace: HostServiceProvider = HostServiceProvider {
        object : WorkspaceServiceGrpc.WorkspaceServiceImplBase() {}    }
    val env: HostServiceProvider = HostServiceProvider {
        object : EnvServiceGrpc.EnvServiceImplBase() {}    }
    val testing: HostServiceProvider = HostServiceProvider {
        object : TestingServiceGrpc.TestingServiceImplBase() {}    }

    fun all(): List<HostServiceProvider> = listOf(window, diff, workspace, env, testing)
}
