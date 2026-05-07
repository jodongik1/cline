package bot.cline.jetbrains.core

import com.intellij.ide.AppLifecycleListener

/**
 * Application lifecycle hook that boots cline-core after the first IDE frame
 * is up, and stops it before the JVM exits.
 *
 * The actual work runs off the EDT — see [ClineCoreService.ensureStarted].
 */
class ClineLifecycleListener : AppLifecycleListener {

    override fun appFrameCreated(commandLineArgs: List<String>) {
        ClineCoreService.get().ensureStarted()
    }

    override fun appWillBeClosed(isRestart: Boolean) {
        ClineCoreService.get().stop()
    }
}
