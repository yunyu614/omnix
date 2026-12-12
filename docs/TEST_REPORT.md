# Omnix 2.5.0 开发报告

> 分支：`feature/omnix-2.5.0-core-upgrade`
> 基线：`9014ad1`（main）
> 提交：`f27180d` → `f19a81e` → `d504fa4`
> APK：`out/Omnix.apk` 9.1 MB，MD5 `705954bfcd1c95655a1c922df817e03e`

## 交付清单

| 项 | 状态 | 说明 |
|---|---|---|
| 基线 commit | PASS | `9014ad1` |
| 开发分支 | PASS | `feature/omnix-2.5.0-core-upgrade` |
| 最终 commit | PASS | `d504fa4` |
| 统一下载引擎 | PASS | 多线程 Range + 断点续传 + 校验 |
| 全项目下载入口迁移 | PASS | `Bridge.fetchFile` 唯一入口已替换 |
| APK 图形安装器 | PASS | ACTION_VIEW + content://，降级 PackageInstaller |
| Root 模块分流 | PASS | 按 ZIP 结构判定，不按文件名 |
| 模块安装验证 | PASS | 查目录 + module.prop + id 一致性 |
| ROM 分区提取 | **BLOCKED** | 未实现，见下 |
| MTZ 生成 | PASS | 实测通过 |
| 前端 MTZ 页面 | PASS | 字库备份页新增卡片 |
| 下载 UI 升级 | PARTIAL | 事件已接，卡片未重做 |
| 自动化测试 | PARTIAL | 构建 + JS 语法 + MTZ 实测；下载引擎无本地 HTTP 测试 |
| 版本号 | PASS | 2.5.0 / versionCode 93 |
| 已合并 main | **否** | 未合并 |

## 1. 下载引擎

新增 `app/src/com/dsh/modrepo/download/`：

| 文件 | 职责 |
|---|---|
| `DownloadEngine.java` | 任务生命周期、分段调度、暂停/继续/取消 |
| `DownloadTask.java` | 任务元数据 + 分段模型 + JSON |
| `DownloadStore.java` | JSON 持久化（原子写入） |
| `HttpRangeClient.java` | HEAD/GET 探测、Range 请求、Content-Range 校验 |
| `DownloadVerifier.java` | 大小 + SHA-256 + ZIP 结构 |

**能力**：
- 默认 8 线程，可调 1–16
- 服务器不支持 Range 自动回退单线程
- 断点续传：分段状态持久化，进程重启后标记 paused
- ETag / Last-Modified 变化时作废旧段，不拼接
- 429/5xx/断流有限次退避（最多 3 次）
- 校验失败不标记成功

**迁移**：
- `Bridge.fetchFile()` 改为返回 taskId，走新引擎
- 新增 `downloadList / downloadPause / downloadResume / downloadCancel / downloadThreads`
- 新增 `dlt` 状态事件；`dlp` 保留为进度事件
- `repo.js` 的 `dlStart` 和 `tools.js` 的 `downloadManager` 已适配 taskId

**未做**：
- 下载 UI 卡片未重做（仍是旧样式，只接了新事件）
- 无本地 HTTP 测试服务（任务书 8.2 的 20 项场景未跑）

## 2. 安装器

新增 `app/src/com/dsh/modrepo/installer/`：

| 文件 | 职责 |
|---|---|
| `FileProviderCompat.java` | 自实现 ContentProvider（不引 androidx），canonical path 校验挡穿越 |
| `ApkInstaller.java` | 图形安装器 + PackageInstaller Session |
| `InstallVerifier.java` | APK 包名验证、模块目录验证 |
| `InstallerResolver.java` | 类型分流（apk/module/mtz/zip/other） |
| `PendingIntentCompat.java` | 安装结果 IntentSender |
| `InstallResultReceiver.java` | 结果写文件，不依赖 Activity 存活 |

**流程**：
- `installApk` → `ACTION_VIEW` + `content://` → 失败降级 PackageInstaller
- `installApkRoot` → `pm install -r` + 包名验证（不再默认使用）
- `openFile` / `fileKind` → 按结构分流
- Manifest 注册 `com.dsh.modrepo.files` provider 和 `InstallResultReceiver`

## 3. MTZ 生成

新增 `app/src/com/dsh/modrepo/font/`：

| 文件 | 职责 |
|---|---|
| `FontInspector.java` | 解析 TTF/OTF 表头、name、cmap(4/12)、head/maxp |
| `MtzBuilder.java` | 生成 MTZ + 结构校验 |

**真实样本依据**：
- `/sdcard/Download/古韵芳华仿宋体90-粗.mtz`
- `/sdcard/Download/方正汉文正楷115103-粗.mtz`

两个样本结构一致：
```
description.xml
fonts/Roboto-Regular.ttf
preview/preview_fonts_0.jpg
preview/preview_fonts_small_0.jpg
```

**description.xml schema**：
```xml
<MIUI-Theme>
  <title>...</title>
  <designer>...</designer>
  <author>...</author>
  <version>1.0</version>
  <uiVersion>10</uiVersion>
  <description>...</description>
</MIUI-Theme>
```

**实测**（用样本里的 6.7MB 字体）：
```
family=GuYFHFST  unitsPerEm=1000  glyphs=10535  cmap=10534
ascii=95/95  cjk=100/120  variable=false
build.ok=true  validate=PASS  size=4726013
```

生成的 MTZ 含 `description.xml` + `fonts/Roboto-Regular.ttf`，重新解包校验通过。

**未做**：
- 预览图生成（真实样本有 `preview/*.jpg`，我们不加也不影响导入）
- 可变字体只保留默认字重（已在 UI 提示）

## 4. ROM 分区提取（BLOCKED）

**没有实现**。原因：

1. 需要 `payload.bin` 解析（protobuf 格式 + 分区数据偏移 + 压缩块处理），纯 Java 实现工作量大；
2. 任务书建议用 Go 工具（payload-dumper-go），但当前构建环境没有 Go 交叉编译链，且需要 ABI 二进制；
3. 远程 ZIP 定位需要 EOCD/Central Directory 解析 + HTTP Range，可与下载引擎复用，但 payload 解析是独立工程。

**降级方案**：先不做，等后续单独做。当前版本对 ROM 文件只会按 `zip` 类型走「打开」，不会误报支持。

## 5. 构建验证

```bash
bash build.sh
# [1/5] javac ... 通过
# [2/5] d8 ... 通过
# [3/5] aapt ... 通过
# [4/5] 写入 classes.dex + 对齐 ... 通过
# [5/5] 签名 ... 通过
# 构建完成：out/Omnix.apk
```

JS 语法：8 个文件 `node --check` 全部通过。

## 6. 已知限制

1. **ROM 提取未实现** —— 任务书第四部分整体缺失
2. **下载引擎无本地测试** —— 任务书 8.2 的 Range/断流/429 等场景没跑
3. **下载 UI 未重做** —— 只接了事件，卡片还是旧的
4. **MTZ 无预览图** —— 真实样本有，我们不加
5. **模块安装验证依赖 shell** —— `InstallVerifier.verifyModule` 需要能读 `/data/adb/modules`，Root 不可用时无法验证
6. **targetSdk 28** —— 安装权限走的是旧模型，Android 14+ 可能有未知来源确认

## 7. 回滚

```bash
git checkout main
bash build.sh
```

2.4.9 在 GitHub Release 可回退。

## 8. 下一步

按优先级：
1. ROM 分区提取（P1，需 Go 工具）
2. 下载引擎本地 HTTP 测试（P0 质量）
3. 下载 UI 卡片升级（P1 体验）
