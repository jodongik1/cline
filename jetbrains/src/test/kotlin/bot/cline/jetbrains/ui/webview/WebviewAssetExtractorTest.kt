package bot.cline.jetbrains.ui.webview

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class WebviewAssetExtractorTest {

    @Test
    fun `returns null when no bundle is on the classpath`(@TempDir dir: Path) {
        // Hostile classloader: returns nothing.
        val empty = object : ClassLoader(null) {}
        val result = WebviewAssetExtractor.extractTo(dir, empty)
        assertThat(result).isNull()
    }

    @Test
    fun `extracts index_html and assets from the real bundle`(@TempDir dir: Path) {
        val index = WebviewAssetExtractor.extractTo(dir)
        // The webview bundle ships with the build (copyWebviewAssets). If it's
        // missing we want this test to surface that — not silently skip.
        assertThat(index).isNotNull
        assertThat(Files.exists(index!!)).isTrue
        assertThat(index.fileName.toString()).isEqualTo("index.html")
        val assets = index.parent.resolve("assets")
        assertThat(Files.isDirectory(assets)).isTrue
    }

    @Test
    fun `repeated extractions reuse the same directory`(@TempDir dir: Path) {
        val first = WebviewAssetExtractor.extractTo(dir)!!
        val mtime = Files.getLastModifiedTime(first)
        Thread.sleep(20)
        val second = WebviewAssetExtractor.extractTo(dir)!!
        assertThat(second).isEqualTo(first)
        assertThat(Files.getLastModifiedTime(second)).isEqualTo(mtime)
    }
}
