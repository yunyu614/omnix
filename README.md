<div align="center">

<img src="docs/assets/logo.png" width="88" alt="Omnix Logo">

# Omnix · 奥米 V3

### 面向多机型 Android Root & Shizuku 用户的原生系统工作台

**原生 Kotlin + Jetpack Compose 全面重构。把模块生态、应用治理、Payload/分区刷写与系统诊断，收口进一个清晰、克制、跨机型一致的工作空间。**

[![Version](https://img.shields.io/badge/version-3.0.0-2563eb)](https://github.com/yunyu614/omnix/releases)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3ddc84)](#系统要求)
[![Architecture](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Liquid%20Glass-7c3aed)](#ui-设计与多形态适配)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

[产品官网](https://yunyu614.github.io/omnix/) · [使用文档](https://yunyu614.github.io/omnix/guide/) · [下载 APK](https://github.com/yunyu614/omnix/releases/latest) · [问题反馈](https://github.com/yunyu614/omnix/issues)

</div>

---

## V3.0 核心升级亮点

- **架构全面原生化**：彻底告别 v2 时代的 Java + WebView + `build.sh`，重构为标准多模块 Gradle 工程（`:core:system` / `:core:engines` / `:core:designsystem` / `:app`）。
- **Root + Shizuku 双通道权限底座**：
  - **Root 满血**：覆盖 Magisk / Alpha / Kitsune / KernelSU / KSUN / SukiSU / ReSukiSU / MKSU / APatch，串行 `su` 队列防并发抖动。
  - **Shizuku 降级通道**：未 Root 机型同样可用应用冻结、组件禁用、AppOps、DEX2OAT 优化、Split APK 安装与系统日志。
  - **基础模式**：无特权即可浏览模块仓库、纯导出 `.apk/.apks`、查看硬件档案与只读电池健康。
- **克制且自适应的 Liquid Glass UI**：基于 [`Kyant0/AndroidLiquidGlass`](https://github.com/Kyant0/AndroidLiquidGlass) 封装三档硬件自动降级渲染与多设备形态自适应导航。

---

## 功能全景

### 1. 同源生态、模块中心与玩机资源库
- **同源生态全家桶（直达自研生态）**：原生内置作者自研生态项目 —— [`FreezerX`](https://github.com/yunyu614/FreezerX)（eBPF 墓碑冻结与功耗中心）、[`AutoPurge-Pro`](https://github.com/yunyu614/AutoPurge-Pro)（深度存储清理模块）、[`LC Store`](https://github.com/yunyu614/lc-store)（32 源应用商店）、[`HyperKit`](https://github.com/yunyu614/HyperKit)（HyperOS 工具箱）、[`AdBlock-Hub`](https://yunyu614.github.io/AdBlock-Hub/)（去广告规则工作台）、[`GKD-Subscription-Hub`](https://yunyu614.github.io/GKD-Subscription-Hub/)（GKD 订阅工作台），应用/模块一键拉取安装或刷入，在线工作台一键直达。
- **玩机必备资源库**：同时收录 KernelSU / KSUN / SukiSU / Magisk / APatch、LSPosed (JingMatrix)、ZygiskNext / ReZygisk、PlayIntegrityFix / TrickyStore、Shizuku 官方直链，自动检测本机已装版本，一键下载安装 APK 或直接刷入模块 ZIP。
- **多源聚合仓库 + 一键中文翻译**：聚合 KernelSU 官方、Magisk Alt Repo、LSPosed 模块库，支持自定义 JSON 订阅源、模块简介按需中文翻译（本地持久缓存）、下载后弹窗一键刷入、已装模块新版角标比对。
- **已安装模块深度管理**：Root / Xposed 分组展示；支持启用/停用、卸载、SAF 本地刷入模块 ZIP、流式终端执行 Action、**内置模块 WebUI 容器**（兼容 KernelSU / APatch / MMRL `webroot` 规范）。
- **文件透视、冲突检测与换机快照**：查看单个模块修改的系统文件；自动扫描多个已启用模块之间的路径覆盖冲突；一键导出并分享换机快照 JSON。
- **开机脚本管理**：可视化管理 `/data/adb/post-fs-data.d/` 与 `/data/adb/service.d/` 脚本，支持新建、开关可执行权限与终端试运行。

### 2. 应用治理（Root / Shizuku）
- **一键冻结「系统更新」（防自动更新掉 Root）**：首页自动识别小米 / OPPO 一加 / vivo / 荣耀 / 三星 / 原生等各家 OTA 更新包名，一个开关直接冻结或恢复。
- **应用冻结与场景分组**：支持冻结（`disable-user`）/ 暂停（`suspend`）/ 隐藏（`hide`）/ 解冻，按 ROM 策略表自动选择 `pm` / `cmd package` / 单次 `SELinux 安全窗口`；支持自定义场景冻结分组，并与系统下拉快捷磁贴联动。
- **组件级禁用（IFW + PM 双引擎）**：扫描 `Activity / Service / Receiver / Provider`；支持 **IFW 防火墙（`/data/system/ifw/`）** 与 **PM 通道** 自由切换，内置疑似广告/推送/自启/统计组件智能高亮标签、SAF 规则导入导出及一键还原全部组件。
- **AppOps 深度权限**：管控后台运行、剪贴板读取、唤醒锁、悬浮窗与开机自启。
- **纯 APK 导出与增强安装**：仅导出纯净 `.apk` / Split `.apks`（不触碰应用私有数据，跨机型零风险）；增强安装器支持 SAF 选包、安装前元数据与降级预览、`-d` 降级与 `.apks/.xapk/.apkm` 分包静默安装。

### 3. 刷机、Payload 与分区安全中心（Root）
- **OTA 升级保 Root 三步引导 & 在线直链 Payload 提取**：自动识别本机推荐修补分区（`init_boot` / `boot`），输入 ROM 全量包 `http(s)` 直链即可通过 HTTP Range 解析出全部可提取分区及体积，按需多选提取并一键跳转本机 Root 管理器修补。
- **分区备份与四重校验刷写**：按芯片平台自动识别 EFS / Persist / NVRAM 等关键字库分区一键备份；SAF 选择 `.img` 刷写前强制执行 **Magic Header 镜像头校验 + 分区容量比对 + A/B 槽位提示 + 刷前自动备份原分区**。
- **高级重启与救砖安全网**：支持重启至系统 / Recovery / Bootloader / Fastbootd / 安全模式（带二次确认），并按当前 Root 后端提供针对性救砖指引。

### 4. 系统、网络、配置备份与诊断
- **Systemless Hosts 管理**：自动检测 Magisk Hosts / `bindhosts`，或一键部署通用 `/data/adb/modules/omnix_hosts` 绑定挂载模块；支持远程规则订阅、自定义黑白名单、**域名拦截查询与一键加白即时热放行**、一键暂停/恢复（同步接入下拉快捷磁贴）。
- **机型伪装（Spoof）**：按用途分类（游戏高帧率 / 主流旗舰 / Google 特性）的一键预设 + 自定义方案保存/切换 + 原值自动备份与写入后回读校验；自动检测 PlayIntegrityFix / TrickyStore 冲突并提供 **PIF 友好模式**（跳过 fingerprint），可选生成持久化模块 `/data/adb/modules/omnix_spoof` 或仅临时生效。
- **DEX2OAT 编译优化**：调用原生 `cmd package compile` 支持全机或单应用多模式加速。
- **Omnix 配置一键备份与还原**：导出/导入自定义仓库源、冻结场景分组、Hosts 订阅与黑白名单、自定义伪装方案，换机双清一键恢复。
- **环境体检、硬件与只读电池健康**：透明展示 SELinux、Bootloader、Zygisk、完整性生态模块、硬件档案与纯只读电池循环/健康度，支持一键导出**脱敏诊断报告**；内置全局崩溃捕获页。
- **实用工具**：实时 Logcat / dmesg / SELinux `avc: denied` / 崩溃日志工作台、跨 Android 8–16 Wi-Fi 密码查看与分享、安全残留清理、全局操作审计记录、下拉快捷磁贴（高级重启 / Hosts 开关 / 冻结分组）。

---

## UI 设计与多形态适配

- **双层无递归 Liquid Glass 架构**：基于 [`Kyant0/AndroidLiquidGlass`](https://github.com/Kyant0/AndroidLiquidGlass)（`backdrop` + `shapes` 连续超椭圆/胶囊形态），Layer-0 渲染随主题色板呼吸的柔和环境光画布，页面内全部 Bento 卡片、胶囊搜索栏、弹性玻璃开关与按钮折射 Layer-0 环境光；Layer-2 悬浮玻璃底栏/侧边轨独立折射 Layer-1 滚动内容，兼顾通透质感、120Hz 流畅度与零递归崩溃。
- **三档硬件自动降级**：
  - Android 13+（API 33+）：AGSL 实时液态玻璃折射；
  - Android 12（API 31–32）：`RenderEffect` 轻量毛玻璃；
  - Android 7–11 或低功耗偏好：纯净实色模式（设置内随时可手动切换）。
- **多设备形态自适应**：
  - 竖屏手机：支持紧凑贴底磨砂栏与悬浮玻璃胶囊底栏自由切换；
  - 折叠屏展开 / 平板 / 横屏（`>= 600dp`）：自动切换左侧玻璃 `NavigationRail`，组件禁用与 AppOps 支持左右双栏 Master-Detail 联动。
- **个性化**：支持 Android 12+ Material You 动态取色、深浅色切换及 8 套主题色板（同步切换桌面图标）。

---

## 系统要求

- **最低系统**：Android 7.0（API 24）
- **目标版本**：Android 15（targetSdk 35 / compileSdk 36）
- **架构**：`arm64-v8a`（内置 `libpayload_dumper.so`）
- **权限**：浏览仓库与纯 APK 导出无需特权；应用冻结/组件/AppOps/DEX/分包安装支持 Shizuku 或 Root；模块/分区/Hosts/伪装需 Root。

---

## 从源码构建

需要 JDK 21 与 Android SDK（API 36）：

```bash
git clone https://github.com/yunyu614/omnix.git
cd omnix

# 运行核心单元测试
./gradlew :core:system:testDebugUnitTest :core:engines:testDebugUnitTest

# 构建 Debug APK
./gradlew :app:assembleDebug
```

构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`。每次推送到 `main` 分支时，GitHub Actions（[build.yml](.github/workflows/build.yml)）也会自动运行单元测试并构建 Debug APK。

> 注：旧版 v2（Java + WebView）完整源码已归档保存于 `v2-legacy` 分支。

---

## 模块结构

```text
omnix/
├── core/
│   ├── system/         # 权限通道 (Root/Shizuku)、串行 Shell、ROM/Root 探测、适配策略、诊断与审计
│   ├── engines/        # 模块、应用治理、Payload/分区、Systemless Hosts、组件控制、机型伪装引擎
│   └── designsystem/   # 主题、8 套色板、三档硬件降级 Liquid Glass 与自适应导航框架
├── app/                # Compose 界面、内置模块 WebUI 容器、下拉快捷磁贴、原生 Payload 引擎
├── docs/               # GitHub Pages 产品官网与文档
└── .github/workflows/  # CI 自动测试与构建
```

---

## 安全提示与许可证

Omnix 包含 Root 与分区级高危操作，请在执行刷写分区、系统组件禁用或属性修改前务必确认目标并保留备份。

本项目主代码采用 [MIT License](LICENSE)，第三方开源组件许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
