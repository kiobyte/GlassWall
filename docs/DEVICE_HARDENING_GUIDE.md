# GlassWall 配套设备隔离与加固清单（以 Claude 为例）

本文档对应需求文档第 3.2、3.3 与第 4 节，用于在设备已就绪 **KernelSU + Zygisk Next + LSPosed + Hide My Applist (HMA) + App Ops** 的前提下，配合 **GlassWall** 模块完成全链路隐私隔离与验收。

> **目标应用包名**：`com.anthropic.claude`  
> **本模块包名**：`io.github.kiobyte.glasswall`

---

## 1. KernelSU 与 Root 隐身配置

1. **严禁授权**：在 KernelSU 管理器 → 超级用户列表中，确保 `com.anthropic.claude` **绝对未授予 Root 权限**。
2. **默认卸载模块（Umount Modules）**：确保 KernelSU 对未授权应用启用默认 `umount` 策略，防止目标应用探测到模块挂载痕迹。
3. **Zygisk Next 隐身**：确保目标应用处于非 Root 隐身状态，避免向目标进程暴露任何管理器句柄或注入痕迹。

---

## 2. Hide My Applist (HMA) 隐藏模板

1. 在 HMA 中新建黑名单模板（例如命名为 `Strict-Privacy-Blacklist`），将以下敏感包名加入黑名单：
   - KernelSU 管理器（如 `me.weishu.kernelsu` / 实际安装的分支包名）
   - LSPosed 管理器（若使用独立壳包名）
   - Hide My Applist 自身
   - App Ops（如 `rikka.appops`）
   - GlassWall 模块本身：`io.github.kiobyte.glasswall`
   - 其他 Root/抓包/调试工具（如 Termux、MT 管理器、Shizuku 等）
2. 将该黑名单模板应用到 **`com.anthropic.claude`**，并勾选：
   - 拦截 `PackageManager` 列表与单个包查询
   - 拦截 Intent 查询（`queryIntentActivities` / `queryIntentServices`）
   - 开启目录/路径检测过滤（防止扫描 `/data/app/` 或 `/data/data/` 残留目录）

---

## 3. LSPosed 作用域严格隔离

1. 打开 LSPosed 管理器 → 模块 → **GlassWall** → 启用模块。
2. **作用域白名单**：
   - **仅勾选**目标应用（如 `com.anthropic.claude`）。
   - **严禁勾选**「系统框架 (`android`)」、「系统界面 (`com.android.systemui`)」、「Google Play 服务 (`com.google.android.gms`)」或任何全局系统组件。
3. **打开 GlassWall 配置页**：
   - 因默认隐藏桌面图标，直接在 LSPosed 管理器中点击 **GlassWall** 右上角齿轮或模块条目进入配置界面。
   - 核对 `com.anthropic.claude` 配置项（特别是定位坐标与当前系统时区 / 代理出口地区的一致性）。
4. 每次修改 GlassWall 配置后，**强制停止** `com.anthropic.claude` 再重新打开生效。

---

## 4. App Ops 权限封堵与放行清单（需求 3.2 & 3.3）

在 **App Ops** 中找到 `com.anthropic.claude`，按以下三类策略逐项配置（推荐使用「忽略 (`ignore`)」替代硬拒绝，返回空数据而非直接抛权限异常，降低闪退率）：

### 4.1 隐私类（设为「忽略」或系统权限「不允许」）

| 权限 / App Op | 建议策略 | 说明 |
| :--- | :--- | :--- |
| 读取日历 (`READ_CALENDAR`) | 忽略 (`ignore`) | 阻断日程采集 |
| 修改日历 (`WRITE_CALENDAR`) | 忽略 (`ignore`) | 防止写入日历 |
| 录音 / 麦克风 (`RECORD_AUDIO`) | 忽略 (`ignore`) | 若日常不使用语音对话建议忽略 |
| 显示通知 (`POST_NOTIFICATIONS`) | 禁止 (`deny`) | 减少后台唤醒与干扰 |
| 精确/大概位置 (`FINE_LOCATION` / `COARSE_LOCATION`) | 允许（交由 GlassWall 喂假坐标）或忽略 | 若希望返回自定义假坐标，保持系统放行由 GlassWall 拦截；若希望完全空值可直接忽略 |

### 4.2 后台与干扰类（设为「忽略」）

| 权限 / App Op | 建议策略 | 说明 |
| :--- | :--- | :--- |
| 开机启动 (`BOOT_COMPLETED`) | 忽略 (`ignore`) | 防止开机自启驻留 |
| 后台运行 (`RUN_IN_BACKGROUND` / `RUN_ANY_IN_BACKGROUND`) | 按需忽略 | 切后台立即冻结可显著减少遥测上报 |
| 精确闹钟 (`SCHEDULE_EXACT_ALARM`) | 忽略 (`ignore`) | 阻断定时唤醒 |
| 控制振动 (`VIBRATE`) | 忽略 (`ignore`) | 关闭非必要触觉反馈 |
| 防止手机休眠 (`WAKE_LOCK`) | 忽略 (`ignore`) | 降低后台耗电 |
| 隐藏叠加层 (`HIDE_OVERLAY_WINDOWS` / `SYSTEM_ALERT_WINDOW`) | 忽略 (`ignore`) | 防止干扰其他应用窗口 |

### 4.3 音频与蓝牙类（设为「忽略」）

| 权限 / App Op | 建议策略 | 说明 |
| :--- | :--- | :--- |
| 更改音频设置 (`MODIFY_AUDIO_SETTINGS`) | 忽略 (`ignore`) | 防止探测或劫持音频焦点 |
| 蓝牙连接 / 扫描 (`BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN`) | 忽略 (`ignore`) | 防止探测周边蓝牙设备与转接来电 |
| 前台服务类型：`microphone` / `mediaPlayback` | 在系统设置或 App Ops 中按需限制 | 仅在不需语音播报/录音时封堵 |

### 4.4 必须放行项（保障核心功能正常）

| 项目 | 策略 | 说明 |
| :--- | :--- | :--- |
| 完全的网络访问权限 (`INTERNET`) | **放行** | 保障正常收发消息 |
| 从互联网接收数据 | **放行** | 保障流式响应与推送拉取 |
| Google Play 结算服务 (`com.android.vending.BILLING`) | **放行** | 避免 Pro/Max 会员订阅校验失败 |
| 基础前台服务 (`START_FOREGROUND`) | **谨慎放行** | 避免长响应或上传附件时进程被杀闪退 |

---

## 5. 三步验收流程

### 第一步：模块自身 7 项离线探针验收
1. 从 LSPosed 管理器进入 GlassWall → 点击右上角探针图标 → **添加自检模板**（为 `io.github.kiobyte.glasswall` 启用配置）。
2. 在 LSPosed 中**临时勾选** `GlassWall` 自身作用域，强制停止并重新打开 GlassWall。
3. 进入探针页点击 **「执行探测」**，逐项确认：
   - WLAN：SSID 为伪造双引号名称、BSSID 为伪造 MAC；
   - VPN：`LinkProperties(tun0)` 返回 `wlan0`、`hasTransport(VPN)=false`、`hasCapability(NOT_VPN)=true`、`NetworkInterfaces` 中无 `tun0`/`ppp0`；
   - 定位：`lat`/`lon` 变为配置坐标且 `isMock=false`；
   - Install Referrer：返回 `utm_source=google-play&utm_medium=organic` 及真实版本号；
   - 截屏/录屏回调：无权限下不抛 `SecurityException`，录屏返回 `0 (NOT_VISIBLE)`；
   - 锁屏复杂性：返回配置的 `0x50000` (`HIGH`) 且 `isDeviceSecure=true`；
   - 生物特征：返回 `11` (`NONE_ENROLLED`) 或 `12` (`NO_HARDWARE`)。
4. **验收完毕后务必回到 LSPosed 取消勾选 `GlassWall` 自身**，仅保留目标应用。

### 第二步：目标 App 常规功能与风控验收
1. 强制停止并重新打开 `com.anthropic.claude`。
2. 确认能够正常登录、正常流式对话、会员状态显示正常、无 VPN / 环境异常提示。
3. 在对话页按下实体键截屏，确认**无系统“应用检测到截屏”提示**且应用无异常响应。

### 第三步：隐蔽性复核
1. 确认桌面已无 GlassWall 图标（仅通过 LSPosed 管理器进入）。
2. 确认 `/sdcard/` 目录下无任何 GlassWall 配置文件或日志残留。
3. 确认 GlassWall 全局设置中「宿主详细调试日志」保持关闭状态。
