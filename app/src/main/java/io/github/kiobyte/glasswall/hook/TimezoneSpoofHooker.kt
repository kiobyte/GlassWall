package io.github.kiobyte.glasswall.hook

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.resolver.AndroidHiddenApiBypassResolver
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import io.github.kiobyte.glasswall.config.TimezoneConfig
import java.time.ZoneId
import java.util.TimeZone

/**
 * Module 9: Per-app IANA timezone alignment.
 *
 * Allows aligning the timezone observed by the target app (`TimeZone.getDefault`,
 * `ZoneId.systemDefault`, `SystemProperties("persist.sys.timezone")`) with the proxy exit
 * region without altering the phone's real system clock or UTC epoch timestamps (so TLS,
 * OAuth JWTs, and Google Play Billing remain 100% unaffected).
 */
class TimezoneSpoofHooker(
    private val config: TimezoneConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    private val hiddenApiResolver = AndroidHiddenApiBypassResolver()

    override fun onHook() {
        val tzId = config.timeZoneId.trim()
        if (!SpoofSanitizers.isValidIanaTimeZone(tzId)) {
            if (verbose) YLog.warn("TimezoneSpoofHooker skipped invalid timezone: $tzId")
            return
        }

        // Pre-resolve BEFORE installing hooks to guarantee zero recursion
        val targetTimeZone = TimeZone.getTimeZone(tzId)
        val targetZoneId = ZoneId.of(tzId)

        TimeZone::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "getDefault"
                emptyParameters()
            }?.hook {
                intercept {
                    targetTimeZone.clone() as TimeZone
                }
            }

            firstMethodOrNull {
                name = "getDefaultRef"
                emptyParameters()
            }?.hook {
                intercept(targetTimeZone)
            }
        }

        ZoneId::class.resolve().optional().firstMethodOrNull {
            name = "systemDefault"
            emptyParameters()
        }?.hook {
            intercept(targetZoneId)
        }

        "android.os.SystemProperties".toClassOrNull()
            ?.resolve()
            ?.processor(hiddenApiResolver)
            ?.optional()
            ?.method {
                name = "get"
            }?.hookAll {
                before {
                    if (firstArg().getOrNull<String>() == "persist.sys.timezone") {
                        result = tzId
                    }
                }
            }

        if (verbose) YLog.debug("TimezoneSpoofHooker installed (tz=$tzId)")
    }
}
