package io.github.kiobyte.glasswall.hook

import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import io.github.kiobyte.glasswall.config.WifiConfig
import io.github.kiobyte.glasswall.config.WifiSpoofMode

/**
 * Module 1: WLAN / Wi-Fi information spoofing.
 *
 * Hooking [WifiInfo] getters directly covers BOTH legacy `WifiManager.getConnectionInfo()`
 * and modern Android 12–16 `NetworkCapabilities.getTransportInfo()` paths, as well as
 * Android 14/15 Wi-Fi 7 MLO metadata and `toString()` serialization.
 */
class WifiSpoofHooker(
    private val config: WifiConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    override fun onHook() {
        val fakeSsid = SpoofSanitizers.formatAndroidSsid(config)
        val fakeBssid = SpoofSanitizers.formatAndroidBssid(config)
        val isSelfProbe = packageName == io.github.kiobyte.glasswall.config.DefaultProfiles.SELF_PACKAGE

        WifiInfo::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "getSSID"
                emptyParameters()
            }?.hook {
                if (config.mode == WifiSpoofMode.EMPTY || isSelfProbe) {
                    intercept(fakeSsid)
                } else {
                    // Only spoof if Android actually exposed a real SSID; preserve stock redaction
                    // when the app lacks location permission or Wi-Fi is disconnected.
                    after {
                        val orig = result<String?>()
                        if (!SpoofSanitizers.isRedactedSsid(orig)) {
                            result = fakeSsid
                        }
                    }
                }
            }

            firstMethodOrNull {
                name = "getBSSID"
                emptyParameters()
            }?.hook {
                if (config.mode == WifiSpoofMode.EMPTY || isSelfProbe) {
                    intercept(fakeBssid)
                } else {
                    after {
                        val orig = result<String?>()
                        if (!SpoofSanitizers.isRedactedBssid(orig)) {
                            result = fakeBssid
                        }
                    }
                }
            }

            firstMethodOrNull {
                name = "getMacAddress"
                emptyParameters()
            }?.hook {
                intercept(SpoofSanitizers.DEFAULT_REDACTED_MAC)
            }

            firstMethodOrNull {
                name = "getNetworkId"
                emptyParameters()
            }?.hook {
                intercept(-1)
            }

            firstMethodOrNull {
                name = "toString"
                emptyParameters()
            }?.hook {
                after {
                    val original = result<String>() ?: return@after
                    result = SpoofSanitizers.sanitizeWifiInfoString(original, config)
                }
            }

            // Android 14/15+ Wi-Fi 7 MLO & Passpoint redaction
            listOf(
                "getApMldMacAddress",
                "getPasspointFqdn",
                "getPasspointProviderFriendlyName",
                "getPasspointUniqueId"
            ).forEach { methodName ->
                firstMethodOrNull {
                    name = methodName
                    emptyParameters()
                }?.hook {
                    intercept(null)
                }
            }

            listOf(
                "getAffiliatedMloLinks",
                "getAssociatedMloLinks",
                "getInformationElements"
            ).forEach { methodName ->
                firstMethodOrNull {
                    name = methodName
                    emptyParameters()
                }?.hook {
                    intercept(emptyList<Any>())
                }
            }
        }

        if (config.hideScanResults) {
            WifiManager::class.resolve().optional().apply {
                firstMethodOrNull {
                    name = "getScanResults"
                    emptyParameters()
                }?.hook {
                    intercept(emptyList<ScanResult>())
                }

                firstMethodOrNull {
                    name = "getConfiguredNetworks"
                    emptyParameters()
                }?.hook {
                    intercept(emptyList<Any>())
                }
            }
        }

        // Legacy OEM leak path: NetworkInfo.getExtraInfo() often exposes quoted Wi-Fi SSID
        @Suppress("DEPRECATION")
        NetworkInfo::class.resolve().optional().firstMethodOrNull {
            name = "getExtraInfo"
            emptyParameters()
        }?.hook {
            after {
                val info = instanceOrNull<NetworkInfo>() ?: return@after
                if (info.type == ConnectivityManager.TYPE_WIFI) {
                    result = if (config.mode == WifiSpoofMode.EMPTY) null else fakeSsid
                }
            }
        }

        if (verbose) YLog.debug("WifiSpoofHooker installed (ssid=$fakeSsid, bssid=$fakeBssid)")
    }
}
