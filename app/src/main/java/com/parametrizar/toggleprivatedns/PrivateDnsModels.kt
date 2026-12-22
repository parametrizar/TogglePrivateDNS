package com.parametrizar.toggleprivatedns

/**
 * Represents Android's `Settings.Global.private_dns_mode` values.
 */
enum class PrivateDnsMode(val settingValue: String) {
    OFF("off"),
    AUTOMATIC("opportunistic"),
    HOSTNAME("hostname");

    companion object {
        /**
         * Maps the raw `private_dns_mode` system setting to a [PrivateDnsMode].
         * Android defaults to opportunistic (Automatic) when the setting has never been written.
         */
        fun fromSettingValue(value: String?): PrivateDnsMode = when (value?.trim()?.lowercase()) {
            OFF.settingValue -> OFF
            HOSTNAME.settingValue -> HOSTNAME
            AUTOMATIC.settingValue, null, "" -> AUTOMATIC
            else -> AUTOMATIC
        }
    }
}

/**
 * Configurable toggle behavior when the Quick Settings tile is tapped.
 */
enum class ToggleBehavior(val prefKey: String) {
    CYCLE_THREE_WAY("cycle_three_way"),
    SMART_ON_OFF("smart_on_off"),
    HOSTNAME_AND_OFF("hostname_and_off"),
    AUTOMATIC_AND_OFF("automatic_and_off");

    companion object {
        fun fromPrefKey(key: String?): ToggleBehavior =
            entries.firstOrNull { it.prefKey == key } ?: CYCLE_THREE_WAY
    }
}

data class ToggleDecision(
    val nextMode: PrivateDnsMode,
    val targetHostname: String?,
    val missingHostnameWarning: Boolean = false
)

/**
 * Pure state-transition logic for Private DNS toggling (JVM-testable).
 */
object PrivateDnsStateMachine {

    fun computeNextMode(
        currentMode: PrivateDnsMode,
        behavior: ToggleBehavior,
        configuredHostname: String?,
        lastActiveOnMode: PrivateDnsMode
    ): ToggleDecision {
        val hostname = configuredHostname?.trim()?.takeIf { it.isNotEmpty() }

        return when (behavior) {
            ToggleBehavior.CYCLE_THREE_WAY -> when (currentMode) {
                PrivateDnsMode.OFF -> ToggleDecision(
                    nextMode = PrivateDnsMode.AUTOMATIC,
                    targetHostname = hostname
                )
                PrivateDnsMode.AUTOMATIC -> if (hostname != null) {
                    ToggleDecision(
                        nextMode = PrivateDnsMode.HOSTNAME,
                        targetHostname = hostname
                    )
                } else {
                    ToggleDecision(
                        nextMode = PrivateDnsMode.OFF,
                        targetHostname = null,
                        missingHostnameWarning = true
                    )
                }
                PrivateDnsMode.HOSTNAME -> ToggleDecision(
                    nextMode = PrivateDnsMode.OFF,
                    targetHostname = hostname
                )
            }

            ToggleBehavior.SMART_ON_OFF -> when (currentMode) {
                PrivateDnsMode.OFF -> when {
                    lastActiveOnMode == PrivateDnsMode.HOSTNAME && hostname != null -> ToggleDecision(
                        nextMode = PrivateDnsMode.HOSTNAME,
                        targetHostname = hostname
                    )
                    lastActiveOnMode == PrivateDnsMode.AUTOMATIC -> ToggleDecision(
                        nextMode = PrivateDnsMode.AUTOMATIC,
                        targetHostname = hostname
                    )
                    hostname != null -> ToggleDecision(
                        nextMode = PrivateDnsMode.HOSTNAME,
                        targetHostname = hostname
                    )
                    else -> ToggleDecision(
                        nextMode = PrivateDnsMode.AUTOMATIC,
                        targetHostname = null
                    )
                }
                PrivateDnsMode.AUTOMATIC, PrivateDnsMode.HOSTNAME -> ToggleDecision(
                    nextMode = PrivateDnsMode.OFF,
                    targetHostname = hostname
                )
            }

            ToggleBehavior.HOSTNAME_AND_OFF -> when (currentMode) {
                PrivateDnsMode.HOSTNAME -> ToggleDecision(
                    nextMode = PrivateDnsMode.OFF,
                    targetHostname = hostname
                )
                PrivateDnsMode.OFF, PrivateDnsMode.AUTOMATIC -> if (hostname != null) {
                    ToggleDecision(
                        nextMode = PrivateDnsMode.HOSTNAME,
                        targetHostname = hostname
                    )
                } else {
                    ToggleDecision(
                        nextMode = PrivateDnsMode.OFF,
                        targetHostname = null,
                        missingHostnameWarning = true
                    )
                }
            }

            ToggleBehavior.AUTOMATIC_AND_OFF -> when (currentMode) {
                PrivateDnsMode.AUTOMATIC -> ToggleDecision(
                    nextMode = PrivateDnsMode.OFF,
                    targetHostname = hostname
                )
                PrivateDnsMode.OFF, PrivateDnsMode.HOSTNAME -> ToggleDecision(
                    nextMode = PrivateDnsMode.AUTOMATIC,
                    targetHostname = hostname
                )
            }
        }
    }
}

/**
 * Validates DNS-over-TLS hostnames accepted by Android Private DNS.
 * Bare IP addresses, schemes, paths, and ports are rejected because Android requires a TLS hostname.
 */
object HostnameValidator {
    private val LABEL_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    private val ALL_DIGITS_REGEX = Regex("^[0-9]+$")

    fun normalize(raw: String): String = raw.trim().trimEnd('.')

    fun isValid(raw: String): Boolean {
        val candidate = normalize(raw)
        if (candidate.isEmpty() || candidate.length > 253) return false
        if (!candidate.contains('.')) return false

        val labels = candidate.split('.')
        if (labels.size < 2) return false
        if (labels.any { it.isEmpty() || !LABEL_REGEX.matches(it) }) return false

        // Reject IPv4 literals (TLD cannot be all digits)
        if (ALL_DIGITS_REGEX.matches(labels.last())) return false

        return true
    }
}
