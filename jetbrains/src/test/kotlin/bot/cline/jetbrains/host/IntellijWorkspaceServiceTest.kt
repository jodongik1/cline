package bot.cline.jetbrains.host

import bot.cline.host.proto.ExecuteCommandInTerminalRequest
import bot.cline.host.proto.GetDiagnosticsRequest
import bot.cline.host.proto.GetWorkspacePathsRequest
import bot.cline.host.proto.OpenClineSidebarPanelRequest
import bot.cline.host.proto.OpenFolderRequest
import bot.cline.host.proto.OpenInFileExplorerPanelRequest
import bot.cline.host.proto.OpenProblemsPanelRequest
import bot.cline.host.proto.OpenTerminalRequest
import bot.cline.host.proto.SaveOpenDocumentIfDirtyRequest
import bot.cline.jetbrains.host.spi.IdeWorkspace
import bot.cline.proto.DiagnosticSeverity as ProtoDiagnosticSeverity
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class IntellijWorkspaceServiceTest {

    @Test
    fun `getWorkspacePaths returns the workspace roots`() {
        val ws = object : FakeIdeWorkspace() {
            override fun workspacePaths() = listOf("/repo/a", "/repo/b")
        }
        val service = IntellijWorkspaceService(ws)
        val response = unary { obs ->
            service.getWorkspacePaths(GetWorkspacePathsRequest.getDefaultInstance(), obs)
        }
        assertThat(response.pathsList).containsExactly("/repo/a", "/repo/b")
    }

    @Test
    fun `getWorkspacePaths returns an empty list when no project is open`() {
        val service = IntellijWorkspaceService(FakeIdeWorkspace())
        val response = unary { obs ->
            service.getWorkspacePaths(GetWorkspacePathsRequest.getDefaultInstance(), obs)
        }
        assertThat(response.pathsList).isEmpty()
    }

    @Test
    fun `saveOpenDocumentIfDirty surfaces save outcome`() {
        val saved = AtomicReference<String>()
        val ws = object : FakeIdeWorkspace() {
            override fun saveIfDirty(path: String): Boolean { saved.set(path); return true }
        }
        val service = IntellijWorkspaceService(ws)
        val response = unary { obs ->
            service.saveOpenDocumentIfDirty(
                SaveOpenDocumentIfDirtyRequest.newBuilder().setFilePath("/repo/a/main.kt").build(),
                obs,
            )
        }
        assertThat(saved.get()).isEqualTo("/repo/a/main.kt")
        assertThat(response.wasSaved).isTrue
    }

    @Test
    fun `saveOpenDocumentIfDirty reports false when nothing was saved`() {
        val ws = object : FakeIdeWorkspace() { override fun saveIfDirty(path: String) = false }
        val service = IntellijWorkspaceService(ws)
        val response = unary { obs ->
            service.saveOpenDocumentIfDirty(
                SaveOpenDocumentIfDirtyRequest.newBuilder().setFilePath("/x").build(),
                obs,
            )
        }
        assertThat(response.wasSaved).isFalse
    }

    @Test
    fun `openClineSidebarPanel triggers the workspace operation`() {
        val opened = AtomicBoolean(false)
        val ws = object : FakeIdeWorkspace() { override fun openClineSidebarPanel() { opened.set(true) } }
        val service = IntellijWorkspaceService(ws)
        unary { obs ->
            service.openClineSidebarPanel(OpenClineSidebarPanelRequest.getDefaultInstance(), obs)
        }
        assertThat(opened.get()).isTrue
    }

    @Test
    fun `executeCommandInTerminal forwards the command and returns success flag`() {
        val executed = AtomicReference<String>()
        val ws = object : FakeIdeWorkspace() {
            override fun executeInTerminal(command: String): Boolean { executed.set(command); return true }
        }
        val service = IntellijWorkspaceService(ws)
        val response = unary { obs ->
            service.executeCommandInTerminal(
                ExecuteCommandInTerminalRequest.newBuilder().setCommand("echo hi").build(),
                obs,
            )
        }
        assertThat(executed.get()).isEqualTo("echo hi")
        assertThat(response.success).isTrue
    }

    @Test
    fun `getDiagnostics maps SPI shapes to proto and preserves ordering`() {
        val ws = object : FakeIdeWorkspace() {
            override fun getDiagnostics() = listOf(
                IdeWorkspace.FileDiagnostics(
                    filePath = "/repo/a.kt",
                    diagnostics = listOf(
                        IdeWorkspace.Diagnostic(
                            message = "unused",
                            range = IdeWorkspace.DiagnosticRange(
                                start = IdeWorkspace.DiagnosticPosition(2, 4),
                                end = IdeWorkspace.DiagnosticPosition(2, 12),
                            ),
                            severity = IdeWorkspace.DiagnosticSeverity.WARNING,
                            source = "UnusedSymbol",
                        ),
                    ),
                ),
                IdeWorkspace.FileDiagnostics(
                    filePath = "/repo/b.kt",
                    diagnostics = listOf(
                        IdeWorkspace.Diagnostic(
                            message = "boom",
                            range = IdeWorkspace.DiagnosticRange(
                                start = IdeWorkspace.DiagnosticPosition(0, 0),
                                end = IdeWorkspace.DiagnosticPosition(0, 5),
                            ),
                            severity = IdeWorkspace.DiagnosticSeverity.ERROR,
                        ),
                    ),
                ),
            )
        }
        val response = unary<bot.cline.host.proto.GetDiagnosticsResponse> { obs ->
            IntellijWorkspaceService(ws).getDiagnostics(GetDiagnosticsRequest.getDefaultInstance(), obs)
        }
        assertThat(response.fileDiagnosticsList.map { it.filePath }).containsExactly("/repo/a.kt", "/repo/b.kt")
        val firstDiag = response.fileDiagnosticsList[0].diagnosticsList.single()
        assertThat(firstDiag.message).isEqualTo("unused")
        assertThat(firstDiag.severity).isEqualTo(ProtoDiagnosticSeverity.DIAGNOSTIC_WARNING)
        assertThat(firstDiag.source).isEqualTo("UnusedSymbol")
        assertThat(firstDiag.range.start.line).isEqualTo(2)
        assertThat(firstDiag.range.start.character).isEqualTo(4)
    }

    @Test
    fun `openProblemsPanel forwards to workspace`() {
        val opened = AtomicBoolean(false)
        val ws = object : FakeIdeWorkspace() { override fun openProblemsPanel() { opened.set(true) } }
        unary<bot.cline.host.proto.OpenProblemsPanelResponse> { obs ->
            IntellijWorkspaceService(ws).openProblemsPanel(OpenProblemsPanelRequest.getDefaultInstance(), obs)
        }
        assertThat(opened.get()).isTrue
    }

    @Test
    fun `openInFileExplorerPanel forwards path`() {
        val captured = AtomicReference<String>()
        val ws = object : FakeIdeWorkspace() { override fun openInFileExplorerPanel(path: String) { captured.set(path) } }
        unary<bot.cline.host.proto.OpenInFileExplorerPanelResponse> { obs ->
            IntellijWorkspaceService(ws).openInFileExplorerPanel(
                OpenInFileExplorerPanelRequest.newBuilder().setPath("/repo/x.kt").build(),
                obs,
            )
        }
        assertThat(captured.get()).isEqualTo("/repo/x.kt")
    }

    @Test
    fun `openTerminalPanel forwards to workspace`() {
        val opened = AtomicBoolean(false)
        val ws = object : FakeIdeWorkspace() { override fun openTerminalPanel() { opened.set(true) } }
        unary<bot.cline.host.proto.OpenTerminalResponse> { obs ->
            IntellijWorkspaceService(ws).openTerminalPanel(OpenTerminalRequest.getDefaultInstance(), obs)
        }
        assertThat(opened.get()).isTrue
    }

    @Test
    fun `openFolder forwards path and newWindow flag`() {
        val captured = AtomicReference<Pair<String, Boolean>>()
        val ws = object : FakeIdeWorkspace() {
            override fun openFolder(path: String, newWindow: Boolean) {
                captured.set(path to newWindow)
            }
        }
        val response = unary<bot.cline.host.proto.OpenFolderResponse> { obs ->
            IntellijWorkspaceService(ws).openFolder(
                OpenFolderRequest.newBuilder().setPath("/repo").setNewWindow(true).build(),
                obs,
            )
        }
        assertThat(captured.get()).isEqualTo("/repo" to true)
        assertThat(response.success).isTrue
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

    private open class FakeIdeWorkspace : IdeWorkspace {
        override fun workspacePaths(): List<String> = emptyList()
        override fun saveIfDirty(path: String) = false
        override fun openClineSidebarPanel() = Unit
        override fun executeInTerminal(command: String) = false
        // M3 RPCs default to no-op so tests opt in via override.
        override fun getDiagnostics(): List<IdeWorkspace.FileDiagnostics> = emptyList()
        override fun openProblemsPanel() = Unit
        override fun openInFileExplorerPanel(path: String) = Unit
        override fun openTerminalPanel() = Unit
        override fun openFolder(path: String, newWindow: Boolean) = Unit
    }
}
