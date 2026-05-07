package bot.cline.jetbrains.host

import bot.cline.host.proto.TestingServiceGrpc
import bot.cline.jetbrains.host.intellij.IntellijIdeDiffEditor
import bot.cline.jetbrains.host.intellij.IntellijIdeEnvironment
import bot.cline.jetbrains.host.intellij.IntellijIdeWindow
import bot.cline.jetbrains.host.intellij.IntellijIdeWorkspace
import bot.cline.jetbrains.host.spi.IdeDiffEditor
import bot.cline.jetbrains.host.spi.IdeEnvironment
import bot.cline.jetbrains.host.spi.IdeWindow
import bot.cline.jetbrains.host.spi.IdeWorkspace
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager

/**
 * Production [HostServiceProvider] set. Testing remains a stub — it is only
 * used by the e2e harness, not by the agent runtime.
 */
object IntellijHostServices {

    /**
     * @param projectProvider how to resolve "the current project". Defaults to
     *        the most recently focused open project. Tests can inject any
     *        callback (including one that returns a fake project).
     * @param pluginVersion plugin version surfaced via `getHostVersion`.
     */
    fun providers(
        pluginVersion: String,
        projectProvider: () -> Project? = { ProjectManager.getInstance().openProjects.firstOrNull() },
        ideWindow: IdeWindow = IntellijIdeWindow(projectProvider),
        ideWorkspace: IdeWorkspace = IntellijIdeWorkspace(projectProvider),
        ideEnvironment: IdeEnvironment = IntellijIdeEnvironment(pluginVersion),
        ideDiffEditor: IdeDiffEditor = IntellijIdeDiffEditor(projectProvider),
    ): List<HostServiceProvider> = listOf(
        HostServiceProvider { IntellijWindowService(ideWindow) },
        HostServiceProvider { IntellijWorkspaceService(ideWorkspace) },
        HostServiceProvider { IntellijEnvService(ideEnvironment) },
        HostServiceProvider { IntellijDiffService(ideDiffEditor) },
        HostServiceProvider { object : TestingServiceGrpc.TestingServiceImplBase() {} },
    )
}
