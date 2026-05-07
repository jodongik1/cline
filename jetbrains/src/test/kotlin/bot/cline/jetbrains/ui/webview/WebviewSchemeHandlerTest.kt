package bot.cline.jetbrains.ui.webview

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class WebviewSchemeHandlerTest {

    private val factory = WebviewSchemeHandlerFactory()

    @Test
    fun `resolve normalizes the root path to index_html`() {
        assertThat(factory.resolve("http://cline.local/")).isEqualTo("index.html")
        assertThat(factory.resolve("http://cline.local")).isEqualTo("index.html")
    }

    @Test
    fun `resolve preserves nested asset paths`() {
        assertThat(factory.resolve("http://cline.local/assets/index.js")).isEqualTo("assets/index.js")
        assertThat(factory.resolve("http://cline.local/assets/icon.svg?v=1")).isEqualTo("assets/icon.svg")
    }

    @Test
    fun `resolve rejects path traversal`() {
        assertThat(factory.resolve("http://cline.local/../etc/passwd")).isNull()
        assertThat(factory.resolve("http://cline.local/assets/../../secret")).isNull()
    }

    @Test
    fun `mimeTypeFor maps the formats Vite emits`() {
        assertThat(factory.mimeTypeFor("a/b.html")).startsWith("text/html")
        assertThat(factory.mimeTypeFor("a/b.js")).startsWith("text/javascript")
        assertThat(factory.mimeTypeFor("a/b.css")).startsWith("text/css")
        assertThat(factory.mimeTypeFor("a/b.svg")).isEqualTo("image/svg+xml")
        assertThat(factory.mimeTypeFor("a/b.woff2")).isEqualTo("font/woff2")
        assertThat(factory.mimeTypeFor("a/b.mp4")).isEqualTo("video/mp4")
        assertThat(factory.mimeTypeFor("noext")).isEqualTo("application/octet-stream")
    }

    @Test
    fun `rootUrl helper produces the canonical URL`() {
        assertThat(WebviewSchemeHandlerFactory.rootUrl()).isEqualTo("http://cline.local/index.html")
        assertThat(WebviewSchemeHandlerFactory.rootUrl("assets/x.js")).isEqualTo("http://cline.local/assets/x.js")
    }

    @Test
    fun `patchIndexHtml strips Vite script and link tags, injects bootstrap and sentinel`() {
        val original = """
            <!doctype html>
            <html lang="en">
              <head>
                <meta charset="UTF-8" />
                <title>Cline Webview</title>
                <script type="module" crossorigin src="./assets/index.js"></script>
                <link rel="stylesheet" crossorigin href="./assets/index.css">
              </head>
              <body><div id="root"></div></body>
            </html>
        """.trimIndent()

        val patched = factory.patchIndexHtml(original)

        // Original Vite tags must be gone.
        assertThat(patched).doesNotContain("crossorigin")
        assertThat(patched).doesNotContain("<script type=\"module\" src=\"./assets/index.js\">")
        assertThat(patched).doesNotContain("<link rel=\"stylesheet\" href=\"./assets/index.css\">")

        // Bootstrap module imports the JS via dynamic import + injects CSS.
        assertThat(patched).contains("[cline-jetbrains] bootstrap entered")
        assertThat(patched).contains("import(\"./assets/index.js\")")
        assertThat(patched).contains("\"./assets/index.css\"")
        assertThat(patched).contains("[cline-jetbrains] bundle loaded")

        // Body-end sentinel proves </body> was reached during parse.
        assertThat(patched).contains("[cline-jetbrains] body-end reached")
        assertThat(patched).containsPattern("\\Q[cline-jetbrains] body-end reached\\E.*</script>\\s*</body>")

        // Buffering postMessage stub must be the first thing inside <head> so
        // it runs before any module script. Without it, the React bundle's
        // initial subscribe calls land before the Java-backed shim arrives
        // (executed via executeJavaScript on onLoadEnd) and get silently
        // dropped — the symptom is a blank tool-window panel.
        assertThat(patched).contains("window.standalonePostMessage")
        assertThat(patched).contains("__clineFlushPostMessages")
        assertThat(patched).containsPattern("<head>\\s*<script>\\(function\\(\\)\\{var b=\\[\\]")
    }
}
