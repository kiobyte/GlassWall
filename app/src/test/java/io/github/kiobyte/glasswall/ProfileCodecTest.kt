package io.github.kiobyte.glasswall

import io.github.kiobyte.glasswall.config.AppSpoofProfile
import io.github.kiobyte.glasswall.config.BiometricConfig
import io.github.kiobyte.glasswall.config.BiometricSpoofMode
import io.github.kiobyte.glasswall.config.DefaultProfiles
import io.github.kiobyte.glasswall.config.DevOptionsConfig
import io.github.kiobyte.glasswall.config.LocationConfig
import io.github.kiobyte.glasswall.config.LocationSpoofMode
import io.github.kiobyte.glasswall.config.LockComplexityConfig
import io.github.kiobyte.glasswall.config.LockComplexityLevel
import io.github.kiobyte.glasswall.config.ProfileCodec
import io.github.kiobyte.glasswall.config.ReferrerConfig
import io.github.kiobyte.glasswall.config.ReferrerSpoofMode
import io.github.kiobyte.glasswall.config.ScreenCaptureConfig
import io.github.kiobyte.glasswall.config.TimezoneConfig
import io.github.kiobyte.glasswall.config.VpnConfig
import io.github.kiobyte.glasswall.config.WifiConfig
import io.github.kiobyte.glasswall.config.WifiSpoofMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileCodecTest {

    @Test
    fun roundTripPreservesAllNineModules() {
        val original = AppSpoofProfile(
            packageName = DefaultProfiles.CLAUDE_PACKAGE,
            displayName = "Claude AI",
            enabled = true,
            wifi = WifiConfig(
                enabled = true,
                mode = WifiSpoofMode.SPOOF,
                fakeSsid = "Office_5G",
                fakeBssid = "c8:3a:35:7e:4b:92",
                hideScanResults = true
            ),
            vpn = VpnConfig(
                enabled = true,
                hideCapabilities = true,
                hideInterfaces = true,
                hideLinkProperties = true,
                blockStateMutations = true,
                hideHttpProxy = true
            ),
            location = LocationConfig(
                enabled = true,
                mode = LocationSpoofMode.SPOOF,
                latitude = 35.6762,
                longitude = 139.6503,
                altitude = 40.0,
                accuracyMeters = 15.0f,
                jitterEnabled = false,
                presetId = "tokyo"
            ),
            referrer = ReferrerConfig(
                enabled = true,
                mode = ReferrerSpoofMode.CUSTOM,
                customReferrer = "utm_source=direct"
            ),
            screenCapture = ScreenCaptureConfig(
                enabled = true,
                blockScreenshotCallback = true,
                blockScreenRecordingCallback = false,
                stripFlagSecure = true
            ),
            lockComplexity = LockComplexityConfig(
                enabled = true,
                level = LockComplexityLevel.MEDIUM
            ),
            biometric = BiometricConfig(
                enabled = true,
                mode = BiometricSpoofMode.NO_HARDWARE
            ),
            devOptions = DevOptionsConfig(
                enabled = true,
                hideAdbAndDevSettings = true,
                hideDebuggerFlags = false
            ),
            timezone = TimezoneConfig(
                enabled = true,
                timeZoneId = "Asia/Tokyo"
            )
        )

        val json = ProfileCodec.encode(original)
        val decoded = ProfileCodec.decode(original.packageName, json)
        assertEquals(original, decoded)
    }

    @Test
    fun invalidTimezoneFallsBackToSafeDefault() {
        val raw = """{"timezone":{"enabled":true,"timeZoneId":"Mars/Olympus_Mons"}}"""
        val decoded = ProfileCodec.decode("com.example.app", raw)
        assertTrue(decoded.timezone.enabled)
        assertEquals("America/Los_Angeles", decoded.timezone.timeZoneId)
    }

    @Test
    fun corruptedJsonFallsBackSafelyToDefaults() {
        val decoded = ProfileCodec.decode(DefaultProfiles.CLAUDE_PACKAGE, "{broken-json")
        assertEquals(DefaultProfiles.CLAUDE_PACKAGE, decoded.packageName)
        assertTrue(decoded.enabled)
        assertEquals(LockComplexityLevel.HIGH, decoded.lockComplexity.level)
        assertEquals(BiometricSpoofMode.NONE_ENROLLED, decoded.biometric.mode)
        assertTrue(decoded.devOptions.enabled)
        assertFalse(decoded.timezone.enabled)
    }

    @Test
    fun outOfRangeCoordinatesAreClamped() {
        val raw = """{"location":{"latitude":999.0,"longitude":-500.0,"accuracyMeters":-5.0}}"""
        val decoded = ProfileCodec.decode("com.example.app", raw)
        assertEquals(90.0, decoded.location.latitude, 0.0)
        assertEquals(-180.0, decoded.location.longitude, 0.0)
        assertEquals(1.0f, decoded.location.accuracyMeters, 0.0f)
    }

    @Test
    fun validatesPackageNameAndMacAddress() {
        assertTrue(ProfileCodec.isValidPackageName("com.anthropic.claude"))
        assertTrue(ProfileCodec.isValidPackageName("io.github.kiobyte.glasswall"))
        assertFalse(ProfileCodec.isValidPackageName("android"))
        assertFalse(ProfileCodec.isValidPackageName("123.invalid"))
        assertFalse(ProfileCodec.isValidPackageName("com.bad-dash.app"))

        assertTrue(ProfileCodec.isValidMacAddress("02:1A:2B:3C:4D:5E"))
        assertFalse(ProfileCodec.isValidMacAddress("02-1A-2B-3C-4D-5E"))
        assertFalse(ProfileCodec.isValidMacAddress("not-a-mac"))
    }
}
