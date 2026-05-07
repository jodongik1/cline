package bot.cline.jetbrains.host.intellij

import bot.cline.jetbrains.host.spi.IdeWorkspace
import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.ide.RecentProjectsManager
import com.intellij.ide.impl.ProjectUtil
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.impl.DocumentMarkupModel
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.ToolWindowManager
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask

class IntellijIdeWorkspace(private val projectProvider: () -> Project?) : IdeWorkspace {

    override fun workspacePaths(): List<String> {
        val project = projectProvider() ?: return emptyList()
        // Prefer module roots; fall back to project base path.
        val roots = ProjectRootManager.getInstance(project).contentRoots
        return when {
            roots.isNotEmpty() -> roots.map { it.path }
            project.basePath != null -> listOf(project.basePath!!)
            else -> emptyList()
        }
    }

    override fun saveIfDirty(path: String): Boolean {
        val vfile = LocalFileSystem.getInstance().findFileByPath(path) ?: return false
        val docManager = FileDocumentManager.getInstance()
        val document = docManager.getCachedDocument(vfile) ?: return false
        if (!docManager.isDocumentUnsaved(document)) return false
        return invokeAndWait {
            docManager.saveDocument(document)
            true
        }
    }

    override fun openClineSidebarPanel() {
        val project = projectProvider() ?: return
        ApplicationManager.getApplication().invokeLater {
            ToolWindowManager.getInstance(project).getToolWindow("Cline")?.show()
        }
    }

    override fun executeInTerminal(command: String): Boolean {
        val project = projectProvider() ?: return false
        return invokeAndWait {
            try {
                // Reflectively look up TerminalToolWindowManager so the plugin
                // can still load on IDE builds where the Terminal plugin
                // package was renamed (org.jetbrains.plugins.terminal vs
                // newer com.intellij.terminal).
                val tmClass = runCatching {
                    Class.forName("org.jetbrains.plugins.terminal.TerminalToolWindowManager")
                }.getOrNull() ?: return@invokeAndWait false

                val getInstance = tmClass.getMethod("getInstance", Project::class.java)
                val manager = getInstance.invoke(null, project) ?: return@invokeAndWait false

                // createLocalShellWidget(workingDirectory: String?, tabName: String?, requestFocus: Boolean): ShellTerminalWidget
                val createLocal = tmClass.getMethod(
                    "createLocalShellWidget",
                    String::class.java,
                    String::class.java,
                    Boolean::class.javaPrimitiveType,
                )
                val cwd = project.basePath
                val widget = createLocal.invoke(manager, cwd, "Cline", true) ?: return@invokeAndWait false

                val executeCommand = widget.javaClass.getMethod("executeCommand", String::class.java)
                executeCommand.invoke(widget, command)
                true
            } catch (t: Throwable) {
                // Fall through to false; cline-core handles the failure
                // gracefully and surfaces the error in the chat.
                false
            }
        }
    }

    override fun getDiagnostics(): List<IdeWorkspace.FileDiagnostics> {
        val project = projectProvider() ?: return emptyList()
        return invokeAndWait {
            // Diagnostics live in DocumentMarkupModel, which is only populated
            // for files the IDE has actively analyzed. We walk the currently
            // open editor tabs — the same set the user can see in their
            // sidebar — which is a close analogue to VSCode's "the editor
            // gave me diagnostics for these files" output.
            val docManager = FileDocumentManager.getInstance()
            FileEditorManager.getInstance(project).openFiles
                .mapNotNull { vfile ->
                    val document = docManager.getDocument(vfile) ?: return@mapNotNull null
                    val diagnostics = collectDiagnostics(project, document)
                    if (diagnostics.isEmpty()) null
                    else IdeWorkspace.FileDiagnostics(vfile.path, diagnostics)
                }
        }
    }

    private fun collectDiagnostics(project: Project, document: Document): List<IdeWorkspace.Diagnostic> {
        val markup = DocumentMarkupModel.forDocument(document, project, false)
            ?: return emptyList()
        return markup.allHighlighters.mapNotNull { rh ->
            val info = HighlightInfo.fromRangeHighlighter(rh) ?: return@mapNotNull null
            // Ignore informational decorations like soft-warnings on used vars.
            val severity = mapSeverity(info.severity) ?: return@mapNotNull null
            val startOffset = rh.startOffset.coerceAtMost(document.textLength)
            val endOffset = rh.endOffset.coerceAtMost(document.textLength)
            IdeWorkspace.Diagnostic(
                message = info.description ?: info.toolTip ?: "",
                range = IdeWorkspace.DiagnosticRange(
                    start = positionFor(document, startOffset),
                    end = positionFor(document, endOffset),
                ),
                severity = severity,
                source = info.inspectionToolId,
            )
        }
    }

    private fun positionFor(document: Document, offset: Int): IdeWorkspace.DiagnosticPosition {
        val line = document.getLineNumber(offset)
        val lineStart = document.getLineStartOffset(line)
        return IdeWorkspace.DiagnosticPosition(line = line, character = offset - lineStart)
    }

    private fun mapSeverity(s: HighlightSeverity): IdeWorkspace.DiagnosticSeverity? = when {
        s.myVal >= HighlightSeverity.ERROR.myVal -> IdeWorkspace.DiagnosticSeverity.ERROR
        s.myVal >= HighlightSeverity.WARNING.myVal -> IdeWorkspace.DiagnosticSeverity.WARNING
        s.myVal >= HighlightSeverity.WEAK_WARNING.myVal -> IdeWorkspace.DiagnosticSeverity.INFORMATION
        s.myVal >= HighlightSeverity.INFORMATION.myVal -> IdeWorkspace.DiagnosticSeverity.HINT
        // Lower-tier markers (TYPO, SYMBOL_TYPE_SEVERITY, …) aren't useful as
        // user-surfaced diagnostics — drop them.
        else -> null
    }

    override fun openProblemsPanel() {
        val project = projectProvider() ?: return
        ApplicationManager.getApplication().invokeLater {
            // The Problems View tool window id was renamed in 2020.3+; both
            // values exist on different IDE versions, try the modern one
            // first and fall back so older users still get a panel.
            val tw = ToolWindowManager.getInstance(project)
            (tw.getToolWindow("Problems View") ?: tw.getToolWindow("Problems"))?.show()
        }
    }

    override fun openInFileExplorerPanel(path: String) {
        val project = projectProvider() ?: return
        val vfile = LocalFileSystem.getInstance().findFileByPath(path) ?: return
        ApplicationManager.getApplication().invokeLater {
            val tw = ToolWindowManager.getInstance(project).getToolWindow("Project") ?: return@invokeLater
            tw.show {
                // After the Project view is visible, ask its select-in target
                // to focus this file. com.intellij.ide.SelectInManager is the
                // public hook for that.
                com.intellij.ide.SelectInManager.getInstance(project).targetList
                    .firstOrNull { it.toString().contains("Project", ignoreCase = true) }
                    ?.selectIn(
                        com.intellij.ide.FileSelectInContext(project, vfile),
                        true,
                    )
            }
        }
    }

    override fun openTerminalPanel() {
        val project = projectProvider() ?: return
        ApplicationManager.getApplication().invokeLater {
            ToolWindowManager.getInstance(project).getToolWindow("Terminal")?.show()
        }
    }

    override fun openFolder(path: String, newWindow: Boolean) {
        val dir = File(path)
        if (!dir.exists()) return
        val virtualFile: VirtualFile = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(dir) ?: return
        ApplicationManager.getApplication().invokeLater {
            // ProjectUtil handles "is this already a project?" detection and
            // wires the recent-projects list correctly — same path as the
            // "File → Open" menu item.
            ProjectUtil.openOrImport(virtualFile.toNioPath(), null, /* forceOpenInNewFrame = */ newWindow)
            RecentProjectsManager.getInstance().updateLastProjectPath()
        }
    }

    private fun <T> invokeAndWait(block: () -> T): T {
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) return block()
        val task = FutureTask(Callable { block() })
        app.invokeAndWait(task)
        return task.get()
    }
}
