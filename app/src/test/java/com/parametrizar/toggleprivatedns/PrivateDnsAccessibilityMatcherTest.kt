package com.parametrizar.toggleprivatedns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateDnsAccessibilityMatcherTest {

    @Test
    fun `resolveExecutionMethod follows strict 3-tier priority order`() {
        assertEquals(
            ToggleExecutionMethod.DIRECT_SILENT,
            PrivateDnsAccessibilityMatcher.resolveExecutionMethod(
                hasWriteSecureSettings = true,
                isAccessibilityEnabled = true
            )
        )
        assertEquals(
            ToggleExecutionMethod.DIRECT_SILENT,
            PrivateDnsAccessibilityMatcher.resolveExecutionMethod(
                hasWriteSecureSettings = true,
                isAccessibilityEnabled = false
            )
        )
        assertEquals(
            ToggleExecutionMethod.ACCESSIBILITY_AUTO,
            PrivateDnsAccessibilityMatcher.resolveExecutionMethod(
                hasWriteSecureSettings = false,
                isAccessibilityEnabled = true
            )
        )
        assertEquals(
            ToggleExecutionMethod.SETTINGS_SHORTCUT,
            PrivateDnsAccessibilityMatcher.resolveExecutionMethod(
                hasWriteSecureSettings = false,
                isAccessibilityEnabled = false
            )
        )
    }

    @Test
    fun `isPrivateDnsRow matches list item without matching dialog radio buttons`() {
        assertTrue(PrivateDnsAccessibilityMatcher.isPrivateDnsRow(null, "Private DNS", null))
        assertTrue(PrivateDnsAccessibilityMatcher.isPrivateDnsRow(null, "  private dns ", null))
        assertTrue(
            PrivateDnsAccessibilityMatcher.isPrivateDnsRow(
                "com.android.settings:id/private_dns_settings",
                null,
                null
            )
        )
        assertFalse(
            PrivateDnsAccessibilityMatcher.isPrivateDnsRow(
                "com.android.settings:id/private_dns_mode_off",
                "Off",
                null
            )
        )
        assertFalse(
            PrivateDnsAccessibilityMatcher.isPrivateDnsRow(
                "com.android.settings:id/private_dns_mode_provider",
                "Private DNS provider hostname",
                null
            )
        )
    }

    @Test
    fun `isPrivateDnsOptionNode matches both AOSP resource IDs and text labels`() {
        assertTrue(
            PrivateDnsAccessibilityMatcher.isPrivateDnsOptionNode(
                PrivateDnsMode.OFF,
                "com.android.settings:id/private_dns_mode_off",
                null
            )
        )
        assertTrue(
            PrivateDnsAccessibilityMatcher.isPrivateDnsOptionNode(
                PrivateDnsMode.OFF,
                null,
                "Off"
            )
        )
        assertTrue(
            PrivateDnsAccessibilityMatcher.isPrivateDnsOptionNode(
                PrivateDnsMode.AUTOMATIC,
                "com.android.settings:id/private_dns_mode_opportunistic",
                null
            )
        )
        assertTrue(
            PrivateDnsAccessibilityMatcher.isPrivateDnsOptionNode(
                PrivateDnsMode.AUTOMATIC,
                null,
                "Automatic"
            )
        )
        assertTrue(
            PrivateDnsAccessibilityMatcher.isPrivateDnsOptionNode(
                PrivateDnsMode.HOSTNAME,
                "com.android.settings:id/private_dns_mode_provider",
                null
            )
        )
        assertTrue(
            PrivateDnsAccessibilityMatcher.isPrivateDnsOptionNode(
                PrivateDnsMode.HOSTNAME,
                null,
                "Private DNS provider hostname"
            )
        )
        assertFalse(
            PrivateDnsAccessibilityMatcher.isPrivateDnsOptionNode(
                PrivateDnsMode.OFF,
                "com.android.settings:id/private_dns_mode_opportunistic",
                "Automatic"
            )
        )
    }

    @Test
    fun `isHostnameEditNode and isSaveButtonNode identify dialog controls`() {
        assertTrue(
            PrivateDnsAccessibilityMatcher.isHostnameEditNode(
                "com.android.settings:id/private_dns_mode_provider_hostname",
                null
            )
        )
        assertTrue(
            PrivateDnsAccessibilityMatcher.isHostnameEditNode(
                null,
                "android.widget.EditText"
            )
        )
        assertFalse(
            PrivateDnsAccessibilityMatcher.isHostnameEditNode(
                "android:id/title",
                "android.widget.TextView"
            )
        )

        assertTrue(PrivateDnsAccessibilityMatcher.isSaveButtonNode("android:id/button1", null))
        assertTrue(PrivateDnsAccessibilityMatcher.isSaveButtonNode(null, "Save"))
        assertFalse(PrivateDnsAccessibilityMatcher.isSaveButtonNode("android:id/button2", "Cancel"))
    }
}
