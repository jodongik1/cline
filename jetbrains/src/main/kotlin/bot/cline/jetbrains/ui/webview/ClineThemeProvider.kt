package bot.cline.jetbrains.ui.webview

import com.intellij.ide.ui.LafManager
import com.intellij.ide.ui.LafManagerListener
import com.intellij.openapi.Disposable
import com.intellij.ui.JBColor
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Bridges the IntelliJ Look-and-Feel (Light/Dark) to the `--vscode-*` CSS
 * variables that `webview-ui` reads.
 *
 * - [currentThemeCss] returns the appropriate `<style id="cline-theme">` block
 *   for the active LaF — call sites embed it into the served `index.html`.
 * - [subscribe] registers a callback fired whenever the user switches IDE
 *   theme. Callers (e.g. [ClineWebviewPanel]) push the new CSS block into
 *   live JCEF browsers via `executeJavaScript`.
 *
 * One application-wide [LafManagerListener] does the actual fan-out; each
 * subscriber is automatically unregistered when its [Disposable] is disposed,
 * so a closed tool window leaves no dangling listener.
 */
object ClineThemeProvider {

    private val subscribers = CopyOnWriteArrayList<(String) -> Unit>()

    @Volatile
    private var lafListenerInstalled = false

    /** True when the IDE is using a dark LaF (Darcula, High-contrast Dark, …). */
    fun isDark(): Boolean = !JBColor.isBright()

    /** `<style id="cline-theme">…</style>` for the current LaF. */
    fun currentThemeCss(): String =
        if (isDark()) WebviewSchemeHandlerFactory.DARK_THEME_VARS
        else WebviewSchemeHandlerFactory.LIGHT_THEME_VARS

    /**
     * Register [callback] to be invoked with the new CSS block whenever the
     * IDE LaF changes. Auto-unsubscribed when [parent] is disposed.
     */
    fun subscribe(parent: Disposable, callback: (String) -> Unit) {
        ensureLafListener()
        subscribers += callback
        com.intellij.openapi.util.Disposer.register(parent) {
            subscribers.remove(callback)
        }
    }

    @Synchronized
    private fun ensureLafListener() {
        if (lafListenerInstalled) return
        LafManager.getInstance().addLafManagerListener(
            LafManagerListener {
                val css = currentThemeCss()
                subscribers.forEach { runCatching { it(css) } }
            },
        )
        lafListenerInstalled = true
    }
}
