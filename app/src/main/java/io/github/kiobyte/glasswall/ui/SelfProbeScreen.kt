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
import android.os.Debug
import android.os.IBinder
import android.os.Parcel
import android.provider.Settings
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import io.github.kiobyte.glasswall.hook.InstallReferrerHooker
import io.github.kiobyte.glasswall.storage.LauncherIconController
import java.net.NetworkInterface
import java.time.ZoneId
import java.util.Collections
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

enum class CheckSeverity { OK, WARN, RISK }

data class PreFlightItem(
    val title: String,
    val detail: String,
    val severity: CheckSeverity
)

data class ProbeResultItem(
    val title: String,
    val detail: String
)

/**
 * Zero-permission Pre-Flight Environment Audit + 9-Module Offline Hook Self-Probe screen.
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
    var preFlight by remember { mutableStateOf(runPreFlightAudit(activity, isModuleActive)) }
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
                title = { Text("订阅前体检与 9 项探针", fontWeight = FontWeight.Bold) }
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
                Text(
                    text = "一、订阅前本机环境体检（无需勾选自身）",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            items(preFlight) { check ->
                PreFlightCheckCard(check)
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "二、9 项 Hook 实时伪装探针",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "使用说明（验收完毕务必取消自身作用域）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "1. 点击「添加/编辑自检模板」为 io.github.kiobyte.glasswall 启用假数据。\n" +
                                "2. 临时在 Vector/LSPosed 作用域中勾选 GlassWall 自身，强停重启本页面。\n" +
                                "3. 点击「执行 9 项探测」验证每一项返回值是否已生效。\n" +
                                "4. 验收完成后，在 Vector/LSPosed 取消勾选 GlassWall，仅保留 Claude。",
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
                                        val pf = runPreFlightAudit(activity, isModuleActive)
                                        val probed = runAllProbes(activity)
                                        activity.runOnUiThread {
                                            preFlight = pf
                                            results = probed
                                            running = false
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (running) "探测中..." else "刷新体检 & 探测")
                            }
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

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun PreFlightCheckCard(item: PreFlightItem) {
    val container = when (item.severity) {
        CheckSeverity.OK -> MaterialTheme.colorScheme.primaryContainer
        CheckSeverity.WARN -> MaterialTheme.colorScheme.tertiaryContainer
        CheckSeverity.RISK -> MaterialTheme.colorScheme.errorContainer
    }
    val content = when (item.severity) {
        CheckSeverity.OK -> MaterialTheme.colorScheme.onPrimaryContainer
        CheckSeverity.WARN -> MaterialTheme.colorScheme.onTertiaryContainer
        CheckSeverity.RISK -> MaterialTheme.colorScheme.onErrorContainer
    }
    val icon = when (item.severity) {
        CheckSeverity.OK -> Icons.Default.CheckCircle
        CheckSeverity.WARN -> Icons.Default.Warning
        CheckSeverity.RISK -> Icons.Default.ErrorOutline
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = content)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = content
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = content
                )
            }
        }
    }
}

private fun runPreFlightAudit(context: Context, isModuleActive: Boolean): List<PreFlightItem> {
    val items = mutableListOf<PreFlightItem>()

    // 1. Module activation & stealth icon check
    val iconVisible = LauncherIconController.isIconVisible(context)
    items += if (!isModuleActive) {
        PreFlightItem(
            title = "LSPosed / Vector 模块未激活",
            detail = "请先在 Vector/LSPosed 中启用 GlassWall 并仅勾选 com.anthropic.claude（严禁勾选 Play 商店/GMS/系统框架）。",
            severity = CheckSeverity.RISK
        )
    } else if (iconVisible) {
        PreFlightItem(
            title = "模块已激活（桌面图标当前可见）",
            detail = "建议在首页关闭「显示桌面图标」并确认 HMA-OSS 已对 Claude 和 Play 商店隐藏本模块包名。",
            severity = CheckSeverity.WARN
        )
    } else {
        PreFlightItem(
            title = "模块已激活且桌面图标已隐身",
            detail = "仅通过 Vector/LSPosed 入口管理，无公共存储残留、零网络与敏感权限。",
            severity = CheckSeverity.OK
        )
    }

    // 2. USB Debugging / Developer Options check
    val adbEnabled = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0)
    }.getOrDefault(0)
    val adbWifi = runCatching {
        Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0)
    }.getOrDefault(0)
    val devEnabled = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)
    }.getOrDefault(0)

    items += if (adbEnabled != 0 || adbWifi != 0) {
        PreFlightItem(
            title = "检测到本机 USB / 无线调试开启 (adb=$adbEnabled, wifiAdb=$adbWifi)",
            detail = "模块 8 已在 Claude 进程内自动伪装为 0；但为防 Play 商店或 Native 层探测，充值订阅前建议在系统开发者选项中关闭 USB/无线调试。",
            severity = CheckSeverity.WARN
        )
    } else if (devEnabled != 0) {
        PreFlightItem(
            title = "开发者选项已开（USB 调试已关）",
            detail = "模块 8 已自动向 Claude 隐藏 development_settings_enabled，风险较低。",
            severity = CheckSeverity.OK
        )
    } else {
        PreFlightItem(
            title = "USB 调试与开发者选项均已关闭",
            detail = "设备调试状态干净，不会触发调试环境扣分。",
            severity = CheckSeverity.OK
        )
    }

    // 3. System HTTP Proxy exposure check
    val sysProxyHost = System.getProperty("http.proxyHost").orEmpty().ifBlank {
        System.getProperty("https.proxyHost").orEmpty()
    }
    val globalHttpProxy = runCatching {
        Settings.Global.getString(context.contentResolver, "http_proxy").orEmpty()
    }.getOrDefault("")
    val exposedProxy = sysProxyHost.ifBlank { globalHttpProxy }

    items += if (exposedProxy.isNotBlank() && exposedProxy != ":0") {
        PreFlightItem(
            title = "检测到系统 HTTP 代理暴露 ($exposedProxy)",
            detail = "强烈建议代理软件切换为「纯 TUN 模式」并关闭系统 HTTP 代理开关，避免被应用直接读取到代理地址。",
            severity = CheckSeverity.RISK
        )
    } else {
        PreFlightItem(
            title = "无系统 HTTP 代理暴露",
            detail = "未检测到系统级 http_proxy 属性，适合配合纯 TUN 模式 + GlassWall VPN 隐藏使用。",
            severity = CheckSeverity.OK
        )
    }

    // 4. VPN interface visibility check
    val vpnIfaces = runCatching {
        Collections.list(NetworkInterface.getNetworkInterfaces())
            .map { it.name }
            .filter { SpoofSanitizers.isVpnInterfaceName(it) }
    }.getOrDefault(emptyList())

    items += if (vpnIfaces.isNotEmpty()) {
        PreFlightItem(
            title = "本机存在活跃虚拟网卡 (${vpnIfaces.joinToString(", ")})",
            detail = "Claude 进程内会由 GlassWall 模块 2 自动过滤这些虚拟网卡；请确保出口 IP 为单一支持地区的纯净固定节点，付款中途绝不切换国家。",
            severity = CheckSeverity.OK
        )
    } else {
        PreFlightItem(
            title = "未检测到活跃 VPN 虚拟网卡",
            detail = "若你尚未开启代理，请先开启纯 TUN 模式纯净节点后再打开 Claude；若已勾选 GlassWall 自身作用域，这说明模块 2 过滤已生效。",
            severity = CheckSeverity.WARN
        )
    }

    // 5. System TimeZone & Locale portrait check
    val tzId = TimeZone.getDefault().id
    val localeTag = Locale.getDefault().toLanguageTag()
    val isCnPortrait = tzId.equals("Asia/Shanghai", ignoreCase = true) ||
        tzId.equals("Asia/Chongqing", ignoreCase = true) ||
        localeTag.startsWith("zh-CN", ignoreCase = true)

    items += if (isCnPortrait) {
        PreFlightItem(
            title = "系统画像为国内时区/语言 ($tzId / $localeTag)",
            detail = "可在 Claude 配置中开启「模块 9 · 分应用时区对齐」将其对齐到你的代理出口地区（不改系统时钟），并保持定位为「返回空位置」+ 系统拒绝定位权限。",
            severity = CheckSeverity.WARN
        )
    } else {
        PreFlightItem(
            title = "当前进程时区与语言 ($tzId / $localeTag)",
            detail = "请确认该时区与你的代理出口 IP 所在国家一致，且定位保持「返回空位置」或同区坐标。",
            severity = CheckSeverity.OK
        )
    }

    return items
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
                extras = Bundle().apply { putString("noGPSLocation", "leaked") }
            }
            "lat=${sample.latitude}, lon=${sample.longitude}\n" +
                "alt=${sample.altitude}, acc=${sample.accuracy}m\n" +
                "isMock=${sample.isMock}, hasNoGpsExtra=${sample.extras?.containsKey("noGPSLocation") == true}"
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
            val withCred = bm.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            val hasFpFeature = activity.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_FINGERPRINT
            )
            "BIOMETRIC_STRONG=$strong (11=NONE_ENROLLED, 12=NO_HARDWARE)\n" +
                "BIOMETRIC_WEAK|DEVICE_CREDENTIAL=$withCred\n" +
                "FEATURE_FINGERPRINT=$hasFpFeature"
        }.getOrElse { "探测异常: ${it.javaClass.simpleName}: ${it.message}" }
    )

    // 8. Developer options / ADB / Debugger probe
    list += ProbeResultItem(
        title = "8. 开发者选项 / USB 调试隐身探针",
        detail = runCatching {
            val cr = activity.contentResolver
            val adb = Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, -1)
            val dev = Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, -1)
            val dbg = Debug.isDebuggerConnected()
            "adb_enabled=$adb, development_settings_enabled=$dev\nisDebuggerConnected=$dbg"
        }.getOrElse { "探测异常: ${it.javaClass.simpleName}: ${it.message}" }
    )

    // 9. Per-app Timezone alignment probe
    list += ProbeResultItem(
        title = "9. 分应用时区对齐探针",
        detail = runCatching {
            "TimeZone.getDefault()=${TimeZone.getDefault().id}\n" +
                "ZoneId.systemDefault()=${ZoneId.systemDefault().id}"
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
