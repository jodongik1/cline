package bot.cline.jetbrains.host.spi

/**
 * Backing store + editor surface for `host.DiffService` calls.
 *
 * cline-core opens a diff with [openDiff] (returning a `diffId`), streams in
 * proposed content via [replaceText] / [truncateDocument], reads it back via
 * [getDocumentText], commits it to disk via [saveDocument], and tears it down
 * via [closeAllDiffs]. [scrollDiff] and [openMultiFileDiff] are best-effort
 * UI helpers.
 *
 * Implementations must keep the diffId registry on the host side — cline-core
 * only knows the opaque id. Calls referencing an unknown id should no-op
 * rather than throw, matching the VSCode integration's loose contract.
 */
interface IdeDiffEditor {

    data class FileDiff(val filePath: String, val leftContent: String, val rightContent: String)

    /**
     * Open a diff for [path] with original content read from disk on the left
     * and [content] on the right. Returns an opaque id used by all subsequent
     * RPCs targeting this diff.
     */
    fun openDiff(path: String, content: String): String

    /** Current right-hand-side text, or empty when [diffId] is unknown. */
    fun getDocumentText(diffId: String): String

    /**
     * Replace lines `[startLine, endLine)` (0-indexed, end-exclusive) on the
     * right-hand side with [content]. Out-of-range indices are clamped.
     */
    fun replaceText(diffId: String, content: String, startLine: Int, endLine: Int)

    /** Truncate the right-hand side to [endLine] lines. */
    fun truncateDocument(diffId: String, endLine: Int)

    /**
     * Persist the right-hand-side text back to the underlying file.
     * @return true on success.
     */
    fun saveDocument(diffId: String): Boolean

    /** Scroll the visible diff editor to [line] (no-op when headless). */
    fun scrollDiff(diffId: String, line: Int)

    /** Close every open diff editor and forget the registry. */
    fun closeAllDiffs()

    /** Show a multi-file diff dialog. */
    fun openMultiFileDiff(title: String, diffs: List<FileDiff>)
}
