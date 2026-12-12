# Omnix 审计基线

> 生成时间：2026-12-12
> 分支：`feature/omnix-2.5.0-core-upgrade`
> 基线 commit：`9014ad1`（main）
> 当前版本：`versionCode=92` / `versionName=2.4.9`

## 1. 构建方式

纯命令行构建，无 Gradle：

```bash
bash build.sh
```

依赖：

| 工具 | 路径 | 说明 |
|---|---|---|
| javac | 系统 JDK 8+ | `-source 8 -target 8` |
| d8 | `tools/r8.jar` | `--min-api 21 --no-desugaring` |
| aapt | Android SDK | 打包资源 |
| zipalign | Android SDK | 对齐 |
| apksigner | Android SDK | 签名 |
| android.jar | `tools/android.jar` | 编译 classpath |

产物：`out/Omnix.apk`（约 9 MB）

## 2. 目录结构

```text
omnix/
├── app/
│   ├── AndroidManifest.xml     versionCode 92 / versionName 2.4.9
│   ├── assets/www/             WebView 前端
│   │   ├── index.html
│   │   ├── css/
│   │   └── js/                 boot core env installed repo settings tools ui
│   ├── res/                    资源
│   └── src/com/dsh/modrepo/    Java 原生层
│       ├── Adapt.java          策略层（管理器/ROM/安装命令）
│       ├── Bridge.java         JS↔Java 桥
│       ├── Cfg.java            配置
│       ├── Env.java            环境
│       ├── MainActivity.java   WebView 宿主
│       ├── Modules.java        模块安装/卸载/列表
│       ├── Net.java            HTTP（含单线程下载）
│       ├── Res.java            统一返回格式
│       ├── Rom.java            ROM/冻结/包管理
│       ├── Root.java           Root 管理器探测
│       ├── Shell.java          su 执行
│       ├── Spoof.java          机型伪装
│       └── SysInfo.java        系统信息
├── build.sh
├── keystore/release.jks
├── out/Omnix.apk
└── tools/
```

## 3. 下载入口清单

| 入口 | 文件:行 | 实现 | 问题 |
|---|---|---|---|
| `Net.download()` | `Net.java:72` | `HttpURLConnection` 单线程，从头写 | 无 Range、无断点续传、无校验 |
| `Bridge.fetchFile()` | `Bridge.java:205` | 调 `Net.download`，`emitDl` 回传 | 无任务管理 |
| `repo.js` 下载模块 | `repo.js:696` | `A.fetchFile(id,url,name)` | — |
| `repo.js` 下载管理器 | `repo.js:712` | 同上 | — |
| `tools.js` 下载管理器 | `tools.js:141` | 同上 | — |
| `core.js` 事件 | `core.js:310` | `dlp` → `onDl` | — |

**全部走 `Bridge.fetchFile` → `Net.download`，替换点单一。**

## 4. 安装入口清单

| 入口 | 文件:行 | 实现 | 问题 |
|---|---|---|---|
| `Bridge.installApk()` | `Bridge.java:497` | `pm install -r`（Root 静默） | **不弹图形安装器** |
| `Modules.install()` | `Modules.java:200` | 依次试 `Adapt.installCmd` / `ksud module install` / `magisk --install-module` / `apd module install` | 成功判定用 `r.ok() \|\| has("installed") \|\| has("success")`，不可靠 |
| `Modules.uninstall()` | `Modules.java:249` | `pm uninstall --user 0` / `Adapt.uninstallCmd` | — |

**`Adapt.installCmd` 已按 Root 管理器分流，但 `installApk` 没有图形安装器路径。**

## 5. Root 管理器探测

`Root.java` 检测：`ksud` / `magisk` / `apd`，`Adapt.java` 有对应适配器。

已知设备环境：KernelSU + hybrid_mount 6.2.6 metamodule。

## 6. 现有 Bridge API（下载/安装相关）

```text
fetchFile(id, url, name)      下载
installApk(path)              Root 静默安装 APK
installModule(path)           安装 Root 模块
emit("dlp", json)             下载进度事件
emit("installed", json)       安装结果事件
```

## 7. 前端文件

```text
boot.js      启动
core.js      核心（事件分发、Bridge 包装）
env.js       环境
installed.js 已安装
repo.js      仓库/下载
settings.js  设置
tools.js     工具（管理器下载）
ui.js        UI
```

**下载 UI 在 `repo.js` 和 `tools.js`，无独立下载中心。**

## 8. 与任务书的差异

| 任务书假设 | 实际 |
|---|---|
| 有独立下载中心 | **无**，下载分散在 repo/tools 页面 |
| `Net.download` 单连接 | 确认 |
| `installApk` 用 `pm install -r` | 确认 |
| 有 `rom.js` / `font.js` | **无**，需新建 |
| 有 `download/` `installer/` `rom/` `font/` 包 | **无**，需新建 |
| 有 FileProvider | **无**，需新建 |
| targetSdk | **28**（Android 9），影响 FileProvider 和安装权限 |

## 9. 已知缺陷

1. **APK 下载后不弹安装器** —— `installApk` 走 `pm install -r`，无图形安装器
2. **下载单线程** —— 无 Range、无断点续传、无校验
3. **模块安装成功判定不可靠** —— `has("success")` 可能误判
4. **无任务持久化** —— 进程被杀后任务丢失
5. **无 FileProvider** —— 无法安全共享文件给安装器

## 10. 新增依赖评估

| 需求 | 方案 | 体积 |
|---|---|---|
| FileProvider | **自己实现 ContentProvider**（不引 androidx.core） | ~150 行 |
| 下载引擎 | 纯 Java `HttpURLConnection` + `RandomAccessFile` | 0 |
| ROM payload 解析 | Go 二进制（`payload-dumper-go`） | 待构建 |
| MTZ 生成 | 纯 Java `ZipOutputStream` | 0 |

**不引入 Gradle / Kotlin / Room / WorkManager / androidx。**

## 11. 开发计划

| 阶段 | 内容 | 优先级 |
|---|---|---|
| 0 | 审计（本文档） | — |
| 1 | APK 图形安装器 + 文件类型分流 + 模块安装验证 | P0 |
| 2 | 统一下载引擎（多线程 Range + 断点续传 + 校验） | P0 |
| 3 | ROM 分区提取 | P1 |
| 4 | TTF/OTF → MTZ | P1 |
| 5 | 回归 + 发布 | — |

## 12. 回滚方法

```bash
git checkout main
bash build.sh
```

已发布版本 2.4.9 在 GitHub Release。
