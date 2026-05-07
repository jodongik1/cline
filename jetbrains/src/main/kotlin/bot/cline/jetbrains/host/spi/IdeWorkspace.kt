package bot.cline.jetbrains.host.spi

/**
 * Workspace/project operations needed by `host.WorkspaceService`.
 */
interface IdeWorkspace {

    enum class DiagnosticSeverity { ERROR, WARNING, INFORMATION, HINT }

    data class DiagnosticPosition(val line: Int, val character: Int)
    data class DiagnosticRange(val start: DiagnosticPosition, val end: DiagnosticPosition)
    data class Diagnostic(
        val message: String,
        val range: DiagnosticRange,
        val severity: DiagnosticSeverity,
        val source: String? = null,
    )
    data class FileDiagnostics(val filePath: String, val diagnostics: List<Diagnostic>)

    /** Top-level directories of the workspace. Empty when no project is open. */
    fun workspacePaths(): List<String>

    /**
     * Save an open editor document if it has unsaved changes.
     *
     * @return `true` if a save was performed, `false` if the path was not open
     *         or the document was already clean.
     */
    fun saveIfDirty(path: String): Boolean

    /** Reveal and focus the Cline tool window. */
    fun openClineSidebarPanel()

    /** Run a shell command in a new IDE terminal tab. */
    fun executeInTerminal(command: String): Boolean

    /**
     * Diagnostics for files the IDE has flagged as problematic. Mirrors
     * VSCode's `vscode.languages.getDiagnostics()` — used by `@problems`
     * mentions and IDE error context for the agent.
     */
    fun getDiagnostics(): List<FileDiagnostics> = emptyList()

    /** Open the IDE Problems / Inspections tool window. */
    fun openProblemsPanel() = Unit

    /** Reveal a file or folder in the IDE Project / Files tool window. */
    fun openInFileExplorerPanel(path: String) = Unit

    /** Open a focused terminal panel (no command). */
    fun openTerminalPanel() = Unit

    /** Open another folder/project in the IDE. */
    fun openFolder(path: String, newWindow: Boolean = false) = Unit
}
