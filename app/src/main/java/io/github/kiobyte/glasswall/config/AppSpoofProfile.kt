package io.github.kiobyte.glasswall.config

import java.util.TimeZone
import kotlin.math.abs

enum class WifiSpoofMode {
    SPOOF,
    EMPTY
}

data class WifiConfig(
    val enabled: Boolean = true,
    /**
     * EMPTY (`<unknown ssid>` / `02:00:00:00:00:00`) matches stock Android 12-16 behavior when
     * an app lacks location permission, avoiding fingerprint anomalies.
     */
    val mode: WifiSpoofMode = WifiSpoofMode.EMPTY,
    val fakeSsid: String = "TP-LINK_5G",
    val fakeBssid: String = "c8:3a:35:7e:4b:92",
    val hideScanResults: Boolean = true
)

data class VpnConfig(
    val enabled: Boolean = true,
    val hideCapabilities: Boolean = true,
    val hideInterfaces: Boolean = true,
    val hideLinkProperties: Boolean = true,
    val blockStateMutations: Boolean = true,
    /**
     * Kept OFF by default: hiding HTTP proxy properties can break OkHttp connectivity
     * when users proxy traffic via HTTP proxy mode instead of TUN VPN mode.
     */
    val hideHttpProxy: Boolean = false
)

enum class LocationSpoofMode {
    SPOOF,
    EMPTY
}

data class LocationConfig(
    val enabled: Boolean = true,
    /**
     * EMPTY is the safest default: avoids leaking GPS coordinates that conflict with proxy exit IP
     * geolocation or returning coordinates when the app does not hold location permission.
     */
    val mode: LocationSpoofMode = LocationSpoofMode.EMPTY,
    val latitude: Double = 37.7749,
    val longitude: Double = -122.4194,
    val altitude: Double = 16.0,
    val accuracyMeters: Float = 18.0f,
    val jitterEnabled: Boolean = true,
    val presetId: String = "san_francisco"
)

enum class ReferrerSpoofMode {
    ORGANIC,
    EMPTY,
    CUSTOM
}

data class ReferrerConfig(
    val enabled: Boolean = true,
    val mode: ReferrerSpoofMode = ReferrerSpoofMode.ORGANIC,
    val customReferrer: String = DEFAULT_ORGANIC_REFERRER
) {
    companion object {
        const val DEFAULT_ORGANIC_REFERRER = "utm_source=google-play&utm_medium=organic"
    }
}

data class ScreenCaptureConfig(
    val enabled: Boolean = true,
    val blockScreenshotCallback: Boolean = true,
    val blockScreenRecordingCallback: Boolean = true,
    val stripFlagSecure: Boolean = false
)

enum class LockComplexityLevel(
    val dpmValue: Int,
    val isDeviceSecure: Boolean,
    val labelZh: String
) {
    HIGH(0x50000, true, "高安全等级 (HIGH)"),
    MEDIUM(0x30000, true, "中等安全等级 (MEDIUM)"),
    LOW(0x10000, true, "低安全等级 (LOW)"),
    NONE(0x0, false, "无锁屏密码 (NONE)")
}

data class LockComplexityConfig(
    val enabled: Boolean = true,
    val level: LockComplexityLevel = LockComplexityLevel.HIGH
)

enum class BiometricSpoofMode(
    val biometricManagerResult: Int,
    val hardwareDetected: Boolean,
    val labelZh: String
) {
    /** Device has biometric hardware (matches iQOO Neo 7 profile) but zero credentials enrolled. */
    NONE_ENROLLED(11, true, "未录入生物特征 (NONE_ENROLLED)"),

    /** Deny biometric hardware presence across BiometricManager, FingerprintManager & PackageManager. */
    NO_HARDWARE(12, false, "无生物特征硬件 (NO_HARDWARE)")
}

data class BiometricConfig(
    val enabled: Boolean = true,
    val mode: BiometricSpoofMode = BiometricSpoofMode.NONE_ENROLLED
)

/**
 * Module 8: Hides USB debugging, wireless ADB, developer options, mock-location setting,
 * and active debugger flags from the target app.
 */
data class DevOptionsConfig(
    val enabled: Boolean = true,
    val hideAdbAndDevSettings: Boolean = true,
    val hideDebuggerFlags: Boolean = true
)

/**
 * Module 9: Per-app IANA timezone alignment without altering the device's real system clock
 * or UTC epoch time. Disabled by default so users explicitly align it to their proxy exit region.
 */
data class TimezoneConfig(
    val enabled: Boolean = false,
    val timeZoneId: String = "America/Los_Angeles"
)

data class TimezonePreset(
    val id: String,
    val labelZh: String
)

object TimezonePresets {
    val ALL: List<TimezonePreset> = listOf(
        TimezonePreset("America/Los_Angeles", "美西 · 洛杉矶/旧金山"),
        TimezonePreset("America/New_York", "美东 · 纽约"),
        TimezonePreset("Asia/Tokyo", "日本 · 东京"),
        TimezonePreset("Asia/Singapore", "新加坡"),
        TimezonePreset("Europe/London", "英国 · 伦敦"),
        TimezonePreset("Europe/Berlin", "德国 · 法兰克福/柏林")
    )
}

data class AppSpoofProfile(
    val packageName: String,
    val displayName: String = "",
    val enabled: Boolean = true,
    val wifi: WifiConfig = WifiConfig(),
    val vpn: VpnConfig = VpnConfig(),
    val location: LocationConfig = LocationConfig(),
    val referrer: ReferrerConfig = ReferrerConfig(),
    val screenCapture: ScreenCaptureConfig = ScreenCaptureConfig(),
    val lockComplexity: LockComplexityConfig = LockComplexityConfig(),
    val biometric: BiometricConfig = BiometricConfig(),
    val devOptions: DevOptionsConfig = DevOptionsConfig(),
    val timezone: TimezoneConfig = TimezoneConfig()
)

data class LocationPreset(
    val id: String,
    val labelZh: String,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double,
    val expectedUtcOffsetHours: Double
)

object LocationPresets {
    /** Curated presets in mainstream supported regions (avoiding restricted regions by default). */
    val ALL: List<LocationPreset> = listOf(
        LocationPreset("san_francisco", "旧金山 (UTC-8/-7)", 37.7749, -122.4194, 16.0, -8.0),
        LocationPreset("los_angeles", "洛杉矶 (UTC-8/-7)", 34.0522, -118.2437, 89.0, -8.0),
        LocationPreset("new_york", "纽约 (UTC-5/-4)", 40.7128, -74.0060, 10.0, -5.0),
        LocationPreset("london", "伦敦 (UTC+0/+1)", 51.5074, -0.1278, 11.0, 0.0),
        LocationPreset("frankfurt", "法兰克福 (UTC+1/+2)", 50.1109, 8.6821, 112.0, 1.0),
        LocationPreset("singapore", "新加坡 (UTC+8)", 1.3521, 103.8198, 15.0, 8.0),
        LocationPreset("tokyo", "东京 (UTC+9)", 35.6762, 139.6503, 40.0, 9.0)
    )

    fun findById(id: String): LocationPreset? = ALL.firstOrNull { it.id == id }

    /**
     * Picks the preset whose expected UTC offset is closest to the device's current timezone
     * so when a user opts into SPOOF mode, initial coordinates stay consistent with system timezone.
     */
    fun closestToTimeZone(timeZone: TimeZone = TimeZone.getDefault()): LocationPreset {
        val offsetHours = timeZone.getOffset(System.currentTimeMillis()) / 3_600_000.0
        return ALL.minByOrNull { abs(it.expectedUtcOffsetHours - offsetHours) } ?: ALL.first()
    }
}

object DefaultProfiles {
    const val CLAUDE_PACKAGE = "com.anthropic.claude"
    const val SELF_PACKAGE = "io.github.kiobyte.glasswall"

    /** Processes that GlassWall must NEVER hook even if misconfigured by the user. */
    val FORBIDDEN_PACKAGES: Set<String> = setOf(
        "android",
        "system",
        "com.android.systemui",
        "com.android.phone",
        "com.android.providers.settings",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending"
    )

    fun defaultFor(
        packageName: String,
        displayName: String = defaultDisplayName(packageName),
        timeZone: TimeZone = TimeZone.getDefault()
    ): AppSpoofProfile {
        val preset = LocationPresets.closestToTimeZone(timeZone)
        val isSelfProbe = packageName == SELF_PACKAGE
        return AppSpoofProfile(
            packageName = packageName,
            displayName = displayName,
            enabled = true,
            wifi = WifiConfig(
                enabled = true,
                mode = if (isSelfProbe) WifiSpoofMode.SPOOF else WifiSpoofMode.EMPTY
            ),
            location = LocationConfig(
                enabled = true,
                mode = if (isSelfProbe) LocationSpoofMode.SPOOF else LocationSpoofMode.EMPTY,
                latitude = preset.latitude,
                longitude = preset.longitude,
                altitude = preset.altitude,
                accuracyMeters = 18.0f,
                jitterEnabled = true,
                presetId = preset.id
            ),
            devOptions = DevOptionsConfig(enabled = true),
            timezone = TimezoneConfig(
                enabled = isSelfProbe,
                timeZoneId = "America/Los_Angeles"
            )
        )
    }

    fun defaultDisplayName(packageName: String): String = when (packageName) {
        CLAUDE_PACKAGE -> "Claude"
        SELF_PACKAGE -> "GlassWall (自检探针)"
        else -> packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }
}
