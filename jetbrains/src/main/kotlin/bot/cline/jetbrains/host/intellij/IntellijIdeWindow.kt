package bot.cline.jetbrains.host.intellij

import bot.cline.jetbrains.host.spi.IdeWindow
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.fileChooser.FileSaverDialog
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFileWrapper
import java.io.File
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask

/**
 * IntelliJ-backed [IdeWindow]. All methods that touch the editor model are
 * funneled through the EDT.
 */
class IntellijIdeWindow(private val projectProvider: () -> Project?) : IdeWindow {

    override fun showMessage(
        type: IdeWindow.MessageType,
        message: String,
        items: List<String>,
        modal: Boolean,
        detail: String?,
    ): String? {
        val title = "Cline"
        val full = if (detail.isNullOrBlank()) message else "$message\n\n$detail"

        if (items.isEmpty()) {
            invokeLater {
                when (type) {
                    IdeWindow.MessageType.ERROR -> Messages.showErrorDialog(projectProvider(), full, title)
                    IdeWindow.MessageType.WARNING -> Messages.showWarningDialog(projectProvider(), full, title)
                    IdeWindow.MessageType.INFORMATION -> Messages.showInfoMessage(projectProvider(), full, title)
                }
            }
            return null
        }
        return invokeAndWait {
            val choice = Messages.showDialog(
                projectProvider(),
                full,
                title,
                items.toTypedArray(),
                0,
                Messages.getQuestionIcon(),
            )
            items.getOrNull(choice)
        }
    }

    override fun showInputBox(title: String, prompt: String?, defaultValue: String?): String? = invokeAndWait {
        Messages.showInputDialog(projectProvider(), prompt ?: "", title, null, defaultValue ?: "", null)
    }

    override fun openFile(path: String, preview: Boolean, preserveFocus: Boolean): Boolean {
        val project = projectProvider() ?: return false
        val vfile = LocalFileSystem.getInstance().findFileByPath(path) ?: return false
        return invokeAndWait {
            val descriptor = OpenFileDescriptor(project, vfile)
            val editors = FileEditorManager.getInstance(project)
                .openFileEditor(descriptor, !preserveFocus)
            editors.isNotEmpty()
        }
    }

    override fun activeEditorPath(): String? {
        val project = projectProvider() ?: return null
        return invokeAndWait {
            FileEditorManager.getInstance(project).selectedEditor?.file?.path
        }
    }

    override fun openTabPaths(): List<String> {
        val project = projectProvider() ?: return emptyList()
        return invokeAndWait {
            FileEditorManager.getInstance(project).openFiles.map { it.path }
        }
    }

    override fun visibleTabPaths(): List<String> {
        val project = projectProvider() ?: return emptyList()
        return invokeAndWait {
            FileEditorManager.getInstance(project).selectedEditors
                .mapNotNull { it.file?.path }
        }
    }

    override fun showOpenDialogue(canSelectMany: Boolean, fileExtensionFilter: List<String>): List<String> {
        // FileChooser must run on the EDT and blocks until the user dismisses.
        return invokeAndWait {
            val descriptor = FileChooserDescriptor(
                /* chooseFiles = */ true,
                /* chooseFolders = */ false,
                /* chooseJars = */ false,
                /* chooseJarsAsFiles = */ false,
                /* chooseJarContents = */ false,
                /* chooseMultiple = */ canSelectMany,
            )
            val allowed = fileExtensionFilter.map { it.lowercase(Locale.ROOT).removePrefix(".") }
            if (allowed.isNotEmpty()) {
                descriptor.withFileFilter { vfile ->
                    val ext = vfile.extension?.lowercase(Locale.ROOT).orEmpty()
                    ext in allowed
                }
            }
            val project = projectProvider()
            FileChooser.chooseFiles(descriptor, project, null).map { it.path }
        }
    }

    override fun showSaveDialogue(defaultPath: String?, filters: Map<String, List<String>>): String? {
        return invokeAndWait {
            val flat = filters.values.flatten().map { it.lowercase(Locale.ROOT).removePrefix(".") }
            val descriptor = FileSaverDescriptor(
                /* title = */ "Save File",
                /* description = */ "",
                /* extensions = */ *flat.toTypedArray(),
            )
            val project = projectProvider()
            val dialog: FileSaverDialog = FileChooserFactory.getInstance().createSaveFileDialog(descriptor, project)
            val baseDir = defaultPath?.let { LocalFileSystem.getInstance().findFileByPath(it)?.parent }
            val suggestedName = defaultPath?.let { File(it).name } ?: ""
            val wrapper: VirtualFileWrapper? = dialog.save(baseDir, suggestedName)
            wrapper?.file?.absolutePath
        }
    }

    override fun openSettings(query: String?) {
        val project = projectProvider() ?: return
        ApplicationManager.getApplication().invokeLater {
            // showSettingsDialog has multiple overloads; the (Project, String)
            // form requires a non-null filter. Empty string is treated as
            // "no filter" by the IDE.
            ShowSettingsUtil.getInstance().showSettingsDialog(project, query ?: "")
        }
    }

    private fun invokeLater(block: () -> Unit) {
        ApplicationManager.getApplication().invokeLater(block)
    }

    private fun <T> invokeAndWait(block: () -> T): T {
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) return block()
        val task = FutureTask(Callable { block() })
        app.invokeAndWait(task)
        return task.get()
    }
}
