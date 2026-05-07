package bot.cline.jetbrains.host.spi

/**
 * Environment / global IDE operations needed by `host.EnvService`.
 */
interface IdeEnvironment {

    enum class TelemetrySetting { UNSUPPORTED, ENABLED, DISABLED }

    data class HostVersion(
        /** Display name of the host platform (`IntelliJ IDEA`, `PyCharm`, …). */
        val platform: String,
        /** Host build number, e.g. `2024.2.4`. */
        val version: String,
        /** Static label identifying this Cline integration. */
        val clineType: String = "Cline for JetBrains",
        /** This plugin's version string. */
        val clineVersion: String,
        /** Remote workspace name when connected via Gateway/SSH; `null` otherwise. */
        val remoteName: String? = null,
    )

    fun hostVersion(): HostVersion
    fun clipboardWriteText(text: String)
    fun clipboardReadText(): String
    fun openExternal(url: String): Boolean
    fun debugLog(message: String)

    /**
     * Deep-link URI cline-core hands to OAuth providers as the redirect target.
     * VSCode returns `vscode://saoudrizwan.claude-dev`. JetBrains has no
     * equivalent registered scheme, so we return an empty string — this tells
     * cline-core to fall back to its built-in `AuthHandler` localhost HTTP
     * server flow (already exercised when the user clicks "Login to Cline").
     */
    fun ideRedirectUri(): String = ""

    /**
     * Current telemetry setting. Returns [TelemetrySetting.UNSUPPORTED] when
     * the host has not exposed a setting (the default; cline-core will fall
     * back to its own logic).
     */
    fun telemetrySetting(): TelemetrySetting

    /**
     * Subscribe to telemetry-setting changes. Implementations call [onChange]
     * once with the current value and then again on every transition. The
     * returned closure cancels the subscription.
     */
    fun observeTelemetrySetting(onChange: (TelemetrySetting) -> Unit): () -> Unit
}
