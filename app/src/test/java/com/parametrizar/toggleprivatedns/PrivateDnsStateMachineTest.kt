package com.parametrizar.toggleprivatedns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateDnsStateMachineTest {

    @Test
    fun `fromSettingValue maps Android Settings Global values correctly`() {
        assertEquals(PrivateDnsMode.OFF, PrivateDnsMode.fromSettingValue("off"))
        assertEquals(PrivateDnsMode.AUTOMATIC, PrivateDnsMode.fromSettingValue("opportunistic"))
        assertEquals(PrivateDnsMode.HOSTNAME, PrivateDnsMode.fromSettingValue("hostname"))
        assertEquals(PrivateDnsMode.AUTOMATIC, PrivateDnsMode.fromSettingValue(null))
        assertEquals(PrivateDnsMode.AUTOMATIC, PrivateDnsMode.fromSettingValue(""))
        assertEquals(PrivateDnsMode.OFF, PrivateDnsMode.fromSettingValue("  OFF "))
    }

    @Test
    fun `three-way cycle progresses Off to Automatic to Hostname to Off`() {
        val step1 = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.OFF,
            behavior = ToggleBehavior.CYCLE_THREE_WAY,
            configuredHostname = "dns.adguard-dns.com",
            lastActiveOnMode = PrivateDnsMode.HOSTNAME
        )
        assertEquals(PrivateDnsMode.AUTOMATIC, step1.nextMode)
        assertFalse(step1.missingHostnameWarning)

        val step2 = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.AUTOMATIC,
            behavior = ToggleBehavior.CYCLE_THREE_WAY,
            configuredHostname = "dns.adguard-dns.com",
            lastActiveOnMode = PrivateDnsMode.AUTOMATIC
        )
        assertEquals(PrivateDnsMode.HOSTNAME, step2.nextMode)
        assertEquals("dns.adguard-dns.com", step2.targetHostname)
        assertFalse(step2.missingHostnameWarning)

        val step3 = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.HOSTNAME,
            behavior = ToggleBehavior.CYCLE_THREE_WAY,
            configuredHostname = "dns.adguard-dns.com",
            lastActiveOnMode = PrivateDnsMode.HOSTNAME
        )
        assertEquals(PrivateDnsMode.OFF, step3.nextMode)
        assertFalse(step3.missingHostnameWarning)
    }

    @Test
    fun `three-way cycle skips Hostname and warns when no hostname is configured`() {
        val decision = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.AUTOMATIC,
            behavior = ToggleBehavior.CYCLE_THREE_WAY,
            configuredHostname = "   ",
            lastActiveOnMode = PrivateDnsMode.AUTOMATIC
        )
        assertEquals(PrivateDnsMode.OFF, decision.nextMode)
        assertNull(decision.targetHostname)
        assertTrue(decision.missingHostnameWarning)
    }

    @Test
    fun `smart on off restores last active mode`() {
        val toOff = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.HOSTNAME,
            behavior = ToggleBehavior.SMART_ON_OFF,
            configuredHostname = "dns.google",
            lastActiveOnMode = PrivateDnsMode.HOSTNAME
        )
        assertEquals(PrivateDnsMode.OFF, toOff.nextMode)

        val backToHostname = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.OFF,
            behavior = ToggleBehavior.SMART_ON_OFF,
            configuredHostname = "dns.google",
            lastActiveOnMode = PrivateDnsMode.HOSTNAME
        )
        assertEquals(PrivateDnsMode.HOSTNAME, backToHostname.nextMode)

        val backToAuto = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.OFF,
            behavior = ToggleBehavior.SMART_ON_OFF,
            configuredHostname = "dns.google",
            lastActiveOnMode = PrivateDnsMode.AUTOMATIC
        )
        assertEquals(PrivateDnsMode.AUTOMATIC, backToAuto.nextMode)
    }

    @Test
    fun `hostname and off toggles strictly between Hostname and Off`() {
        val toHostname = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.OFF,
            behavior = ToggleBehavior.HOSTNAME_AND_OFF,
            configuredHostname = "one.one.one.one",
            lastActiveOnMode = PrivateDnsMode.AUTOMATIC
        )
        assertEquals(PrivateDnsMode.HOSTNAME, toHostname.nextMode)
        assertEquals("one.one.one.one", toHostname.targetHostname)

        val toOff = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.HOSTNAME,
            behavior = ToggleBehavior.HOSTNAME_AND_OFF,
            configuredHostname = "one.one.one.one",
            lastActiveOnMode = PrivateDnsMode.HOSTNAME
        )
        assertEquals(PrivateDnsMode.OFF, toOff.nextMode)
    }

    @Test
    fun `automatic and off toggles strictly between Automatic and Off`() {
        val toAuto = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.OFF,
            behavior = ToggleBehavior.AUTOMATIC_AND_OFF,
            configuredHostname = "dns.google",
            lastActiveOnMode = PrivateDnsMode.HOSTNAME
        )
        assertEquals(PrivateDnsMode.AUTOMATIC, toAuto.nextMode)

        val toOff = PrivateDnsStateMachine.computeNextMode(
            currentMode = PrivateDnsMode.AUTOMATIC,
            behavior = ToggleBehavior.AUTOMATIC_AND_OFF,
            configuredHostname = "dns.google",
            lastActiveOnMode = PrivateDnsMode.AUTOMATIC
        )
        assertEquals(PrivateDnsMode.OFF, toOff.nextMode)
    }

    @Test
    fun `hostname validator accepts valid TLS hostnames and rejects invalid inputs`() {
        assertTrue(HostnameValidator.isValid("dns.google"))
        assertTrue(HostnameValidator.isValid("one.one.one.one"))
        assertTrue(HostnameValidator.isValid("dns.adguard-dns.com"))
        assertTrue(HostnameValidator.isValid("  abc123.dns.nextdns.io. "))
        assertEquals("abc123.dns.nextdns.io", HostnameValidator.normalize("  abc123.dns.nextdns.io. "))

        assertFalse(HostnameValidator.isValid(""))
        assertFalse(HostnameValidator.isValid("localhost"))
        assertFalse(HostnameValidator.isValid("1.1.1.1"))
        assertFalse(HostnameValidator.isValid("https://dns.google"))
        assertFalse(HostnameValidator.isValid("dns.google/dns-query"))
        assertFalse(HostnameValidator.isValid("dns.google:853"))
        assertFalse(HostnameValidator.isValid("-bad.example.com"))
    }
}
