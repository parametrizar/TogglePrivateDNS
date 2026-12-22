package com.parametrizar.toggleprivatedns

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/**
 * Quick Settings Tile that toggles Android's Private DNS mode using a 3-tier priority chain:
 *
 * 1. **Direct silent toggle** (`WRITE_SECURE_SETTINGS` granted via ADB): instant background toggle.
 * 2. **Accessibility auto-toggle** (optional, no ADB): opens Settings, auto-selects next mode, returns back.
 * 3. **Settings shortcut** (zero setup): opens Android's Network & internet settings for manual switching.
 *
 * Long-pressing the tile always opens [MainActivity] via `ACTION_QS_TILE_PREFERENCES`.
 */
class PrivateDnsTileService : TileService() {

    private lateinit var controller: PrivateDnsController
    private var settingsObserver: ContentObserver? = null

    override fun onCreate() {
        super.onCreate()
        controller = PrivateDnsController(this)
    }

    override fun onStartListening() {
        super.onStartListening()
        registerSettingsObserver()
        refreshTile()
    }

    override fun onStopListening() {
        unregisterSettingsObserver()
        super.onStopListening()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()

        when (controller.getExecutionMethod()) {
            ToggleExecutionMethod.DIRECT_SILENT -> {
                if (controller.preferences.requireUnlockToToggle && isLocked) {
                    unlockAndRun { performDirectToggle() }
                } else {
                    performDirectToggle()
                }
            }

            ToggleExecutionMethod.ACCESSIBILITY_AUTO -> {
                // Navigating Settings UI always requires the device to be unlocked
                if (isLocked) {
                    unlockAndRun { performAccessibilityToggle() }
                } else {
                    performAccessibilityToggle()
                }
            }

            ToggleExecutionMethod.SETTINGS_SHORTCUT -> {
                if (controller.preferences.requireUnlockToToggle && isLocked) {
                    unlockAndRun { openNetworkSettings() }
                } else {
                    openNetworkSettings()
                }
            }
        }
    }

    private fun performDirectToggle() {
        when (val result = controller.toggle()) {
            is ToggleResult.Success -> {
                refreshTile()
                if (result.missingHostnameWarning) {
                    Toast.makeText(
                        applicationContext,
                        R.string.toast_missing_hostname,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            ToggleResult.MissingPermission -> {
                refreshTile()
                openNetworkSettings()
            }

            is ToggleResult.Error -> {
                refreshTile()
                Toast.makeText(
                    applicationContext,
                    getString(R.string.toast_toggle_failed, result.cause.localizedMessage ?: ""),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun performAccessibilityToggle() {
        val decision = controller.prepareAccessibilityToggle()
        if (decision?.missingHostnameWarning == true) {
            Toast.makeText(
                applicationContext,
                R.string.toast_missing_hostname,
                Toast.LENGTH_SHORT
            ).show()
        }
        openNetworkSettings()
    }

    private fun openNetworkSettings() {
        val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        launchActivityAndCollapse(intent, REQUEST_CODE_NETWORK_SETTINGS)
    }

    private fun launchActivityAndCollapse(intent: Intent, requestCode: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_label)

        val currentMode = controller.getCurrentMode()
        val hostname = controller.getEffectiveHostname()

        when (currentMode) {
            PrivateDnsMode.OFF -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.mode_off)
                tile.icon = Icon.createWithResource(this, R.drawable.ic_dns_off)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    tile.stateDescription = getString(R.string.tile_desc_off)
                }
            }

            PrivateDnsMode.AUTOMATIC -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = getString(R.string.mode_automatic)
                tile.icon = Icon.createWithResource(this, R.drawable.ic_dns_auto)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    tile.stateDescription = getString(R.string.tile_desc_automatic)
                }
            }

            PrivateDnsMode.HOSTNAME -> {
                val subtitleText = hostname ?: getString(R.string.mode_hostname_short)
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = subtitleText
                tile.icon = Icon.createWithResource(this, R.drawable.ic_dns_hostname)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    tile.stateDescription = getString(R.string.tile_desc_hostname, subtitleText)
                }
            }
        }

        tile.updateTile()
    }

    private fun registerSettingsObserver() {
        if (settingsObserver != null) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshTile()
            }
        }
        val cr = contentResolver
        cr.registerContentObserver(
            Settings.Global.getUriFor(PrivateDnsController.KEY_PRIVATE_DNS_MODE),
            false,
            observer
        )
        cr.registerContentObserver(
            Settings.Global.getUriFor(PrivateDnsController.KEY_PRIVATE_DNS_SPECIFIER),
            false,
            observer
        )
        settingsObserver = observer
    }

    private fun unregisterSettingsObserver() {
        settingsObserver?.let {
            contentResolver.unregisterContentObserver(it)
            settingsObserver = null
        }
    }

    companion object {
        private const val REQUEST_CODE_NETWORK_SETTINGS = 1001

        fun requestTileUpdate(context: Context) {
            try {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, PrivateDnsTileService::class.java)
                )
            } catch (_: Exception) {
                // Ignore if system UI is not ready or tile has not been added yet
            }
        }
    }
}
