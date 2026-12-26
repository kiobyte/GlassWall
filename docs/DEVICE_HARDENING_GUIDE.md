# GlassWall 全开源 Root 隔离与订阅防风控加固清单（以 Claude 为例）

本文档面向 **100% 全开源 Root 技术栈**，覆盖客户端底层隐藏、GlassWall 作用域与假数据自洽、App Ops 权限封堵，以及 **Google Play 充值订阅前的全链路防风控核对**。

> **目标应用包名**：`com.anthropic.claude`  
> **本模块包名**：`io.github.kiobyte.glasswall`

---

## 1. 全开源 Root 底座清单（零闭源注入组件）

| 层级 | 推荐开源组件 | 官方仓库 | 作用与核心要求 |
| :--- | :--- | :--- | :--- |
| **Root 管理** | **KernelSU** | `tiann/KernelSU` | 白名单机制；**严禁**对 Claude / Play 商店 / GMS 授权，开启默认 `Umount Modules` |
| **Zygisk 底座** | **ReZygisk**（或 **NeoZygisk**） | `PerformanC/ReZygisk` / `JingMatrix/NeoZygisk` | 100% 开源替代闭源 Zygisk Next |
| **Xposed 框架** | **Vector**（原 JingMatrix/LSPosed） | `JingMatrix/Vector` | 100% 开源，原生支持 Android 14–17 与 New XSharedPreferences |
| **隐藏应用列表** | **HMA-OSS** | `frknkrc44/HMA-OSS` | 开源 Zygisk 隐藏列表实现（对 Claude 与 Play 商店隐藏所有 Root/模块包名） |
| **假数据伪装** | **GlassWall** | `kiobyte/GlassWall` | 本仓库自研自编译模块（默认仅作用域到 `com.anthropic.claude`） |
| **细粒度权限** | **App Ops** | RikkaApps | 静默忽略日历、麦克风、自启、蓝牙、音频设置等非必要权限 |

---

## 2. 底座隐身与作用域红线

### 2.1 KernelSU 与系统设置
1. **绝不授权**：KernelSU 超级用户列表中，确保 `com.anthropic.claude`、`com.android.vending`（Play 商店）、`com.google.android.gms`（GMS）**全部未授 Root**，并开启默认卸载模块（Umount）。
2. **关闭 USB 调试**：日常使用及充值订阅前，务必在系统开发者选项中**关闭「USB 调试」与「无线调试」**（很多风控 SDK 会检测 `adb_enabled=1` 加风险分）。

### 2.2 HMA-OSS / Hide My Applist 隐藏模板
1. 新建黑名单模板（如 `Privacy-Blacklist`），把以下敏感包名全部加入：
   - KernelSU 管理器包名
   - Vector / LSPosed 管理器（若安装了独立管理器 APK）
   - HMA 自身、App Ops、Shizuku
   - GlassWall 本身：`io.github.kiobyte.glasswall`
   - 其他 Root/抓包/调试/脚本工具（MT 管理器、Termux、HttpCanary、Frida 等）
2. 将该黑名单模板同时应用到 **`com.anthropic.claude`**（并按需应用到 `com.android.vending`），开启包名过滤与路径/Intent 过滤。

### 2.3 Vector (LSPosed) 作用域红线
1. 在 Vector 管理器 → 模块 → 启用 **GlassWall**。
2. **作用域仅勾选 `com.anthropic.claude`**。
3. **绝对禁止勾选**：
   - 系统框架 (`android`) / 系统界面 (`com.android.systemui`)
   - Google Play 服务 (`com.google.android.gms` / `com.google.android.gsf`)
   - Google Play 商店 (`com.android.vending`) —— **勾选它会干扰 Play 结算与 Play Integrity 校验！**

---

## 3. GlassWall 推荐防风控配置（v0.2.0 默认值）

打开 GlassWall → 点进 `com.anthropic.claude`，核对以下推荐配置（**核心原则：与一台未 Root 的原生 Android 14–16 手机表现 100% 一致，绝不制造矛盾指纹**）：

| 模块 | 推荐设置 | 原因 |
| :--- | :--- | :--- |
| **1. WLAN / Wi-Fi** | **返回空值（默认）** + 隐藏扫描列表 | 原生 Android 12–16 在未授定位权限时本就返回 `<unknown ssid>` 和 `02:00:00:00:00:00`，最自然无破绽 |
| **2. VPN 隐藏** | 全部开启，**保持「隐藏 HTTP 代理」关闭** | 代理工具请改用 **纯 TUN 模式并关闭系统 HTTP 代理开关**，避免破坏 OkHttp 联网 |
| **3. 定位伪造** | **返回空位置（默认）** + 系统权限拒绝定位 | **最防封策略**：普通用户不会给 AI 聊天软件授 GPS 权限；绝不喂可能与代理出口 IP 所在国家冲突的假坐标 |
| **4. Install Referrer** | **Play 自然下载**（默认） | 返回 `utm_source=google-play&utm_medium=organic` 与真实安装时间 |
| **5. 截屏/录屏屏蔽** | 开启截屏 & 录屏回调拦截，关闭剥离 `FLAG_SECURE` | 无痕截屏，不篡改窗口安全属性 |
| **6. 锁屏复杂性** | **`HIGH`（默认）** | 与 `KeyguardManager.isDeviceSecure=true` 联动自洽 |
| **7. 生物特征** | **`NONE_ENROLLED`（默认）** | 符合 iQOO Neo 7 有指纹硬件但未录入的真实画像，且保留 `DEVICE_CREDENTIAL` 契约一致 |
| **全局设置** | 桌面图标隐藏、**关闭调试日志** | 零 Logcat 特征暴露、零桌面图标、零 `/sdcard/` 残留 |

---

## 4. App Ops 权限封堵与放行清单

在 **App Ops** 中找到 `com.anthropic.claude`（优先用「忽略 `ignore`」替代硬拒绝）：

- **设为「忽略 / 禁止」**：
  - 隐私类：读取/修改日历、录音/麦克风（不用语音时）、显示通知、定位（若走空位置方案直接系统拒绝）。
  - 后台与干扰：开机启动 (`BOOT_COMPLETED`)、闹钟 (`SCHEDULE_EXACT_ALARM`)、振动 (`VIBRATE`)、防止休眠 (`WAKE_LOCK`)、悬浮/隐藏叠加层。
  - 音频与蓝牙：更改音频设置、蓝牙连接/扫描。
- **必须放行（绝不可封堵）**：
  - **完全网络访问 (`INTERNET`)**、从互联网接收数据
  - **Google Play 结算服务 (`com.android.vending.BILLING`)** —— 保障订阅支付与会员状态校验
  - **基础前台服务 (`START_FOREGROUND`)** —— 避免上传附件或长流式对话被杀

---

## 5. 充值订阅前必查：决定是否“秒封”的 5 条非客户端因素

> **重要提醒**：GlassWall 负责封堵安卓客户端的 Java/Binder 探针，但 **Anthropic 订阅风控是端 + 云联合判定的**。客户端隔离再完美，以下 5 项踩坑依然可能秒封：

1. **代理出口 IP 纯净度与稳定性（头号因素）**：
   - 使用支持地区的**纯净、低滥用率固定出口 IP**（避免万人共享机场节点或高风控机房 IP）。
   - **切忌跨国漂移**：注册、登录、对话、点击 Play 订阅付款全程保持**同一个国家/地区的固定节点**，绝不在付款中途切节点。
   - 代理软件使用 **纯 TUN 模式**，关闭「系统代理 / HTTP 代理」。
2. **Play Integrity 与 Root 隐身自检**：
   - 付款前先用开源检测工具（如 Play Integrity API Checker / Native Detector）确认：
     - 目标环境未暴露 KernelSU / Zygisk / Vector / HMA 痕迹；
     - Play Integrity 至少通过 `MEETS_BASIC_INTEGRITY`（若能过 `MEETS_DEVICE_INTEGRITY` 更佳）。
3. **Google Play 账号与支付卡风控**：
   - 优先使用有一定使用历史的稳定 Google 账号与合规支付方式（例如正规港区/美区/日区礼品卡余额或低风控实体/合规虚拟卡）；
   - 避免使用刚注册几分钟的新 Google 账号 + 高频被滥用的黑卡段立刻订阅；
   - Google Play 付款资料国家与所用出口 IP 地区尽量保持一致。
4. **时区与语言尽量合理**：
   - 不要一边连美国 IP 付款，一边开启定位喂一个不匹配国家的坐标（GlassWall v0.2.0 默认已改为「空位置」彻底规避该坑）。
5. **验收顺序（先测后充）**：
   - **第 1 步（模块自检）**：在 GlassWall 内置探针页临时勾选自身作用域验收 7 项 Hook 返回值，验完**务必取消勾选 GlassWall 自身**。
   - **第 2 步（日常养号观察）**：先用免费版 Claude 正常登录对话 1–2 天，确认登录、收发消息、截屏无提示、重启不掉状态、无风控弹窗。
   - **第 3 步（再行订阅）**：确认上述 5 项无异常后再通过 Google Play 订阅 Pro 会员。
