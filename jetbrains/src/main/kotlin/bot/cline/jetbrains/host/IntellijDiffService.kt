package bot.cline.jetbrains.host

import bot.cline.host.proto.CloseAllDiffsRequest
import bot.cline.host.proto.CloseAllDiffsResponse
import bot.cline.host.proto.DiffServiceGrpc
import bot.cline.host.proto.GetDocumentTextRequest
import bot.cline.host.proto.GetDocumentTextResponse
import bot.cline.host.proto.OpenDiffRequest
import bot.cline.host.proto.OpenDiffResponse
import bot.cline.host.proto.OpenMultiFileDiffRequest
import bot.cline.host.proto.OpenMultiFileDiffResponse
import bot.cline.host.proto.ReplaceTextRequest
import bot.cline.host.proto.ReplaceTextResponse
import bot.cline.host.proto.SaveDocumentRequest
import bot.cline.host.proto.SaveDocumentResponse
import bot.cline.host.proto.ScrollDiffRequest
import bot.cline.host.proto.ScrollDiffResponse
import bot.cline.host.proto.TruncateDocumentRequest
import bot.cline.host.proto.TruncateDocumentResponse
import bot.cline.jetbrains.host.spi.IdeDiffEditor
import io.grpc.stub.StreamObserver

/**
 * Translates `host.DiffService` RPCs into [IdeDiffEditor] calls. Mirrors the
 * standalone behaviour expected by `ExternalDiffViewProvider` (CLI / JetBrains
 * deployments) — VSCode short-circuits these via in-process DiffViewProvider.
 */
class IntellijDiffService(private val diff: IdeDiffEditor) : DiffServiceGrpc.DiffServiceImplBase() {

    override fun openDiff(req: OpenDiffRequest, obs: StreamObserver<OpenDiffResponse>) {
        val path = if (req.hasPath()) req.path else ""
        val content = if (req.hasContent()) req.content else ""
        val diffId = diff.openDiff(path, content)
        obs.respondWith(OpenDiffResponse.newBuilder().setDiffId(diffId).build())
    }

    override fun getDocumentText(req: GetDocumentTextRequest, obs: StreamObserver<GetDocumentTextResponse>) {
        val diffId = if (req.hasDiffId()) req.diffId else ""
        val content = diff.getDocumentText(diffId)
        obs.respondWith(GetDocumentTextResponse.newBuilder().setContent(content).build())
    }

    override fun replaceText(req: ReplaceTextRequest, obs: StreamObserver<ReplaceTextResponse>) {
        val diffId = if (req.hasDiffId()) req.diffId else ""
        val content = if (req.hasContent()) req.content else ""
        val startLine = if (req.hasStartLine()) req.startLine else 0
        val endLine = if (req.hasEndLine()) req.endLine else startLine
        diff.replaceText(diffId, content, startLine, endLine)
        obs.respondWith(ReplaceTextResponse.getDefaultInstance())
    }

    override fun truncateDocument(req: TruncateDocumentRequest, obs: StreamObserver<TruncateDocumentResponse>) {
        val diffId = if (req.hasDiffId()) req.diffId else ""
        val endLine = if (req.hasEndLine()) req.endLine else 0
        diff.truncateDocument(diffId, endLine)
        obs.respondWith(TruncateDocumentResponse.getDefaultInstance())
    }

    override fun saveDocument(req: SaveDocumentRequest, obs: StreamObserver<SaveDocumentResponse>) {
        val diffId = if (req.hasDiffId()) req.diffId else ""
        diff.saveDocument(diffId)
        obs.respondWith(SaveDocumentResponse.getDefaultInstance())
    }

    override fun scrollDiff(req: ScrollDiffRequest, obs: StreamObserver<ScrollDiffResponse>) {
        val diffId = if (req.hasDiffId()) req.diffId else ""
        val line = if (req.hasLine()) req.line else 0
        diff.scrollDiff(diffId, line)
        obs.respondWith(ScrollDiffResponse.getDefaultInstance())
    }

    override fun closeAllDiffs(req: CloseAllDiffsRequest, obs: StreamObserver<CloseAllDiffsResponse>) {
        diff.closeAllDiffs()
        obs.respondWith(CloseAllDiffsResponse.getDefaultInstance())
    }

    override fun openMultiFileDiff(req: OpenMultiFileDiffRequest, obs: StreamObserver<OpenMultiFileDiffResponse>) {
        val title = if (req.hasTitle()) req.title else "Diff"
        val diffs = req.diffsList.orEmpty().map {
            IdeDiffEditor.FileDiff(
                filePath = if (it.hasFilePath()) it.filePath else "",
                leftContent = if (it.hasLeftContent()) it.leftContent else "",
                rightContent = if (it.hasRightContent()) it.rightContent else "",
            )
        }
        diff.openMultiFileDiff(title, diffs)
        obs.respondWith(OpenMultiFileDiffResponse.getDefaultInstance())
    }
}
