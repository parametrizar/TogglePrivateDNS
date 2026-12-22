package com.parametrizar.toggleprivatedns

import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.snackbar.Snackbar
import com.parametrizar.toggleprivatedns.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var controller: PrivateDnsController
    private var settingsObserver: ContentObserver? = null
    private var hostnameInitialized = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        controller = PrivateDnsController(this)

        applyEdgeToEdgeInsets()
        setupControls()
    }

    override fun onStart() {
        super.onStart()
        registerSettingsObserver()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
        PrivateDnsTileService.requestTileUpdate(this)
    }

    override fun onStop() {
        unregisterSettingsObserver()
        super.onStop()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseBottomPadding = binding.contentContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollView) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.contentContainer.updatePadding(bottom = baseBottomPadding + systemBars.bottom)
            insets
        }
    }

    private fun setupControls() {
        binding.textAdbCommand.text = controller.adbGrantCommand()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            binding.buttonAddTile.visibility = View.VISIBLE
            binding.buttonAddTile.setOnClickListener { requestAddQuickSettingsTile() }
        } else {
            binding.buttonAddTile.visibility = View.GONE
        }

        binding.buttonTestToggle.setOnClickListener {
            when (controller.getExecutionMethod()) {
                ToggleExecutionMethod.DIRECT_SILENT -> {
                    when (val result = controller.toggle()) {
                        is ToggleResult.Success -> {
                            refreshUi()
                            if (result.missingHostnameWarning) {
                                showSnackbar(getString(R.string.toast_missing_hostname))
                            }
                        }
                        ToggleResult.MissingPermission -> {
                            refreshUi()
                            openAndroidNetworkSettings()
                        }
                        is ToggleResult.Error -> {
                            showSnackbar(
                                getString(R.string.toast_toggle_failed, result.cause.localizedMessage ?: "")
                            )
                        }
                    }
                }

                ToggleExecutionMethod.ACCESSIBILITY_AUTO -> {
                    val decision = controller.prepareAccessibilityToggle()
                    if (decision?.missingHostnameWarning == true) {
                        Toast.makeText(this, R.string.toast_missing_hostname, Toast.LENGTH_SHORT).show()
                    }
                    openAndroidNetworkSettings()
                }

                ToggleExecutionMethod.SETTINGS_SHORTCUT -> {
                    openAndroidNetworkSettings()
                }
            }
        }

        binding.buttonOpenSettings.setOnClickListener {
            openAndroidNetworkSettings()
        }

        binding.buttonOpenAccessibility.setOnClickListener {
            openSafeIntent(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.buttonOpenAppInfo.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            openSafeIntent(intent)
        }

        binding.buttonCopyAdb.setOnClickListener {
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(
                ClipData.newPlainText("ADB grant command", controller.adbGrantCommand())
            )
            showSnackbar(getString(R.string.adb_copied))
        }

        binding.buttonRecheckPermission.setOnClickListener {
            refreshUi()
            PrivateDnsTileService.requestTileUpdate(this)
            val msgRes = if (controller.hasWriteSecureSettingsPermission()) {
                R.string.toast_permission_ready
            } else {
                R.string.toast_permission_still_missing
            }
            showSnackbar(getString(msgRes))
        }

        when (controller.preferences.toggleBehavior) {
            ToggleBehavior.CYCLE_THREE_WAY -> binding.radioCycleThreeWay.isChecked = true
            ToggleBehavior.SMART_ON_OFF -> binding.radioSmartOnOff.isChecked = true
            ToggleBehavior.HOSTNAME_AND_OFF -> binding.radioHostnameOff.isChecked = true
            ToggleBehavior.AUTOMATIC_AND_OFF -> binding.radioAutoOff.isChecked = true
        }

        binding.radioGroupBehavior.setOnCheckedChangeListener { _, checkedId ->
            controller.preferences.toggleBehavior = when (checkedId) {
                R.id.radioCycleThreeWay -> ToggleBehavior.CYCLE_THREE_WAY
                R.id.radioSmartOnOff -> ToggleBehavior.SMART_ON_OFF
                R.id.radioHostnameOff -> ToggleBehavior.HOSTNAME_AND_OFF
                R.id.radioAutoOff -> ToggleBehavior.AUTOMATIC_AND_OFF
                else -> ToggleBehavior.CYCLE_THREE_WAY
            }
        }

        binding.switchRequireUnlock.isChecked = controller.preferences.requireUnlockToToggle
        binding.switchRequireUnlock.setOnCheckedChangeListener { _, isChecked ->
            controller.preferences.requireUnlockToToggle = isChecked
        }

        val presetChips = listOf(
            binding.chipGoogle,
            binding.chipCloudflare,
            binding.chipQuad9,
            binding.chipAdguard
        )
        presetChips.forEach { chip ->
            chip.setOnClickListener {
                binding.editHostname.setText(chip.text.toString())
                binding.inputLayoutHostname.error = null
            }
        }

        binding.editHostname.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveHostnameFromInput()
                true
            } else {
                false
            }
        }

        binding.buttonSaveHostname.setOnClickListener {
            saveHostnameFromInput()
        }
    }

    private fun saveHostnameFromInput() {
        val raw = binding.editHostname.text?.toString().orEmpty()
        controller.saveHostname(raw).fold(
            onSuccess = { normalized ->
                binding.inputLayoutHostname.error = null
                binding.editHostname.setText(normalized)
                refreshUi()
                showSnackbar(getString(R.string.hostname_saved, normalized))
            },
            onFailure = {
                binding.inputLayoutHostname.error = getString(R.string.hostname_invalid)
            }
        )
    }

    private fun refreshUi() {
        val method = controller.getExecutionMethod()
        val hasAdbPermission = controller.hasWriteSecureSettingsPermission()
        val hasAccessibility = controller.isAccessibilityEnabled()
        val currentMode = controller.getCurrentMode()
        val effectiveHostname = controller.getEffectiveHostname()

        val modeLabel = when (currentMode) {
            PrivateDnsMode.OFF -> getString(R.string.mode_off)
            PrivateDnsMode.AUTOMATIC -> getString(R.string.mode_automatic)
            PrivateDnsMode.HOSTNAME -> getString(R.string.mode_hostname)
        }

        binding.textCurrentMode.text = getString(R.string.label_current_mode, modeLabel)
        binding.textCurrentHostname.text = getString(
            R.string.label_current_hostname,
            effectiveHostname ?: getString(R.string.hostname_none)
        )

        when (method) {
            ToggleExecutionMethod.DIRECT_SILENT -> {
                binding.textExecutionMethod.text = getString(R.string.method_direct_silent)
                binding.textExecutionMethod.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            }
            ToggleExecutionMethod.ACCESSIBILITY_AUTO -> {
                binding.textExecutionMethod.text = getString(R.string.method_accessibility_auto)
                binding.textExecutionMethod.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            }
            ToggleExecutionMethod.SETTINGS_SHORTCUT -> {
                binding.textExecutionMethod.text = getString(R.string.method_settings_shortcut)
                binding.textExecutionMethod.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
            }
        }

        if (hasAdbPermission) {
            binding.cardAccessibilitySetup.visibility = View.GONE
            binding.cardAdbSetup.visibility = View.GONE
        } else {
            binding.cardAccessibilitySetup.visibility = View.VISIBLE
            binding.cardAdbSetup.visibility = View.VISIBLE

            if (hasAccessibility) {
                binding.textAccessibilityStatus.text = getString(R.string.accessibility_status_enabled)
                binding.textAccessibilityStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            } else {
                binding.textAccessibilityStatus.text = getString(R.string.accessibility_status_disabled)
                binding.textAccessibilityStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
            }
        }

        if (!hostnameInitialized && effectiveHostname != null) {
            binding.editHostname.setText(effectiveHostname)
            hostnameInitialized = true
        }
    }

    private fun requestAddQuickSettingsTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val statusBarManager = getSystemService(StatusBarManager::class.java) ?: return

        statusBarManager.requestAddTileService(
            ComponentName(this, PrivateDnsTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_dns_hostname),
            mainExecutor
        ) { resultCode ->
            val messageRes = when (resultCode) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.toast_tile_added
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.toast_tile_already_added
                else -> R.string.toast_tile_not_added
            }
            showSnackbar(getString(messageRes))
        }
    }

    private fun openAndroidNetworkSettings() {
        openSafeIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS))
    }

    private fun openSafeIntent(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.toast_settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun registerSettingsObserver() {
        if (settingsObserver != null) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshUi()
            }
        }
        contentResolver.registerContentObserver(
            Settings.Global.getUriFor(PrivateDnsController.KEY_PRIVATE_DNS_MODE),
            false,
            observer
        )
        contentResolver.registerContentObserver(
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

    private fun showSnackbar(message: String) {
        Snackbar.make(binding.rootCoordinator, message, Snackbar.LENGTH_SHORT).show()
    }
}
