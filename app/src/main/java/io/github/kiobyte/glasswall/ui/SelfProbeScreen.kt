package io.github.kiobyte.glasswall.ui

import android.app.Activity
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.hardware.biometrics.BiometricManager
import android.location.Location
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kiobyte.glasswall.hook.InstallReferrerHooker
import java.net.NetworkInterface
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class ProbeResultItem(
    val title: String,
    val detail: String
)

/**
 * Zero-permission offline self-probe screen allowing users to verify all 7 Hook categories
 * directly on device without granting GlassWall any sensitive permissions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelfProbeScreen(
    activity: ComponentActivity,
    isModuleActive: Boolean,
    hasSelfProfile: Boolean,
    onBack: () -> Unit,
    onEnsureSelfProfile: () -> Unit
) {
    var results by remember { mutableStateOf<List<ProbeResultItem>>(emptyList()) }
    var running by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = { Text("7 项接口离线自检探针", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "使用说明（验收完毕后请取消自身作用域）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "1. 点击下方「配置自检模板」为 io.github.kiobyte.glasswall 生成假数据配置。\n" +
                                "2. 临时在 LSPosed 作用域中勾选 GlassWall 自身，强停重启本页面。\n" +
                                "3. 点击「执行 7 项实时探测」验证每一项接口返回值是否已变成假数据。\n" +
                                "4. 验收完成后，在 LSPosed 中取消勾选 GlassWall，仅保留目标 App（如 Claude）。",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onEnsureSelfProfile,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (hasSelfProfile) "编辑自检模板" else "添加自检模板")
                            }
                            Button(
                                enabled = !running,
                                onClick = {
                                    running = true
                                    thread(name = "GlassWall-Probe") {
                                        val probed = runAllProbes(activity)
                                        activity.runOnUiThread {
                                            results = probed
                                            running = false
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (running) "探测中..." else "执行探测")
                            }
                        }
                        if (!isModuleActive) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "提示：当前模块未激活，此时探测返回的是系统原始未伪装状态。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            items(results) { item ->
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

private fun runAllProbes(activity: ComponentActivity): List<ProbeResultItem> {
    val list = mutableListOf<ProbeResultItem>()

    // 1. Wi-Fi (WifiInfo object probe — requires zero permissions)
    list += ProbeResultItem(
        title = "1. WLAN / WifiInfo 探针",
        detail = runCatching {
            val ctor = WifiInfo::class.java.getDeclaredConstructor()
            ctor.isAccessible = true
            val info = ctor.newInstance()
            "SSID=${info.ssid}\nBSSID=${info.bssid}\nMAC=${info.macAddress}\nNetworkId=${info.networkId}"
        }.getOrElse { "探测异常: ${it.javaClass.simpleName}: ${it.message}" }
    )

    // 2. VPN / NetworkInterface / LinkProperties
    list += ProbeResultItem(
        title = "2. VPN 隐藏与网卡探针",
        detail = runCatching {
            val ifaces = Collections.list(NetworkInterface.getNetworkInterfaces())
                .map { it.name }
                .sorted()
            val lp = LinkProperties().apply { interfaceName = "tun0" }
            val caps = NetworkCapabilities()
            val hasVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            val notVpn = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            "LinkProperties(tun0) -> ${lp.interfaceName}\n" +
                "hasTransport(VPN)=$hasVpn, hasCapability(NOT_VPN)=$notVpn\n" +
                "NetworkInterfaces=${ifaces.joinToString(", ")}"
        }.getOrElse { "探测异常: ${it.javaClass.simpleName}: ${it.message}" }
    )

    // 3. Location object carrier (tests Layer 2 R8-immune hook)
    list += ProbeResultItem(
        title = "3. 定位载体探针 (Location)",
        detail = runCatching {
            val sample = Location("gps").apply {
                latitude = 1.2345
                longitude = 6.7890
                altitude = 999.0
                isMock = true
            }
            "lat=${sample.latitude}, lon=${sample.longitude}\n" +
                "alt=${sample.altitude}, acc=${sample.accuracy}m\n" +
                "isMock=${sample.isMock}"
        }.getOrElse { "探测异常: ${it.javaClass.simpleName}: ${it.message}" }
    )

    // 4. Play Install Referrer Binder IPC probe
    list += ProbeResultItem(
        title = "4. Play Install Referrer Binder 探针",
        detail = probeInstallReferrer(activity)
    )

    // 5. Screenshot / Screen Recording callback probe (API 34+ / 35+)
    list += ProbeResultItem(
        title = "5. 截屏 / 录屏检测回调探针",
        detail = buildString {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val cb = Activity.ScreenCaptureCallback { }
                val res = runCatching {
                    activity.registerScreenCaptureCallback(activity.mainExecutor, cb)
                    activity.unregisterScreenCaptureCallback(cb)
                    "已静默吞掉回调（无权限也不抛 SecurityException）"
                }.getOrElse {
                    "未被拦截（系统原样抛出 ${it.javaClass.simpleName}）"
                }
                append("Android 14+ 截屏回调: $res")
            } else {
                append("Android 14+ 截屏回调: 当前系统 API ${Build.VERSION.SDK_INT} < 34")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                val recRes = runCatching {
                    val consumer = java.util.function.Consumer<Int> { }
                    val state = activity.windowManager.addScreenRecordingCallback(activity.mainExecutor, consumer)
                    activity.windowManager.removeScreenRecordingCallback(consumer)
                    "返回值=$state (0=NOT_VISIBLE, 已拦截)"
                }.getOrElse {
                    "未被拦截（${it.javaClass.simpleName}）"
                }
                append("\nAndroid 15+ 录屏回调: $recRes")
            }
        }
    )

    // 6. Lock complexity & KeyguardManager probe
    list += ProbeResultItem(
        title = "6. 锁屏复杂性与 Keyguard 探针",
        detail = runCatching {
            val dpm = activity.getSystemService(DevicePolicyManager::class.java)
            val km = activity.getSystemService(KeyguardManager::class.java)
            val complexityStr = runCatching {
                "0x${dpm.passwordComplexity.toString(16)}"
            }.getOrElse { "抛出 ${it.javaClass.simpleName}（未拦截）" }
            "passwordComplexity=$complexityStr\n" +
                "isDeviceSecure=${km.isDeviceSecure}, isDeviceLocked=${km.isDeviceLocked}"
        }.getOrElse { "探测异常: ${it.javaClass.simpleName}: ${it.message}" }
    )

    // 7. BiometricManager probe
    list += ProbeResultItem(
        title = "7. 生物特征硬件探针",
        detail = runCatching {
            val bm = activity.getSystemService(BiometricManager::class.java)
            val strong = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            val weak = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            val hasFpFeature = activity.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_FINGERPRINT
            )
            "BIOMETRIC_STRONG=$strong (11=NONE_ENROLLED, 12=NO_HARDWARE)\n" +
                "BIOMETRIC_WEAK=$weak\n" +
                "FEATURE_FINGERPRINT=$hasFpFeature"
        }.getOrElse { "探测异常: ${it.javaClass.simpleName}: ${it.message}" }
    )

    return list
}

private fun probeInstallReferrer(context: Context): String {
    val latch = CountDownLatch(1)
    var output = "绑定超时或未拦截（未收到服务回调）"

    val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            try {
                if (service == null) {
                    output = "Binder 为空"
                    return
                }
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeInterfaceToken(InstallReferrerHooker.AIDL_DESCRIPTOR)
                    val req = Bundle().apply { putString("package_name", context.packageName) }
                    data.writeInt(1)
                    req.writeToParcel(data, 0)

                    service.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0)
                    reply.readException()
                    val bundle = if (reply.readInt() != 0) {
                        Bundle.CREATOR.createFromParcel(reply)
                    } else null

                    output = if (bundle != null) {
                        "referrer=${bundle.getString("install_referrer")}\n" +
                            "clickTs=${bundle.getLong("referrer_click_timestamp_seconds")}\n" +
                            "installTs=${bundle.getLong("install_begin_timestamp_seconds")}\n" +
                            "version=${bundle.getString("install_version")}\n" +
                            "instant=${bundle.getBoolean("google_play_instant")}"
                    } else {
                        "返回空 Bundle"
                    }
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            } catch (t: Throwable) {
                output = "IPC 调用异常: ${t.javaClass.simpleName}: ${t.message}"
            } finally {
                try {
                    context.unbindService(this)
                } catch (_: Throwable) {
                    // Ignore unbind errors during self-probe cleanup
                }
                latch.countDown()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) = Unit
    }

    return runCatching {
        val intent = Intent(InstallReferrerHooker.ACTION_BIND_INSTALL_REFERRER).apply {
            setPackage("com.android.vending")
        }
        val bound = context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
        if (!bound) {
            "bindService 返回 false（未拦截且无 Play 商店服务）"
        } else {
            latch.await(2, TimeUnit.SECONDS)
            output
        }
    }.getOrElse {
        "绑定异常: ${it.javaClass.simpleName}: ${it.message}"
    }
}
