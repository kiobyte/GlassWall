package io.github.kiobyte.glasswall.config

import java.util.TimeZone
import kotlin.math.abs

enum class WifiSpoofMode {
    SPOOF,
    EMPTY
}

data class WifiConfig(
    val enabled: Boolean = true,
    val mode: WifiSpoofMode = WifiSpoofMode.SPOOF,
    val fakeSsid: String = "TP-LINK_5G",
    val fakeBssid: String = "02:1A:2B:3C:4D:5E",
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
    val mode: LocationSpoofMode = LocationSpoofMode.SPOOF,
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
    val biometric: BiometricConfig = BiometricConfig()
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
    val ALL: List<LocationPreset> = listOf(
        LocationPreset("san_francisco", "旧金山 (UTC-8/-7)", 37.7749, -122.4194, 16.0, -8.0),
        LocationPreset("new_york", "纽约 (UTC-5/-4)", 40.7128, -74.0060, 10.0, -5.0),
        LocationPreset("london", "伦敦 (UTC+0/+1)", 51.5074, -0.1278, 11.0, 0.0),
        LocationPreset("frankfurt", "法兰克福 (UTC+1/+2)", 50.1109, 8.6821, 112.0, 1.0),
        LocationPreset("singapore", "新加坡 (UTC+8)", 1.3521, 103.8198, 15.0, 8.0),
        LocationPreset("tokyo", "东京 (UTC+9)", 35.6762, 139.6503, 40.0, 9.0),
        LocationPreset("shanghai", "上海 (UTC+8)", 31.2304, 121.4737, 4.0, 8.0)
    )

    fun findById(id: String): LocationPreset? = ALL.firstOrNull { it.id == id }

    /**
     * Picks the preset whose expected UTC offset is closest to the device's current timezone
     * so out-of-the-box fake coordinates stay self-consistent with system timezone.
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
        return AppSpoofProfile(
            packageName = packageName,
            displayName = displayName,
            enabled = true,
            location = LocationConfig(
                enabled = true,
                mode = LocationSpoofMode.SPOOF,
                latitude = preset.latitude,
                longitude = preset.longitude,
                altitude = preset.altitude,
                accuracyMeters = 18.0f,
                jitterEnabled = true,
                presetId = preset.id
            )
        )
    }

    fun defaultDisplayName(packageName: String): String = when (packageName) {
        CLAUDE_PACKAGE -> "Claude"
        SELF_PACKAGE -> "GlassWall (自检探针)"
        else -> packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }
}
