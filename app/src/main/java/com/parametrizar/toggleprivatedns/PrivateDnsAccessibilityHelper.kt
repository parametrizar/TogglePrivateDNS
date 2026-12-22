package com.parametrizar.toggleprivatedns

/**
 * Active mechanism used when the user taps the Private DNS Quick Settings tile.
 */
enum class ToggleExecutionMethod {
    /** WRITE_SECURE_SETTINGS granted via ADB: instant, silent background toggle. */
    DIRECT_SILENT,

    /** Accessibility Service enabled (no ADB): opens Settings, auto-taps next mode, returns back. */
    ACCESSIBILITY_AUTO,

    /** Zero-setup fallback: opens Android Network & internet settings for manual switching. */
    SETTINGS_SHORTCUT
}

/**
 * Pure JVM-testable matching rules for stock Android / Pixel Settings UI nodes
 * used by [PrivateDnsAccessibilityService].
 */
object PrivateDnsAccessibilityMatcher {

    fun resolveExecutionMethod(
        hasWriteSecureSettings: Boolean,
        isAccessibilityEnabled: Boolean
    ): ToggleExecutionMethod = when {
        hasWriteSecureSettings -> ToggleExecutionMethod.DIRECT_SILENT
        isAccessibilityEnabled -> ToggleExecutionMethod.ACCESSIBILITY_AUTO
        else -> ToggleExecutionMethod.SETTINGS_SHORTCUT
    }

    fun isPrivateDnsRow(viewId: String?, text: String?, contentDescription: String?): Boolean {
        val id = viewId?.lowercase().orEmpty()
        if (id.endsWith(":id/private_dns_settings") || id.contains("private_dns")) {
            // Avoid matching radio buttons inside the dialog as the settings list row
            if (!id.contains("private_dns_mode_")) {
                return true
            }
        }
        val label = text?.trim()?.lowercase().orEmpty()
        val desc = contentDescription?.trim()?.lowercase().orEmpty()
        return label == "private dns" || desc == "private dns"
    }

    fun isPrivateDnsOptionNode(
        targetMode: PrivateDnsMode,
        viewId: String?,
        text: String?
    ): Boolean {
        val id = viewId?.lowercase().orEmpty()
        val label = text?.trim()?.lowercase().orEmpty()

        return when (targetMode) {
            PrivateDnsMode.OFF ->
                id.endsWith(":id/private_dns_mode_off") || label == "off"

            PrivateDnsMode.AUTOMATIC ->
                id.endsWith(":id/private_dns_mode_opportunistic") || label == "automatic"

            PrivateDnsMode.HOSTNAME ->
                id.endsWith(":id/private_dns_mode_provider") ||
                    label.contains("private dns provider hostname") ||
                    label.contains("designated private dns")
        }
    }

    fun isHostnameEditNode(viewId: String?, className: String?): Boolean {
        val id = viewId?.lowercase().orEmpty()
        if (id.endsWith(":id/private_dns_mode_provider_hostname")) return true
        return className == "android.widget.EditText"
    }

    fun isSaveButtonNode(viewId: String?, text: String?): Boolean {
        val id = viewId?.lowercase().orEmpty()
        val label = text?.trim()?.lowercase().orEmpty()
        return id == "android:id/button1" || label == "save"
    }
}
