package bot.cline.jetbrains.ui.webview

import com.intellij.openapi.diagnostic.Logger
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.callback.CefCallback
import org.cef.callback.CefSchemeHandlerFactory
import org.cef.handler.CefResourceHandler
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import java.io.InputStream
import java.net.URI
import java.util.Locale

/**
 * Serves the bundled `webview-ui/build/` assets to JCEF over an `http://` URL
 * with a fixed dummy host (`cline.local`). Using an HTTP origin (instead of
 * `file://`) lets Chromium load Vite's ES modules and `crossorigin` scripts
 * the same way it would for a real web app — `file://` would silently block
 * them.
 *
 * Resources are read straight from the plugin classpath (`webview/<path>`),
 * so the only state we hold per request is the open [InputStream].
 */
class WebviewSchemeHandlerFactory(
    private val resourceRoot: String = "webview",
    private val classLoader: ClassLoader = WebviewSchemeHandlerFactory::class.java.classLoader,
    /**
     * Returns the `<style>` block to inject for the current IDE theme. Called
     * fresh on every `index.html` request so the user gets the right preset
     * for the active LaF without restarting the IDE.
     */
    private val themeCssProvider: () -> String = { DARK_THEME_VARS },
) : CefSchemeHandlerFactory {

    companion object {
        const val SCHEME: String = "http"
        const val DOMAIN: String = "cline.local"
        fun rootUrl(path: String = "index.html"): String = "$SCHEME://$DOMAIN/${path.trimStart('/')}"

        // Match <link rel="stylesheet" href="./assets/foo.css">.
        private val INLINE_LINK_RE = Regex(
            """<link[^>]*rel=["']stylesheet["'][^>]*href=["']([^"']+)["'][^>]*/?>""",
        )
        // Match <script ATTRS src="./assets/foo.js" MORE_ATTRS></script>.
        private val INLINE_SCRIPT_RE = Regex(
            """<script\s+([^>]*?)\s*src=["']([^"']+)["']([^>]*)></script>""",
        )

        /**
         * Defaults for the `--vscode-*` CSS variables that `webview-ui` reads
         * (see `webview-ui/src/theme.css`). Inside VSCode the host injects
         * these from the active editor theme; in JCEF nothing does, so the
         * `var(--vscode-foo)` lookups fall back to nothing and the panel ends
         * up white-on-white. The two presets mirror VSCode "Dark+" / "Light+"
         * defaults — the plugin picks one based on the IntelliJ LaF, and live
         * theme switches re-inject via `executeJavaScript`.
         *
         * The `<style>` carries `id="cline-theme"` so the live-update path can
         * find and replace it without parsing the document.
         */
        const val THEME_STYLE_ID: String = "cline-theme"

        val DARK_THEME_VARS: String = """
            <style id="$THEME_STYLE_ID">:root {
              --vscode-foreground: #cccccc;
              --vscode-disabledForeground: rgba(204,204,204,0.5);
              --vscode-errorForeground: #f48771;
              --vscode-errorForeground-rgb: 244,135,113;
              --vscode-descriptionForeground: rgba(204,204,204,0.6);
              --vscode-icon-foreground: #c5c5c5;
              --vscode-focusBorder: #007fd4;
              --vscode-contrastActiveBorder: transparent;
              --vscode-widget-shadow: rgba(0,0,0,0.36);
              --vscode-widget-border: #303031;
              --vscode-selection-background: rgba(56,128,196,0.5);
              --vscode-textBlockQuote-background: rgba(127,127,127,0.1);
              --vscode-textBlockQuote-foreground: #cccccc;
              --vscode-textBlockQuote-border: rgba(0,122,204,0.5);
              --vscode-textCodeBlock-background: rgba(10,10,10,0.4);
              --vscode-textLink-foreground: #3794ff;
              --vscode-textLink-activeForeground: #3794ff;
              --vscode-textPreformat-foreground: #d7ba7d;
              --vscode-textPreformat-background: rgba(127,127,127,0.1);
              --vscode-textSeparator-foreground: rgba(204,204,204,0.18);

              --vscode-editor-background: #1e1e1e;
              --vscode-editor-foreground: #d4d4d4;
              --vscode-editor-border: transparent;
              --vscode-editor-foldPlaceholderForeground: #808080;
              --vscode-editor-inactiveSelectionBackground: rgba(58,61,65,0.5);
              --vscode-editor-findMatchHighlightBackground: rgba(234,92,0,0.33);
              --vscode-editor-line-height: 1.5em;
              --vscode-editorError-foreground: #f48771;
              --vscode-editorWarning-foreground: #cca700;
              --vscode-editorWidget-background: #252526;
              --vscode-editorWidget-border: #303031;
              --vscode-editorGroup-border: #444444;
              --vscode-editorGroupHeader-tabsBackground: #252526;

              --vscode-dropdown-background: #3c3c3c;
              --vscode-dropdown-foreground: #f0f0f0;
              --vscode-dropdown-border: #3c3c3c;
              --vscode-dropdown-listBackground: #3c3c3c;

              --vscode-quickInputList-focusBackground: #04395e;
              --vscode-quickInputList-focusForeground: #ffffff;

              --vscode-sideBar-background: #252526;
              --vscode-sideBar-foreground: #cccccc;
              --vscode-sideBarSectionHeader-background: rgba(128,128,128,0.2);
              --vscode-sideBarSectionHeader-foreground: #cccccc;
              --vscode-sideBarSectionHeader-border: rgba(255,255,255,0.05);
              --vscode-panel-border: rgba(128,128,128,0.35);
              --vscode-panelTitle-activeForeground: #e7e7e7;
              --vscode-panelTitle-inactiveForeground: rgba(231,231,231,0.6);
              --vscode-panelTitle-activeBorder: #e7e7e7;

              --vscode-input-background: #3c3c3c;
              --vscode-input-foreground: #cccccc;
              --vscode-input-border: #3c3c3c;
              --vscode-input-placeholderForeground: rgba(204,204,204,0.5);
              --vscode-inputOption-activeBackground: rgba(14,99,156,0.4);
              --vscode-inputOption-activeBorder: #007acc;
              --vscode-inputValidation-errorBackground: #5a1d1d;
              --vscode-inputValidation-errorForeground: #ffffff;
              --vscode-inputValidation-errorBorder: #be1100;
              --vscode-inputValidation-warningBackground: #352a05;
              --vscode-inputValidation-warningForeground: #ffffff;
              --vscode-inputValidation-warningBorder: #b89500;

              --vscode-button-background: #0e639c;
              --vscode-button-hoverBackground: #1177bb;
              --vscode-button-foreground: #ffffff;
              --vscode-button-border: transparent;
              --vscode-button-separator: rgba(255,255,255,0.4);
              --vscode-button-secondaryBackground: #3a3d41;
              --vscode-button-secondaryHoverBackground: #45494e;
              --vscode-button-secondaryForeground: #ffffff;

              --vscode-list-activeSelectionBackground: #04395e;
              --vscode-list-activeSelectionForeground: #ffffff;
              --vscode-list-inactiveSelectionBackground: #37373d;
              --vscode-list-inactiveSelectionForeground: #cccccc;
              --vscode-list-hoverBackground: #2a2d2e;
              --vscode-list-hoverForeground: #cccccc;
              --vscode-list-focusBackground: #04395e;
              --vscode-list-focusForeground: #ffffff;
              --vscode-list-dropBackground: #383b3d;

              --vscode-menu-background: #252526;
              --vscode-menu-foreground: #cccccc;
              --vscode-menu-border: rgba(0,0,0,0);
              --vscode-menu-selectionBackground: #04395e;
              --vscode-menu-selectionForeground: #ffffff;
              --vscode-menu-separatorBackground: rgba(204,204,204,0.18);
              --vscode-menu-shadow: rgba(0,0,0,0.36);

              --vscode-toolbar-background: transparent;
              --vscode-toolbar-hoverBackground: rgba(90,93,94,0.31);
              --vscode-toolbar-activeBackground: rgba(99,102,103,0.31);

              --vscode-badge-foreground: #ffffff;
              --vscode-badge-background: #4d4d4d;

              --vscode-banner-background: #2c2c2d;
              --vscode-banner-foreground: #cccccc;
              --vscode-banner-iconForeground: #75beff;

              --vscode-notificationsInfoIcon-foreground: #75beff;
              --vscode-notificationsWarningIcon-foreground: #cca700;
              --vscode-notificationsErrorIcon-foreground: #f48771;

              --vscode-problemsErrorIcon-foreground: #f14c4c;
              --vscode-problemsWarningIcon-foreground: #cca700;
              --vscode-problemsInfoIcon-foreground: #75beff;
              --vscode-testing-iconFailed: #f14c4c;
              --vscode-testing-iconPassed: #73c991;

              --vscode-diffEditor-insertedTextBackground: rgba(155,185,85,0.2);
              --vscode-diffEditor-removedTextBackground: rgba(255,0,0,0.2);
              --vscode-diffEditor-insertedLineBackground: rgba(155,185,85,0.2);
              --vscode-diffEditor-removedLineBackground: rgba(255,0,0,0.2);

              --vscode-charts-green: #89d185;
              --vscode-charts-yellow: #cca700;
              --vscode-charts-red: #f48771;
              --vscode-charts-blue: #3794ff;

              --vscode-progressBar-background: #0e70c0;
              --vscode-activityWarningBadge-background: rgba(255,255,0,0.4);
              --vscode-symbolIcon-folderForeground: #c5c5c5;

              --vscode-debugTokenExpression-name: #c586c0;
              --vscode-debugTokenExpression-number: #b5cea8;
              --vscode-debugTokenExpression-string: #ce9178;
              --vscode-debugTokenExpression-type: #4ec9b0;

              --vscode-terminal-ansiBlue: #2472c8;
              --vscode-terminal-ansiGreen: #0dbc79;
              --vscode-terminal-ansiRed: #cd3131;

              --vscode-scrollbarSlider-background: rgba(121,121,121,0.4);
              --vscode-scrollbarSlider-hoverBackground: rgba(100,100,100,0.7);
              --vscode-scrollbarSlider-activeBackground: rgba(191,191,191,0.4);

              --vscode-font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "Helvetica Neue", sans-serif;
              --vscode-font-weight: normal;
              --vscode-font-size: 13px;
              --vscode-editor-font-family: "SF Mono", Menlo, Monaco, Consolas, "Courier New", monospace;
              --vscode-editor-font-size: 13px;
              --vscode-editor-font-weight: normal;
            }
            html, body { background: var(--vscode-sideBar-background); color: var(--vscode-foreground); }
            </style>
        """.trimIndent()

        val LIGHT_THEME_VARS: String = """
            <style id="$THEME_STYLE_ID">:root {
              --vscode-foreground: #000000;
              --vscode-disabledForeground: rgba(97,97,97,0.5);
              --vscode-errorForeground: #a1260d;
              --vscode-errorForeground-rgb: 161,38,13;
              --vscode-descriptionForeground: rgba(0,0,0,0.7);
              --vscode-icon-foreground: #424242;
              --vscode-focusBorder: #0090f1;
              --vscode-contrastActiveBorder: transparent;
              --vscode-widget-shadow: rgba(0,0,0,0.16);
              --vscode-widget-border: #d4d4d4;
              --vscode-selection-background: rgba(173,214,255,0.5);
              --vscode-textBlockQuote-background: rgba(127,127,127,0.1);
              --vscode-textBlockQuote-foreground: #000000;
              --vscode-textBlockQuote-border: rgba(0,122,204,0.5);
              --vscode-textCodeBlock-background: rgba(220,220,220,0.4);
              --vscode-textLink-foreground: #006ab1;
              --vscode-textLink-activeForeground: #006ab1;
              --vscode-textPreformat-foreground: #a31515;
              --vscode-textPreformat-background: rgba(220,220,220,0.4);
              --vscode-textSeparator-foreground: rgba(0,0,0,0.18);

              --vscode-editor-background: #ffffff;
              --vscode-editor-foreground: #000000;
              --vscode-editor-border: transparent;
              --vscode-editor-foldPlaceholderForeground: #808080;
              --vscode-editor-inactiveSelectionBackground: rgba(229,229,229,0.5);
              --vscode-editor-findMatchHighlightBackground: rgba(234,92,0,0.33);
              --vscode-editor-line-height: 1.5em;
              --vscode-editorError-foreground: #e51400;
              --vscode-editorWarning-foreground: #bf8803;
              --vscode-editorWidget-background: #f3f3f3;
              --vscode-editorWidget-border: #c8c8c8;
              --vscode-editorGroup-border: #e7e7e7;
              --vscode-editorGroupHeader-tabsBackground: #f3f3f3;

              --vscode-dropdown-background: #ffffff;
              --vscode-dropdown-foreground: #000000;
              --vscode-dropdown-border: #cecece;
              --vscode-dropdown-listBackground: #ffffff;

              --vscode-quickInputList-focusBackground: #0060c0;
              --vscode-quickInputList-focusForeground: #ffffff;

              --vscode-sideBar-background: #f3f3f3;
              --vscode-sideBar-foreground: #000000;
              --vscode-sideBarSectionHeader-background: rgba(0,0,0,0);
              --vscode-sideBarSectionHeader-foreground: #000000;
              --vscode-sideBarSectionHeader-border: rgba(97,97,97,0.19);
              --vscode-panel-border: rgba(128,128,128,0.35);
              --vscode-panelTitle-activeForeground: #424242;
              --vscode-panelTitle-inactiveForeground: rgba(66,66,66,0.75);
              --vscode-panelTitle-activeBorder: #424242;

              --vscode-input-background: #ffffff;
              --vscode-input-foreground: #000000;
              --vscode-input-border: #cecece;
              --vscode-input-placeholderForeground: #767676;
              --vscode-inputOption-activeBackground: rgba(0,144,241,0.4);
              --vscode-inputOption-activeBorder: #007acc;
              --vscode-inputValidation-errorBackground: #f2dede;
              --vscode-inputValidation-errorForeground: #000000;
              --vscode-inputValidation-errorBorder: #be1100;
              --vscode-inputValidation-warningBackground: #f6f5d2;
              --vscode-inputValidation-warningForeground: #000000;
              --vscode-inputValidation-warningBorder: #b89500;

              --vscode-button-background: #007acc;
              --vscode-button-hoverBackground: #0062a3;
              --vscode-button-foreground: #ffffff;
              --vscode-button-border: transparent;
              --vscode-button-separator: rgba(255,255,255,0.4);
              --vscode-button-secondaryBackground: #5f6a79;
              --vscode-button-secondaryHoverBackground: #4c5561;
              --vscode-button-secondaryForeground: #ffffff;

              --vscode-list-activeSelectionBackground: #0060c0;
              --vscode-list-activeSelectionForeground: #ffffff;
              --vscode-list-inactiveSelectionBackground: #e4e6f1;
              --vscode-list-inactiveSelectionForeground: #000000;
              --vscode-list-hoverBackground: #f0f0f0;
              --vscode-list-hoverForeground: #000000;
              --vscode-list-focusBackground: #0060c0;
              --vscode-list-focusForeground: #ffffff;
              --vscode-list-dropBackground: #d6ebff;

              --vscode-menu-background: #ffffff;
              --vscode-menu-foreground: #616161;
              --vscode-menu-border: rgba(0,0,0,0);
              --vscode-menu-selectionBackground: #0060c0;
              --vscode-menu-selectionForeground: #ffffff;
              --vscode-menu-separatorBackground: #d4d4d4;
              --vscode-menu-shadow: rgba(0,0,0,0.16);

              --vscode-toolbar-background: transparent;
              --vscode-toolbar-hoverBackground: rgba(184,184,184,0.31);
              --vscode-toolbar-activeBackground: rgba(166,166,166,0.31);

              --vscode-badge-foreground: #ffffff;
              --vscode-badge-background: #c4c4c4;

              --vscode-banner-background: #d6ebff;
              --vscode-banner-foreground: #000000;
              --vscode-banner-iconForeground: #006ab1;

              --vscode-notificationsInfoIcon-foreground: #006ab1;
              --vscode-notificationsWarningIcon-foreground: #bf8803;
              --vscode-notificationsErrorIcon-foreground: #a1260d;

              --vscode-problemsErrorIcon-foreground: #e51400;
              --vscode-problemsWarningIcon-foreground: #bf8803;
              --vscode-problemsInfoIcon-foreground: #1a85ff;
              --vscode-testing-iconFailed: #e51400;
              --vscode-testing-iconPassed: #388a34;

              --vscode-diffEditor-insertedTextBackground: rgba(155,185,85,0.2);
              --vscode-diffEditor-removedTextBackground: rgba(255,0,0,0.2);
              --vscode-diffEditor-insertedLineBackground: rgba(155,185,85,0.2);
              --vscode-diffEditor-removedLineBackground: rgba(255,0,0,0.2);

              --vscode-charts-green: #388a34;
              --vscode-charts-yellow: #bf8803;
              --vscode-charts-red: #a1260d;
              --vscode-charts-blue: #1a85ff;

              --vscode-progressBar-background: #0e70c0;
              --vscode-activityWarningBadge-background: rgba(255,255,0,0.4);
              --vscode-symbolIcon-folderForeground: #424242;

              --vscode-debugTokenExpression-name: #9b46b0;
              --vscode-debugTokenExpression-number: #098658;
              --vscode-debugTokenExpression-string: #a31515;
              --vscode-debugTokenExpression-type: #267f99;

              --vscode-terminal-ansiBlue: #0451a5;
              --vscode-terminal-ansiGreen: #00bc00;
              --vscode-terminal-ansiRed: #cd3131;

              --vscode-scrollbarSlider-background: rgba(100,100,100,0.4);
              --vscode-scrollbarSlider-hoverBackground: rgba(100,100,100,0.7);
              --vscode-scrollbarSlider-activeBackground: rgba(0,0,0,0.6);

              --vscode-font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "Helvetica Neue", sans-serif;
              --vscode-font-weight: normal;
              --vscode-font-size: 13px;
              --vscode-editor-font-family: "SF Mono", Menlo, Monaco, Consolas, "Courier New", monospace;
              --vscode-editor-font-size: 13px;
              --vscode-editor-font-weight: normal;
            }
            html, body { background: var(--vscode-sideBar-background); color: var(--vscode-foreground); }
            </style>
        """.trimIndent()
    }

    private val log = Logger.getInstance(WebviewSchemeHandlerFactory::class.java)

    override fun create(browser: CefBrowser?, frame: CefFrame?, schemeName: String?, request: CefRequest?): CefResourceHandler? {
        val url = request?.url ?: return null.also { log.warn("Webview scheme: null request") }
        val resolved = resolve(url)
        if (resolved == null) {
            log.warn("Webview scheme: 404 (rejected) for $url")
            return EmptyHandler(404)
        }
        val stream = classLoader.getResourceAsStream("$resourceRoot/$resolved")
        if (stream == null) {
            log.warn("Webview scheme: 404 (not found) for $resourceRoot/$resolved (url=$url)")
            return EmptyHandler(404)
        }
        // Always buffer fully so we can declare Content-Length up front.
        val raw = stream.use { it.readAllBytes() }
        val body = if (resolved.endsWith("index.html")) {
            patchIndexHtml(raw.toString(Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
        } else raw
        log.info("Webview scheme: 200 $resolved (${mimeTypeFor(resolved)}, ${body.size} B)")
        return ByteArrayResourceHandler(body, mimeTypeFor(resolved))
    }

    /**
     * Rewrite Vite's `index.html` to:
     *   1. Drop Vite's `crossorigin` attribute — same-origin loads through our
     *      scheme handler don't need CORS.
     *   2. Inject a *buffering* `window.standalonePostMessage` synchronously
     *      at the top of `<head>`. The real implementation lands later via
     *      `executeJavaScript` after `onLoadEnd`, but the React bundle starts
     *      posting messages as soon as it mounts — without the buffer those
     *      early messages are dropped, and the UI gets stuck on a blank
     *      screen waiting for state. The flush hook re-installs and replays.
     *   3. Replace the `<script type="module" src="…">` and the
     *      `<link rel="stylesheet" href="…">` with a single bootstrap
     *      `<script type="module">` that **dynamically** imports the JS and
     *      injects the CSS via DOM. The HTML parser was previously skipping
     *      sub-resource requests for `<script src>` declared in `<head>`;
     *      moving the fetches into module-runtime code paths reliably routes
     *      them through our scheme handler.
     *   4. Append a body-end `<script>` that pings idea.log so we can verify
     *      the HTML body was actually parsed end-to-end.
     */
    internal fun patchIndexHtml(html: String): String {
        var out = html.replace(" crossorigin", "")

        val cssHrefs = mutableListOf<String>()
        val jsSrcs = mutableListOf<String>()
        out = INLINE_LINK_RE.replace(out) { match ->
            cssHrefs += match.groupValues[1]
            ""
        }
        out = INLINE_SCRIPT_RE.replace(out) { match ->
            jsSrcs += match.groupValues[2]
            ""
        }

        // Synchronous shim — runs before module scripts. Buffers postMessage
        // calls until the Java-backed implementation is installed.
        val bufferShim = """
            <script>(function(){var b=[];window.standalonePostMessage=function(m){b.push(m);};window.__clineFlushPostMessages=function(real){window.standalonePostMessage=real;while(b.length)real(b.shift());};})();</script>
        """.trimIndent()
        val themeCss = themeCssProvider()
        out = if ("<head>" in out) out.replace("<head>", "<head>$bufferShim$themeCss") else bufferShim + themeCss + out

        val bootstrapJs = buildString {
            append("console.log('[cline-jetbrains] bootstrap entered');\n")
            cssHrefs.forEach { href ->
                append("(function(){var l=document.createElement('link');l.rel='stylesheet';l.href=")
                append(JSON_QUOTE(href))
                append(";document.head.appendChild(l);})();\n")
            }
            jsSrcs.forEach { src ->
                append("import(")
                append(JSON_QUOTE(src))
                append(").then(()=>console.log('[cline-jetbrains] bundle loaded'))")
                append(".catch(e=>console.error('[cline-jetbrains] bundle import failed:',e));\n")
            }
        }
        val bootstrapTag = "<script type=\"module\">$bootstrapJs</script>"
        out = if ("</head>" in out) out.replace("</head>", "$bootstrapTag</head>") else out + bootstrapTag

        val sentinel = "<script>console.log('[cline-jetbrains] body-end reached');</script>"
        out = if ("</body>" in out) out.replace("</body>", "$sentinel</body>") else out + sentinel
        return out
    }

    /** Quote a string as a JSON literal — safe for embedding in a JS source. */
    private val JSON_QUOTE: (String) -> String = { s ->
        val sb = StringBuilder(s.length + 2).append('"')
        for (c in s) when (c) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '<' -> sb.append("\\u003c")
            '>' -> sb.append("\\u003e")
            else -> if (c.code < 0x20) sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
        }
        sb.append('"').toString()
    }

    /** Convert a request URL into a classpath sub-path under `resourceRoot`. */
    internal fun resolve(url: String): String? = try {
        val uri = URI.create(url)
        val path = uri.path?.removePrefix("/").orEmpty().ifEmpty { "index.html" }
        // Disallow path traversal — keep us inside `webview/`.
        if (path.contains("..")) null else path
    } catch (_: IllegalArgumentException) { null }

    /**
     * Bare MIME type — no `; charset=` suffix. CEF's [CefResponse.setMimeType]
     * expects only the type/subtype; if it sees parameters it falls back to a
     * generic handler and Chromium ends up rendering text/html as plain text
     * (the document gets wrapped in a single <pre> and no `<script>` runs).
     * Charset is conveyed separately via the explicit Content-Type header in
     * [ByteArrayResourceHandler.getResponseHeaders].
     */
    internal fun mimeTypeFor(path: String): String = when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "text/javascript"
        "css" -> "text/css"
        "json", "map" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "ico" -> "image/x-icon"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "wasm" -> "application/wasm"
        else -> "application/octet-stream"
    }
}

/** Streams a single classpath resource to JCEF in CEF's chunked read-protocol. */
internal class ClasspathResourceHandler(
    private val stream: InputStream,
    private val mimeType: String,
) : CefResourceHandler {

    private var contentLength: Long = -1

    override fun processRequest(request: CefRequest?, callback: CefCallback?): Boolean {
        callback?.Continue()
        return true
    }

    override fun getResponseHeaders(response: CefResponse?, responseLength: IntRef?, redirectUrl: StringRef?) {
        response?.status = 200
        response?.statusText = "OK"
        response?.mimeType = mimeType
        // Allow webview JS to fetch sibling assets / call our JBCefJSQuery
        // without CORS preflight surprises.
        response?.setHeaderByName("Access-Control-Allow-Origin", "*", true)
        response?.setHeaderByName("Cache-Control", "no-cache", true)
        responseLength?.set(-1) // unknown — keep reading until EOF
    }

    override fun readResponse(out: ByteArray?, bytesToRead: Int, bytesRead: IntRef?, callback: CefCallback?): Boolean {
        if (out == null || bytesRead == null) return false
        val n = stream.read(out, 0, bytesToRead.coerceAtMost(out.size))
        if (n <= 0) {
            bytesRead.set(0)
            runCatching { stream.close() }
            return false
        }
        bytesRead.set(n)
        return true
    }

    override fun cancel() { runCatching { stream.close() } }
}

/** Streams a fully-buffered byte array — used when we need to rewrite content. */
internal class ByteArrayResourceHandler(
    private val bytes: ByteArray,
    private val mimeType: String,
) : CefResourceHandler {
    private var offset = 0
    override fun processRequest(request: CefRequest?, callback: CefCallback?): Boolean {
        callback?.Continue(); return true
    }
    override fun getResponseHeaders(response: CefResponse?, responseLength: IntRef?, redirectUrl: StringRef?) {
        response?.status = 200
        response?.statusText = "OK"
        response?.mimeType = mimeType
        response?.setHeaderByName("Access-Control-Allow-Origin", "*", true)
        response?.setHeaderByName("Cache-Control", "no-cache", true)
        responseLength?.set(bytes.size)
    }
    override fun readResponse(out: ByteArray?, bytesToRead: Int, bytesRead: IntRef?, callback: CefCallback?): Boolean {
        if (out == null || bytesRead == null || offset >= bytes.size) { bytesRead?.set(0); return false }
        val n = minOf(bytesToRead, out.size, bytes.size - offset)
        System.arraycopy(bytes, offset, out, 0, n)
        offset += n
        bytesRead.set(n)
        // CEF protocol: as long as we wrote bytes, return true. The next call
        // (with offset == bytes.size) hits the early-return above with
        // bytesRead=0 and returns false to signal EOF. Returning false here on
        // the last chunk causes Chromium to drop the trailing data — which in
        // turn means inline `<script>` blocks at the end of <head>/<body>
        // are never parsed.
        return true
    }
    override fun cancel() = Unit
}

/** Returns a fixed status with no body — used for 404s and the like. */
internal class EmptyHandler(private val status: Int) : CefResourceHandler {
    override fun processRequest(request: CefRequest?, callback: CefCallback?): Boolean { callback?.Continue(); return true }
    override fun getResponseHeaders(response: CefResponse?, responseLength: IntRef?, redirectUrl: StringRef?) {
        response?.status = status
        responseLength?.set(0)
    }
    override fun readResponse(out: ByteArray?, bytesToRead: Int, bytesRead: IntRef?, callback: CefCallback?): Boolean {
        bytesRead?.set(0); return false
    }
    override fun cancel() = Unit
}
