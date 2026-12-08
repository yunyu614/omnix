<div align="center">

<img src="docs/assets/logo.png" width="96" alt="Omnix">

# Omnix · 奥米

**Android 模块仓库与 Root 工具箱 —— 聚合索引、管理模块、冻结应用、读写分区，全部在一个 9 MB 的 App 里完成。**

[![version](https://img.shields.io/badge/version-2.4.9-0c6e8c)](https://github.com/yunyu614/omnix/releases)
[![android](https://img.shields.io/badge/Android-8.0%2B%20(API%2021)-3ddc84)](#安装)
[![size](https://img.shields.io/badge/APK-9%20MB-4a7)](https://github.com/yunyu614/omnix/releases)
[![license](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

[官网](https://yunyu614.github.io/omnix/) · [下载](https://github.com/yunyu614/omnix/releases/latest) · [更新日志](https://github.com/yunyu614/omnix/releases) · [反馈问题](https://github.com/yunyu614/omnix/issues)

</div>

<img src="docs/assets/shots/01-home.webp" width="24%" align="top" alt="首页"> <img src="docs/assets/shots/02-repo.webp" width="24%" align="top" alt="模块仓库"> <img src="docs/assets/shots/03-installed.webp" width="24%" align="top" alt="已装模块"> <img src="docs/assets/shots/04-freeze.webp" width="24%" align="top" alt="应用冻结">

---

## 它解决什么问题

玩机的人通常要装四五个 App 才能干完这些事：找模块（浏览器 + 论坛）、装模块（管理器）、冻应用（各种工具）、导安装包（另一套工具）。Omnix 把这些收进一个 9 MB 的 App，并且**针对国产 ROM 的真实限制做了适配**——比如 HyperOS 和 ColorOS 上用普通方式跑 `pm` 会被 SELinux 拦下来，Omnix 会自动降到 `cmd package`，再不行才开一次 SELinux 窗口，做完立刻恢复。

> 不需要联网账号，不上传任何设备信息，所有操作在本机完成。

## 功能

### 模块仓库

| 来源 | 说明 |
| --- | --- |
| KernelSU 官方 | 解析官方仓库页面 |
| KernelSU-Next | 官方 `modules.json` |
| Magisk Alt Repo | 社区维护的大型索引 |
| LSPosed 官方 | 分页加载，滑到底自动续拉 |

三个 KernelSU 源自动合并去重。支持搜索、按热门 / 最新排序、**按来源筛选**（带数量角标）、收藏、屏蔽来源、本地文件匹配、版本对比。

### 已安装模块

- Root 模块与 Xposed 模块分列显示
- 单个开关、批量开关、执行 `action.sh`、卸载
- 自动识别 Magisk / Magisk Alpha / Kitsune Mask / KernelSU / KernelSU-Next / SukiSU Ultra / ReSukiSU / MKSU / APatch 等后端
- **有更新时自动比对仓库版本并在列表顶部置顶提示**
- 「待生效」同时识别 `remove` 标记与 `modules_update` 暂存

### 系统工具

| 工具 | 能力 | 适配要点 |
| --- | --- | --- |
| 应用冻结 | 冻结 / 启用 / 长按多选批量 | 三级策略：`pm` → `cmd package` → SELinux 窗口；批量只开一次窗口 |
| 镜像分区 | 分区导出与 A/B 槽刷入 | 四道闸：容量校验、刷前自动备份、镜像头校验、刷后校验 |
| 机型伪装 | 预设机型 + 自定义属性 | 写系统属性，内置本机机型与 Pixel / 小米 / ROG / 一加 预设，可一键还原 |
| 本地刷入 | 文件管理器选 zip 直接刷 | 实时日志、**音量键选择**、随时取消 |
| 刷入 LSPosed | 离线模块包 + Zygisk Next 可选 | 内置官方 zip，断网可用 |
| 字库备份 | `persist` / `modemst` / `nvdata` 等关键分区 | 逐分区校验 |
| 应用备份 | APK 导出到本地 | 支持系统应用与 split APK |

### 其他

- **简介翻译**：预览页打开即显示中文，列表滑到可见才翻；国内必应 → Google → MyMemory 三级回退，结果本地缓存
- **主题**：8 套配色（雾泉 / 青瓷 / 暮云 / 樱粉 / 琥珀 / 摩卡 / 石墨 / 深海），深浅模式跟随系统
- **诊断**：一键导出环境报告，含 Root 后端、ROM、能力矩阵

## 界面预览

<div align="center">

<img src="docs/assets/shots/05-partition.webp" width="24%" alt="镜像分区"> <img src="docs/assets/shots/06-spoof.webp" width="24%" alt="机型伪装"> <img src="docs/assets/shots/07-adapt.webp" width="24%" alt="适配策略"> <img src="docs/assets/shots/08-install-log.webp" width="24%" alt="刷入日志">

<sub>由应用真实界面渲染，数据取自真机（Redmi K100 Pro Max / HyperOS 4.0.9.0 / KernelSU）</sub>

</div>

## 适配范围

### Root 后端

自动探测可执行文件与版本，能力位（安装 / 开关 / action / 卸载）按后端类型判定，结果缓存 30 分钟。

### ROM 厂商

适配不是一张说明表，而是真正决定「这一步走哪条命令」的策略层（`Adapt.java`）：厂商 × 管理器相乘得出本机该用的通道，操作层只问策略要命令。

| 场景 | 自动选择的通道 |
| --- | --- |
| HyperOS / ColorOS / OriginOS / MagicOS | 直接进 SELinux 窗口，跳过必然失败的 `pm` |
| 三星 One UI | `pm disable-user --user 0` |
| 华为 EMUI / HarmonyOS | 判定为系统禁止，提示改用 NoActive |
| 普通 ROM 且 pm 可用 | `pm` → `cmd package` → 窗口，逐级降级 |

设置页可手动指定冻结方式（自动 / pm / cmd / 窗口），设备详情页列出本机命中的全部适配项。

## 安装

1. 从 [Releases](https://github.com/yunyu614/omnix/releases/latest) 下载最新 APK 安装
2. 首次启动授予 Root 权限（未授权时只能浏览仓库）
3. 在「模块」里搜索或筛选，点下载 → 立即刷入
4. 需要音量键选择的安装脚本，会弹出日志面板，用面板按钮或实体音量键操作

> 不同签名无法覆盖安装。切换构建来源（例如从他人构建换到自己构建）时，请先卸载旧版。

## 构建

需要 JDK 8+ 与 Android SDK Build Tools（`aapt`、`d8`、`apksigner`、`zipalign`），以及 `android.jar` 与 `r8.jar`：

```bash
git clone https://github.com/yunyu614/omnix.git
cd omnix
export ANDROID_JAR=/path/to/android.jar   # 或放到 tools/android.jar
export D8_JAR=/path/to/r8.jar             # 或放到 tools/r8.jar
./build.sh
# 产物：out/Omnix.apk
```

脚本依次执行 `javac` → `d8` → `aapt` → 对齐 → 签名。签名密钥默认 `keystore/release.jks`（不存在会自动生成），可用 `KEYSTORE` / `KS_PASS` / `KEY_ALIAS` 覆盖。

图标与主题由脚本生成：

```bash
python3 tools/gen_themes.py      # 8 套主题 CSS
python3 tools/gen_icon_omnix.py  # 8 套主题图标
```

## 技术架构

```
原生层 (Java)                        WebView 层 (HTML/CSS/JS)
├── MainActivity  窗口/返回/选择器     ├── core.js       状态 · 网络 · 导航 · 事件
├── Bridge        JS 唯一入口          ├── ui.js         主题 · 弹层 · 提示 · 图标
├── Shell         命令执行（队列/超时） ├── env.js        首页 · 设备详情
├── Root          后端探测             ├── repo.js       模块仓库 · 下载 · 更新检测
├── Modules       模块增删改查         ├── installed.js  已装模块 · LSPosed
├── Rom           厂商策略 · 冻结      ├── tools.js      冻结/分区/伪装/字库
├── Adapt         机型 × 管理器策略    ├── settings.js   设置 · 订阅 · 翻译
├── SysInfo       设备/应用/分区       └── boot.js       启动流程
├── Spoof         属性伪装
└── Net           HTTP · 版本解析
```

四条设计约束，都是踩过坑之后加的：

- **事件契约**：原生侧 `contract()` 返回它实际会推送的事件表，前端启动时做差集，任何一边漏接，logcat 立刻打印 `CONTRACT-MISS`
- **能力矩阵**：root 后端与 ROM 厂商各有能力位，一次探测缓存 30 分钟（pm 拦截状态 24 小时）
- **统一返回格式**：`状态 \u0001 用户信息 \u0001 技术细节 \u0001 错误码`，错误码含 `NO_ROOT / NO_PERM / ROM_BLOCKED / NOT_FOUND / TIMEOUT / UNSUPPORTED / INVALID`
- **进程数克制**：能用 API 拿到的绝不 fork；必须 root 的合并成一条命令

## 权限说明

| 权限 | 用途 |
| --- | --- |
| 存储读写 | 下载模块、导出安装包、写入 Download |
| Root（su） | 刷入模块、冻结应用、读写分区、伪装属性 |
| 网络 | 拉取模块索引、下载模块 |
| 查询已安装应用 | 列出应用清单、匹配模块与本地文件 |

## 更新日志

### v2.4.9 · 2026-12-08

- 修复模块页按来源筛选后列表为空（旧缓存缺来源键）
- 修正版本号与构建号

### v2.4.8 · 2026-12-08

- 原生层重构：`Shell` / `Root` / `Modules` / `Rom` / `Adapt` 分层，`MainActivity` 只留窗口与选择器
- 新增「本地刷入」：文件管理器选 zip 直接刷，实时日志、音量键选择、可取消
- 新增 `Adapt` 适配策略层，厂商 × 管理器组合决定冻结通道与模块命令，可手动覆盖
- 模块页新增收藏 / 已安装 / 已屏蔽视图；已装模块有更新时顶部置顶提示
- 模块简介自动翻译：预览页打开即显示，列表滑到可见才翻
- 机型伪装修复读取不到属性值的问题，预设加入本机机型
- 移除数据备份功能（应用数据打包、短信通话、WebDAV、定时备份）

### v2.1.0 · 2026-11-22

- 模块仓库支持 KernelSU-Next / Alt Repo 双源
- LSPosed 分页加载与无限滚动
- 应用冻结三级策略（含 SELinux 窗口）
- 机型伪装、刷入 LSPosed 事件接线修复

完整历史见 [Commits](https://github.com/yunyu614/omnix/commits/main)。

## 常见问题

**为什么模块数量和网页上看到的不一样？**
LSPosed 是分页接口，首屏先加载一部分，滑到底自动续拉；KernelSU 三个源合并去重后总数会少于各源相加。

**冻结应用提示失败怎么办？**
先看错误码：`ROM_BLOCKED` 表示系统层面禁止，可以改用 NoActive、冰箱这类工具；`NO_ROOT` 是没拿到授权；`TIMEOUT` 可以直接重试。也可以在「设置 → 冻结方式」里手动指定通道。

**刷入后需要重启吗？**
大多数模块需要重启才生效。模块列表里标「待生效」的表示已经装好但还没重启。

**写分区安全吗？**
写之前会校验镜像非空、不超容量，并自动备份原分区；写完做全量或抽样 sha256 比对。但写分区本身仍是高危操作，请确认镜像与目标分区匹配。

**会收集我的数据吗？**
不会。应用不申请账号、不上传设备信息，网络只用于拉取模块索引和下载模块。

## 相关链接

- 官网：<https://yunyu614.github.io/omnix/>
- 源码：<https://github.com/yunyu614/omnix>
- 下载：<https://github.com/yunyu614/omnix/releases>
- 第三方组件：[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)

## 许可证

[MIT](LICENSE)。内置的 LSPosed 模块包遵循 GPL-3.0，详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 免责声明

本应用是本地工具，不生产、不托管、不修改任何模块文件，模块内容由第三方作者负责。

**刷入模块、写分区、冻结应用、伪装属性均属高危操作**，可能导致系统异常、数据丢失或设备无法开机。请在理解后果的前提下使用，并提前备份。因使用本应用造成的任何直接或间接损失，由使用者自行承担。
