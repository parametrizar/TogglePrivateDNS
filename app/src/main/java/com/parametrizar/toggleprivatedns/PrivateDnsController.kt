package com.parametrizar.toggleprivatedns

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat

sealed class ToggleResult {
    data class Success(
        val newMode: PrivateDnsMode,
        val hostname: String?,
        val missingHostnameWarning: Boolean = false
    ) : ToggleResult()

    data object MissingPermission : ToggleResult()
    data class Error(val cause: Throwable) : ToggleResult()
}

/**
 * Reads and writes Android's `Settings.Global` Private DNS entries.
 */
class PrivateDnsController(context: Context) {

    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver
    val preferences = AppPreferences(appContext)

    fun hasWriteSecureSettingsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

    fun isAccessibilityEnabled(): Boolean =
        PrivateDnsAccessibilityService.isEnabled(appContext)

    fun getExecutionMethod(): ToggleExecutionMethod =
        PrivateDnsAccessibilityMatcher.resolveExecutionMethod(
            hasWriteSecureSettings = hasWriteSecureSettingsPermission(),
            isAccessibilityEnabled = isAccessibilityEnabled()
        )

    fun adbGrantCommand(): String =
        "adb shell pm grant ${appContext.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}"

    fun getCurrentMode(): PrivateDnsMode {
        val raw = Settings.Global.getString(contentResolver, KEY_PRIVATE_DNS_MODE)
        return PrivateDnsMode.fromSettingValue(raw)
    }

    fun getSystemHostname(): String? =
        Settings.Global.getString(contentResolver, KEY_PRIVATE_DNS_SPECIFIER)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    /**
     * Returns the current system Private DNS hostname if configured, falling back to the
     * hostname saved in app preferences. Also caches any non-blank system hostname.
     */
    fun getEffectiveHostname(): String? {
        val systemHostname = getSystemHostname()
        if (systemHostname != null) {
            if (preferences.savedHostname != systemHostname) {
                preferences.savedHostname = systemHostname
            }
            return systemHostname
        }
        return preferences.savedHostname
    }

    /**
     * Saves the custom Private DNS provider hostname in app preferences and, when
     * `WRITE_SECURE_SETTINGS` is granted, updates `Settings.Global.private_dns_specifier`.
     */
    fun saveHostname(rawHostname: String): Result<String> {
        val normalized = HostnameValidator.normalize(rawHostname)
        if (!HostnameValidator.isValid(normalized)) {
            return Result.failure(IllegalArgumentException("Invalid Private DNS hostname"))
        }

        preferences.savedHostname = normalized
        if (hasWriteSecureSettingsPermission()) {
            try {
                Settings.Global.putString(contentResolver, KEY_PRIVATE_DNS_SPECIFIER, normalized)
                PrivateDnsTileService.requestTileUpdate(appContext)
            } catch (e: SecurityException) {
                return Result.failure(e)
            }
        }
        return Result.success(normalized)
    }

    /**
     * Applies a specific [PrivateDnsMode] to Android's global settings.
     */
    fun applyMode(mode: PrivateDnsMode, hostname: String? = null): Result<Unit> {
        if (!hasWriteSecureSettingsPermission()) {
            return Result.failure(SecurityException("Missing WRITE_SECURE_SETTINGS permission"))
        }

        return try {
            val resolvedHostname = hostname?.trim()?.takeIf { it.isNotEmpty() } ?: getEffectiveHostname()
            if (mode == PrivateDnsMode.HOSTNAME) {
                if (resolvedHostname == null) {
                    return Result.failure(IllegalStateException("No Private DNS hostname configured"))
                }
                Settings.Global.putString(contentResolver, KEY_PRIVATE_DNS_SPECIFIER, resolvedHostname)
                preferences.savedHostname = resolvedHostname
            }

            Settings.Global.putString(contentResolver, KEY_PRIVATE_DNS_MODE, mode.settingValue)
            if (mode != PrivateDnsMode.OFF) {
                preferences.lastActiveOnMode = mode
            }

            PrivateDnsTileService.requestTileUpdate(appContext)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Computes the next Private DNS state based on current settings and user preferences.
     */
    fun computeNextToggleDecision(): ToggleDecision {
        val currentMode = getCurrentMode()
        if (currentMode != PrivateDnsMode.OFF) {
            preferences.lastActiveOnMode = currentMode
        }

        val hostname = getEffectiveHostname()
        return PrivateDnsStateMachine.computeNextMode(
            currentMode = currentMode,
            behavior = preferences.toggleBehavior,
            configuredHostname = hostname,
            lastActiveOnMode = preferences.lastActiveOnMode
        )
    }

    /**
     * Advances Private DNS directly via `Settings.Global` (requires `WRITE_SECURE_SETTINGS`).
     */
    fun toggle(): ToggleResult {
        if (!hasWriteSecureSettingsPermission()) {
            return ToggleResult.MissingPermission
        }

        val decision = computeNextToggleDecision()
        val applyResult = applyMode(decision.nextMode, decision.targetHostname)
        return applyResult.fold(
            onSuccess = {
                ToggleResult.Success(
                    newMode = decision.nextMode,
                    hostname = decision.targetHostname,
                    missingHostnameWarning = decision.missingHostnameWarning
                )
            },
            onFailure = { ToggleResult.Error(it) }
        )
    }

    /**
     * Arms the optional [PrivateDnsAccessibilityService] to select the next Private DNS mode
     * as soon as Network & internet settings opens. Returns the computed [ToggleDecision]
     * if armed, or null if the accessibility service is not currently running.
     */
    fun prepareAccessibilityToggle(): ToggleDecision? {
        val decision = computeNextToggleDecision()
        val armed = PrivateDnsAccessibilityService.armNextToggle(
            targetMode = decision.nextMode,
            targetHostname = decision.targetHostname
        )
        if (!armed) return null

        if (decision.nextMode != PrivateDnsMode.OFF) {
            preferences.lastActiveOnMode = decision.nextMode
        }
        return decision
    }

    companion object {
        const val KEY_PRIVATE_DNS_MODE = "private_dns_mode"
        const val KEY_PRIVATE_DNS_SPECIFIER = "private_dns_specifier"
    }
}
