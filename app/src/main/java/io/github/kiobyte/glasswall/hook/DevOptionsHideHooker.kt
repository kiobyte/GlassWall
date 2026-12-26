package io.github.kiobyte.glasswall.hook

import android.os.Debug
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.resolver.AndroidHiddenApiBypassResolver
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.DevOptionsConfig
import io.github.kiobyte.glasswall.config.SpoofSanitizers

/**
 * Module 8: Developer Options, USB/Wireless ADB, Mock Location Setting & Debugger flag hiding.
 *
 * Prevents risk SDKs inside target apps from penalizing `adb_enabled=1`, `adb_wifi_enabled=1`,
 * `development_settings_enabled=1`, legacy `mock_location`, or `Debug.isDebuggerConnected()`.
 */
class DevOptionsHideHooker(
    private val config: DevOptionsConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    private val hiddenApiResolver = AndroidHiddenApiBypassResolver()

    override fun onHook() {
        if (config.hideAdbAndDevSettings) {
            hookSettingsTable(Settings.Global::class.java)
            hookSettingsTable(Settings.Secure::class.java)
        }

        if (config.hideDebuggerFlags) {
            Debug::class.resolve().optional().apply {
                firstMethodOrNull {
                    name = "isDebuggerConnected"
                    emptyParameters()
                }?.hook {
                    intercept(false)
                }

                firstMethodOrNull {
                    name = "waitingForDebugger"
                    emptyParameters()
                }?.hook {
                    intercept(false)
                }
            }
        }

        if (verbose) YLog.debug("DevOptionsHideHooker installed")
    }

    private fun hookSettingsTable(tableClass: Class<*>) {
        tableClass.resolve().optional().apply {
            method {
                name = "getInt"
            }.hookAll {
                before {
                    if (isDevKey(arg(1).getOrNull<String>())) {
                        result = 0
                    }
                }
            }

            method {
                name = "getLong"
            }.hookAll {
                before {
                    if (isDevKey(arg(1).getOrNull<String>())) {
                        result = 0L
                    }
                }
            }

            method {
                name = "getFloat"
            }.hookAll {
                before {
                    if (isDevKey(arg(1).getOrNull<String>())) {
                        result = 0f
                    }
                }
            }

            method {
                name = "getString"
            }.hookAll {
                before {
                    if (isDevKey(arg(1).getOrNull<String>())) {
                        result = "0"
                    }
                }
            }
        }

        // Hidden internal entry `getStringForUser(ContentResolver, String, int)`
        tableClass.resolve()
            .processor(hiddenApiResolver)
            .optional()
            .method {
                name = "getStringForUser"
            }.hookAll {
                before {
                    if (isDevKey(arg(1).getOrNull<String>())) {
                        result = "0"
                    }
                }
            }
    }

    private fun isDevKey(key: String?): Boolean =
        key != null && key in SpoofSanitizers.DEV_OPTION_SETTING_KEYS
}
