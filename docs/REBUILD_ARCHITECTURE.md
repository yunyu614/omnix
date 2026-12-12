# Omnix 全面重构基线与执行规范

> 新分支：`rebuild/omnix-clean-ui-core`
> 基线：`main`
> 目标：不沿用旧页面的信息架构与视觉布局；按真实功能重新设计 UI、下载/安装/固件处理链，并完成真机验收。
> 重要：本文件是执行规范，不代表其中功能已实现或已通过真机测试。

## 1. 分支与基线

- GitHub 默认分支为 `main`。
- `feature/omnix-2.5.0-core-upgrade` 相比当前 `main` 落后 3 个提交，未领先；不得将它视为更新基线。
- 官网分支不参与 App 核心重构。
- 本轮所有改动在 `rebuild/omnix-clean-ui-core`，验收后再提 PR，不直接覆盖 main。

## 2. 已确认的代码问题

### 2.1 直链下载完成后错误弹出模块安装

代码证据：
- `newdl.js` 调用 `A.fetchFile(...)`，没有为任务登记“仅下载”完成处理器。
- `Bridge.fetchFile()` 将所有任务以 `"repo"` 类型入队，并立即启动。
- `tools.js:onDl()` 在 `dlt.state === "done"` 且找不到 `dlWaiters` 时调用 `askInstall()`。
- `askInstall()` 只判断 APK；非 APK 一律按模块刷入提示处理。

必须改为显式任务意图，不得根据扩展名猜用户想做什么：
- `DOWNLOAD_ONLY`：只下载、保存、校验；完成后只显示文件和“打开/分享”，绝不自动弹安装。
- `DOWNLOAD_AND_INSTALL_APK`：仅模块仓库 APK 下载入口可选择此意图。
- `DOWNLOAD_AND_INSTALL_MODULE`：仅模块仓库 Root 模块入口可选择此意图。
- `FIRMWARE_SOURCE`：ROM/OTA 固件下载，完成后进入固件解析流程，不进入安装器。
- `PAYLOAD_REMOTE`：远程 OTA 解析 / 选分区提取。
- `THEME_PACKAGE`：MTZ 生成 / 导入流程。
- 所有意图在任务创建时确定并持久化；完成事件携带 taskId + intent + fileKind + path + status。
- 下载中心的通用“粘贴链接”默认永远是 DOWNLOAD_ONLY。

### 2.2 下载 UI 与下载逻辑重复

- `newdl.js` 有独立直链提交逻辑。
- `repo.js:dlStart()` 也实现下载任务提交与等待者管理。
- `tools.js` 管理下载事件和安装弹窗。
- `index.html` 同时存在旧 `p-dl` 表单和 `nd-*` 表单入口，页面职责重叠。

必须收敛为唯一 DownloadRepository / DownloadManager / DownloadCenter：
- 一个原生任务 API。
- 一个前端任务 store。
- 一个事件订阅器。
- 一个下载中心 UI。
- 模块下载、普通直链、ROM 固件下载都调用同一个下载核心，但传入不同 intent 和文件类型策略。
- 删除旧重复实现和失效入口，不能保留两个下载表单。

### 2.3 线程数设置顺序错误风险

`newdl.js` 当前先调用 `fetchFile()` 启动任务，再调用 `downloadThreads()` 修改线程数。线程数可能已经被当前任务读取，导致 UI 选项与实际任务不一致。

必须把线程数作为 enqueue 参数传入：`enqueue(url, destination, fileName, intent, threadCount)`。不允许通过全局设置事后修改已启动任务。

### 2.4 Payload 远程链接实现错误 / 未验证

当前 `Bridge.payloadList()` 将 HTTP URL 原样交给 `PayloadEngine.list()`，而 `PayloadEngine.list()` 将其作为命令行输入路径传给当前 ssut CLI。

当前 spike 文档采用的 `ssut/payload-dumper-go` CLI 示例输入是本地 payload.bin 或本地 OTA ZIP；其 README 说明支持本地文件 / ZIP 原包，不足以证明该 CLI 支持 HTTP URL。不能把“传入 URL 字符串”当作远程 URL 已支持。

优先评估 `xishang0128/payload-dumper-go`：
- README 明确列出 HTTP URL、ZIP、本地文件输入。
- 提供 list / metadata / extract 命令及 Go 库接口。
- 仓库：https://github.com/xishang0128/payload-dumper-go
- README：https://github.com/xishang0128/payload-dumper-go/blob/master/README.md

但不能仅凭 README 就宣称真机可用。必须锁定 commit，审计代码与许可证，验证 arm64 Android 普通应用进程内执行、TLS、重定向、Range、鉴权、User-Agent、取消、输出路径和大文件行为。

如果该引擎的远程 HTTP 支持不满足官方 CDN 的行为，则在 Omnix 下载层实现明确的 HTTP Range / 下载到本地缓存适配，再交给本地解析引擎。禁止把 URL 当成本地文件路径传递。

### 2.5 Payload 执行环境与打包路径不一致风险

当前仓库同时存在以下实现假设：
- `build.sh` 将 `app/lib/arm64-v8a/libpayload_dumper.so` 打包进 APK 的 `lib/`。
- `AndroidManifest.xml` 设置 `extractNativeLibs=true`。
- `PayloadEngine` 从 `ApplicationInfo.nativeLibraryDir` 找 `libpayload_dumper.so`。
- 如果该文件不可执行，`ensureBinary()` 会尝试打开 `assets/payload/libpayload_dumper.so`，但当前构建脚本并未把 `app/lib` 同时打包到该 assets 路径。
- 当前 `Proc.start()` 将 `TMPDIR` 固定到 `/data/local/tmp`；普通应用 UID 通常无权在该目录创建文件。
- 当前二进制只有 `arm64-v8a` 路径，必须在不匹配 ABI 时给出明确错误，不可崩溃。

必须真机验证：
1. APK 安装后 `nativeLibraryDir` 的实际路径、文件大小、权限、SELinux 拒绝情况。
2. `ProcessBuilder` 能否执行该文件，捕获 stdout/stderr 和 exit code。
3. 二进制是可执行 ELF，而非 Android linker 试图加载的共享库。
4. `TMPDIR` 必须指向应用可写缓存目录，例如 `cacheDir` 下专用目录；不能硬编码 `/data/local/tmp`。
5. 首次启动、升级覆盖、清缓存、低空间、无执行权限、错误 ABI 场景。
6. 当前仓库中的二进制约 19 MB（以实际文件为准），而 spike 文档写 9.8 MB；必须记录 SHA-256、来源 commit、构建参数、压缩前后体积，解决产物与文档不一致。

### 2.6 Payload 进度回调已失效

当前 `PayloadEngine.Proc.readStream()` 只把 stdout/stderr 写入 StringBuilder，存在 `if (false) {}` 死代码；没有有效逐行进度回调。相关 line callback 字段/逻辑如存在应删除或重建，不能保留空壳。

要求：
- stdout/stderr 分别消费，避免子进程管道阻塞。
- 输出采用有界缓冲，不能无限增长。
- 按锁定版本 CLI 的 machine-readable 协议解析进度。
- 解析不到进度时显示“正在处理”，不能伪造百分比。
- 最终退出码、输出文件存在、长度、哈希校验共同决定成功状态。

### 2.7 Bridge 事件无法可靠关联请求

当前 `MainActivity.emit(event, payload)` 使用事件名 + JSON 字符串协议；`Bridge` 的异步结果多依赖业务 id，Payload 的 `pay_list` 等事件没有统一 requestId。并发解析、重复点击、页面切换时可能错配。

重构统一协议：
```json
{
  "protocolVersion": 1,
  "requestId": "请求唯一 ID",
  "taskId": "后台任务 ID，可为空",
  "event": "progress|result|error|state",
  "operation": "payload.list",
  "state": "running|completed|failed|cancelled",
  "sequence": 1,
  "payload": {},
  "error": {"code": "稳定错误码", "message": "可读原因"}
}
```
- 所有请求由前端生成 requestId，原生层原样回传。
- 后台长任务另外使用 taskId；requestId 负责一次请求应答，taskId 负责长期任务状态。
- 每个任务 sequence 单调递增，旧事件不得覆盖新状态。
- UI 订阅以 taskId 为键，页面退出不取消任务。
- 旧事件协议在迁移期做适配层，完成后删除，不允许新旧协议混用。

### 2.8 Java / 构建约束

当前构建：
- `javac -source 8 -target 8`
- D8：`--min-api 21 --no-desugaring`
- Manifest：`minSdkVersion=21`、`targetSdkVersion=28`
- 不引入 Gradle / Kotlin / AndroidX，除非先提交独立迁移方案并评估构建成本。

Java 原生层必须避免 lambda、方法引用及依赖 desugaring 的 Java 8 API。使用匿名内部类、传统循环和 API 21 可用的接口。CI 增加源码扫描，发现 `->`、`::` 等 Java lambda / 方法引用语法即失败（需排除注释和字符串，不能简单误报）。每次修改必须用现有 build.sh 真正编译。

## 3. ROM 官方链接与分区提取：正确产品流程

目标不是“输入任意 URL 后让 payload CLI 猜”。目标是用户选择官方固件，Omnix 自动识别包型并列出真实可用分区，用户只下载所需镜像。

### 3.1 官方来源

第一阶段优先支持 Xiaomi / REDMI / POCO：
- 官方入口：Xiaomi Community ROM Downloads（Recovery / Fastboot ROM）。
- 官方说明：https://new.c.mi.com/global/post/101089
- ROM 下载门户：https://new.c.mi.com/global/miuidownload/index
- 固件文件应指向 Xiaomi 官方 CDN / 官方下载域名。
- 可参考第三方目录发现版本和链接，但第三方目录不得被标注为官方；最终下载 URL 必须核验主机、TLS、文件名、设备代号、地区和版本信息。
- 不得把当前设备的地区、机型或版本当作所有用户的默认值；首页系统识别可作为预选条件，用户必须能确认和修改。

### 3.2 来源选择页

工具 → 固件与分区 → 官方 ROM：

1. 自动读取当前设备品牌、型号、device codename、ROM region、Android 版本、当前构建号。
2. 提供品牌 / 机型 / 地区 / ROM 类型 / 版本筛选。
3. 展示 Recovery ROM、OTA 包、Fastboot ROM，清晰区分完整包和增量包。
4. 每条记录显示版本、Android 版本、地区、发布时间、文件大小、包型、官方链接域名、校验信息（有则显示）。
5. 允许粘贴官方直链作为自定义来源。
6. URL 只用于下载或远程解析，不能触发 APK / 模块安装器。

### 3.3 包型适配

- OTA ZIP / payload.bin：读取 payload manifest，列出实际分区；优先支持远程 Range 读取，仅请求 metadata 和所选分区所需数据。
- Recovery ZIP：检查内部是否含 payload.bin；若是，走 payload 引擎。
- Fastboot ZIP / TGZ：读取归档目录，查找实际存在的 `images/*.img`，如 `init_boot.img`、`boot.img`、`vendor_boot.img`、`vbmeta.img` 等；不要将 Fastboot 包误传给 payload-dumper。
- 其他封装：明确标记暂不支持，不能无限加载。
- 归档条目读取必须防 ZIP Slip、路径穿越、恶意超大条目和重复文件名。

### 3.4 只提取单个分区

用户选中 ROM 后，优先显示可用分区：
- 分区名称、来源包内路径、镜像大小、压缩 / 未压缩状态、校验状态。
- 用户选 `init_boot` 时只下载或提取 `init_boot.img`。
- 若官方包是 payload OTA，则按 manifest 定位 operation data 并获取所需块。
- 若是 Fastboot 归档，则通过远程 ZIP/TAR 索引和 HTTP Range 定位单个镜像条目；服务端不支持 Range 时明确提示需下载完整包。
- 分区不存在时明确显示“该版本未包含 init_boot”，不允许用 boot.img 冒充。
- 输出文件名保留原分区名、设备代号、ROM 版本；不覆盖已有文件。
- 完成后显示来源 URL、ROM 版本、镜像大小、SHA-256、提取方式和验证结果。
- 只读提取，不自动刷写；刷写必须是独立、显式、有二次确认的未来功能。

### 3.5 任务状态

分离“固件下载”和“分区提取”两种任务：
- 固件下载：连接、探测、下载、暂停、续传、校验。
- 分区提取：读取索引、解析 metadata、定位分区、读取数据、解压、校验、导出。
- 两者显示真实进度和不同错误码。
- 不支持 Range、CDN 403、重定向、过期 URL、鉴权、网络中断、源文件变化都要有可读错误。

## 4. 全新 UI 信息架构

必须删除旧页面布局，不按旧页面名称、顺序和卡片位置迁移。先列出现有功能清单，再按用户任务重新分组。保留可用能力，移除重复入口、失效按钮和未经验证的宣传。

底部固定四个主入口：

### 首页
极简设备状态面板：
- 设备品牌 / 型号 / 代号。
- Android、ROM 名称与版本、内核、架构。
- Root 管理器名称、版本、授权状态。
- 仅展示少量真实状态摘要：已安装模块数、后台任务数、异常提醒。
- 详细信息折叠。
- 不放模块瀑布流、宣传图、工具卡片大集合、资讯内容。
- 首屏先读缓存，后台异步刷新；失败时显示上次更新时间和错误。

### 模块
仅模块相关：
- 发现：聚合仓库、搜索、筛选、详情、版本、更新日志。
- 已安装：状态、启停、卸载、模块信息。
- 收藏。
- 模块下载任务走统一下载中心；模块安装动作只由明确的“安装模块”用户操作触发。

### 工具
采用紧凑分类列表，避免大卡片瀑布流：
- 固件与分区：官方 ROM、OTA / Fastboot 解析、分区单独提取、分区文件管理。
- 备份与恢复：字库备份、现有分区备份能力。
- 字体与主题：字体检查、MTZ 制作、主题包管理。
- 应用管理：冻结 / 解冻、APK / Split APK 导出。
- 系统管理：镜像分区、机型属性、Root / ROM 诊断。
- 下载中心作为工具页顶部任务入口或全局任务入口，但只保留一套 UI。

### 我的
- 关于、版本、更新、反馈、许可证。
- 权限管理：Android 运行时权限与 Root 管理器授权分开呈现。
- 外观：浅色 / 深色 / 跟随系统、主题色、动态取色（实际支持才显示）。
- 下载设置、缓存、日志、隐私与高级设置。

### 视觉与交互约束
- 旧 CSS、旧页面结构不作为新设计基础；可复用可靠的业务逻辑和原生服务。
- 重新定义排版、导航、字号、间距、列表密度、状态颜色、弹窗、空状态和错误态。
- 不要所有页面统一套同一张大卡片。
- 首页信息面板、模块列表、工具分类列表、我的设置列表，四种页面采用不同的内容呈现方式。
- 以手机单手操作为优先，窄屏、字体放大、深色模式均需验收。
- 页面切换不重建 WebView；后台任务状态不因切页丢失。

## 5. 功能盘点与迁移原则

先扫描全部 HTML / JS / Java / Manifest / build 脚本，生成：
- 功能名称、入口、调用链、权限、数据源、当前状态。
- 可保留逻辑、重复逻辑、失效逻辑、未验证逻辑。
- 不允许仅根据旧页面名字推断功能是否存在。
- 未实现或未验证功能不能展示为已完成。
- 迁移一个功能后删除旧入口，避免新旧 UI 双轨并存。

现有功能至少盘点：
- 仓库聚合、搜索、筛选、收藏、翻译。
- 模块下载、安装、启停、卸载、更新提示。
- 手动直链下载、下载任务、暂停 / 继续 / 取消、历史记录。
- APK 安装、Root 模块安装、LSPosed APK / 框架 ZIP 分流。
- 官方 ROM / OTA / Fastboot 包解析。
- 分区提取与导出。
- 字库备份、字体解析、MTZ 生成 / 导入。
- 应用冻结、APK 导出。
- 镜像分区、机型属性管理、环境诊断。
- 主题、图标、权限、缓存和日志。

## 6. 自动化测试与真机验收

### 下载测试
建立本地 HTTP 测试服务器，覆盖：
- 支持 / 不支持 Range。
- 200 / 206 / 416。
- Content-Length 缺失或错误。
- ETag 变化。
- 重定向、403、404、429、5xx。
- 断网恢复、暂停续传、进程被杀恢复。
- 磁盘不足、同名文件、取消和多任务。
- URL 直链下载完成后绝不弹安装器。
- 模块仓库 APK / Root ZIP 仅在用户确认安装时进入安装流程。

### Payload / ROM 测试
- 真实 Xiaomi 官方 Recovery OTA ZIP。
- 真实 Xiaomi 官方 Fastboot TGZ / ZIP。
- 官方直链 HTTP Range。
- 只提取 init_boot / boot / vendor_boot 等实际存在分区。
- 分区不存在、包损坏、过期链接、CDN 重定向。
- 完整包、增量包、有无旧镜像、差分算法不支持。
- 大文件、取消、低空间、校验失败。
- 输出大小、SHA-256、文件头和来源信息可复核。

### 真机硬门槛
- 至少一台 ARM64 Android 真机。
- 测试安装后的 nativeLibraryDir 执行。
- 测试真实下载和断点续传。
- 测试真实官方固件 URL。
- 测试单分区提取并校验。
- 测试 APK 系统安装界面和 Root 模块安装。
- 测试四栏 UI、权限、主题、切页、后台任务。
- 未通过的项目明确标记 BLOCKED / NOT TESTED，不得合并为 PASS。

## 7. 交付物

- 全新四栏 UI 与完整页面。
- 功能清单和迁移矩阵。
- 下载 / 安装类型状态机设计与实现。
- ROM 来源适配器和包型识别。
- Payload 引擎选型报告、commit、SHA-256、许可证。
- 下载本地 HTTP 测试报告。
- 真机测试报告和日志。
- 构建产物 APK。
- 未完成 / 不支持事项列表。
- PR 只在自动化通过、关键真机项目有证据后提交。

**不可妥协的规则：普通 URL 下载默认只下载；ROM 永远不是模块；APK / Root ZIP / MTZ / OTA ZIP / Fastboot ROM 必须分流；分区列表来自实际固件；不允许伪造进度和成功状态；编译通过不等于真机通过。**
