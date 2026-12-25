<div align="center">

<img src="docs/assets/logo.png" width="88" alt="Omnix Logo">

# Omnix · 奥米

### 面向 Android Root 用户的模块发现、管理与系统工具箱

**发现模块、管理 Root 环境、处理常用系统任务。把分散的玩机流程，整理成一个清晰的工作空间。**

[![Version](https://img.shields.io/badge/version-2.4.8-2563eb)](https://github.com/yunyu614/omnix/releases)
[![Android](https://img.shields.io/badge/Android-API%2021%2B-3ddc84)](#系统要求)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

[产品官网](https://yunyu614.github.io/omnix/) · [使用文档](https://yunyu614.github.io/omnix/guide/) · [下载 APK](https://github.com/yunyu614/omnix/releases/latest) · [问题反馈](https://github.com/yunyu614/omnix/issues)

</div>

<p align="center">
  <img src="docs/assets/shots/01-home.webp" width="19%" alt="首页">
  <img src="docs/assets/shots/02-repo.webp" width="19%" alt="模块仓库">
  <img src="docs/assets/shots/03-installed.webp" width="19%" alt="已安装模块">
  <img src="docs/assets/shots/04-freeze.webp" width="19%" alt="应用冻结">
  <img src="docs/assets/shots/05-partition.webp" width="19%" alt="镜像分区">
</p>

---

## 项目简介

Omnix（奥米）是一款面向 Android Root 用户的本地管理工具。它将公开模块索引、已安装模块管理和常用系统工具整合在同一个应用中，并根据设备的 Root 后端与 ROM 特征选择适当的操作路径。

Omnix 的重点不是简单地堆叠功能入口，而是让设备环境、操作能力和执行结果更清楚：先检测当前环境，再展示可用能力；执行系统级操作时，尽可能提供必要的校验、日志和恢复提示。

- **模块发现：** 聚合多个公开模块来源，支持搜索、筛选、收藏和版本查看。
- **模块管理：** 查看 Root / Xposed 模块状态，执行启用、停用、动作脚本和卸载。
- **系统工具：** 提供应用冻结、分区镜像、机型属性管理、应用导出和关键分区备份等功能。
- **设备适配：** 识别常见 Root 后端与 ROM 特征，按实际能力处理操作。
- **本地优先：** 主要系统操作在设备本机执行；网络用于公开索引、文件下载和相关在线服务。

## 功能概览

### 模块仓库

- 聚合 KernelSU 官方、KernelSU-Next、Magisk Alt Repo 等公开索引。
- LSPosed 官方来源采用分页加载。
- 搜索、热门/最新排序、来源筛选、收藏和来源屏蔽。
- 对多个来源中的重复条目进行合并处理。
- 支持查看模块简介和版本信息。

### 已安装模块

- Root 模块与 Xposed 模块分组显示。
- 支持启用、停用、批量操作、执行模块动作脚本和卸载。
- 识别常见 Magisk、KernelSU 系及 APatch 等后端。
- 对可匹配到仓库版本的模块提供更新提示。
- 识别部分待生效状态。

### 系统工具

| 工具 | 说明 |
| --- | --- |
| 应用冻结 | 冻结/启用应用，支持多选和批量操作；可按设备环境选择操作通道。 |
| 镜像分区 | 查看分区信息、导出镜像或写入目标分区；执行前进行必要检查。 |
| 机型属性管理 | 使用预设或自定义系统属性配置，支持备份原值与还原。 |
| 本地刷入 | 选择本地模块 ZIP，显示安装日志并支持安装脚本交互。 |
| LSPosed 相关 | 提供项目内对应的模块入口；具体可用性取决于当前包和设备环境。 |
| 字库备份 | 对设备支持的指定关键分区执行备份与校验。 |
| 应用导出 | 导出已安装应用 APK，包含部分 split APK 场景。 |
| 环境诊断 | 查看 Root 后端、ROM 信息和能力检测结果，导出诊断报告。 |

### 个性化与辅助能力

- 多套应用主题与深浅色显示。
- 模块简介按需翻译，并使用本地缓存减少重复请求。
- 首页展示设备信息、Root 状态与能力检测结果。

> 功能是否可用取决于 Android 版本、ROM、Root 管理器和设备分区布局。请以应用内检测结果为准。

## 界面预览

更多界面截图与功能介绍请访问 [Omnix 产品官网](https://yunyu614.github.io/omnix/)。

## 系统要求

- **最低 SDK：** API 21（Android 5.0）。
- **推荐环境：** 具备正常工作的 Root 管理器和授权能力的 Android 设备。
- **Root：** 浏览公开模块索引不一定需要 Root；模块管理、冻结、分区读写等系统级功能需要相应权限。
- **兼容性：** 不同厂商 ROM、Android 版本和 Root 后端的能力存在差异。最低可安装版本不代表所有功能在旧系统上均可使用。

兼容性详情见 [设备与 Root 后端说明](https://yunyu614.github.io/omnix/guide/compatibility.html)。

## 下载与安装

1. 前往 [GitHub Releases](https://github.com/yunyu614/omnix/releases/latest)。
2. 下载最新发布的 Omnix APK。
3. 按 Android 系统提示完成安装。
4. 首次执行需要 Root 的操作时，确认 Root 管理器弹出的授权请求。

不同签名的构建可能无法覆盖安装。切换构建来源前，请先确认本地数据和配置已备份。

## 从源码构建

当前项目使用 Java、Android SDK Build Tools 与自定义脚本构建。

需要：

- JDK 8 或更高版本；
- Android SDK android.jar；
- Android Build Tools：aapt、d8、apksigner、zipalign；
- 项目使用的 R8/D8 工具包。

~~~bash
git clone https://github.com/yunyu614/omnix.git
cd omnix

export ANDROID_JAR=/path/to/android.jar
export D8_JAR=/path/to/r8.jar

./build.sh
~~~

构建产物：out/Omnix.apk。

主题与图标资源生成脚本：

~~~bash
python3 tools/gen_themes.py
python3 tools/gen_icon_omnix.py
~~~

具体环境变量和签名配置请以仓库当前 build.sh 为准。

## 技术结构

~~~text
app/
├── src/                 # Android Java 原生层
└── assets/www/          # WebView 前端
    ├── js/              # 页面逻辑与 Bridge 调用
    ├── css/             # 应用内样式
    └── ...
docs/                    # 产品官网与使用文档
tools/                   # 主题、图标等构建辅助脚本
build.sh                 # APK 构建入口
~~~

原生层负责 Android API、Root 命令、文件与系统操作；WebView 层负责页面展示和交互，通过受控 Bridge 调用原生能力。

## 安全提示

Omnix 包含 Root 级功能。刷入模块、冻结应用、修改系统属性和写入分区可能导致系统异常、数据丢失或设备无法启动。

- 操作前确认目标应用、模块、镜像和分区。
- 重要操作前备份相关数据和原始分区。
- 不要安装来源不明的模块或 APK。
- 不要将其他机型或其他系统版本的镜像写入当前设备。
- 分享诊断报告前，检查其中是否包含私人设备信息。

详细说明见 [安全与风险](https://yunyu614.github.io/omnix/guide/safety.html)。

## 隐私说明

Omnix 不要求用户注册项目账号。模块索引、文件下载和翻译等在线功能会产生必要的网络请求；系统级操作主要在本机执行。诊断报告由用户主动导出和分享。请在公开分享前自行检查报告内容。

## 参与项目

- [提交 Bug 或功能建议](https://github.com/yunyu614/omnix/issues)
- [查看代码与提交记录](https://github.com/yunyu614/omnix)
- [查看发布版本](https://github.com/yunyu614/omnix/releases)

提交问题时，请附上设备型号、Android/ROM 版本、Root 管理器及版本、Omnix 版本、复现步骤和相关日志。

## 许可证

Omnix 主项目采用 [MIT License](LICENSE)。第三方组件及内置资源的许可证信息请查看 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 免责声明

Omnix 是面向高级 Android 用户的辅助工具，不保证适用于所有设备、ROM 或 Root 管理器。模块内容由其原作者维护。因第三方模块、设备环境、系统限制或用户操作导致的任何问题，请依据相应项目和设备的官方说明处理。

> 注：`main` 分支正在开发 2.5.0，尚未发布；当前最新正式版为 v2.4.8，请以 Releases 为准。
