package io.github.kiobyte.glasswall.hook

import android.app.Activity
import android.os.Build
import android.view.Window
import android.view.WindowManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.ScreenCaptureConfig

/**
 * Module 5: Silent screenshot & screen-recording detection suppression.
 *
 * - Android 14+ (API 34+): Swallows `Activity.registerScreenCaptureCallback` and
 *   `unregisterScreenCaptureCallback` (prevents both callback delivery and system toast).
 * - Android 15+ (API 35+): Swallows `WindowManagerImpl.addScreenRecordingCallback`
 *   (returning `SCREEN_RECORDING_STATE_NOT_VISIBLE = 0`) and `removeScreenRecordingCallback`.
 * - Optional: Strips `WindowManager.LayoutParams.FLAG_SECURE` if explicitly enabled.
 */
class ScreenCaptureHooker(
    private val config: ScreenCaptureConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    override fun onHook() {
        if (config.blockScreenshotCallback && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Activity::class.resolve().optional().apply {
                method {
                    name = "registerScreenCaptureCallback"
                }.hookAll {
                    intercept(null)
                }

                method {
                    name = "unregisterScreenCaptureCallback"
                }.hookAll {
                    intercept(null)
                }
            }
        }

        if (config.blockScreenRecordingCallback && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            // WindowManager is an interface; hook its concrete runtime implementation WindowManagerImpl
            val wmImplClass = "android.view.WindowManagerImpl".toClassOrNull()
            wmImplClass?.resolve()?.optional()?.apply {
                method {
                    name = "addScreenRecordingCallback"
                }.hookAll {
                    intercept(SCREEN_RECORDING_STATE_NOT_VISIBLE)
                }

                method {
                    name = "removeScreenRecordingCallback"
                }.hookAll {
                    intercept(null)
                }
            }
        }

        if (config.stripFlagSecure) {
            Window::class.resolve().optional().apply {
                firstMethodOrNull {
                    name = "setFlags"
                    parameters(Int::class, Int::class)
                }?.hook {
                    before {
                        val flags = firstArg().get<Int>() ?: return@before
                        if ((flags and WindowManager.LayoutParams.FLAG_SECURE) != 0) {
                            firstArg().set(flags and WindowManager.LayoutParams.FLAG_SECURE.inv())
                        }
                    }
                }

                firstMethodOrNull {
                    name = "addFlags"
                    parameters(Int::class)
                }?.hook {
                    before {
                        val flags = firstArg().get<Int>() ?: return@before
                        if ((flags and WindowManager.LayoutParams.FLAG_SECURE) != 0) {
                            firstArg().set(flags and WindowManager.LayoutParams.FLAG_SECURE.inv())
                        }
                    }
                }
            }
        }

        if (verbose) {
            YLog.debug(
                "ScreenCaptureHooker installed (screenshot=${config.blockScreenshotCallback}, recording=${config.blockScreenRecordingCallback}, stripSecure=${config.stripFlagSecure})"
            )
        }
    }

    companion object {
        private const val SCREEN_RECORDING_STATE_NOT_VISIBLE = 0
    }
}
