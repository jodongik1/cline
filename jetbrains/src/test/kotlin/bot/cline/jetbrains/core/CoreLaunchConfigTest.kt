package bot.cline.jetbrains.core

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Paths

class CoreLaunchConfigTest {

    @Test
    fun `default for dev points under user home cline dir`() {
        val home = Paths.get("/tmp/fake-home")
        val cfg = CoreLaunchConfig.defaultForDev(home)

        assertThat(cfg.dataDir).isEqualTo(home.resolve(".cline").resolve("data"))
        assertThat(cfg.workingDir).isEqualTo(home.resolve(".cline"))
        assertThat(cfg.logFile).isEqualTo(home.resolve(".cline").resolve("logs").resolve("cline-core.log"))
        assertThat(cfg.command).isNull()
        assertThat(cfg.healthTimeoutMillis).isPositive
    }
}
