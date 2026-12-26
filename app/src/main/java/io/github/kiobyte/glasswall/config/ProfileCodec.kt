package io.github.kiobyte.glasswall.config

import org.json.JSONObject

/**
 * Zero-reflection JSON serializer/deserializer for [AppSpoofProfile].
 * Always fails soft to sane defaults so corrupted preferences can never crash a host app.
 */
object ProfileCodec {

    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    private val MAC_ADDRESS_REGEX = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")

    fun isValidPackageName(packageName: String): Boolean =
        packageName.length <= 200 && PACKAGE_NAME_REGEX.matches(packageName.trim())

    fun isValidMacAddress(mac: String): Boolean = MAC_ADDRESS_REGEX.matches(mac.trim())

    fun encode(profile: AppSpoofProfile): String {
        val root = JSONObject()
        root.put("packageName", profile.packageName)
        root.put("displayName", profile.displayName)
        root.put("enabled", profile.enabled)

        root.put(
            "wifi",
            JSONObject().apply {
                put("enabled", profile.wifi.enabled)
                put("mode", profile.wifi.mode.name)
                put("fakeSsid", profile.wifi.fakeSsid)
                put("fakeBssid", profile.wifi.fakeBssid)
                put("hideScanResults", profile.wifi.hideScanResults)
            }
        )

        root.put(
            "vpn",
            JSONObject().apply {
                put("enabled", profile.vpn.enabled)
                put("hideCapabilities", profile.vpn.hideCapabilities)
                put("hideInterfaces", profile.vpn.hideInterfaces)
                put("hideLinkProperties", profile.vpn.hideLinkProperties)
                put("blockStateMutations", profile.vpn.blockStateMutations)
                put("hideHttpProxy", profile.vpn.hideHttpProxy)
            }
        )

        root.put(
            "location",
            JSONObject().apply {
                put("enabled", profile.location.enabled)
                put("mode", profile.location.mode.name)
                put("latitude", profile.location.latitude)
                put("longitude", profile.location.longitude)
                put("altitude", profile.location.altitude)
                put("accuracyMeters", profile.location.accuracyMeters.toDouble())
                put("jitterEnabled", profile.location.jitterEnabled)
                put("presetId", profile.location.presetId)
            }
        )

        root.put(
            "referrer",
            JSONObject().apply {
                put("enabled", profile.referrer.enabled)
                put("mode", profile.referrer.mode.name)
                put("customReferrer", profile.referrer.customReferrer)
            }
        )

        root.put(
            "screenCapture",
            JSONObject().apply {
                put("enabled", profile.screenCapture.enabled)
                put("blockScreenshotCallback", profile.screenCapture.blockScreenshotCallback)
                put("blockScreenRecordingCallback", profile.screenCapture.blockScreenRecordingCallback)
                put("stripFlagSecure", profile.screenCapture.stripFlagSecure)
            }
        )

        root.put(
            "lockComplexity",
            JSONObject().apply {
                put("enabled", profile.lockComplexity.enabled)
                put("level", profile.lockComplexity.level.name)
            }
        )

        root.put(
            "biometric",
            JSONObject().apply {
                put("enabled", profile.biometric.enabled)
                put("mode", profile.biometric.mode.name)
            }
        )

        root.put(
            "devOptions",
            JSONObject().apply {
                put("enabled", profile.devOptions.enabled)
                put("hideAdbAndDevSettings", profile.devOptions.hideAdbAndDevSettings)
                put("hideDebuggerFlags", profile.devOptions.hideDebuggerFlags)
            }
        )

        root.put(
            "timezone",
            JSONObject().apply {
                put("enabled", profile.timezone.enabled)
                put("timeZoneId", profile.timezone.timeZoneId)
            }
        )

        return root.toString()
    }

    fun decode(packageName: String, rawJson: String?): AppSpoofProfile {
        if (rawJson.isNullOrBlank()) {
            return DefaultProfiles.defaultFor(packageName)
        }
        return runCatching {
            val root = JSONObject(rawJson)
            val defaults = DefaultProfiles.defaultFor(packageName)

            val wifiObj = root.optJSONObject("wifi")
            val wifi = if (wifiObj != null) {
                WifiConfig(
                    enabled = wifiObj.optBoolean("enabled", defaults.wifi.enabled),
                    mode = parseEnum(wifiObj.optString("mode"), defaults.wifi.mode),
                    fakeSsid = wifiObj.optString("fakeSsid", defaults.wifi.fakeSsid),
                    fakeBssid = wifiObj.optString("fakeBssid", defaults.wifi.fakeBssid),
                    hideScanResults = wifiObj.optBoolean("hideScanResults", defaults.wifi.hideScanResults)
                )
            } else defaults.wifi

            val vpnObj = root.optJSONObject("vpn")
            val vpn = if (vpnObj != null) {
                VpnConfig(
                    enabled = vpnObj.optBoolean("enabled", defaults.vpn.enabled),
                    hideCapabilities = vpnObj.optBoolean("hideCapabilities", defaults.vpn.hideCapabilities),
                    hideInterfaces = vpnObj.optBoolean("hideInterfaces", defaults.vpn.hideInterfaces),
                    hideLinkProperties = vpnObj.optBoolean("hideLinkProperties", defaults.vpn.hideLinkProperties),
                    blockStateMutations = vpnObj.optBoolean("blockStateMutations", defaults.vpn.blockStateMutations),
                    hideHttpProxy = vpnObj.optBoolean("hideHttpProxy", defaults.vpn.hideHttpProxy)
                )
            } else defaults.vpn

            val locObj = root.optJSONObject("location")
            val location = if (locObj != null) {
                LocationConfig(
                    enabled = locObj.optBoolean("enabled", defaults.location.enabled),
                    mode = parseEnum(locObj.optString("mode"), defaults.location.mode),
                    latitude = locObj.optDouble("latitude", defaults.location.latitude).coerceIn(-90.0, 90.0),
                    longitude = locObj.optDouble("longitude", defaults.location.longitude).coerceIn(-180.0, 180.0),
                    altitude = locObj.optDouble("altitude", defaults.location.altitude),
                    accuracyMeters = locObj.optDouble("accuracyMeters", defaults.location.accuracyMeters.toDouble())
                        .toFloat().coerceIn(1.0f, 5000.0f),
                    jitterEnabled = locObj.optBoolean("jitterEnabled", defaults.location.jitterEnabled),
                    presetId = locObj.optString("presetId", defaults.location.presetId)
                )
            } else defaults.location

            val refObj = root.optJSONObject("referrer")
            val referrer = if (refObj != null) {
                ReferrerConfig(
                    enabled = refObj.optBoolean("enabled", defaults.referrer.enabled),
                    mode = parseEnum(refObj.optString("mode"), defaults.referrer.mode),
                    customReferrer = refObj.optString("customReferrer", defaults.referrer.customReferrer)
                )
            } else defaults.referrer

            val scObj = root.optJSONObject("screenCapture")
            val screenCapture = if (scObj != null) {
                ScreenCaptureConfig(
                    enabled = scObj.optBoolean("enabled", defaults.screenCapture.enabled),
                    blockScreenshotCallback = scObj.optBoolean(
                        "blockScreenshotCallback",
                        defaults.screenCapture.blockScreenshotCallback
                    ),
                    blockScreenRecordingCallback = scObj.optBoolean(
                        "blockScreenRecordingCallback",
                        defaults.screenCapture.blockScreenRecordingCallback
                    ),
                    stripFlagSecure = scObj.optBoolean("stripFlagSecure", defaults.screenCapture.stripFlagSecure)
                )
            } else defaults.screenCapture

            val lockObj = root.optJSONObject("lockComplexity")
            val lockComplexity = if (lockObj != null) {
                LockComplexityConfig(
                    enabled = lockObj.optBoolean("enabled", defaults.lockComplexity.enabled),
                    level = parseEnum(lockObj.optString("level"), defaults.lockComplexity.level)
                )
            } else defaults.lockComplexity

            val bioObj = root.optJSONObject("biometric")
            val biometric = if (bioObj != null) {
                BiometricConfig(
                    enabled = bioObj.optBoolean("enabled", defaults.biometric.enabled),
                    mode = parseEnum(bioObj.optString("mode"), defaults.biometric.mode)
                )
            } else defaults.biometric

            val devObj = root.optJSONObject("devOptions")
            val devOptions = if (devObj != null) {
                DevOptionsConfig(
                    enabled = devObj.optBoolean("enabled", defaults.devOptions.enabled),
                    hideAdbAndDevSettings = devObj.optBoolean(
                        "hideAdbAndDevSettings",
                        defaults.devOptions.hideAdbAndDevSettings
                    ),
                    hideDebuggerFlags = devObj.optBoolean(
                        "hideDebuggerFlags",
                        defaults.devOptions.hideDebuggerFlags
                    )
                )
            } else defaults.devOptions

            val tzObj = root.optJSONObject("timezone")
            val timezone = if (tzObj != null) {
                val rawTz = tzObj.optString("timeZoneId", defaults.timezone.timeZoneId)
                TimezoneConfig(
                    enabled = tzObj.optBoolean("enabled", defaults.timezone.enabled),
                    timeZoneId = if (SpoofSanitizers.isValidIanaTimeZone(rawTz)) rawTz else defaults.timezone.timeZoneId
                )
            } else defaults.timezone

            AppSpoofProfile(
                packageName = packageName,
                displayName = root.optString("displayName", defaults.displayName)
                    .ifBlank { DefaultProfiles.defaultDisplayName(packageName) },
                enabled = root.optBoolean("enabled", defaults.enabled),
                wifi = wifi,
                vpn = vpn,
                location = location,
                referrer = referrer,
                screenCapture = screenCapture,
                lockComplexity = lockComplexity,
                biometric = biometric,
                devOptions = devOptions,
                timezone = timezone
            )
        }.getOrElse {
            DefaultProfiles.defaultFor(packageName)
        }
    }

    private inline fun <reified T : Enum<T>> parseEnum(value: String?, fallback: T): T {
        if (value.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(value) }.getOrDefault(fallback)
    }
}
