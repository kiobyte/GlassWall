package io.github.kiobyte.glasswall.config

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

enum class ConsistencyLevel {
    CONSISTENT,
    MILD_DRIFT,
    CONFLICT
}

data class ConsistencyReport(
    val level: ConsistencyLevel,
    val estimatedLongitudeOffsetHours: Double,
    val deviceOffsetHours: Double,
    val deltaHours: Double,
    val messageZh: String
)

/**
 * Pure Kotlin spoofing & sanitization helpers shared across Hookers, UI, and JVM unit tests.
 */
object SpoofSanitizers {

    const val UNKNOWN_SSID = "<unknown ssid>"
    const val DEFAULT_REDACTED_MAC = "02:00:00:00:00:00"
    const val FAKE_WIFI_INTERFACE = "wlan0"

    private val VPN_INTERFACE_REGEX = Regex(
        pattern = "^(tun|ppp|pptp|wg|ipsec|utun|tailscale|tap|clash|meta)\\d*$",
        option = RegexOption.IGNORE_CASE
    )

    private val WIFI_TO_STRING_SSID_REGEX = Regex("""SSID:\s*[^,]+""")
    private val WIFI_TO_STRING_BSSID_REGEX = Regex("""BSSID:\s*[^,]+""")
    private val WIFI_TO_STRING_MAC_REGEX = Regex("""MAC:\s*[^,]+""")

    private const val MAX_JITTER_DEGREES = 0.00003 // ~3.3 meters max drift

    /**
     * Formats SSID according to AOSP `WifiInfo.getSSID()` contract:
     * real SSIDs are wrapped in double quotes; unknown/empty returns `<unknown ssid>`.
     */
    fun formatAndroidSsid(config: WifiConfig): String {
        if (config.mode == WifiSpoofMode.EMPTY) return UNKNOWN_SSID
        val trimmed = config.fakeSsid.trim().removeSurrounding("\"")
        if (trimmed.isEmpty() || trimmed.equals(UNKNOWN_SSID, ignoreCase = true)) {
            return UNKNOWN_SSID
        }
        return "\"$trimmed\""
    }

    fun formatAndroidBssid(config: WifiConfig): String {
        if (config.mode == WifiSpoofMode.EMPTY) return DEFAULT_REDACTED_MAC
        val candidate = config.fakeBssid.trim()
        return if (ProfileCodec.isValidMacAddress(candidate)) {
            candidate.lowercase()
        } else {
            DEFAULT_REDACTED_MAC
        }
    }

    fun sanitizeWifiInfoString(original: String, config: WifiConfig): String {
        val ssid = formatAndroidSsid(config)
        val bssid = formatAndroidBssid(config)
        return original
            .replace(WIFI_TO_STRING_SSID_REGEX, "SSID: $ssid")
            .replace(WIFI_TO_STRING_BSSID_REGEX, "BSSID: $bssid")
            .replace(WIFI_TO_STRING_MAC_REGEX, "MAC: $DEFAULT_REDACTED_MAC")
    }

    fun isRedactedSsid(ssid: String?): Boolean {
        if (ssid.isNullOrBlank()) return true
        val cleaned = ssid.trim().removeSurrounding("\"")
        return cleaned.isEmpty() || cleaned.equals(UNKNOWN_SSID, ignoreCase = true)
    }

    fun isRedactedBssid(bssid: String?): Boolean {
        if (bssid.isNullOrBlank()) return true
        val lower = bssid.trim().lowercase()
        return lower == DEFAULT_REDACTED_MAC || lower == "00:00:00:00:00:00"
    }

    fun isVpnInterfaceName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return VPN_INTERFACE_REGEX.matches(name.trim())
    }

    private val VPN_TOKEN_IN_STRING_REGEX = Regex(
        pattern = """\b(tun|ppp|pptp|wg|ipsec|utun|tailscale|tap|clash|meta)\d*\b""",
        option = RegexOption.IGNORE_CASE
    )

    fun sanitizeLinkPropertiesString(original: String): String =
        VPN_TOKEN_IN_STRING_REGEX.replace(original, FAKE_WIFI_INTERFACE)

    /**
     * Cleans `NetworkCapabilities.toString()` output by stripping VPN transport markers
     * and ensuring `NOT_VPN` capability appears in the capability list.
     */
    fun sanitizeNetworkCapabilitiesString(original: String): String {
        var result = original
            .replace("VPN|", "")
            .replace("|VPN", "")
            .replace("Transports: VPN", "Transports: WIFI")

        if (result.contains("Capabilities:") && !result.contains("NOT_VPN")) {
            result = result.replaceFirst("Capabilities: ", "Capabilities: NOT_VPN&")
        }
        return result
    }

    /**
     * Computes spoofed latitude/longitude with optional realistic micro-jitter.
     * [unitRandomLat] and [unitRandomLon] must be in `[-1.0, 1.0]`.
     */
    fun applyCoordinateJitter(
        latitude: Double,
        longitude: Double,
        jitterEnabled: Boolean,
        unitRandomLat: Double = Random.nextDouble(-1.0, 1.0),
        unitRandomLon: Double = Random.nextDouble(-1.0, 1.0)
    ): Pair<Double, Double> {
        if (!jitterEnabled) {
            return latitude.coerceIn(-90.0, 90.0) to longitude.coerceIn(-180.0, 180.0)
        }
        val clampedLat = (latitude + unitRandomLat.coerceIn(-1.0, 1.0) * MAX_JITTER_DEGREES)
            .coerceIn(-90.0, 90.0)
        val clampedLon = (longitude + unitRandomLon.coerceIn(-1.0, 1.0) * MAX_JITTER_DEGREES)
            .coerceIn(-180.0, 180.0)
        return clampedLat to clampedLon
    }

    /**
     * Checks whether the spoofed longitude is reasonably consistent with the device's system timezone.
     */
    fun checkTimezoneConsistency(
        longitude: Double,
        deviceUtcOffsetHours: Double
    ): ConsistencyReport {
        val solarOffset = (longitude / 15.0 * 2.0).roundToInt() / 2.0
        var delta = abs(solarOffset - deviceUtcOffsetHours)
        if (delta > 12.0) delta = 24.0 - delta

        val level = when {
            delta <= 2.5 -> ConsistencyLevel.CONSISTENT
            delta <= 4.5 -> ConsistencyLevel.MILD_DRIFT
            else -> ConsistencyLevel.CONFLICT
        }

        val solarSign = if (solarOffset >= 0) "+" else ""
        val devSign = if (deviceUtcOffsetHours >= 0) "+" else ""
        val message = when (level) {
            ConsistencyLevel.CONSISTENT ->
                "定位经度理论时区 (UTC$solarSign$solarOffset) 与系统时区 (UTC$devSign$deviceUtcOffsetHours) 自洽"
            ConsistencyLevel.MILD_DRIFT ->
                "注意：伪造经度理论时区 (UTC$solarSign$solarOffset) 与系统时区 (UTC$devSign$deviceUtcOffsetHours) 存在 %.1f 小时偏差"
                    .format(delta)
            ConsistencyLevel.CONFLICT ->
                "风控提醒：伪造经度理论时区 (UTC$solarSign$solarOffset) 与系统时区 (UTC$devSign$deviceUtcOffsetHours) 相差 %.1f 小时，建议与当前系统时区或代理出口区域保持一致"
                    .format(delta)
        }

        return ConsistencyReport(
            level = level,
            estimatedLongitudeOffsetHours = solarOffset,
            deviceOffsetHours = deviceUtcOffsetHours,
            deltaHours = delta,
            messageZh = message
        )
    }

    fun resolveInstallReferrer(config: ReferrerConfig): String = when (config.mode) {
        ReferrerSpoofMode.ORGANIC -> ReferrerConfig.DEFAULT_ORGANIC_REFERRER
        ReferrerSpoofMode.EMPTY -> ""
        ReferrerSpoofMode.CUSTOM -> config.customReferrer.trim()
    }

    /** Android Settings.Global / Settings.Secure keys that reveal USB debugging or developer mode. */
    val DEV_OPTION_SETTING_KEYS: Set<String> = setOf(
        "adb_enabled",
        "adb_wifi_enabled",
        "development_settings_enabled",
        "mock_location",
        "stay_on_while_plugged_in",
        "wait_for_debugger"
    )

    val HTTP_PROXY_SETTING_KEYS: Set<String> = setOf(
        "http_proxy",
        "global_http_proxy_host",
        "global_http_proxy_port",
        "global_http_proxy_exclusion_list"
    )

    private val VALID_TIMEZONE_IDS: Set<String> by lazy {
        java.util.TimeZone.getAvailableIDs().toHashSet()
    }

    fun isValidIanaTimeZone(id: String?): Boolean {
        if (id.isNullOrBlank()) return false
        return id.trim() in VALID_TIMEZONE_IDS
    }
}
