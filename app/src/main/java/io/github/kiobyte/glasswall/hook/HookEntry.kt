package io.github.kiobyte.glasswall.hook

import com.highcapable.yukihookapi.annotation.xposed.YukiHookXposed82Entry
import com.highcapable.yukihookapi.hook.factory.configure
import com.highcapable.yukihookapi.hook.factory.encase
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.xposed.YukiHookXposedModule
import io.github.kiobyte.glasswall.config.DefaultProfiles
import io.github.kiobyte.glasswall.storage.HostConfigLoader

/**
 * Main YukiHook entry point for GlassWall (Xposed API 82 / LSPosed New XSharedPreferences).
 *
 * Stealth invariants:
 * - Disables YukiHook DataChannel so zero broadcast receivers are registered in host apps.
 * - Rejects system/forbidden processes unconditionally.
 * - Attaches zero hooks when the module is disabled or the host package has no active profile.
 */
@YukiHookXposed82Entry
object HookEntry : YukiHookXposedModule {

    override fun onInit() = configure {
        logging {
            tag = "GlassWall"
            level = YLog.Level.OFF
            recording = false
        }
        debug = false
        dataChannel = false
    }

    override fun onHook() = encase {
        loadApp {
            if (packageName in DefaultProfiles.FORBIDDEN_PACKAGES) return@loadApp

            val globalConfig = HostConfigLoader.loadGlobalConfig(preferences)
            if (!globalConfig.moduleEnabled) return@loadApp

            val profile = HostConfigLoader.loadProfile(preferences, packageName) ?: return@loadApp
            val verbose = globalConfig.verboseLog

            if (verbose) {
                YLog.Config.level = YLog.Level.DEBUG
                YLog.debug("GlassWall active in $packageName (process=$processName)")
            } else {
                YLog.Config.level = YLog.Level.OFF
            }

            if (profile.wifi.enabled) {
                runCatching { loadHooker(WifiSpoofHooker(profile.wifi, verbose)) }
                    .onFailure { if (verbose) YLog.error("WifiSpoofHooker init failed", e = it) }
            }
            if (profile.vpn.enabled) {
                runCatching { loadHooker(VpnHideHooker(profile.vpn, verbose)) }
                    .onFailure { if (verbose) YLog.error("VpnHideHooker init failed", e = it) }
            }
            if (profile.location.enabled) {
                runCatching { loadHooker(LocationSpoofHooker(profile.location, verbose)) }
                    .onFailure { if (verbose) YLog.error("LocationSpoofHooker init failed", e = it) }
            }
            if (profile.referrer.enabled) {
                runCatching { loadHooker(InstallReferrerHooker(profile.referrer, verbose)) }
                    .onFailure { if (verbose) YLog.error("InstallReferrerHooker init failed", e = it) }
            }
            if (profile.screenCapture.enabled) {
                runCatching { loadHooker(ScreenCaptureHooker(profile.screenCapture, verbose)) }
                    .onFailure { if (verbose) YLog.error("ScreenCaptureHooker init failed", e = it) }
            }
            if (profile.lockComplexity.enabled) {
                runCatching { loadHooker(LockComplexityHooker(profile.lockComplexity, verbose)) }
                    .onFailure { if (verbose) YLog.error("LockComplexityHooker init failed", e = it) }
            }
            if (profile.biometric.enabled) {
                runCatching { loadHooker(BiometricSpoofHooker(profile.biometric, verbose)) }
                    .onFailure { if (verbose) YLog.error("BiometricSpoofHooker init failed", e = it) }
            }
            if (profile.devOptions.enabled) {
                runCatching { loadHooker(DevOptionsHideHooker(profile.devOptions, verbose)) }
                    .onFailure { if (verbose) YLog.error("DevOptionsHideHooker init failed", e = it) }
            }
            if (profile.timezone.enabled) {
                runCatching { loadHooker(TimezoneSpoofHooker(profile.timezone, verbose)) }
                    .onFailure { if (verbose) YLog.error("TimezoneSpoofHooker init failed", e = it) }
            }
        }
    }
}
