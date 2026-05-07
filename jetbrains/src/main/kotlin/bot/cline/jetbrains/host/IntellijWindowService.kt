package bot.cline.jetbrains.host

import bot.cline.host.proto.GetActiveEditorRequest
import bot.cline.host.proto.GetActiveEditorResponse
import bot.cline.host.proto.GetOpenTabsRequest
import bot.cline.host.proto.GetOpenTabsResponse
import bot.cline.host.proto.GetVisibleTabsRequest
import bot.cline.host.proto.GetVisibleTabsResponse
import bot.cline.host.proto.OpenFileRequest
import bot.cline.host.proto.OpenFileResponse
import bot.cline.host.proto.OpenSettingsRequest
import bot.cline.host.proto.OpenSettingsResponse
import bot.cline.host.proto.SelectedResources
import bot.cline.host.proto.SelectedResponse
import bot.cline.host.proto.ShowInputBoxRequest
import bot.cline.host.proto.ShowInputBoxResponse
import bot.cline.host.proto.ShowMessageRequest
import bot.cline.host.proto.ShowMessageType
import bot.cline.host.proto.ShowOpenDialogueRequest
import bot.cline.host.proto.ShowSaveDialogRequest
import bot.cline.host.proto.ShowSaveDialogResponse
import bot.cline.host.proto.ShowTextDocumentRequest
import bot.cline.host.proto.TextEditorInfo
import bot.cline.host.proto.WindowServiceGrpc
import bot.cline.jetbrains.host.spi.IdeWindow
import io.grpc.stub.StreamObserver

/**
 * Translates `host.WindowService` RPCs to operations on [IdeWindow]. Methods
 * not implemented here keep the default `UNIMPLEMENTED` behaviour from
 * [WindowServiceGrpc.WindowServiceImplBase].
 */
class IntellijWindowService(private val window: IdeWindow) : WindowServiceGrpc.WindowServiceImplBase() {

    override fun showMessage(req: ShowMessageRequest, obs: StreamObserver<SelectedResponse>) {
        val type = req.type.toIdeType()
        val opts = if (req.hasOptions()) req.options else null
        val items = opts?.itemsList.orEmpty()
        val modal = opts?.modal ?: false
        val detail = opts?.takeIf { it.hasDetail() }?.detail

        val selected = window.showMessage(type, req.message, items, modal, detail)
        val builder = SelectedResponse.newBuilder()
        if (selected != null) builder.selectedOption = selected
        obs.respondWith(builder.build())
    }

    override fun showInputBox(req: ShowInputBoxRequest, obs: StreamObserver<ShowInputBoxResponse>) {
        val response = window.showInputBox(
            title = req.title,
            prompt = if (req.hasPrompt()) req.prompt else null,
            defaultValue = if (req.hasValue()) req.value else null,
        )
        val builder = ShowInputBoxResponse.newBuilder()
        if (response != null) builder.response = response
        obs.respondWith(builder.build())
    }

    override fun openFile(req: OpenFileRequest, obs: StreamObserver<OpenFileResponse>) {
        window.openFile(req.filePath)
        obs.respondWith(OpenFileResponse.getDefaultInstance())
    }

    override fun showTextDocument(req: ShowTextDocumentRequest, obs: StreamObserver<TextEditorInfo>) {
        val opts = if (req.hasOptions()) req.options else null
        val opened = window.openFile(
            path = req.path,
            preview = opts?.preview ?: false,
            preserveFocus = opts?.preserveFocus ?: false,
        )
        obs.respondWith(
            TextEditorInfo.newBuilder()
                .setDocumentPath(req.path)
                .setIsActive(opened)
                .build(),
        )
    }

    override fun getOpenTabs(req: GetOpenTabsRequest, obs: StreamObserver<GetOpenTabsResponse>) {
        obs.respondWith(GetOpenTabsResponse.newBuilder().addAllPaths(window.openTabPaths()).build())
    }

    override fun getVisibleTabs(req: GetVisibleTabsRequest, obs: StreamObserver<GetVisibleTabsResponse>) {
        obs.respondWith(GetVisibleTabsResponse.newBuilder().addAllPaths(window.visibleTabPaths()).build())
    }

    override fun getActiveEditor(req: GetActiveEditorRequest, obs: StreamObserver<GetActiveEditorResponse>) {
        val path = window.activeEditorPath()
        val builder = GetActiveEditorResponse.newBuilder()
        if (path != null) builder.filePath = path
        obs.respondWith(builder.build())
    }

    override fun showOpenDialogue(req: ShowOpenDialogueRequest, obs: StreamObserver<SelectedResources>) {
        val canSelectMany = if (req.hasCanSelectMany()) req.canSelectMany else false
        val extensions = if (req.hasFilters()) req.filters.filesList.orEmpty() else emptyList()
        val paths = window.showOpenDialogue(canSelectMany, extensions)
        obs.respondWith(SelectedResources.newBuilder().addAllPaths(paths).build())
    }

    override fun showSaveDialog(req: ShowSaveDialogRequest, obs: StreamObserver<ShowSaveDialogResponse>) {
        val opts = if (req.hasOptions()) req.options else null
        val defaultPath = opts?.takeIf { it.hasDefaultPath() }?.defaultPath
        val filters = opts?.filtersMap.orEmpty().mapValues { (_, list) -> list.extensionsList.toList() }
        val chosen = window.showSaveDialogue(defaultPath, filters)
        val builder = ShowSaveDialogResponse.newBuilder()
        if (chosen != null) builder.selectedPath = chosen
        obs.respondWith(builder.build())
    }

    override fun openSettings(req: OpenSettingsRequest, obs: StreamObserver<OpenSettingsResponse>) {
        val query = if (req.hasQuery()) req.query else null
        window.openSettings(query)
        obs.respondWith(OpenSettingsResponse.getDefaultInstance())
    }

    private fun ShowMessageType.toIdeType(): IdeWindow.MessageType = when (this) {
        ShowMessageType.ERROR -> IdeWindow.MessageType.ERROR
        ShowMessageType.WARNING -> IdeWindow.MessageType.WARNING
        ShowMessageType.INFORMATION, ShowMessageType.UNRECOGNIZED -> IdeWindow.MessageType.INFORMATION
    }
}

/** Helper to keep handler bodies one-liner. */
internal fun <T> StreamObserver<T>.respondWith(value: T) {
    onNext(value)
    onCompleted()
}
