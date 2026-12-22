package com.parametrizar.toggleprivatedns

import android.content.Context
import android.content.SharedPreferences

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var toggleBehavior: ToggleBehavior
        get() = ToggleBehavior.fromPrefKey(prefs.getString(KEY_TOGGLE_BEHAVIOR, null))
        set(value) {
            prefs.edit().putString(KEY_TOGGLE_BEHAVIOR, value.prefKey).apply()
        }

    var requireUnlockToToggle: Boolean
        get() = prefs.getBoolean(KEY_REQUIRE_UNLOCK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_REQUIRE_UNLOCK, value).apply()
        }

    var savedHostname: String?
        get() = prefs.getString(KEY_SAVED_HOSTNAME, null)?.trim()?.takeIf { it.isNotEmpty() }
        set(value) {
            val cleaned = value?.trim()?.takeIf { it.isNotEmpty() }
            prefs.edit().putString(KEY_SAVED_HOSTNAME, cleaned).apply()
        }

    var lastActiveOnMode: PrivateDnsMode
        get() {
            val stored = PrivateDnsMode.fromSettingValue(
                prefs.getString(KEY_LAST_ACTIVE_ON_MODE, PrivateDnsMode.HOSTNAME.settingValue)
            )
            return if (stored == PrivateDnsMode.OFF) PrivateDnsMode.HOSTNAME else stored
        }
        set(value) {
            if (value != PrivateDnsMode.OFF) {
                prefs.edit().putString(KEY_LAST_ACTIVE_ON_MODE, value.settingValue).apply()
            }
        }

    companion object {
        private const val PREFS_NAME = "toggle_private_dns_prefs"
        private const val KEY_TOGGLE_BEHAVIOR = "toggle_behavior"
        private const val KEY_REQUIRE_UNLOCK = "require_unlock_to_toggle"
        private const val KEY_SAVED_HOSTNAME = "saved_hostname"
        private const val KEY_LAST_ACTIVE_ON_MODE = "last_active_on_mode"
    }
}
