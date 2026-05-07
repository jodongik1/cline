package bot.cline.jetbrains.host.spi

/**
 * IDE-window operations needed by `host.WindowService`.
 *
 * Keeping this interface free of IntelliJ types allows the gRPC handlers to
 * be unit-tested against a fake implementation; the production [IdeWindow]
 * adapts these calls to `Messages`, `FileChooser`, `FileEditorManager`, etc.
 */
interface IdeWindow {

    enum class MessageType { ERROR, INFORMATION, WARNING }

    /**
     * Show a notification or modal dialog.
     *
     * @param items if non-empty, render as a button-bar dialog and return the
     *              chosen button label; otherwise show a non-blocking
     *              notification and return `null`.
     */
    fun showMessage(
        type: MessageType,
        message: String,
        items: List<String> = emptyList(),
        modal: Boolean = false,
        detail: String? = null,
    ): String?

    /**
     * Prompt the user for a single line of input. Returns `null` on cancel.
     */
    fun showInputBox(title: String, prompt: String?, defaultValue: String?): String?

    /** Open a file in the editor. Returns `false` if the path doesn't resolve. */
    fun openFile(path: String, preview: Boolean = false, preserveFocus: Boolean = false): Boolean

    /** Path of the active editor's file, or `null` if none. */
    fun activeEditorPath(): String?

    /** Absolute paths of all currently open editor tabs. */
    fun openTabPaths(): List<String>

    /** Absolute paths of editor tabs visible at this moment (selected per split). */
    fun visibleTabPaths(): List<String>

    /**
     * Show an "open file" dialog. Mirrors `host.WindowService.showOpenDialogue`
     * — used by the chat input's "Add Files & Images" button (cline-core's
     * `selectFiles` integration calls this through HostBridge).
     *
     * @param canSelectMany whether the user may pick multiple files.
     * @param fileExtensionFilter file extensions (without leading `.`) the
     *        chooser should accept. Empty list = no filter.
     * @return absolute paths of the chosen files, empty on cancel.
     */
    fun showOpenDialogue(canSelectMany: Boolean, fileExtensionFilter: List<String>): List<String>

    /**
     * Show a "save as" file dialog. Returns the chosen path, or null on cancel.
     *
     * @param defaultPath suggested initial path (optional).
     * @param filters extension lists per filter label, e.g.
     *        `mapOf("Text Files" to listOf("txt", "md"))`.
     */
    fun showSaveDialogue(defaultPath: String?, filters: Map<String, List<String>>): String? = null

    /**
     * Open the IDE settings dialog. [query] follows VSCode's convention — a
     * search string focused in the settings finder. JetBrains' `Settings`
     * dialog accepts the same idea via `ShowSettingsUtil.showSettingsDialog`'s
     * `nameToSelect`.
     */
    fun openSettings(query: String?) = Unit
}
