package io.github.kiobyte.glasswall.hook

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.LockComplexityConfig

/**
 * Module 6: Screen-lock security complexity spoofing.
 *
 * Keeps [DevicePolicyManager.getPasswordComplexity] and [KeyguardManager.isDeviceSecure]
 * mutually consistent so no contradictory lock-state signal is exposed.
 */
class LockComplexityHooker(
    private val config: LockComplexityConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    override fun onHook() {
        val targetComplexity = config.level.dpmValue
        val targetSecure = config.level.isDeviceSecure

        DevicePolicyManager::class.resolve().optional().firstMethodOrNull {
            name = "getPasswordComplexity"
            emptyParameters()
        }?.hook {
            intercept(targetComplexity)
        }

        KeyguardManager::class.resolve().optional().apply {
            method {
                name = "isDeviceSecure"
            }.hookAll {
                intercept(targetSecure)
            }

            firstMethodOrNull {
                name = "isKeyguardSecure"
                emptyParameters()
            }?.hook {
                intercept(targetSecure)
            }

            // Foreground app expects unlocked state while user is actively interacting
            method {
                name = "isDeviceLocked"
            }.hookAll {
                intercept(false)
            }

            firstMethodOrNull {
                name = "isKeyguardLocked"
                emptyParameters()
            }?.hook {
                intercept(false)
            }
        }

        if (verbose) {
            YLog.debug("LockComplexityHooker installed (level=${config.level.name}, secure=$targetSecure)")
        }
    }
}
