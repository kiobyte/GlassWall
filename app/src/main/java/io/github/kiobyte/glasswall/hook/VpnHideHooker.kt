package io.github.kiobyte.glasswall.hook

import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.NetworkRequest
import android.net.RouteInfo
import android.net.wifi.WifiManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.resolver.AndroidHiddenApiBypassResolver
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import io.github.kiobyte.glasswall.config.VpnConfig
import java.net.NetworkInterface
import java.util.Collections
import java.util.Enumeration
import java.util.stream.Stream

/**
 * Module 2: VPN hiding & network state mutation blocking.
 *
 * Key design choices:
 * - Removes TRANSPORT_VPN and guarantees NET_CAPABILITY_NOT_VPN == true while preserving
 *   online transport visibility (synthesizes TRANSPORT_WIFI when a NetworkCapabilities object
 *   only had TRANSPORT_VPN) so host apps never falsely assume they are offline.
 * - Filters both Enumeration and Java 9+ Stream APIs on [NetworkInterface].
 * - Sanitizes [LinkProperties] interface name and routes.
 * - Blocks active network mutation APIs (setWifiEnabled, bindProcessToNetwork, VPN-bypassing
 *   requestNetwork) while keeping read-only registerNetworkCallback working normally.
 */
class VpnHideHooker(
    private val config: VpnConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    private val hiddenApiResolver = AndroidHiddenApiBypassResolver()

    override fun onHook() {
        if (config.hideCapabilities) {
            hookNetworkCapabilities()
            hookLegacyNetworkInfo()
        }
        if (config.hideLinkProperties) {
            hookLinkProperties()
        }
        if (config.hideInterfaces) {
            hookNetworkInterfaces()
        }
        if (config.blockStateMutations) {
            hookNetworkMutations()
        }
        if (config.hideHttpProxy) {
            hookHttpProxy()
        }

        if (verbose) YLog.debug("VpnHideHooker installed (hideHttpProxy=${config.hideHttpProxy})")
    }

    private fun hookNetworkCapabilities() {
        NetworkCapabilities::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "hasTransport"
                parameters(Int::class)
            }?.hook {
                intercept {
                    val transport = firstArg().get<Int>()
                    when (transport) {
                        NetworkCapabilities.TRANSPORT_VPN -> false
                        NetworkCapabilities.TRANSPORT_WIFI -> {
                            val origWifi = callOriginal<Boolean>() ?: false
                            if (origWifi) {
                                true
                            } else {
                                // Keep connectivity alive if the underlying transport wasn't exposed alongside VPN
                                val origVpn = invokeOriginal<Boolean>(NetworkCapabilities.TRANSPORT_VPN) ?: false
                                val origCell = invokeOriginal<Boolean>(NetworkCapabilities.TRANSPORT_CELLULAR) ?: false
                                val origEth = invokeOriginal<Boolean>(NetworkCapabilities.TRANSPORT_ETHERNET) ?: false
                                origVpn && !origCell && !origEth
                            }
                        }
                        else -> callOriginal()
                    }
                }
            }

            firstMethodOrNull {
                name = "hasCapability"
                parameters(Int::class)
            }?.hook {
                before {
                    if (firstArg().get<Int>() == NetworkCapabilities.NET_CAPABILITY_NOT_VPN) {
                        result = true
                    }
                }
            }

            firstMethodOrNull {
                name = "toString"
                emptyParameters()
            }?.hook {
                after {
                    val orig = result<String>() ?: return@after
                    result = SpoofSanitizers.sanitizeNetworkCapabilitiesString(orig)
                }
            }
        }

        // Hidden/SystemApi method: NetworkCapabilities.getTransportTypes()
        NetworkCapabilities::class.resolve()
            .processor(hiddenApiResolver)
            .optional()
            .firstMethodOrNull {
                name = "getTransportTypes"
                emptyParameters()
            }?.hook {
                after {
                    val transports = result<IntArray>() ?: return@after
                    if (transports.contains(NetworkCapabilities.TRANSPORT_VPN)) {
                        val cleaned = transports.filter { it != NetworkCapabilities.TRANSPORT_VPN }
                        result = if (cleaned.isEmpty()) {
                            intArrayOf(NetworkCapabilities.TRANSPORT_WIFI)
                        } else {
                            cleaned.toIntArray()
                        }
                    }
                }
            }
    }

    @Suppress("DEPRECATION")
    private fun hookLegacyNetworkInfo() {
        NetworkInfo::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "getType"
                emptyParameters()
            }?.hook {
                after {
                    if (result<Int>() == ConnectivityManager.TYPE_VPN) {
                        result = ConnectivityManager.TYPE_WIFI
                    }
                }
            }

            firstMethodOrNull {
                name = "getTypeName"
                emptyParameters()
            }?.hook {
                after {
                    if (result<String?>()?.equals("VPN", ignoreCase = true) == true) {
                        result = "WIFI"
                    }
                }
            }
        }
    }

    private fun hookLinkProperties() {
        LinkProperties::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "getInterfaceName"
                emptyParameters()
            }?.hook {
                after {
                    val iface = result<String?>()
                    if (SpoofSanitizers.isVpnInterfaceName(iface)) {
                        result = SpoofSanitizers.FAKE_WIFI_INTERFACE
                    }
                }
            }

            firstMethodOrNull {
                name = "getRoutes"
                emptyParameters()
            }?.hook {
                after {
                    val routes = result<List<RouteInfo>?>() ?: return@after
                    if (routes.any { SpoofSanitizers.isVpnInterfaceName(it.`interface`) }) {
                        result = routes.filterNot { SpoofSanitizers.isVpnInterfaceName(it.`interface`) }
                    }
                }
            }
        }
    }

    private fun hookNetworkInterfaces() {
        NetworkInterface::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "getNetworkInterfaces"
                emptyParameters()
            }?.hook {
                after {
                    val original = result<Enumeration<NetworkInterface>?>() ?: return@after
                    val filtered = Collections.list(original)
                        .filterNot { SpoofSanitizers.isVpnInterfaceName(it.name) }
                    result = Collections.enumeration(filtered)
                }
            }

            // Java 9+ Stream API available in Android 14+ ART
            firstMethodOrNull {
                name = "networkInterfaces"
                emptyParameters()
            }?.hook {
                after {
                    val stream = result<Stream<NetworkInterface>?>() ?: return@after
                    result = stream.filter { !SpoofSanitizers.isVpnInterfaceName(it.name) }
                }
            }

            firstMethodOrNull {
                name = "getByName"
                parameters(String::class)
            }?.hook {
                before {
                    val name = firstArg().getOrNull<String>()
                    if (SpoofSanitizers.isVpnInterfaceName(name)) {
                        result = null
                    }
                }
            }
        }
    }

    private fun hookNetworkMutations() {
        @Suppress("DEPRECATION")
        WifiManager::class.resolve().optional().firstMethodOrNull {
            name = "setWifiEnabled"
            parameters(Boolean::class)
        }?.hook {
            intercept(false)
        }

        ConnectivityManager::class.resolve().optional().apply {
            // Prevent apps from binding sockets directly to wlan0/rmnet to bypass VPN
            firstMethodOrNull {
                name = "bindProcessToNetwork"
                parameters(Network::class)
            }?.hook {
                before {
                    if (firstArg().getOrNull<Network>() != null) {
                        result = true
                    }
                }
            }

            // Block active network-switch requests (never touches read-only registerNetworkCallback)
            method {
                name = "requestNetwork"
            }.hookAll {
                before {
                    val req = firstArg().getOrNull<NetworkRequest>()
                    if (req != null) {
                        // Silently swallow network mutation request without crashing caller
                        result = null
                    }
                }
            }
        }
    }

    private fun hookHttpProxy() {
        ConnectivityManager::class.resolve().optional().firstMethodOrNull {
            name = "getDefaultProxy"
            emptyParameters()
        }?.hook {
            intercept(null)
        }

        @Suppress("DEPRECATION")
        android.net.Proxy::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "getDefaultHost"
                emptyParameters()
            }?.hook {
                intercept(null)
            }

            firstMethodOrNull {
                name = "getDefaultPort"
                emptyParameters()
            }?.hook {
                intercept(-1)
            }
        }

        val proxyKeys = setOf(
            "http.proxyHost",
            "https.proxyHost",
            "http.proxyPort",
            "https.proxyPort",
            "socksProxyHost",
            "socksProxyPort"
        )

        System::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "getProperty"
                parameters(String::class)
            }?.hook {
                before {
                    if (firstArg().getOrNull<String>() in proxyKeys) {
                        result = null
                    }
                }
            }

            firstMethodOrNull {
                name = "getProperty"
                parameters(String::class, String::class)
            }?.hook {
                before {
                    if (firstArg().getOrNull<String>() in proxyKeys) {
                        result = arg(1).getOrNull<String>()
                    }
                }
            }
        }
    }
}
