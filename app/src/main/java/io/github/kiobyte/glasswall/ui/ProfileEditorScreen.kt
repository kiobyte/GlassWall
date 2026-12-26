package io.github.kiobyte.glasswall.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.kiobyte.glasswall.config.AppSpoofProfile
import io.github.kiobyte.glasswall.config.BiometricSpoofMode
import io.github.kiobyte.glasswall.config.ConsistencyLevel
import io.github.kiobyte.glasswall.config.LocationPresets
import io.github.kiobyte.glasswall.config.LocationSpoofMode
import io.github.kiobyte.glasswall.config.LockComplexityLevel
import io.github.kiobyte.glasswall.config.ProfileCodec
import io.github.kiobyte.glasswall.config.ReferrerSpoofMode
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import io.github.kiobyte.glasswall.config.TimezonePresets
import io.github.kiobyte.glasswall.config.WifiSpoofMode
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileEditorScreen(
    initialProfile: AppSpoofProfile,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSave: (AppSpoofProfile) -> Unit,
    onResetDefault: () -> AppSpoofProfile
) {
    var profile by remember(initialProfile.packageName) { mutableStateOf(initialProfile) }
    var latText by remember(initialProfile.packageName) { mutableStateOf(initialProfile.location.latitude.toString()) }
    var lonText by remember(initialProfile.packageName) { mutableStateOf(initialProfile.location.longitude.toString()) }
    var altText by remember(initialProfile.packageName) { mutableStateOf(initialProfile.location.altitude.toString()) }

    val effectiveOffsetHours = remember(profile.timezone.enabled, profile.timezone.timeZoneId) {
        val tz = if (profile.timezone.enabled && SpoofSanitizers.isValidIanaTimeZone(profile.timezone.timeZoneId)) {
            TimeZone.getTimeZone(profile.timezone.timeZoneId)
        } else {
            TimeZone.getDefault()
        }
        tz.getOffset(System.currentTimeMillis()) / 3_600_000.0
    }
    val consistencyReport = remember(profile.location.longitude, effectiveOffsetHours) {
        SpoofSanitizers.checkTimezoneConsistency(profile.location.longitude, effectiveOffsetHours)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Column {
                        Text(profile.displayName.ifBlank { profile.packageName }, fontWeight = FontWeight.Bold)
                        Text(
                            profile.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val reset = onResetDefault()
                            profile = reset
                            latText = reset.location.latitude.toString()
                            lonText = reset.location.longitude.toString()
                            altText = reset.location.altitude.toString()
                        }
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = "恢复默认")
                    }
                    IconButton(onClick = { onSave(profile) }) {
                        Icon(Icons.Default.Save, contentDescription = "保存配置")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // App-level master switch
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("启用此应用的隐私隔离", fontWeight = FontWeight.SemiBold)
                            Text(
                                "关闭后不对该进程挂载任何 Hook",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = profile.enabled,
                            onCheckedChange = { profile = profile.copy(enabled = it) }
                        )
                    }
                }
            }

            // 1. Wi-Fi Spoofing
            item {
                ModuleSectionCard(
                    title = "1. WLAN / Wi-Fi 信息伪装",
                    subtitle = "拦截 WifiInfo (含 MLO/toString)、WifiManager 扫描列表及 NetworkInfo",
                    enabled = profile.wifi.enabled,
                    onToggle = { profile = profile.copy(wifi = profile.wifi.copy(enabled = it)) }
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = profile.wifi.mode == WifiSpoofMode.EMPTY,
                            onClick = {
                                profile = profile.copy(wifi = profile.wifi.copy(mode = WifiSpoofMode.EMPTY))
                            },
                            label = { Text("返回空值（推荐，与原厂一致）") }
                        )
                        FilterChip(
                            selected = profile.wifi.mode == WifiSpoofMode.SPOOF,
                            onClick = {
                                profile = profile.copy(wifi = profile.wifi.copy(mode = WifiSpoofMode.SPOOF))
                            },
                            label = { Text("自定义假名称") }
                        )
                    }

                    if (profile.wifi.mode == WifiSpoofMode.SPOOF) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = profile.wifi.fakeSsid,
                            onValueChange = {
                                profile = profile.copy(wifi = profile.wifi.copy(fakeSsid = it))
                            },
                            label = { Text("伪造 Wi-Fi 名称 (SSID)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val validMac = ProfileCodec.isValidMacAddress(profile.wifi.fakeBssid)
                        OutlinedTextField(
                            value = profile.wifi.fakeBssid,
                            onValueChange = {
                                profile = profile.copy(wifi = profile.wifi.copy(fakeBssid = it))
                            },
                            label = { Text("伪造路由器 MAC (BSSID)") },
                            singleLine = true,
                            isError = !validMac,
                            supportingText = {
                                Text(
                                    if (validMac) "实际返回：${SpoofSanitizers.formatAndroidBssid(profile.wifi)}"
                                    else "MAC 格式无效，生效时将回退为 02:00:00:00:00:00"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    SubToggleRow(
                        title = "隐藏周边 Wi-Fi 扫描与已存列表",
                        checked = profile.wifi.hideScanResults,
                        onCheckedChange = {
                            profile = profile.copy(wifi = profile.wifi.copy(hideScanResults = it))
                        }
                    )
                }
            }

            // 2. VPN Hiding & Network Mutation Blocking
            item {
                ModuleSectionCard(
                    title = "2. VPN 隐藏与网络状态变更阻断",
                    subtitle = "移除 TRANSPORT_VPN、补齐 NOT_VPN、过滤 tun0/ppp0 网卡并禁止篡改网络",
                    enabled = profile.vpn.enabled,
                    onToggle = { profile = profile.copy(vpn = profile.vpn.copy(enabled = it)) }
                ) {
                    SubToggleRow(
                        title = "伪装 NetworkCapabilities & NetworkInfo",
                        checked = profile.vpn.hideCapabilities,
                        onCheckedChange = {
                            profile = profile.copy(vpn = profile.vpn.copy(hideCapabilities = it))
                        }
                    )
                    SubToggleRow(
                        title = "过滤 tun0 / ppp0 / wg0 等虚拟网卡",
                        checked = profile.vpn.hideInterfaces,
                        onCheckedChange = {
                            profile = profile.copy(vpn = profile.vpn.copy(hideInterfaces = it))
                        }
                    )
                    SubToggleRow(
                        title = "清洗 LinkProperties & RouteInfo 网卡名",
                        checked = profile.vpn.hideLinkProperties,
                        onCheckedChange = {
                            profile = profile.copy(vpn = profile.vpn.copy(hideLinkProperties = it))
                        }
                    )
                    SubToggleRow(
                        title = "阻断更改网络连接状态（放行只读状态监听）",
                        checked = profile.vpn.blockStateMutations,
                        onCheckedChange = {
                            profile = profile.copy(vpn = profile.vpn.copy(blockStateMutations = it))
                        }
                    )
                    SubToggleRow(
                        title = "隐藏系统 HTTP 代理属性（仅 TUN 模式可按需开启）",
                        checked = profile.vpn.hideHttpProxy,
                        onCheckedChange = {
                            profile = profile.copy(vpn = profile.vpn.copy(hideHttpProxy = it))
                        }
                    )
                }
            }

            // 3. Location Spoofing
            item {
                ModuleSectionCard(
                    title = "3. 定位伪造（R8 混淆免疫）",
                    subtitle = "日常强烈推荐「返回空位置」+ 系统拒绝定位，防止假坐标与代理出口 IP 地区冲突",
                    enabled = profile.location.enabled,
                    onToggle = { profile = profile.copy(location = profile.location.copy(enabled = it)) }
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = profile.location.mode == LocationSpoofMode.EMPTY,
                            onClick = {
                                profile = profile.copy(location = profile.location.copy(mode = LocationSpoofMode.EMPTY))
                            },
                            label = { Text("返回空位置（推荐防风控）") }
                        )
                        FilterChip(
                            selected = profile.location.mode == LocationSpoofMode.SPOOF,
                            onClick = {
                                profile = profile.copy(location = profile.location.copy(mode = LocationSpoofMode.SPOOF))
                            },
                            label = { Text("喂假经纬度（须与代理 IP 同区）") }
                        )
                    }

                    if (profile.location.mode == LocationSpoofMode.SPOOF) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("常用地区预设", style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            LocationPresets.ALL.forEach { preset ->
                                FilterChip(
                                    selected = profile.location.presetId == preset.id,
                                    onClick = {
                                        profile = profile.copy(
                                            location = profile.location.copy(
                                                latitude = preset.latitude,
                                                longitude = preset.longitude,
                                                altitude = preset.altitude,
                                                presetId = preset.id
                                            )
                                        )
                                        latText = preset.latitude.toString()
                                        lonText = preset.longitude.toString()
                                        altText = preset.altitude.toString()
                                    },
                                    label = { Text(preset.labelZh) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = latText,
                                onValueChange = { raw ->
                                    latText = raw
                                    raw.toDoubleOrNull()?.let { v ->
                                        profile = profile.copy(
                                            location = profile.location.copy(
                                                latitude = v.coerceIn(-90.0, 90.0),
                                                presetId = "custom"
                                            )
                                        )
                                    }
                                },
                                label = { Text("纬度") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = lonText,
                                onValueChange = { raw ->
                                    lonText = raw
                                    raw.toDoubleOrNull()?.let { v ->
                                        profile = profile.copy(
                                            location = profile.location.copy(
                                                longitude = v.coerceIn(-180.0, 180.0),
                                                presetId = "custom"
                                            )
                                        )
                                    }
                                },
                                label = { Text("经度") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = altText,
                            onValueChange = { raw ->
                                altText = raw
                                raw.toDoubleOrNull()?.let { v ->
                                    profile = profile.copy(location = profile.location.copy(altitude = v))
                                }
                            },
                            label = { Text("海拔 (米)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        SubToggleRow(
                            title = "启用 ±3m 真实微抖动（防止静态死坐标特征）",
                            checked = profile.location.jitterEnabled,
                            onCheckedChange = {
                                profile = profile.copy(location = profile.location.copy(jitterEnabled = it))
                            }
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        val warnColor = when (consistencyReport.level) {
                            ConsistencyLevel.CONSISTENT -> MaterialTheme.colorScheme.secondaryContainer
                            ConsistencyLevel.MILD_DRIFT -> MaterialTheme.colorScheme.tertiaryContainer
                            ConsistencyLevel.CONFLICT -> MaterialTheme.colorScheme.errorContainer
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = warnColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (consistencyReport.level != ConsistencyLevel.CONSISTENT) {
                                    Icon(Icons.Default.Warning, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = consistencyReport.messageZh,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            // 4. Play Install Referrer
            item {
                ModuleSectionCard(
                    title = "4. Play Install Referrer 归因伪造",
                    subtitle = "在 Binder/AIDL 跨进程边界拦截，彻底免疫 R8 混淆与渠道追踪",
                    enabled = profile.referrer.enabled,
                    onToggle = { profile = profile.copy(referrer = profile.referrer.copy(enabled = it)) }
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = profile.referrer.mode == ReferrerSpoofMode.ORGANIC,
                            onClick = {
                                profile = profile.copy(referrer = profile.referrer.copy(mode = ReferrerSpoofMode.ORGANIC))
                            },
                            label = { Text("Play 自然下载") }
                        )
                        FilterChip(
                            selected = profile.referrer.mode == ReferrerSpoofMode.EMPTY,
                            onClick = {
                                profile = profile.copy(referrer = profile.referrer.copy(mode = ReferrerSpoofMode.EMPTY))
                            },
                            label = { Text("返回空值") }
                        )
                        FilterChip(
                            selected = profile.referrer.mode == ReferrerSpoofMode.CUSTOM,
                            onClick = {
                                profile = profile.copy(referrer = profile.referrer.copy(mode = ReferrerSpoofMode.CUSTOM))
                            },
                            label = { Text("自定义") }
                        )
                    }

                    if (profile.referrer.mode == ReferrerSpoofMode.CUSTOM) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = profile.referrer.customReferrer,
                            onValueChange = {
                                profile = profile.copy(referrer = profile.referrer.copy(customReferrer = it))
                            },
                            label = { Text("自定义 Referrer 字符串") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 5. Screenshot & Screen Recording Detection
            item {
                ModuleSectionCard(
                    title = "5. 无痕截屏与录屏检测屏蔽",
                    subtitle = "吞掉 Android 14+ 截屏回调与 Android 15+ 录屏监听回调",
                    enabled = profile.screenCapture.enabled,
                    onToggle = {
                        profile = profile.copy(screenCapture = profile.screenCapture.copy(enabled = it))
                    }
                ) {
                    SubToggleRow(
                        title = "拦截截屏检测回调 (Activity.registerScreenCaptureCallback)",
                        checked = profile.screenCapture.blockScreenshotCallback,
                        onCheckedChange = {
                            profile = profile.copy(
                                screenCapture = profile.screenCapture.copy(blockScreenshotCallback = it)
                            )
                        }
                    )
                    SubToggleRow(
                        title = "拦截录屏检测回调 (WindowManagerImpl API 35+)",
                        checked = profile.screenCapture.blockScreenRecordingCallback,
                        onCheckedChange = {
                            profile = profile.copy(
                                screenCapture = profile.screenCapture.copy(blockScreenRecordingCallback = it)
                            )
                        }
                    )
                    SubToggleRow(
                        title = "移除 FLAG_SECURE 禁止截屏标记（按需开启）",
                        checked = profile.screenCapture.stripFlagSecure,
                        onCheckedChange = {
                            profile = profile.copy(
                                screenCapture = profile.screenCapture.copy(stripFlagSecure = it)
                            )
                        }
                    )
                }
            }

            // 6. Screen Lock Complexity
            item {
                ModuleSectionCard(
                    title = "6. 锁屏安全复杂性伪造",
                    subtitle = "联动伪造 DevicePolicyManager 与 KeyguardManager，确保锁屏画像自洽",
                    enabled = profile.lockComplexity.enabled,
                    onToggle = {
                        profile = profile.copy(lockComplexity = profile.lockComplexity.copy(enabled = it))
                    }
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LockComplexityLevel.entries.forEach { level ->
                            FilterChip(
                                selected = profile.lockComplexity.level == level,
                                onClick = {
                                    profile = profile.copy(
                                        lockComplexity = profile.lockComplexity.copy(level = level)
                                    )
                                },
                                label = { Text(level.labelZh) }
                            )
                        }
                    }
                }
            }

            // 7. Biometric Hardware Spoofing
            item {
                ModuleSectionCard(
                    title = "7. 生物特征硬件探测伪造",
                    subtitle = "覆盖 BiometricManager、FingerprintManager 与系统特性检测",
                    enabled = profile.biometric.enabled,
                    onToggle = {
                        profile = profile.copy(biometric = profile.biometric.copy(enabled = it))
                    }
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BiometricSpoofMode.entries.forEach { mode ->
                            FilterChip(
                                selected = profile.biometric.mode == mode,
                                onClick = {
                                    profile = profile.copy(
                                        biometric = profile.biometric.copy(mode = mode)
                                    )
                                },
                                label = { Text(mode.labelZh) }
                            )
                        }
                    }
                }
            }

            // 8. Developer Options / USB Debugging Hiding
            item {
                ModuleSectionCard(
                    title = "8. 开发者选项与 USB 调试隐身",
                    subtitle = "向目标 App 隐藏 adb_enabled、无线调试、开发者模式、mock_location 及调试器状态",
                    enabled = profile.devOptions.enabled,
                    onToggle = {
                        profile = profile.copy(devOptions = profile.devOptions.copy(enabled = it))
                    }
                ) {
                    SubToggleRow(
                        title = "隐藏 USB 调试 / 无线调试 / 开发者选项 / mock_location",
                        checked = profile.devOptions.hideAdbAndDevSettings,
                        onCheckedChange = {
                            profile = profile.copy(
                                devOptions = profile.devOptions.copy(hideAdbAndDevSettings = it)
                            )
                        }
                    )
                    SubToggleRow(
                        title = "隐藏 Debug.isDebuggerConnected / waitingForDebugger",
                        checked = profile.devOptions.hideDebuggerFlags,
                        onCheckedChange = {
                            profile = profile.copy(
                                devOptions = profile.devOptions.copy(hideDebuggerFlags = it)
                            )
                        }
                    )
                }
            }

            // 9. Per-App IANA Timezone Alignment
            item {
                ModuleSectionCard(
                    title = "9. 分应用独立时区对齐（不改系统时钟）",
                    subtitle = "可选开启：仅将此 App 读到的时区对齐到代理出口国家/城市，不影响手机闹钟与 UTC 校验",
                    enabled = profile.timezone.enabled,
                    onToggle = {
                        profile = profile.copy(timezone = profile.timezone.copy(enabled = it))
                    }
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TimezonePresets.ALL.forEach { preset ->
                            FilterChip(
                                selected = profile.timezone.timeZoneId == preset.id,
                                onClick = {
                                    profile = profile.copy(
                                        timezone = profile.timezone.copy(timeZoneId = preset.id)
                                    )
                                },
                                label = { Text(preset.labelZh) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val validTz = SpoofSanitizers.isValidIanaTimeZone(profile.timezone.timeZoneId)
                    OutlinedTextField(
                        value = profile.timezone.timeZoneId,
                        onValueChange = {
                            profile = profile.copy(timezone = profile.timezone.copy(timeZoneId = it))
                        },
                        label = { Text("IANA 时区 ID（如 America/Los_Angeles）") },
                        singleLine = true,
                        isError = !validTz,
                        supportingText = {
                            Text(
                                if (validTz) "请务必选择与当前代理出口 IP 所在国家一致的时区"
                                else "无效的 IANA 时区 ID，保存时将回退为默认值"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ModuleSectionCard(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
            if (enabled) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                content()
            }
        }
    }
}

@Composable
private fun SubToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
