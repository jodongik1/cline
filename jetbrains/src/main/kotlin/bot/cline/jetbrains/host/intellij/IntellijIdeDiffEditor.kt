package bot.cline.jetbrains.host.intellij

import bot.cline.jetbrains.host.spi.IdeDiffEditor
import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffManager
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import java.nio.file.Files
import java.nio.file.Paths
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask

/**
 * IntelliJ-backed [IdeDiffEditor]. The right-hand-side content is buffered in
 * memory between RPCs; when cline-core calls `saveDocument` we flush via
 * [WriteCommandAction] so the change shows up in the editor and the VFS, and
 * IntelliJ's auto-save / VCS hooks fire normally.
 *
 * `openDiff` shows a non-blocking diff dialog so the user can watch the agent
 * stream changes. The dialog is read-only — accept happens through the chat
 * UI's "Save" / "Reject" buttons, which trigger `saveDocument` /
 * `closeAllDiffs`.
 */
class IntellijIdeDiffEditor(private val projectProvider: () -> Project?) : IdeDiffEditor {

    private val sessions = ConcurrentHashMap<String, Session>()

    private data class Session(
        val path: String,
        val originalContent: String,
        @Volatile var proposedContent: String,
    )

    override fun openDiff(path: String, content: String): String {
        val originalContent = readFile(path)
        val id = UUID.randomUUID().toString()
        sessions[id] = Session(path, originalContent, content)

        val project = projectProvider()
        if (project != null) {
            ApplicationManager.getApplication().invokeLater {
                showDiffDialog(project, path, originalContent, content)
            }
        }
        return id
    }

    override fun getDocumentText(diffId: String): String =
        sessions[diffId]?.proposedContent.orEmpty()

    override fun replaceText(diffId: String, content: String, startLine: Int, endLine: Int) {
        val s = sessions[diffId] ?: return
        val current = s.proposedContent
        val lines = current.split("\n").toMutableList()
        val from = startLine.coerceIn(0, lines.size)
        val to = endLine.coerceIn(from, lines.size)
        val replacement = content.split("\n")
        val newLines = ArrayList<String>(lines.size - (to - from) + replacement.size)
        newLines.addAll(lines.subList(0, from))
        newLines.addAll(replacement)
        newLines.addAll(lines.subList(to, lines.size))
        s.proposedContent = newLines.joinToString("\n")
    }

    override fun truncateDocument(diffId: String, endLine: Int) {
        val s = sessions[diffId] ?: return
        val lines = s.proposedContent.split("\n")
        val limit = endLine.coerceIn(0, lines.size)
        s.proposedContent = lines.subList(0, limit).joinToString("\n")
    }

    override fun saveDocument(diffId: String): Boolean {
        val s = sessions[diffId] ?: return false
        val project = projectProvider()
        val targetPath = Paths.get(s.path)

        // 1. Make sure the parent dir exists; cline frequently asks us to
        //    write a brand-new file on first edit.
        Files.createDirectories(targetPath.parent ?: targetPath)
        if (!Files.exists(targetPath)) Files.createFile(targetPath)

        return invokeAndWait {
            val vfile: VirtualFile = LocalFileSystem.getInstance()
                .refreshAndFindFileByNioFile(targetPath) ?: return@invokeAndWait false
            val document: Document = FileDocumentManager.getInstance().getDocument(vfile)
                ?: return@invokeAndWait false

            // VFS writes must run inside a write-action; doing it via
            // WriteCommandAction also lets the user undo with Cmd-Z.
            WriteCommandAction.runWriteCommandAction(project) {
                document.setText(s.proposedContent)
                FileDocumentManager.getInstance().saveDocument(document)
            }
            true
        }
    }

    override fun scrollDiff(diffId: String, line: Int) {
        // The DiffManager dialog we open in `openDiff` is its own window
        // without a stable handle from outside, so scroll requests are a
        // no-op for now. The agent's intent (focus this line) is preserved
        // because the user's editor still scrolls when `saveDocument` lands
        // and the file is reopened.
    }

    override fun closeAllDiffs() {
        sessions.clear()
        // Active DiffManager dialogs are user-dismissable; we don't force-
        // close them so the user can keep reviewing if they were mid-read.
    }

    override fun openMultiFileDiff(title: String, diffs: List<IdeDiffEditor.FileDiff>) {
        val project = projectProvider() ?: return
        ApplicationManager.getApplication().invokeLater {
            val factory = DiffContentFactory.getInstance()
            val requests = diffs.map { d ->
                val name = LocalFileSystem.getInstance().findFileByPath(d.filePath)?.name ?: d.filePath
                SimpleDiffRequest(
                    name,
                    factory.create(project, d.leftContent),
                    factory.create(project, d.rightContent),
                    "Before",
                    "After",
                )
            }
            // Show one-by-one when SimpleDiffRequestChain isn't available on
            // this platform; the user can still navigate the diffs through
            // the resulting non-modal windows.
            requests.forEach { DiffManager.getInstance().showDiff(project, it) }
        }
    }

    // -- helpers --------------------------------------------------------------

    private fun showDiffDialog(project: Project, path: String, leftContent: String, rightContent: String) {
        val factory = DiffContentFactory.getInstance()
        val name = LocalFileSystem.getInstance().findFileByPath(path)?.name ?: path
        val request = SimpleDiffRequest(
            name,
            factory.create(project, leftContent),
            factory.create(project, rightContent),
            "Before",
            "After",
        )
        DiffManager.getInstance().showDiff(project, request)
    }

    private fun readFile(path: String): String = try {
        Files.readString(Paths.get(path))
    } catch (_: Throwable) {
        ""
    }

    private fun <T> invokeAndWait(block: () -> T): T {
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) return block()
        val task = FutureTask(Callable { block() })
        app.invokeAndWait(task)
        return task.get()
    }
}
