package bot.cline.jetbrains.ui.webview

import java.io.IOException
import java.net.JarURLConnection
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Extracts the bundled webview assets from the plugin classpath into a target
 * directory so JCEF can load them via a `file://` URL.
 *
 * Uses a deterministic content hash for the destination subdirectory: a fresh
 * extraction is only performed when the bundle changes, so repeated tool window
 * opens are cheap.
 */
object WebviewAssetExtractor {

    /** Returns the path to `index.html`, or `null` when the bundle is absent. */
    fun extractTo(rootDir: Path, classLoader: ClassLoader = WebviewAssetExtractor::class.java.classLoader): Path? {
        val indexResource = "webview/index.html"
        val indexUrl = classLoader.getResource(indexResource) ?: return null

        val targetDir = rootDir.resolve(versionTag(indexUrl))
        val target = targetDir.resolve("index.html")
        if (Files.exists(target)) return target

        Files.createDirectories(targetDir)
        copyResources("webview", targetDir, classLoader)
        return target.takeIf(Files::exists)
    }

    /**
     * Stable per-bundle directory name. We try the JAR `LastModified`; if the
     * resource is loaded directly from disk during dev (`./gradlew runIde`),
     * fall back to a hash of the URL path.
     */
    private fun versionTag(indexUrl: java.net.URL): String {
        val conn = runCatching { indexUrl.openConnection() }.getOrNull()
        val stamp = if (conn is JarURLConnection) conn.lastModified else 0L
        return if (stamp != 0L) stamp.toString() else Integer.toHexString(indexUrl.toString().hashCode())
    }

    /**
     * Copy all classpath resources under [resourceRoot] to [targetDir]. Works
     * for both jar-packaged and exploded resource roots.
     */
    private fun copyResources(resourceRoot: String, targetDir: Path, classLoader: ClassLoader) {
        val urls = classLoader.getResources(resourceRoot).toList()
        if (urls.isEmpty()) return
        urls.forEach { url ->
            when (url.protocol) {
                "file" -> copyFromDir(Path.of(url.toURI()), targetDir)
                "jar" -> copyFromJar(url as java.net.URL, resourceRoot, targetDir)
                else -> throw IOException("Unsupported resource protocol: ${url.protocol}")
            }
        }
    }

    private fun copyFromDir(srcDir: Path, dstDir: Path) {
        Files.walk(srcDir).use { stream ->
            stream.forEach { src ->
                val rel = srcDir.relativize(src).toString()
                val dst = if (rel.isEmpty()) dstDir else dstDir.resolve(rel)
                if (Files.isDirectory(src)) Files.createDirectories(dst)
                else { Files.createDirectories(dst.parent); Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING) }
            }
        }
    }

    private fun copyFromJar(jarUrl: java.net.URL, resourceRoot: String, dstDir: Path) {
        val conn = jarUrl.openConnection() as JarURLConnection
        val jar = conn.jarFile
        val entries = jar.entries()
        val prefix = if (resourceRoot.endsWith("/")) resourceRoot else "$resourceRoot/"
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (!entry.name.startsWith(prefix)) continue
            val rel = entry.name.removePrefix(prefix)
            val dst = if (rel.isEmpty()) dstDir else dstDir.resolve(rel)
            if (entry.isDirectory) {
                Files.createDirectories(dst)
            } else {
                Files.createDirectories(dst.parent)
                jar.getInputStream(entry).use { Files.copy(it, dst, StandardCopyOption.REPLACE_EXISTING) }
            }
        }
    }
}
