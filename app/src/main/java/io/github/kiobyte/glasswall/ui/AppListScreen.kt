package io.github.kiobyte.glasswall.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.github.kiobyte.glasswall.config.AppSpoofProfile
import io.github.kiobyte.glasswall.config.DefaultProfiles
import io.github.kiobyte.glasswall.config.ProfileCodec

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppListScreen(
    snackbarHostState: SnackbarHostState,
    isModuleActive: Boolean,
    executorSummary: String,
    sharedPrefsAvailable: Boolean,
    moduleEnabled: Boolean,
    launcherIconVisible: Boolean,
    verboseLog: Boolean,
    profiles: List<AppSpoofProfile>,
    onToggleModuleEnabled: (Boolean) -> Unit,
    onToggleLauncherIcon: (Boolean) -> Unit,
    onToggleVerboseLog: (Boolean) -> Unit,
    onSelectProfile: (String) -> Unit,
    onAddPackage: (packageName: String, displayName: String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onOpenSelfProbe: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("GlassWall", fontWeight = FontWeight.Bold)
                        Text(
                            "精细化隐私隔离与假数据伪装",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSelfProbe) {
                        Icon(
                            imageVector = Icons.Default.BugReport,
                            contentDescription = "离线自检探针"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "添加目标应用")
            }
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
            item {
                StatusBannerCard(
                    isModuleActive = isModuleActive,
                    executorSummary = executorSummary,
                    sharedPrefsAvailable = sharedPrefsAvailable
                )
            }

            item {
                GlobalControlsCard(
                    moduleEnabled = moduleEnabled,
                    launcherIconVisible = launcherIconVisible,
                    verboseLog = verboseLog,
                    onToggleModuleEnabled = onToggleModuleEnabled,
                    onToggleLauncherIcon = onToggleLauncherIcon,
                    onToggleVerboseLog = onToggleVerboseLog,
                    onOpenSelfProbe = onOpenSelfProbe
                )
            }

            item {
                Text(
                    text = "受保护应用 (${profiles.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(profiles, key = { it.packageName }) { profile ->
                AppProfileCard(
                    profile = profile,
                    canDelete = profile.packageName != DefaultProfiles.CLAUDE_PACKAGE,
                    onClick = { onSelectProfile(profile.packageName) },
                    onDelete = { onDeleteProfile(profile.packageName) }
                )
            }

            item {
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }

    if (showAddDialog) {
        AddPackageDialog(
            existingPackages = profiles.map { it.packageName }.toSet(),
            onDismiss = { showAddDialog = false },
            onConfirm = { pkg, label ->
                showAddDialog = false
                onAddPackage(pkg, label)
            }
        )
    }
}

@Composable
private fun StatusBannerCard(
    isModuleActive: Boolean,
    executorSummary: String,
    sharedPrefsAvailable: Boolean
) {
    val containerColor = if (isModuleActive && sharedPrefsAvailable) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (isModuleActive && sharedPrefsAvailable) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isModuleActive) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = contentColor
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isModuleActive) "模块已激活 · $executorSummary" else "模块尚未激活",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        !isModuleActive ->
                            "请在 LSPosed 管理器中启用 GlassWall，并仅勾选目标应用（严禁勾选系统框架）。"
                        !sharedPrefsAvailable ->
                            "New XSharedPreferences 暂未就绪，当前修改已保存在私有备份，重启模块或重新启用后自动同步。"
                        else ->
                            "私有配置已通过 LSPosed 只读透传（零公共存储残留，零宿主广播通道）。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor
                )
            }
        }
    }
}

@Composable
private fun GlobalControlsCard(
    moduleEnabled: Boolean,
    launcherIconVisible: Boolean,
    verboseLog: Boolean,
    onToggleModuleEnabled: (Boolean) -> Unit,
    onToggleLauncherIcon: (Boolean) -> Unit,
    onToggleVerboseLog: (Boolean) -> Unit,
    onOpenSelfProbe: () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            SettingSwitchRow(
                title = "模块总开关",
                subtitle = "关闭后所有目标 App 均不挂载任何 Hook",
                checked = moduleEnabled,
                onCheckedChange = onToggleModuleEnabled
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SettingSwitchRow(
                title = "显示桌面图标",
                subtitle = "默认关闭以保持隐身；关闭时请从 LSPosed 模块页进入设置",
                checked = launcherIconVisible,
                onCheckedChange = onToggleLauncherIcon
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SettingSwitchRow(
                title = "宿主详细调试日志",
                subtitle = "默认关闭，防止宿主 Logcat 出现模块特征日志",
                checked = verboseLog,
                onCheckedChange = onToggleVerboseLog
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onOpenSelfProbe,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.BugReport, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("打开订阅前环境体检与 9 项探针")
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AppProfileCard(
    profile: AppSpoofProfile,
    canDelete: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val activeCount = listOf(
        profile.wifi.enabled,
        profile.vpn.enabled,
        profile.location.enabled,
        profile.referrer.enabled,
        profile.screenCapture.enabled,
        profile.lockComplexity.enabled,
        profile.biometric.enabled,
        profile.devOptions.enabled,
        profile.timezone.enabled
    ).count { it }

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = if (profile.enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                }
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.displayName.ifBlank { DefaultProfiles.defaultDisplayName(profile.packageName) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = profile.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (profile.enabled) {
                        "已启用 · $activeCount/9 项防护生效"
                    } else {
                        "已暂停隔离"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (profile.enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                )
            }
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "删除配置",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun AddPackageDialog(
    existingPackages: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (packageName: String, displayName: String) -> Unit
) {
    var packageName by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加目标应用配置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "输入要隔离的目标 App 包名（例如 com.example.app）。为保持极致隐蔽，模块不申请读取已安装应用列表权限。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = {
                        packageName = it
                        errorText = null
                    },
                    label = { Text("包名 (Package Name)") },
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } }
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("备注名称（可选）") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = packageName.trim()
                    when {
                        !ProfileCodec.isValidPackageName(trimmed) ->
                            errorText = "请输入合法的安卓包名（至少两段，如 com.anthropic.claude）"
                        trimmed in DefaultProfiles.FORBIDDEN_PACKAGES ->
                            errorText = "严禁将系统框架或核心服务加入 Hook 目标"
                        trimmed in existingPackages ->
                            errorText = "该包名已存在配置列表中"
                        else -> onConfirm(trimmed, displayName.trim())
                    }
                }
            ) {
                Text("添加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
