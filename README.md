# GlassWall

基于 **Kotlin + YukiHook 1.5.x (Xposed API 82 / LSPosed New XSharedPreferences) + KavaRef + Jetpack Compose** 的安卓精细化隐私防窃取与假数据伪装 LSPosed 模块（包名：`io.github.kiobyte.glasswall`）。

## 核心特性

1. **正常联网可用**：所有网络类 Hook 均内置保活兜底（如 VPN 隐藏时自动维持有效传输类型、只拦截主动网络篡改而不阻断只读网络监听），避免目标 App（首要目标：Claude `com.anthropic.claude`）误判离线或异常闪退。
2. **七大底层假数据伪装（适配 Android 14–16，抗 R8 混淆）**：
   - **WLAN / Wi-Fi 信息**：Hook `WifiInfo`（含 Android 14/15 Wi-Fi 7 MLO 字段与 `toString()` 清洗）、`WifiManager.getScanResults()` 及 `NetworkInfo.getExtraInfo()`。
   - **VPN 隐藏与变更阻断**：移除 `TRANSPORT_VPN`、强制补齐 `NET_CAPABILITY_NOT_VPN`、清洗 `LinkProperties`、过滤 `NetworkInterface`（含 Java 9+ Stream API `networkInterfaces()`），并阻断 `setWifiEnabled` / `bindProcessToNetwork` / `requestNetwork`。
   - **定位伪造（三层 R8 混淆免疫）**：覆盖 `LocationManager` + GNSS 回调 + `android.location.Location` 载体层（穿透 R8 混淆后的 GMS `FusedLocationProviderClient`），强制清除 `isMock` 标记，并提供真实微抖动与**系统时区逻辑自洽告警**。
   - **Play Install Referrer 伪造（Binder/IPC 层免疫 R8）**：在 `ContextImpl.bindService` 边界拦截 `BIND_GET_INSTALL_REFERRER_SERVICE` 并注入本地伪造 `IGetInstallReferrerService` Binder，返回与真实安装时间自洽的 Play 自然下载归因数据。
   - **截屏与录屏检测静默屏蔽**：吞掉 Android 14+ `Activity.registerScreenCaptureCallback` 与 Android 15+ `WindowManagerImpl.addScreenRecordingCallback`（按需支持剥离 `FLAG_SECURE`）。
   - **锁屏安全复杂性伪造**：联动伪造 `DevicePolicyManager.getPasswordComplexity()` 与 `KeyguardManager.isDeviceSecure()`。
   - **生物特征硬件探测伪造**：覆盖 `BiometricManager.canAuthenticate(...)`（保留纯 `DEVICE_CREDENTIAL` 一致性）、`FingerprintManager` 与 `ApplicationPackageManager.hasSystemFeature(...)`。
3. **分应用独立配置与极致隐身**：
   - 配置仅保存在模块私有目录并通过 LSPosed New XSharedPreferences 只读透传（**无 `/sdcard/` 残留**、**关闭 YukiHook DataChannel 零宿主广播**）。
   - 安装后**默认隐藏桌面图标**（通过 LSPosed 管理器模块页进入配置，设置内可随时切换显隐）。
   - 模块自身**不申请任何网络、存储、定位或应用列表权限**。
   - 内置**零权限离线自检探针**，便于在真机快速验收 7 项伪装效果。

## 构建与测试

需要 JDK 17+（推荐 JDK 21）和 Android SDK（API 37.2）：

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

产物位于：
- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`
- Release APK（R8 混淆与资源裁剪，约 2.5 MB）：`app/build/outputs/apk/release/app-release.apk`（未配置签名时为 `app-release-unsigned.apk`）

### GitHub Actions 自动构建与 Release 签名

仓库已配置 [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml)：
- 每次推送到 `main` 或发起 PR 会自动运行单元测试、校验 APK 内 `assets/xposed_init` 并上传构建产物。
- 如需自动签名正式版 Release APK，请在 GitHub 仓库 **Settings → Secrets and variables → Actions** 中添加以下 4 个 Secrets（未配置时自动降级输出未签名 Release APK，不会阻塞 CI）：
  - `KEYSTORE_BASE64`：将 `.jks` 密钥库文件做 `base64 -w 0` 编码后的内容
  - `KEYSTORE_PASSWORD`：密钥库密码
  - `KEY_ALIAS`：签名别名
  - `KEY_PASSWORD`：私钥密码
- 推送形如 `v0.1.0` 的 Tag 时将自动创建 GitHub Release 并附带 APK 附件。

## 配套隔离与加固清单

关于目标设备（如 iQOO Neo 7）上的 **KernelSU 白名单、Hide My Applist 隐藏模板、App Ops 权限封堵与放行清单**，请参阅 [docs/DEVICE_HARDENING_GUIDE.md](docs/DEVICE_HARDENING_GUIDE.md)。
