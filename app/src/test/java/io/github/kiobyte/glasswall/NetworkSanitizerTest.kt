package io.github.kiobyte.glasswall

import io.github.kiobyte.glasswall.config.ReferrerConfig
import io.github.kiobyte.glasswall.config.ReferrerSpoofMode
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import io.github.kiobyte.glasswall.config.WifiConfig
import io.github.kiobyte.glasswall.config.WifiSpoofMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkSanitizerTest {

    @Test
    fun formatsAndroidSsidFollowingAospContract() {
        assertEquals(
            "\"TP-LINK_5G\"",
            SpoofSanitizers.formatAndroidSsid(WifiConfig(mode = WifiSpoofMode.SPOOF, fakeSsid = "TP-LINK_5G"))
        )
        // Does not double-quote already quoted user input
        assertEquals(
            "\"Home_WiFi\"",
            SpoofSanitizers.formatAndroidSsid(WifiConfig(mode = WifiSpoofMode.SPOOF, fakeSsid = "\"Home_WiFi\""))
        )
        assertEquals(
            SpoofSanitizers.UNKNOWN_SSID,
            SpoofSanitizers.formatAndroidSsid(WifiConfig(mode = WifiSpoofMode.EMPTY, fakeSsid = "Ignored"))
        )
        assertEquals(
            SpoofSanitizers.UNKNOWN_SSID,
            SpoofSanitizers.formatAndroidSsid(WifiConfig(mode = WifiSpoofMode.SPOOF, fakeSsid = "   "))
        )
    }

    @Test
    fun sanitizesWifiInfoToStringLeaks() {
        val raw = "SSID: \"MyRealHomeWiFi\", BSSID: aa:bb:cc:11:22:33, MAC: 99:88:77:66:55:44, RSSI: -52"
        val cfg = WifiConfig(mode = WifiSpoofMode.SPOOF, fakeSsid = "DecoyNet", fakeBssid = "02:1A:2B:3C:4D:5E")
        val cleaned = SpoofSanitizers.sanitizeWifiInfoString(raw, cfg)

        assertFalse(cleaned.contains("MyRealHomeWiFi"))
        assertFalse(cleaned.contains("aa:bb:cc:11:22:33"))
        assertFalse(cleaned.contains("99:88:77:66:55:44"))
        assertTrue(cleaned.contains("SSID: \"DecoyNet\""))
        assertTrue(cleaned.contains("BSSID: 02:1a:2b:3c:4d:5e"))
        assertTrue(cleaned.contains("MAC: 02:00:00:00:00:00"))
    }

    @Test
    fun detectsVpnVirtualInterfacesWithoutFalsePositives() {
        listOf("tun0", "tun12", "ppp0", "pptp0", "wg0", "ipsec0", "utun3", "tailscale0", "tap0", "TUN0")
            .forEach { iface ->
                assertTrue("Expected VPN iface: $iface", SpoofSanitizers.isVpnInterfaceName(iface))
            }

        listOf("wlan0", "rmnet_data0", "lo", "dummy0", "eth0", "p2p0", "", null)
            .forEach { iface ->
                assertFalse("Should not treat as VPN iface: $iface", SpoofSanitizers.isVpnInterfaceName(iface))
            }
    }

    @Test
    fun sanitizesNetworkCapabilitiesToString() {
        val vpnOnly = "[ Transports: VPN Capabilities: INTERNET&TRUSTED&VALIDATED ]"
        val cleanedVpnOnly = SpoofSanitizers.sanitizeNetworkCapabilitiesString(vpnOnly)
        assertFalse(cleanedVpnOnly.contains("Transports: VPN"))
        assertTrue(cleanedVpnOnly.contains("Transports: WIFI"))
        assertTrue(cleanedVpnOnly.contains("NOT_VPN"))

        val wifiPlusVpn = "[ Transports: WIFI|VPN Capabilities: INTERNET&VALIDATED ]"
        val cleanedDual = SpoofSanitizers.sanitizeNetworkCapabilitiesString(wifiPlusVpn)
        assertFalse(cleanedDual.contains("|VPN"))
        assertTrue(cleanedDual.contains("Transports: WIFI"))
        assertTrue(cleanedDual.contains("NOT_VPN"))
    }

    @Test
    fun resolvesInstallReferrerModes() {
        assertEquals(
            ReferrerConfig.DEFAULT_ORGANIC_REFERRER,
            SpoofSanitizers.resolveInstallReferrer(ReferrerConfig(mode = ReferrerSpoofMode.ORGANIC))
        )
        assertEquals(
            "",
            SpoofSanitizers.resolveInstallReferrer(ReferrerConfig(mode = ReferrerSpoofMode.EMPTY))
        )
        assertEquals(
            "utm_source=custom",
            SpoofSanitizers.resolveInstallReferrer(
                ReferrerConfig(mode = ReferrerSpoofMode.CUSTOM, customReferrer = "  utm_source=custom ")
            )
        )
    }

    @Test
    fun detectsRedactedWifiValuesToAvoidHookExposure() {
        assertTrue(SpoofSanitizers.isRedactedSsid(null))
        assertTrue(SpoofSanitizers.isRedactedSsid("<unknown ssid>"))
        assertTrue(SpoofSanitizers.isRedactedSsid("\"<unknown ssid>\""))
        assertFalse(SpoofSanitizers.isRedactedSsid("\"MyRealWifi\""))

        assertTrue(SpoofSanitizers.isRedactedBssid(null))
        assertTrue(SpoofSanitizers.isRedactedBssid("02:00:00:00:00:00"))
        assertTrue(SpoofSanitizers.isRedactedBssid("00:00:00:00:00:00"))
        assertFalse(SpoofSanitizers.isRedactedBssid("c8:3a:35:7e:4b:92"))
    }

    @Test
    fun sanitizesLinkPropertiesAndRouteStrings() {
        val raw = "{InterfaceName: tun0 Routes: [0.0.0.0/0 -> 0.0.0.0 tun0 mtu 1500, ::/0 -> :: wg0]}"
        val cleaned = SpoofSanitizers.sanitizeLinkPropertiesString(raw)
        assertFalse(cleaned.contains("tun0"))
        assertFalse(cleaned.contains("wg0"))
        assertTrue(cleaned.contains("InterfaceName: wlan0"))
        assertTrue(cleaned.contains("0.0.0.0/0 -> 0.0.0.0 wlan0"))
    }

    @Test
    fun validatesIanaTimeZoneIds() {
        assertTrue(SpoofSanitizers.isValidIanaTimeZone("America/Los_Angeles"))
        assertTrue(SpoofSanitizers.isValidIanaTimeZone("Asia/Tokyo"))
        assertTrue(SpoofSanitizers.isValidIanaTimeZone("Asia/Singapore"))
        assertFalse(SpoofSanitizers.isValidIanaTimeZone(""))
        assertFalse(SpoofSanitizers.isValidIanaTimeZone("Invalid/Zone"))
    }
}
