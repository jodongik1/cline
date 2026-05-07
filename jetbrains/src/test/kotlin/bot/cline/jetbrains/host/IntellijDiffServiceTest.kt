package bot.cline.jetbrains.host

import bot.cline.host.proto.CloseAllDiffsRequest
import bot.cline.host.proto.ContentDiff
import bot.cline.host.proto.GetDocumentTextRequest
import bot.cline.host.proto.OpenDiffRequest
import bot.cline.host.proto.OpenMultiFileDiffRequest
import bot.cline.host.proto.ReplaceTextRequest
import bot.cline.host.proto.SaveDocumentRequest
import bot.cline.host.proto.ScrollDiffRequest
import bot.cline.host.proto.TruncateDocumentRequest
import bot.cline.jetbrains.host.spi.IdeDiffEditor
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicReference

/**
 * Verifies the protobuf <-> SPI translation; the IntelliJ-backed
 * [bot.cline.jetbrains.host.intellij.IntellijIdeDiffEditor] needs a real
 * IDE harness, so we use a [FakeDiffEditor] here. Together with the SPI
 * contract this is enough to lock in cline-core's wire-level expectations.
 */
class IntellijDiffServiceTest {

    @Test
    fun `openDiff forwards path and content, returns assigned diff_id`() {
        val captured = AtomicReference<Pair<String, String>>()
        val fake = object : FakeDiffEditor() {
            override fun openDiff(path: String, content: String): String {
                captured.set(path to content)
                return "diff-1"
            }
        }
        val response = unary { obs ->
            IntellijDiffService(fake).openDiff(
                OpenDiffRequest.newBuilder().setPath("/repo/x.kt").setContent("hello").build(),
                obs,
            )
        }
        assertThat(captured.get()).isEqualTo("/repo/x.kt" to "hello")
        assertThat(response.diffId).isEqualTo("diff-1")
    }

    @Test
    fun `getDocumentText returns SPI content for diff_id`() {
        val fake = object : FakeDiffEditor() {
            override fun getDocumentText(diffId: String) = if (diffId == "d1") "live text" else ""
        }
        val response = unary { obs ->
            IntellijDiffService(fake).getDocumentText(
                GetDocumentTextRequest.newBuilder().setDiffId("d1").build(),
                obs,
            )
        }
        assertThat(response.content).isEqualTo("live text")
    }

    @Test
    fun `replaceText forwards range bounds`() {
        val captured = AtomicReference<List<Any>>()
        val fake = object : FakeDiffEditor() {
            override fun replaceText(diffId: String, content: String, startLine: Int, endLine: Int) {
                captured.set(listOf(diffId, content, startLine, endLine))
            }
        }
        unary<bot.cline.host.proto.ReplaceTextResponse> { obs ->
            IntellijDiffService(fake).replaceText(
                ReplaceTextRequest.newBuilder()
                    .setDiffId("d1").setContent("new").setStartLine(3).setEndLine(7).build(),
                obs,
            )
        }
        assertThat(captured.get()).isEqualTo(listOf("d1", "new", 3, 7))
    }

    @Test
    fun `truncateDocument forwards endLine`() {
        val captured = AtomicReference<Pair<String, Int>>()
        val fake = object : FakeDiffEditor() {
            override fun truncateDocument(diffId: String, endLine: Int) {
                captured.set(diffId to endLine)
            }
        }
        unary<bot.cline.host.proto.TruncateDocumentResponse> { obs ->
            IntellijDiffService(fake).truncateDocument(
                TruncateDocumentRequest.newBuilder().setDiffId("d1").setEndLine(42).build(),
                obs,
            )
        }
        assertThat(captured.get()).isEqualTo("d1" to 42)
    }

    @Test
    fun `saveDocument forwards diff_id`() {
        val captured = AtomicReference<String>()
        val fake = object : FakeDiffEditor() {
            override fun saveDocument(diffId: String): Boolean {
                captured.set(diffId); return true
            }
        }
        unary<bot.cline.host.proto.SaveDocumentResponse> { obs ->
            IntellijDiffService(fake).saveDocument(
                SaveDocumentRequest.newBuilder().setDiffId("d1").build(),
                obs,
            )
        }
        assertThat(captured.get()).isEqualTo("d1")
    }

    @Test
    fun `scrollDiff forwards line`() {
        val captured = AtomicReference<Pair<String, Int>>()
        val fake = object : FakeDiffEditor() {
            override fun scrollDiff(diffId: String, line: Int) { captured.set(diffId to line) }
        }
        unary<bot.cline.host.proto.ScrollDiffResponse> { obs ->
            IntellijDiffService(fake).scrollDiff(
                ScrollDiffRequest.newBuilder().setDiffId("d1").setLine(99).build(),
                obs,
            )
        }
        assertThat(captured.get()).isEqualTo("d1" to 99)
    }

    @Test
    fun `closeAllDiffs forwards`() {
        var called = false
        val fake = object : FakeDiffEditor() { override fun closeAllDiffs() { called = true } }
        unary<bot.cline.host.proto.CloseAllDiffsResponse> { obs ->
            IntellijDiffService(fake).closeAllDiffs(CloseAllDiffsRequest.getDefaultInstance(), obs)
        }
        assertThat(called).isTrue
    }

    @Test
    fun `openMultiFileDiff translates each ContentDiff`() {
        val captured = AtomicReference<Pair<String, List<IdeDiffEditor.FileDiff>>>()
        val fake = object : FakeDiffEditor() {
            override fun openMultiFileDiff(title: String, diffs: List<IdeDiffEditor.FileDiff>) {
                captured.set(title to diffs)
            }
        }
        val req = OpenMultiFileDiffRequest.newBuilder()
            .setTitle("My Diffs")
            .addDiffs(ContentDiff.newBuilder().setFilePath("/a.kt").setLeftContent("L1").setRightContent("R1").build())
            .addDiffs(ContentDiff.newBuilder().setFilePath("/b.kt").setLeftContent("L2").setRightContent("R2").build())
            .build()
        unary<bot.cline.host.proto.OpenMultiFileDiffResponse> { obs ->
            IntellijDiffService(fake).openMultiFileDiff(req, obs)
        }
        assertThat(captured.get().first).isEqualTo("My Diffs")
        assertThat(captured.get().second).containsExactly(
            IdeDiffEditor.FileDiff("/a.kt", "L1", "R1"),
            IdeDiffEditor.FileDiff("/b.kt", "L2", "R2"),
        )
    }

    private fun <T> unary(call: (StreamObserver<T>) -> Unit): T {
        val ref = AtomicReference<T>()
        call(object : StreamObserver<T> {
            override fun onNext(value: T) { ref.set(value) }
            override fun onError(t: Throwable) { throw t }
            override fun onCompleted() {}
        })
        return ref.get() ?: error("No response observed")
    }

    private open class FakeDiffEditor : IdeDiffEditor {
        override fun openDiff(path: String, content: String): String = ""
        override fun getDocumentText(diffId: String): String = ""
        override fun replaceText(diffId: String, content: String, startLine: Int, endLine: Int) = Unit
        override fun truncateDocument(diffId: String, endLine: Int) = Unit
        override fun saveDocument(diffId: String): Boolean = false
        override fun scrollDiff(diffId: String, line: Int) = Unit
        override fun closeAllDiffs() = Unit
        override fun openMultiFileDiff(title: String, diffs: List<IdeDiffEditor.FileDiff>) = Unit
    }
}
