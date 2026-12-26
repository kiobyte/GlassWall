package io.github.kiobyte.glasswall.hook

import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.BiometricConfig
import io.github.kiobyte.glasswall.config.BiometricSpoofMode

/**
 * Module 7: Biometric hardware & enrollment spoofing.
 *
 * Covers native [BiometricManager], legacy `FingerprintManager` (resolved dynamically for
 * SDK 37+ compatibility), and `ApplicationPackageManager.hasSystemFeature` (in NO_HARDWARE mode)
 * so even R8-obfuscated `androidx.biometric.BiometricManager` clients observe a consistent posture.
 */
class BiometricSpoofHooker(
    private val config: BiometricConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    override fun onHook() {
        val fakeCode = config.mode.biometricManagerResult
        val fakeHwDetected = config.mode.hardwareDetected

        BiometricManager::class.resolve().optional().apply {
            firstMethodOrNull {
                name = "canAuthenticate"
                emptyParameters()
            }?.hook {
                intercept(fakeCode)
            }

            firstMethodOrNull {
                name = "canAuthenticate"
                parameters(Int::class)
            }?.hook {
                intercept {
                    val authenticators = firstArg().get<Int>() ?: return@intercept callOriginal()
                    val asksBiometric = (authenticators and BIOMETRIC_BITS) != 0
                    val allowsDeviceCredential =
                        (authenticators and BiometricManager.Authenticators.DEVICE_CREDENTIAL) != 0
                    if (asksBiometric && !allowsDeviceCredential) {
                        fakeCode
                    } else {
                        // When DEVICE_CREDENTIAL fallback is accepted, stay consistent with lock-screen security
                        callOriginal()
                    }
                }
            }
        }

        // Resolve legacy FingerprintManager dynamically (removed from Android 37 compile stubs, still present on Android 12-16)
        "android.hardware.fingerprint.FingerprintManager".toClassOrNull()?.resolve()?.optional()?.apply {
            firstMethodOrNull {
                name = "isHardwareDetected"
                emptyParameters()
            }?.hook {
                intercept(fakeHwDetected)
            }

            firstMethodOrNull {
                name = "hasEnrolledFingerprints"
                emptyParameters()
            }?.hook {
                intercept(false)
            }
        }

        if (config.mode == BiometricSpoofMode.NO_HARDWARE) {
            val appPmClass = "android.app.ApplicationPackageManager".toClassOrNull()
            appPmClass?.resolve()?.optional()?.method {
                name = "hasSystemFeature"
            }?.hookAll {
                before {
                    val feature = firstArg().getOrNull<String>()
                    if (feature in BIOMETRIC_FEATURES) {
                        result = false
                    }
                }
            }
        }

        if (verbose) YLog.debug("BiometricSpoofHooker installed (mode=${config.mode.name})")
    }

    companion object {
        private const val BIOMETRIC_BITS =
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK

        private val BIOMETRIC_FEATURES = setOf(
            PackageManager.FEATURE_FINGERPRINT,
            PackageManager.FEATURE_FACE,
            PackageManager.FEATURE_IRIS
        )
    }
}
