package bot.cline.jetbrains.host

import bot.cline.host.proto.FileExtensionList
import bot.cline.host.proto.GetActiveEditorRequest
import bot.cline.host.proto.GetOpenTabsRequest
import bot.cline.host.proto.GetVisibleTabsRequest
import bot.cline.host.proto.OpenFileRequest
import bot.cline.host.proto.OpenSettingsRequest
import bot.cline.host.proto.ShowInputBoxRequest
import bot.cline.host.proto.ShowMessageRequest
import bot.cline.host.proto.ShowMessageRequestOptions
import bot.cline.host.proto.ShowMessageType
import bot.cline.host.proto.ShowOpenDialogueRequest
import bot.cline.host.proto.ShowOpenDialogueFilterOption
import bot.cline.host.proto.ShowSaveDialogOptions
import bot.cline.host.proto.ShowSaveDialogRequest
import bot.cline.host.proto.ShowTextDocumentRequest
import bot.cline.jetbrains.host.spi.IdeWindow
import io.grpc.stub.StreamObserver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicReference

class IntellijWindowServiceTest {

    @Test
    fun `showMessage forwards type, message and items to IdeWindow`() {
        val captured = AtomicReference<Triple<IdeWindow.MessageType, String, List<String>>>()
        val window = object : FakeIdeWindow() {
            override fun showMessage(type: IdeWindow.MessageType, message: String, items: List<String>, modal: Boolean, detail: String?): String? {
                captured.set(Triple(type, message, items))
                return items.firstOrNull()
            }
        }
        val service = IntellijWindowService(window)

        val response = unary { obs ->
            service.showMessage(
                ShowMessageRequest.newBuilder()
                    .setType(ShowMessageType.WARNING)
                    .setMessage("Be careful")
                    .setOptions(ShowMessageRequestOptions.newBuilder().addItems("OK").addItems("Cancel"))
                    .build(),
                obs,
            )
        }
        assertThat(captured.get()).isEqualTo(Triple(IdeWindow.MessageType.WARNING, "Be careful", listOf("OK", "Cancel")))
        assertThat(response.selectedOption).isEqualTo("OK")
    }

    @Test
    fun `showMessage returns no selection for plain notifications`() {
        val window = object : FakeIdeWindow() {
            override fun showMessage(type: IdeWindow.MessageType, message: String, items: List<String>, modal: Boolean, detail: String?) = null
        }
        val service = IntellijWindowService(window)
        val response = unary { obs ->
            service.showMessage(ShowMessageRequest.newBuilder().setMessage("Hi").build(), obs)
        }
        assertThat(response.hasSelectedOption()).isFalse
    }

    @Test
    fun `showInputBox returns the user's response when provided`() {
        val window = object : FakeIdeWindow() {
            override fun showInputBox(title: String, prompt: String?, defaultValue: String?) = "$title:${defaultValue ?: ""}"
        }
        val service = IntellijWindowService(window)
        val response = unary { obs ->
            service.showInputBox(
                ShowInputBoxRequest.newBuilder().setTitle("Pick").setValue("default").build(),
                obs,
            )
        }
        assertThat(response.response).isEqualTo("Pick:default")
    }

    @Test
    fun `showInputBox response is empty when user cancels`() {
        val window = object : FakeIdeWindow() { override fun showInputBox(title: String, prompt: String?, defaultValue: String?) = null }
        val service = IntellijWindowService(window)
        val response = unary { obs ->
            service.showInputBox(ShowInputBoxRequest.newBuilder().setTitle("x").build(), obs)
        }
        assertThat(response.hasResponse()).isFalse
    }

    @Test
    fun `openFile returns an empty response on success`() {
        val opened = AtomicReference<String>()
        val window = object : FakeIdeWindow() {
            override fun openFile(path: String, preview: Boolean, preserveFocus: Boolean): Boolean {
                opened.set(path); return true
            }
        }
        val service = IntellijWindowService(window)
        unary { obs ->
            service.openFile(OpenFileRequest.newBuilder().setFilePath("/tmp/x.txt").build(), obs)
        }
        assertThat(opened.get()).isEqualTo("/tmp/x.txt")
    }

    @Test
    fun `showTextDocument returns the resolved path and active flag`() {
        val window = object : FakeIdeWindow() {
            override fun openFile(path: String, preview: Boolean, preserveFocus: Boolean) = true
        }
        val service = IntellijWindowService(window)
        val response = unary { obs ->
            service.showTextDocument(
                ShowTextDocumentRequest.newBuilder().setPath("/tmp/y.kt").build(),
                obs,
            )
        }
        assertThat(response.documentPath).isEqualTo("/tmp/y.kt")
        assertThat(response.isActive).isTrue
    }

    @Test
    fun `getOpenTabs and getVisibleTabs forward IdeWindow listings`() {
        val window = object : FakeIdeWindow() {
            override fun openTabPaths() = listOf("/a", "/b")
            override fun visibleTabPaths() = listOf("/a")
        }
        val service = IntellijWindowService(window)
        val open = unary { obs -> service.getOpenTabs(GetOpenTabsRequest.getDefaultInstance(), obs) }
        val visible = unary { obs -> service.getVisibleTabs(GetVisibleTabsRequest.getDefaultInstance(), obs) }
        assertThat(open.pathsList).containsExactly("/a", "/b")
        assertThat(visible.pathsList).containsExactly("/a")
    }

    @Test
    fun `getActiveEditor returns the active path when present`() {
        val window = object : FakeIdeWindow() { override fun activeEditorPath() = "/active.kt" }
        val service = IntellijWindowService(window)
        val response = unary { obs -> service.getActiveEditor(GetActiveEditorRequest.getDefaultInstance(), obs) }
        assertThat(response.filePath).isEqualTo("/active.kt")
    }

    @Test
    fun `getActiveEditor returns no path when there is no active editor`() {
        val window = object : FakeIdeWindow() { override fun activeEditorPath() = null }
        val service = IntellijWindowService(window)
        val response = unary { obs -> service.getActiveEditor(GetActiveEditorRequest.getDefaultInstance(), obs) }
        assertThat(response.hasFilePath()).isFalse
    }

    @Test
    fun `showOpenDialogue forwards canSelectMany and filter, returns selected paths`() {
        val captured = AtomicReference<Pair<Boolean, List<String>>>()
        val window = object : FakeIdeWindow() {
            override fun showOpenDialogue(canSelectMany: Boolean, fileExtensionFilter: List<String>): List<String> {
                captured.set(canSelectMany to fileExtensionFilter)
                return listOf("/repo/a.txt", "/repo/b.txt")
            }
        }
        val req = ShowOpenDialogueRequest.newBuilder()
            .setCanSelectMany(true)
            .setFilters(ShowOpenDialogueFilterOption.newBuilder().addFiles("txt").addFiles("md").build())
            .build()
        val response = unary { obs -> IntellijWindowService(window).showOpenDialogue(req, obs) }
        assertThat(captured.get()).isEqualTo(true to listOf("txt", "md"))
        assertThat(response.pathsList).containsExactly("/repo/a.txt", "/repo/b.txt")
    }

    @Test
    fun `showOpenDialogue empty result is forwarded`() {
        val service = IntellijWindowService(FakeIdeWindow())
        val response = unary { obs -> service.showOpenDialogue(ShowOpenDialogueRequest.getDefaultInstance(), obs) }
        assertThat(response.pathsList).isEmpty()
    }

    @Test
    fun `showSaveDialog forwards default path and flattened filter map`() {
        val captured = AtomicReference<Pair<String?, Map<String, List<String>>>>()
        val window = object : FakeIdeWindow() {
            override fun showSaveDialogue(defaultPath: String?, filters: Map<String, List<String>>): String? {
                captured.set(defaultPath to filters)
                return "/repo/out.txt"
            }
        }
        val req = ShowSaveDialogRequest.newBuilder()
            .setOptions(
                ShowSaveDialogOptions.newBuilder()
                    .setDefaultPath("/repo/notes.txt")
                    .putFilters("Text Files", FileExtensionList.newBuilder().addExtensions("txt").addExtensions("md").build())
                    .build(),
            )
            .build()
        val response = unary { obs -> IntellijWindowService(window).showSaveDialog(req, obs) }
        assertThat(captured.get().first).isEqualTo("/repo/notes.txt")
        assertThat(captured.get().second).containsEntry("Text Files", listOf("txt", "md"))
        assertThat(response.selectedPath).isEqualTo("/repo/out.txt")
    }

    @Test
    fun `showSaveDialog returns no selected_path when user cancels`() {
        val window = object : FakeIdeWindow() {
            override fun showSaveDialogue(defaultPath: String?, filters: Map<String, List<String>>) = null
        }
        val response = unary { obs -> IntellijWindowService(window).showSaveDialog(ShowSaveDialogRequest.getDefaultInstance(), obs) }
        assertThat(response.hasSelectedPath()).isFalse
    }

    @Test
    fun `openSettings forwards optional query`() {
        val captured = AtomicReference<String?>()
        val window = object : FakeIdeWindow() { override fun openSettings(query: String?) { captured.set(query) } }
        unary<bot.cline.host.proto.OpenSettingsResponse> { obs ->
            IntellijWindowService(window).openSettings(OpenSettingsRequest.newBuilder().setQuery("api keys").build(), obs)
        }
        assertThat(captured.get()).isEqualTo("api keys")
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

    /** Default-no-op fake; tests override only the methods they care about. */
    private open class FakeIdeWindow : IdeWindow {
        override fun showMessage(type: IdeWindow.MessageType, message: String, items: List<String>, modal: Boolean, detail: String?): String? = null
        override fun showInputBox(title: String, prompt: String?, defaultValue: String?): String? = null
        override fun openFile(path: String, preview: Boolean, preserveFocus: Boolean) = false
        override fun activeEditorPath(): String? = null
        override fun openTabPaths(): List<String> = emptyList()
        override fun visibleTabPaths(): List<String> = emptyList()
        override fun showOpenDialogue(canSelectMany: Boolean, fileExtensionFilter: List<String>): List<String> = emptyList()
        override fun showSaveDialogue(defaultPath: String?, filters: Map<String, List<String>>): String? = null
        override fun openSettings(query: String?) = Unit
    }
}
