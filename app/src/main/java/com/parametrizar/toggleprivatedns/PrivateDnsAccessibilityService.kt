package com.parametrizar.toggleprivatedns

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.lang.ref.WeakReference

/**
 * Optional fallback AccessibilityService that automates tapping through Android's
 * Network & internet -> Private DNS dialog when `WRITE_SECURE_SETTINGS` has not been granted.
 *
 * Scoped strictly to `com.android.settings` and completely idle unless explicitly triggered
 * by a tile tap (with a strict 8-second auto-expiry).
 */
class PrivateDnsAccessibilityService : AccessibilityService() {

    private enum class Step {
        FIND_PRIVATE_DNS_ROW,
        SELECT_TARGET_OPTION,
        CLICK_SAVE,
        NAVIGATE_BACK
    }

    private data class PendingToggle(
        val targetMode: PrivateDnsMode,
        val targetHostname: String?,
        val deadlineElapsedMs: Long,
        var step: Step = Step.FIND_PRIVATE_DNS_ROW,
        var scrollAttempts: Int = 0,
        var lastActionElapsedMs: Long = 0L
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingToggle: PendingToggle? = null

    private val timeoutRunnable = Runnable {
        clearPendingToggle()
    }

    private val retryRunnable = Runnable {
        val task = pendingToggle ?: return@Runnable
        val now = SystemClock.elapsedRealtime()
        if (now > task.deadlineElapsedMs) {
            clearPendingToggle()
            return@Runnable
        }
        val root = rootInActiveWindow ?: return@Runnable
        try {
            processWindow(root, task, now)
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = WeakReference(this)
        PrivateDnsTileService.requestTileUpdate(this)
    }

    override fun onDestroy() {
        clearPendingToggle()
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        PrivateDnsTileService.requestTileUpdate(this)
        super.onDestroy()
    }

    override fun onInterrupt() {
        clearPendingToggle()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val task = pendingToggle ?: return
        val now = SystemClock.elapsedRealtime()
        if (now > task.deadlineElapsedMs) {
            clearPendingToggle()
            return
        }

        val packageName = event?.packageName?.toString()
        if (packageName != null && packageName != SETTINGS_PACKAGE) {
            return
        }

        // Throttle rapid window content bursts so clicks settle cleanly
        if (now - task.lastActionElapsedMs < ACTION_COOLDOWN_MS) {
            return
        }

        val root = rootInActiveWindow ?: return
        try {
            processWindow(root, task, now)
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    private fun beginToggle(targetMode: PrivateDnsMode, targetHostname: String?) {
        mainHandler.removeCallbacks(timeoutRunnable)
        mainHandler.removeCallbacks(retryRunnable)
        pendingToggle = PendingToggle(
            targetMode = targetMode,
            targetHostname = targetHostname,
            deadlineElapsedMs = SystemClock.elapsedRealtime() + AUTOMATION_TIMEOUT_MS
        )
        mainHandler.postDelayed(timeoutRunnable, AUTOMATION_TIMEOUT_MS)
    }

    private fun clearPendingToggle() {
        mainHandler.removeCallbacks(timeoutRunnable)
        mainHandler.removeCallbacks(retryRunnable)
        pendingToggle = null
    }

    private fun scheduleRetry() {
        mainHandler.removeCallbacks(retryRunnable)
        mainHandler.postDelayed(retryRunnable, RETRY_DELAY_MS)
    }

    private fun processWindow(root: AccessibilityNodeInfo, task: PendingToggle, now: Long) {
        // Check if the Private DNS dialog is already open
        val dialogOptionNode = findNode(root) { node ->
            PrivateDnsAccessibilityMatcher.isPrivateDnsOptionNode(
                targetMode = task.targetMode,
                viewId = node.viewIdResourceName,
                text = node.text?.toString()
            )
        }

        if (dialogOptionNode != null && task.step == Step.FIND_PRIVATE_DNS_ROW) {
            task.step = Step.SELECT_TARGET_OPTION
        }

        when (task.step) {
            Step.FIND_PRIVATE_DNS_ROW -> {
                val dnsRow = findNode(root) { node ->
                    PrivateDnsAccessibilityMatcher.isPrivateDnsRow(
                        viewId = node.viewIdResourceName,
                        text = node.text?.toString(),
                        contentDescription = node.contentDescription?.toString()
                    )
                }

                if (dnsRow != null && clickNodeOrClickableParent(dnsRow)) {
                    task.lastActionElapsedMs = now
                    task.step = Step.SELECT_TARGET_OPTION
                    scheduleRetry()
                    return
                }

                if (task.scrollAttempts < MAX_SCROLL_ATTEMPTS) {
                    val scrollable = findNode(root) { it.isScrollable }
                    if (scrollable != null && scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                        task.scrollAttempts++
                        task.lastActionElapsedMs = now
                        scheduleRetry()
                    }
                }
            }

            Step.SELECT_TARGET_OPTION -> {
                val targetOption = dialogOptionNode ?: return
                var performedUiMutation = false

                if (!isNodeChecked(targetOption)) {
                    clickNodeOrClickableParent(targetOption)
                    task.lastActionElapsedMs = now
                    performedUiMutation = true
                }

                if (task.targetMode == PrivateDnsMode.HOSTNAME && !task.targetHostname.isNullOrBlank()) {
                    val editNode = findNode(root) { node ->
                        PrivateDnsAccessibilityMatcher.isHostnameEditNode(
                            viewId = node.viewIdResourceName,
                            className = node.className?.toString()
                        )
                    }
                    if (editNode != null) {
                        val existing = editNode.text?.toString()?.trim().orEmpty()
                        if (existing != task.targetHostname) {
                            val args = Bundle().apply {
                                putCharSequence(
                                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                    task.targetHostname
                                )
                            }
                            editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                            task.lastActionElapsedMs = now
                            performedUiMutation = true
                        }
                    }
                }

                task.step = Step.CLICK_SAVE
                if (performedUiMutation) {
                    // Let Settings commit the radio selection / text change before clicking Save
                    scheduleRetry()
                } else {
                    tryClickSave(root, task, now)
                }
            }

            Step.CLICK_SAVE -> {
                tryClickSave(root, task, now)
            }

            Step.NAVIGATE_BACK -> {
                // Handled by scheduled back navigation once Save completes
            }
        }
    }

    private fun tryClickSave(root: AccessibilityNodeInfo, task: PendingToggle, now: Long) {
        val saveButton = findNode(root) { node ->
            PrivateDnsAccessibilityMatcher.isSaveButtonNode(
                viewId = node.viewIdResourceName,
                text = node.text?.toString()
            )
        } ?: return

        if (!saveButton.isEnabled) return

        if (clickNodeOrClickableParent(saveButton)) {
            task.lastActionElapsedMs = now
            task.step = Step.NAVIGATE_BACK
            mainHandler.postDelayed({
                performGlobalAction(GLOBAL_ACTION_BACK)
                PrivateDnsTileService.requestTileUpdate(applicationContext)
                clearPendingToggle()
            }, RETURN_BACK_DELAY_MS)
        }
    }

    private fun isNodeChecked(node: AccessibilityNodeInfo): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            node.checked == AccessibilityNodeInfo.CHECKED_STATE_TRUE
        } else {
            @Suppress("DEPRECATION")
            node.isChecked
        }

    private fun clickNodeOrClickableParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun findNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (predicate(node)) {
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    companion object {
        private const val SETTINGS_PACKAGE = "com.android.settings"
        private const val AUTOMATION_TIMEOUT_MS = 8_000L
        private const val ACTION_COOLDOWN_MS = 220L
        private const val RETRY_DELAY_MS = 260L
        private const val RETURN_BACK_DELAY_MS = 260L
        private const val MAX_SCROLL_ATTEMPTS = 4

        @Volatile
        private var activeInstance: WeakReference<PrivateDnsAccessibilityService>? = null

        /**
         * Returns true if our AccessibilityService is enabled in Android Settings
         * (and currently connected when checked at runtime).
         */
        fun isEnabled(context: Context): Boolean {
            if (activeInstance?.get() != null) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val expected = ComponentName(context, PrivateDnsAccessibilityService::class.java)
            val flattened = expected.flattenToString()
            val flattenedShort = expected.flattenToShortString()
            return enabledServices.split(':').any { entry ->
                entry.equals(flattened, ignoreCase = true) ||
                    entry.equals(flattenedShort, ignoreCase = true)
            }
        }

        /**
         * Arms the running AccessibilityService to select [targetMode] once Network & internet
         * settings opens. Returns true if armed, false if the service is not connected.
         */
        fun armNextToggle(targetMode: PrivateDnsMode, targetHostname: String?): Boolean {
            val service = activeInstance?.get() ?: return false
            service.beginToggle(targetMode, targetHostname)
            return true
        }
    }
}
