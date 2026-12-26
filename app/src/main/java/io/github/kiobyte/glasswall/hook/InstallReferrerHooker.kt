package io.github.kiobyte.glasswall.hook

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Parcelable
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.highcapable.yukihookapi.extension.kavaref.hookAll
import com.highcapable.yukihookapi.extension.kavaref.toClassOrNull
import com.highcapable.yukihookapi.hook.entity.YukiBaseHooker
import com.highcapable.yukihookapi.hook.log.YLog
import io.github.kiobyte.glasswall.config.ReferrerConfig
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executor

/**
 * Module 4: Play Install Referrer spoofing at the Binder/IPC boundary (100% R8-immune).
 *
 * Commercial APKs obfuscate `com.android.installreferrer.api.InstallReferrerClient`,
 * but the Play Store service bind action, AIDL descriptor, and response Bundle keys
 * are fixed cross-process contracts that cannot be obfuscated.
 */
class InstallReferrerHooker(
    private val config: ReferrerConfig,
    private val verbose: Boolean
) : YukiBaseHooker() {

    private val syntheticConnections = Collections.newSetFromMap(
        WeakHashMap<ServiceConnection, Boolean>()
    )

    override fun onHook() {
        val spoofedReferrer = SpoofSanitizers.resolveInstallReferrer(config)

        hookContextImplBindService(spoofedReferrer)
        hookReferrerDetailsIfUnobfuscated(spoofedReferrer)

        if (verbose) YLog.debug("InstallReferrerHooker installed (referrer='$spoofedReferrer')")
    }

    private fun hookContextImplBindService(spoofedReferrer: String) {
        val contextImplClass = "android.app.ContextImpl".toClassOrNull() ?: return

        contextImplClass.resolve().optional().apply {
            method {
                name = "bindService"
            }.hookAll {
                before {
                    val intent = args.firstOrNull { it is Intent } as? Intent ?: return@before
                    if (intent.action != ACTION_BIND_INSTALL_REFERRER) return@before

                    val conn = args.firstOrNull { it is ServiceConnection } as? ServiceConnection
                        ?: return@before
                    val executor = args.firstOrNull { it is Executor } as? Executor
                    val ctx = instanceOrNull<Context>()

                    synchronized(syntheticConnections) {
                        syntheticConnections.add(conn)
                    }

                    val fakeBinder = FakeInstallReferrerBinder(
                        hostContext = ctx,
                        fallbackPackageName = packageName,
                        referrerUrl = spoofedReferrer
                    )
                    val component = ComponentName(PLAY_STORE_PACKAGE, PLAY_REFERRER_SERVICE_CLASS)

                    val deliver = Runnable {
                        try {
                            conn.onServiceConnected(component, fakeBinder)
                        } catch (_: Throwable) {
                            // Ignore host callback exceptions
                        }
                    }
                    if (executor != null) {
                        executor.execute(deliver)
                    } else {
                        Handler(Looper.getMainLooper()).post(deliver)
                    }

                    // Short-circuit real Play Store service binding and return bound=true
                    result = true
                }
            }

            // Swallow unbindService for our synthetic connections to avoid "Service not registered" crashes
            firstMethodOrNull {
                name = "unbindService"
                parameters(ServiceConnection::class)
            }?.hook {
                before {
                    val conn = firstArg().getOrNull<ServiceConnection>() ?: return@before
                    val wasSynthetic = synchronized(syntheticConnections) {
                        syntheticConnections.remove(conn)
                    }
                    if (wasSynthetic) {
                        result = null
                    }
                }
            }
        }
    }

    private fun hookReferrerDetailsIfUnobfuscated(spoofedReferrer: String) {
        val detailsClass = "com.android.installreferrer.api.ReferrerDetails".toClassOrNull() ?: return
        detailsClass.resolve().optional().apply {
            firstMethodOrNull {
                name = "getInstallReferrer"
                emptyParameters()
            }?.hook {
                intercept(spoofedReferrer)
            }

            listOf(
                "getReferrerClickTimestampSeconds",
                "getReferrerClickTimestampServerSeconds"
            ).forEach { methodName ->
                firstMethodOrNull {
                    name = methodName
                    emptyParameters()
                }?.hook {
                    intercept(0L)
                }
            }

            firstMethodOrNull {
                name = "getGooglePlayInstantParam"
                emptyParameters()
            }?.hook {
                intercept(false)
            }
        }
    }

    /**
     * Local synthetic Binder implementing Google Play's `IGetInstallReferrerService` AIDL protocol.
     * Deliberately omits `attachInterface(...)` so `Stub.asInterface` always routes through `Proxy -> onTransact`,
     * regardless of what R8 renamed the client-side AIDL interface to.
     */
    private class FakeInstallReferrerBinder(
        private val hostContext: Context?,
        private val fallbackPackageName: String,
        private val referrerUrl: String
    ) : Binder() {

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == IBinder.INTERFACE_TRANSACTION) {
                reply?.writeString(AIDL_DESCRIPTOR)
                return true
            }
            if (code == IBinder.FIRST_CALL_TRANSACTION) {
                data.enforceInterface(AIDL_DESCRIPTOR)
                val requestBundle = if (data.readInt() != 0) {
                    Bundle.CREATOR.createFromParcel(data)
                } else {
                    null
                }
                val targetPkg = requestBundle?.getString("package_name")
                    ?.takeIf { it.isNotBlank() }
                    ?: fallbackPackageName

                val response = buildReferrerBundle(hostContext, targetPkg, referrerUrl)
                reply?.let { out ->
                    out.writeNoException()
                    out.writeInt(1)
                    response.writeToParcel(out, Parcelable.PARCELABLE_WRITE_RETURN_VALUE)
                }
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    companion object {
        const val ACTION_BIND_INSTALL_REFERRER =
            "com.google.android.finsky.BIND_GET_INSTALL_REFERRER_SERVICE"
        const val AIDL_DESCRIPTOR =
            "com.google.android.finsky.externalreferrer.IGetInstallReferrerService"
        private const val PLAY_STORE_PACKAGE = "com.android.vending"
        private const val PLAY_REFERRER_SERVICE_CLASS =
            "com.google.android.finsky.externalreferrer.GetInstallReferrerService"

        internal fun buildReferrerBundle(
            context: Context?,
            targetPackage: String,
            referrerUrl: String
        ): Bundle {
            var firstInstallSec = System.currentTimeMillis() / 1000L - 86_400L
            var versionName = "1.0.0"

            if (context != null) {
                try {
                    val pkgInfo = context.packageManager.getPackageInfo(targetPackage, 0)
                    if (pkgInfo.firstInstallTime > 0L) {
                        firstInstallSec = pkgInfo.firstInstallTime / 1000L
                    }
                    pkgInfo.versionName?.takeIf { it.isNotBlank() }?.let { versionName = it }
                } catch (_: Throwable) {
                    // Fall back to default install timestamp and version
                }
            }

            return Bundle().apply {
                putString("install_referrer", referrerUrl)
                putLong("referrer_click_timestamp_seconds", 0L)
                putLong("install_begin_timestamp_seconds", firstInstallSec)
                putLong("referrer_click_timestamp_server_seconds", 0L)
                putLong("install_begin_timestamp_server_seconds", firstInstallSec)
                putString("install_version", versionName)
                putBoolean("google_play_instant", false)
            }
        }
    }
}
