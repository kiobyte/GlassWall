package io.github.kiobyte.glasswall.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.highcapable.yukihookapi.YukiHook
import io.github.kiobyte.glasswall.config.AppSpoofProfile
import io.github.kiobyte.glasswall.config.DefaultProfiles
import io.github.kiobyte.glasswall.storage.LauncherIconController
import io.github.kiobyte.glasswall.storage.ModulePrefsRepository
import io.github.kiobyte.glasswall.ui.theme.GlassWallTheme
import kotlinx.coroutines.launch

private sealed interface ScreenRoute {
    data object Home : ScreenRoute
    data class EditProfile(val packageName: String) : ScreenRoute
    data object SelfProbe : ScreenRoute
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = ModulePrefsRepository(applicationContext).apply {
            ensureInitialized()
        }

        setContent {
            GlassWallTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    GlassWallAppRoot(
                        activity = this,
                        repository = repository
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassWallAppRoot(
    activity: ComponentActivity,
    repository: ModulePrefsRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var route by remember { mutableStateOf<ScreenRoute>(ScreenRoute.Home) }
    var moduleEnabled by remember { mutableStateOf(repository.isModuleEnabled()) }
    var verboseLog by remember { mutableStateOf(repository.isVerboseLogEnabled()) }
    var launcherVisible by remember { mutableStateOf(LauncherIconController.isIconVisible(context)) }
    var profiles by remember { mutableStateOf(repository.getAllProfiles()) }

    val isModuleActive = remember { YukiHook.Status.isModuleActive }
    val executorSummary = remember {
        if (isModuleActive) {
            "${YukiHook.Status.Executor.name} (API ${YukiHook.Status.Executor.apiVersion})"
        } else {
            "未激活"
        }
    }
    val sharedPrefsAvailable = remember { repository.isSharedStorageAvailable }

    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun reloadProfiles() {
        profiles = repository.getAllProfiles()
    }

    BackHandler(enabled = route != ScreenRoute.Home) {
        route = ScreenRoute.Home
    }

    when (val current = route) {
        ScreenRoute.Home -> {
            AppListScreen(
                snackbarHostState = snackbarHostState,
                isModuleActive = isModuleActive,
                executorSummary = executorSummary,
                sharedPrefsAvailable = sharedPrefsAvailable,
                moduleEnabled = moduleEnabled,
                launcherIconVisible = launcherVisible,
                verboseLog = verboseLog,
                profiles = profiles,
                onToggleModuleEnabled = { enabled ->
                    moduleEnabled = enabled
                    repository.setModuleEnabled(enabled)
                    showMessage(if (enabled) "模块总开关已开启，重启目标 App 后生效" else "模块总开关已关闭")
                },
                onToggleLauncherIcon = { visible ->
                    LauncherIconController.setIconVisible(context, visible)
                    launcherVisible = visible
                    showMessage(
                        if (visible) "已显示桌面图标" else "已隐藏桌面图标（下次请从 LSPosed 模块页进入）"
                    )
                },
                onToggleVerboseLog = { enabled ->
                    verboseLog = enabled
                    repository.setVerboseLogEnabled(enabled)
                    showMessage(if (enabled) "已开启详细调试日志" else "已关闭调试日志（隐身模式）")
                },
                onSelectProfile = { pkg ->
                    route = ScreenRoute.EditProfile(pkg)
                },
                onAddPackage = { pkg, displayName ->
                    val newProfile = DefaultProfiles.defaultFor(
                        packageName = pkg,
                        displayName = displayName.ifBlank { DefaultProfiles.defaultDisplayName(pkg) }
                    )
                    repository.saveProfile(newProfile)
                    reloadProfiles()
                    showMessage("已添加 $pkg，别忘了在 LSPosed 作用域中勾选该应用")
                    route = ScreenRoute.EditProfile(pkg)
                },
                onDeleteProfile = { pkg ->
                    repository.deleteProfile(pkg)
                    reloadProfiles()
                    showMessage("已移除 $pkg 配置")
                },
                onOpenSelfProbe = {
                    route = ScreenRoute.SelfProbe
                }
            )
        }

        is ScreenRoute.EditProfile -> {
            val initial: AppSpoofProfile = remember(current.packageName) {
                repository.getProfile(current.packageName)
            }
            ProfileEditorScreen(
                initialProfile = initial,
                snackbarHostState = snackbarHostState,
                onBack = { route = ScreenRoute.Home },
                onSave = { updated ->
                    repository.saveProfile(updated)
                    reloadProfiles()
                    showMessage("已保存 ${updated.packageName} 配置，请强停目标 App 后重启生效")
                },
                onResetDefault = {
                    val reset = DefaultProfiles.defaultFor(current.packageName)
                    repository.saveProfile(reset)
                    reloadProfiles()
                    showMessage("已恢复默认模板（已自动对齐当前系统时区）")
                    reset
                }
            )
        }

        ScreenRoute.SelfProbe -> {
            SelfProbeScreen(
                activity = activity,
                isModuleActive = isModuleActive,
                hasSelfProfile = profiles.any { it.packageName == DefaultProfiles.SELF_PACKAGE },
                onBack = { route = ScreenRoute.Home },
                onEnsureSelfProfile = {
                    if (profiles.none { it.packageName == DefaultProfiles.SELF_PACKAGE }) {
                        repository.saveProfile(DefaultProfiles.defaultFor(DefaultProfiles.SELF_PACKAGE))
                        reloadProfiles()
                    }
                    route = ScreenRoute.EditProfile(DefaultProfiles.SELF_PACKAGE)
                }
            )
        }
    }
}
