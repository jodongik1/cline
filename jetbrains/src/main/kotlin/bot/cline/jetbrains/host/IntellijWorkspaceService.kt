package bot.cline.jetbrains.host

import bot.cline.host.proto.ExecuteCommandInTerminalRequest
import bot.cline.host.proto.ExecuteCommandInTerminalResponse
import bot.cline.host.proto.GetDiagnosticsRequest
import bot.cline.host.proto.GetDiagnosticsResponse
import bot.cline.host.proto.GetWorkspacePathsRequest
import bot.cline.host.proto.GetWorkspacePathsResponse
import bot.cline.host.proto.OpenClineSidebarPanelRequest
import bot.cline.host.proto.OpenClineSidebarPanelResponse
import bot.cline.host.proto.OpenFolderRequest
import bot.cline.host.proto.OpenFolderResponse
import bot.cline.host.proto.OpenInFileExplorerPanelRequest
import bot.cline.host.proto.OpenInFileExplorerPanelResponse
import bot.cline.host.proto.OpenProblemsPanelRequest
import bot.cline.host.proto.OpenProblemsPanelResponse
import bot.cline.host.proto.OpenTerminalRequest
import bot.cline.host.proto.OpenTerminalResponse
import bot.cline.host.proto.SaveOpenDocumentIfDirtyRequest
import bot.cline.host.proto.SaveOpenDocumentIfDirtyResponse
import bot.cline.host.proto.WorkspaceServiceGrpc
import bot.cline.jetbrains.host.spi.IdeWorkspace
import bot.cline.proto.Diagnostic as ProtoDiagnostic
import bot.cline.proto.DiagnosticPosition as ProtoDiagnosticPosition
import bot.cline.proto.DiagnosticRange as ProtoDiagnosticRange
import bot.cline.proto.DiagnosticSeverity as ProtoDiagnosticSeverity
import bot.cline.proto.FileDiagnostics as ProtoFileDiagnostics
import io.grpc.stub.StreamObserver

class IntellijWorkspaceService(private val workspace: IdeWorkspace) :
    WorkspaceServiceGrpc.WorkspaceServiceImplBase() {

    override fun getWorkspacePaths(req: GetWorkspacePathsRequest, obs: StreamObserver<GetWorkspacePathsResponse>) {
        val builder = GetWorkspacePathsResponse.newBuilder().addAllPaths(workspace.workspacePaths())
        if (req.hasId()) builder.id = req.id
        obs.respondWith(builder.build())
    }

    override fun saveOpenDocumentIfDirty(req: SaveOpenDocumentIfDirtyRequest, obs: StreamObserver<SaveOpenDocumentIfDirtyResponse>) {
        val saved = if (req.hasFilePath()) workspace.saveIfDirty(req.filePath) else false
        obs.respondWith(SaveOpenDocumentIfDirtyResponse.newBuilder().setWasSaved(saved).build())
    }

    override fun openClineSidebarPanel(req: OpenClineSidebarPanelRequest, obs: StreamObserver<OpenClineSidebarPanelResponse>) {
        workspace.openClineSidebarPanel()
        obs.respondWith(OpenClineSidebarPanelResponse.getDefaultInstance())
    }

    override fun executeCommandInTerminal(req: ExecuteCommandInTerminalRequest, obs: StreamObserver<ExecuteCommandInTerminalResponse>) {
        val ok = workspace.executeInTerminal(req.command)
        obs.respondWith(ExecuteCommandInTerminalResponse.newBuilder().setSuccess(ok).build())
    }

    override fun getDiagnostics(req: GetDiagnosticsRequest, obs: StreamObserver<GetDiagnosticsResponse>) {
        val builder = GetDiagnosticsResponse.newBuilder()
        for (entry in workspace.getDiagnostics()) {
            builder.addFileDiagnostics(entry.toProto())
        }
        obs.respondWith(builder.build())
    }

    override fun openProblemsPanel(req: OpenProblemsPanelRequest, obs: StreamObserver<OpenProblemsPanelResponse>) {
        workspace.openProblemsPanel()
        obs.respondWith(OpenProblemsPanelResponse.getDefaultInstance())
    }

    override fun openInFileExplorerPanel(req: OpenInFileExplorerPanelRequest, obs: StreamObserver<OpenInFileExplorerPanelResponse>) {
        workspace.openInFileExplorerPanel(req.path)
        obs.respondWith(OpenInFileExplorerPanelResponse.getDefaultInstance())
    }

    override fun openTerminalPanel(req: OpenTerminalRequest, obs: StreamObserver<OpenTerminalResponse>) {
        workspace.openTerminalPanel()
        obs.respondWith(OpenTerminalResponse.getDefaultInstance())
    }

    override fun openFolder(req: OpenFolderRequest, obs: StreamObserver<OpenFolderResponse>) {
        workspace.openFolder(req.path, req.newWindow)
        obs.respondWith(OpenFolderResponse.newBuilder().setSuccess(true).build())
    }

    private fun IdeWorkspace.FileDiagnostics.toProto(): ProtoFileDiagnostics =
        ProtoFileDiagnostics.newBuilder()
            .setFilePath(filePath)
            .addAllDiagnostics(diagnostics.map { it.toProto() })
            .build()

    private fun IdeWorkspace.Diagnostic.toProto(): ProtoDiagnostic =
        ProtoDiagnostic.newBuilder()
            .setMessage(message)
            .setRange(range.toProto())
            .setSeverity(severity.toProto())
            .also { source?.let(it::setSource) }
            .build()

    private fun IdeWorkspace.DiagnosticRange.toProto(): ProtoDiagnosticRange =
        ProtoDiagnosticRange.newBuilder()
            .setStart(start.toProto())
            .setEnd(end.toProto())
            .build()

    private fun IdeWorkspace.DiagnosticPosition.toProto(): ProtoDiagnosticPosition =
        ProtoDiagnosticPosition.newBuilder().setLine(line).setCharacter(character).build()

    private fun IdeWorkspace.DiagnosticSeverity.toProto(): ProtoDiagnosticSeverity = when (this) {
        IdeWorkspace.DiagnosticSeverity.ERROR -> ProtoDiagnosticSeverity.DIAGNOSTIC_ERROR
        IdeWorkspace.DiagnosticSeverity.WARNING -> ProtoDiagnosticSeverity.DIAGNOSTIC_WARNING
        IdeWorkspace.DiagnosticSeverity.INFORMATION -> ProtoDiagnosticSeverity.DIAGNOSTIC_INFORMATION
        IdeWorkspace.DiagnosticSeverity.HINT -> ProtoDiagnosticSeverity.DIAGNOSTIC_HINT
    }
}
