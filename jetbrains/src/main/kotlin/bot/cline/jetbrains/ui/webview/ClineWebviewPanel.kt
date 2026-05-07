package bot.cline.jetbrains.ui.webview

import bot.cline.jetbrains.core.ClineCoreOrchestrator
import bot.cline.jetbrains.core.ClineCoreService
import bot.cline.jetbrains.grpc.DescriptorPool
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.util.Disposer
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPanel
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.ui.jcef.JBCefBrowserBuilder
import com.intellij.ui.jcef.JBCefJSQuery
import org.cef.CefApp
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefDisplayHandlerAdapter
import org.cef.handler.CefLoadHandlerAdapter
import java.awt.BorderLayout
import java.awt.Dimension
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.swing.BorderFactory
import javax.swing.JComponent

/**
 * Tool-window content that hosts the Cline webview inside a JCEF browser and
 * bridges it to cline-core's ProtoBus.
 *
 * Falls back to a static error message when:
 *  - JCEF is unavailable on this IDE (rare; some Linux distros disable it),
 *  - or `webview-ui/build/` was not bundled into the plugin.
 */
class ClineWebviewPanel(
    private val parentDisposable: Disposable,
    private val cacheRoot: Path,
    private val descriptorPool: DescriptorPool = DescriptorPool.fromClasspath("proto/descriptor_set.pb"),
) : JBPanel<ClineWebviewPanel>(BorderLayout()), Disposable {

    private val log = Logger.getInstance(ClineWebviewPanel::class.java)

    init {
        preferredSize = Dimension(640, 480)
        when (val ready = checkPrerequisites()) {
            is Prereq.Missing -> add(fallbackLabel(ready.html), BorderLayout.CENTER)
            is Prereq.Ready -> mountBrowser()
        }
    }

    private fun checkPrerequisites(): Prereq {
        if (!JBCefApp.isSupported()) {
            log.warn("JCEF is not supported on this IDE; falling back to placeholder.")
            return Prereq.Missing("JCEF is not available on this platform.")
        }
        if (this::class.java.classLoader.getResource("webview/index.html") == null) {
            log.warn("webview/ resources not bundled in the plugin.")
            return Prereq.Missing(
                "<html>Cline UI bundle is missing.<br/>" +
                    "Run <code>PLATFORM=standalone npm run build:webview</code> from the repo root and rebuild.</html>",
            )
        }
        return Prereq.Ready
    }

    private fun mountBrowser() {
        // CRITICAL ORDER:
        //  1. JBCefApp.getInstance() — runs IntelliJ's full JCEF init with the
        //     correct CefSettings/AppHandler. This must happen BEFORE any raw
        //     `CefApp.getInstance()` call, otherwise CEF gets stuck in NEW
        //     state with default settings and the native helper never spawns
        //     ("can't invoke native method ... before native context initialized").
        //  2. Register the scheme handler against the now-properly-initialized CefApp.
        //  3. Build the browser (off-screen rendering disabled — OSR is the
        //     code path that triggered the most native-init failures).
        //  4. loadURL into the served `http://cline.local/` origin.
        JBCefApp.getInstance()
        ensureSchemeHandlerRegistered()
        val browser = JBCefBrowserBuilder().setOffScreenRendering(false).build()
        Disposer.register(parentDisposable, browser)

        val outboundRef = AtomicReference<(String) -> Unit> { _ -> }
        val gateway = WebviewGateway(
            pool = descriptorPool,
            protoBusPortProvider = { ClineCoreService.get().snapshot.protoBusPort },
            sendToWebview = { envelope -> outboundRef.get().invoke(envelope) },
        )
        Disposer.register(parentDisposable, Disposable { gateway.close() })

        val inboundQuery = JBCefJSQuery.create(browser)
        Disposer.register(parentDisposable, inboundQuery)
        inboundQuery.addHandler { envelope ->
            gateway.dispatch(envelope)
            null
        }

        outboundRef.set(buildOutboundEmitter(browser))

        browser.jbCefClient.addLoadHandler(
            object : CefLoadHandlerAdapter() {
                override fun onLoadStart(b: CefBrowser, frame: CefFrame, transitionType: org.cef.network.CefRequest.TransitionType?) {
                    if (frame.isMain) log.info("Webview load start: ${frame.url}")
                }
                override fun onLoadEnd(b: CefBrowser, frame: CefFrame, httpStatus: Int) {
                    if (frame.isMain) {
                        log.info("Webview load end: ${frame.url} (HTTP $httpStatus)")
                        injectShim(b, inboundQuery)
                    }
                }
                override fun onLoadError(b: CefBrowser, frame: CefFrame, errorCode: org.cef.handler.CefLoadHandler.ErrorCode?, errorText: String?, failedUrl: String?) {
                    log.warn("Webview load error: $failedUrl ($errorCode $errorText)")
                }
            },
            browser.cefBrowser,
        )

        // Forward Chromium's JS console output into idea.log so we can diagnose
        // module/CSP/runtime errors that would otherwise be invisible.
        browser.jbCefClient.addDisplayHandler(
            object : CefDisplayHandlerAdapter() {
                override fun onConsoleMessage(b: CefBrowser, level: org.cef.CefSettings.LogSeverity?, message: String?, source: String?, line: Int): Boolean {
                    log.info("Webview console [$level] $source:$line $message")
                    return false
                }
            },
            browser.cefBrowser,
        )

        add(browser.component, BorderLayout.CENTER)
        browser.loadURL(WebviewSchemeHandlerFactory.rootUrl())

        // Live LaF tracking — swap the embedded `<style id="cline-theme">`
        // when the user toggles the IntelliJ theme so the webview follows
        // along, just as the VSCode host re-injects `--vscode-*` variables on
        // theme change.
        ClineThemeProvider.subscribe(parentDisposable) { css ->
            pushThemeCss(browser.cefBrowser, css)
        }

        // cline-core restart recovery — VSCode parity strategy.
        //
        // VSCode's webview-ui re-issues every subscribe* call from a fresh
        // useEffect when the React app remounts (which it does on panel
        // close+open). We don't have process-restart in VSCode mode, but we
        // do here, and the webview-ui code makes no provision for it.
        //
        // Solution: when the orchestrator transitions to RUNNING with a
        // different ProtoBus port than we last observed, reload the JCEF
        // browser. React unmounts → remounts → all subscriptions reissue
        // against the new cline-core with fresh request_ids. Same path as
        // VSCode's panel reload, just driven by us.
        var lastRunningProtoPort: Int? = ClineCoreService.get().snapshot.protoBusPort
        ClineCoreService.get().addLifecycleListener(parentDisposable) { snap ->
            if (snap.state == ClineCoreOrchestrator.State.RUNNING &&
                snap.protoBusPort != null &&
                snap.protoBusPort != lastRunningProtoPort
            ) {
                val previous = lastRunningProtoPort
                lastRunningProtoPort = snap.protoBusPort
                if (previous != null) {
                    // First RUNNING after plugin start has previous == null
                    // (or matches the snapshot we read at panel mount): no
                    // reload needed. Subsequent RUNNINGs with a new port
                    // mean cline-core was restarted.
                    log.info("cline-core restarted on new port ${snap.protoBusPort}; reloading webview")
                    ApplicationManager.getApplication().invokeLater {
                        browser.cefBrowser.reload()
                    }
                }
            }
        }

        // Optional diagnostics: open Chromium DevTools alongside the page.
        // Off by default so day-to-day usage isn't cluttered; opt in with
        // `-Dcline.devtools=true` (or set the system property at runtime)
        // when debugging webview issues.
        if (System.getProperty("cline.devtools", "false").toBoolean()) {
            ApplicationManager.getApplication().invokeLater {
                runCatching { browser.openDevtools() }
                    .onFailure { log.warn("Failed to open JCEF DevTools", it) }
            }
        }
    }

    private fun ensureSchemeHandlerRegistered() {
        if (!schemeHandlerRegistered.compareAndSet(false, true)) return
        runCatching {
            val ok = CefApp.getInstance().registerSchemeHandlerFactory(
                WebviewSchemeHandlerFactory.SCHEME,
                WebviewSchemeHandlerFactory.DOMAIN,
                WebviewSchemeHandlerFactory(themeCssProvider = ClineThemeProvider::currentThemeCss),
            )
            log.info("Cline webview scheme handler registered for ${WebviewSchemeHandlerFactory.SCHEME}://${WebviewSchemeHandlerFactory.DOMAIN}/: $ok")
        }.onFailure {
            schemeHandlerRegistered.set(false)
            log.warn("Failed to register webview scheme handler", it)
        }
    }

    /**
     * Replace the inline `<style id="cline-theme">` block with [css] without a
     * full reload. Called when the IDE LaF changes so the webview picks up
     * Light↔Dark swaps live, just like VSCode does.
     */
    private fun pushThemeCss(b: CefBrowser, css: String) {
        // The CSS arrives as a complete `<style id="…">…</style>` element;
        // strip the wrapper so we can write only the rules into the live
        // `<style>` we already injected.
        val rules = css.substringAfter('>').substringBeforeLast("</style>")
        val js = """
            (function(){
              var el = document.getElementById('${WebviewSchemeHandlerFactory.THEME_STYLE_ID}');
              if (!el) {
                el = document.createElement('style');
                el.id = '${WebviewSchemeHandlerFactory.THEME_STYLE_ID}';
                document.head.appendChild(el);
              }
              el.textContent = ${jsStringLiteral(rules)};
            })();
        """.trimIndent()
        ApplicationManager.getApplication().invokeLater {
            b.executeJavaScript(js, b.url, 0)
        }
    }

    private fun buildOutboundEmitter(browser: JBCefBrowser): (String) -> Unit = { envelope ->
        val literal = jsStringLiteral(envelope)
        val js = "window.dispatchEvent(new MessageEvent('message',{data:JSON.parse($literal)}))"
        ApplicationManager.getApplication().invokeLater {
            browser.cefBrowser.executeJavaScript(js, browser.cefBrowser.url, 0)
        }
    }

    private fun injectShim(b: CefBrowser, query: JBCefJSQuery) {
        val callback = query.inject("message")
        // The scheme handler installs a buffering stub on first parse — replace
        // it with the real Java-backed implementation and replay any messages
        // the React bundle posted before we got here.
        val shim = """
            (function() {
              var real = function(message) { $callback; };
              if (typeof window.__clineFlushPostMessages === 'function') {
                window.__clineFlushPostMessages(real);
              } else {
                window.standalonePostMessage = real;
              }
              console.log('[cline-jetbrains] standalonePostMessage installed');
            })();
        """.trimIndent()
        b.executeJavaScript(shim, b.url, 0)
    }

    private fun fallbackLabel(html: String): JComponent = JBPanel<JBPanel<*>>(BorderLayout()).apply {
        border = BorderFactory.createEmptyBorder(24, 24, 24, 24)
        add(JBLabel(html), BorderLayout.CENTER)
    }

    private fun jsStringLiteral(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        for (c in s) when (c) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            '<' -> sb.append("\\u003c")
            '>' -> sb.append("\\u003e")
            else -> if (c.code < 0x20) sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
        }
        return sb.append('"').toString()
    }

    override fun dispose() = Unit

    private sealed interface Prereq {
        data object Ready : Prereq
        data class Missing(val html: String) : Prereq
    }

    companion object {
        /**
         * Tracks whether [CefApp.registerSchemeHandlerFactory] has succeeded for
         * `http://cline.local`. CEF rejects re-registration silently, so we
         * keep this app-wide flag.
         */
        private val schemeHandlerRegistered = AtomicBoolean(false)

        /** Kept for backwards compatibility with M2 callers; no longer used. */
        fun defaultCacheRoot(): Path {
            val home = Path.of(System.getProperty("user.home"))
            val dir = home.resolve(".cline").resolve("webview-cache")
            if (!Files.exists(dir)) Files.createDirectories(dir)
            return dir
        }
    }
}
