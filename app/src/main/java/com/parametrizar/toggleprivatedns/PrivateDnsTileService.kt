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
 * Quick Settings Tile that toggles Android's Private DNS mode.
 *
 * - Supports 3-way cycling (Off -> Automatic -> Custom Hostname) by default, configurable in-app.
 * - Requires device unlock before toggling from the lock screen by default (`unlockAndRun`).
 * - Long-pressing the tile opens [MainActivity] via `ACTION_QS_TILE_PREFERENCES`.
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

        if (!controller.hasWriteSecureSettingsPermission()) {
            openAppForSetup()
            return
        }

        if (controller.preferences.requireUnlockToToggle && isLocked) {
            unlockAndRun {
                performToggle()
            }
        } else {
            performToggle()
        }
    }

    private fun performToggle() {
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
                openAppForSetup()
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

    private fun openAppForSetup() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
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

        if (!controller.hasWriteSecureSettingsPermission()) {
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = getString(R.string.tile_subtitle_setup)
            tile.icon = Icon.createWithResource(this, R.drawable.ic_dns_off)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                tile.stateDescription = getString(R.string.tile_desc_setup)
            }
            tile.updateTile()
            return
        }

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
