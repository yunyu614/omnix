# Omnix 2.5.0 — DSH Go 接手执行单

> 目的：把当前已确认的代码状态、构建进度、已知缺陷、目标架构和验收标准完整交给 DSH Go。本文是执行依据；不要把尚未验证的能力标记为完成。
>
> 当前仓库：`yunyu614/omnix`
> 交接分支：`rebuild/omnix-v3-foundation`
> 当前已知基线：`main` 的 `be8f9c6e6dc1cc9f6767f03d89102955a82e6b87`
> 已知状态：交接分支此前与 main 完全一致（ahead=0、behind=0）；除本交接文件外，不应假设分支已有重构实现。

---

## 0. 先做的事：冻结基线、检查仓库、建立可复现构建

1. 拉取 `main` 和 `rebuild/omnix-v3-foundation`，检查最新 HEAD；不要依赖本文中的旧 SHA 盲目覆盖更新。
2. 对比两个分支，确认差异。若 main 已有新提交，以最新 main 为基准更新交接分支；不得强推覆盖他人提交。
3. 记录当前项目结构、构建脚本、Manifest、min/target SDK、Java 语言级别、所有第三方二进制来源与 SHA-256。
4. 不要把交接文档提交描述成“完成重构”或“完成构建”。
5. 建立一条从干净 checkout 到可验证 APK 的自动构建流程，构建日志和产物归档。

### 已知构建环境限制与阶段结果

- 当前源码压缩包：`omnix-src-2.5.0.tar.gz`，包含项目源码和 `app/lib/arm64-v8a/libpayload_dumper.so`（约 19.36 MB）。
- 项目不是标准 Gradle 工程，现有 `build.sh` 采用 javac、D8、aapt、zipalign、apksigner 流程。
- 项目当前编译约束：`minSdkVersion=21`、`targetSdkVersion=28`、Java 8 源/目标级别、D8 使用 `--no-desugaring`。不得擅自加入依赖 desugaring 的 API、lambda 或方法引用，除非同步升级/验证构建策略与最低系统版本。
- 提供的 `omnix-toolchain-arm64.tar.gz` 与 `omnix-toolchain-light.tar.gz` 中的 aapt/aapt2/zipalign 均为 Linux AArch64 ELF；当前构建容器为 x86_64，不能直接执行。两个工具包不是 x86_64 工具链。
- 已经实际完成：27 个 Java 源文件在提供的 android.jar 下 javac 编译成功；添加 javac `-parameters` 后，提供的 R8/D8 成功输出 `classes.dex`（约 182,508 bytes）。
- 不加 `-parameters` 时，当前所给 R8/D8 版本在解析若干 class 的参数元数据时抛出内部 NPE。请查清原因并将可复现修复正式纳入构建脚本；不要只保留临时手工命令。
- 尚未完成：资源打包、DEX/资源合并、原生库打包、zipalign、签名、APK 结构验证、安装验证、真机运行验证。当前没有可交付的完整 APK。
- `android.jar` 和 `r8.jar` 来自用户提供的 ARM64 工具链包；aapt/zipalign 也需改为与实际构建主机匹配的官方/可信构建工具。优先固定版本与校验和。不要在 x86_64 runner 上执行 AArch64 ELF。
- 当前 build.sh 默认签名密码是硬编码的开发默认值。正式发布必须区分 debug/release 签名，不能把私钥或密码提交进仓库；没有用户正式 keystore 时只能生成明确标记的测试签名 APK。

### 构建任务

- [ ] 修复/升级构建工具链，明确每个工具版本、来源、主机架构、SHA-256。
- [ ] 将 `javac -parameters` 或等价兼容处理写入正式构建流程，并解释它对 D8 的必要性。
- [ ] 检查 `aapt` 参数与项目资源格式兼容性；如果旧 aapt 不支持当前参数，统一选择兼容工具版本。
- [ ] 构建出 unsigned APK、aligned APK、signed APK。
- [ ] 用 apksigner verify 检查签名；用 zipinfo/unzip -t 检查 ZIP 完整性；检查 Manifest、DEX、assets、lib/arm64-v8a 条目。
- [ ] 校验 APK 中 native library ABI、ELF class、动态依赖、执行权限与安装解压行为。
- [ ] 输出 build.log、依赖清单、SHA-256、版本号、Git commit、构建时间和产物下载链接。
- [ ] 若构建工具链只能在 ARM64 环境运行，建立 ARM64 runner；不要通过伪造平台标签绕过架构限制。
- [ ] 区分“构建成功”“模拟/静态验证成功”“真机安装成功”“真机功能成功”。

---

## 1. 产品目标与重构边界

项目目标已明确调整为：**优先面向小米 / Xiaomi HyperOS 设备的模块管理与系统工具应用**。优先保证功能闭环、可靠性和可维护性，不以最小 APK 体积为首要目标。代码应保留已确认可用的实现；核心架构可以重做。兼容多个 Root 管理器是目标，但必须通过适配器和真实环境验证，不得只根据管理器名称推断支持。

重构时：
- 先盘点现有功能与入口，标记“已验证可用 / 有条件可用 / 未验证 / 已损坏 / 重复实现”。
- 不要为了视觉改版把尚可用的业务逻辑删掉；也不要把未经验证的旧代码直接搬入新架构。
- 不要擅自修改用户设备、刷写分区、安装模块或执行任何不可逆操作。
- 每个高风险操作都要有明确确认、前置条件、执行日志、失败回滚和恢复说明。
- 所有耗时任务放后台执行；UI 不得因扫描、下载、解析或 Root 命令阻塞。

---

## 2. 全新四页信息架构（不是只换主题/间距）

用户明确要求：从 0 重新规划排列，主页简洁；第二页模块；第三页放全部功能；最后一页关于、权限、主题等。保留四个底部导航，不增加第五栏。

### 第 1 页：首页（简洁系统概览）

展示：
- 设备品牌 / 机型 / Android 版本 / ROM 版本
- 内核版本、CPU 架构
- Root 状态、Root 管理器类型和版本
- 已安装模块数量、必要的运行状态

要求：
- 首屏信息精简、层级清楚；不放大块工具入口墙、下载表单、资讯流。
- 设备信息缓存优先显示，后台异步刷新；加载失败明确显示未知/不可用，不要卡白屏。
- 高级诊断信息折叠展示，避免默认堆满日志。
- 对 Root 状态做只读探测，不把“检测到 su 文件”直接等同于 Root 授权可用。

### 第 2 页：模块

功能：
- 已安装 / 仓库发现 / 收藏（可以采用页内分段切换）
- 多仓库聚合、搜索、分类筛选、详情
- 模块版本、作者、描述、兼容信息、下载来源与校验信息
- 安装、更新、启用、停用、卸载（需适配不同 Root 管理器）
- 候选页面：展示扫描/索引找到但尚未加入主页/主列表的仓库或模块候选，用户自己决定添加；不要自动把所有候选塞进主页
- 下载任务与模块安装状态必须分离；下载完成不代表安装。

### 第 3 页：工具（把功能完整收纳进来）

按分类组织，避免堆成杂乱入口列表：

**固件与分区**
- 官方 ROM / OTA 链接识别
- 固件包下载
- OTA payload 分区列表与提取
- Fastboot ROM 镜像包解包与提取
- 单独 .img 文件下载、校验、保存、分享

**备份与恢复**
- 字体备份 / 恢复
- 分区数据备份 / 恢复（明确权限、风险、分区兼容性）
- 备份校验、历史记录、恢复前确认

**字体与主题**
- 字体文件检查
- 字体转 MTZ
- 文件结构、格式、完整性校验
- 不得未经验证就声称支持所有字体格式或 ROM

**应用管理**
- 应用冻结 / 解冻（先明确支持的实现与系统限制）
- APK / Split APK 导出
- 包信息与导出结果校验

**系统管理**
- 镜像分区信息
- 机型属性查看
- Root / ROM 诊断
- 诊断默认只读；写入类操作必须独立确认

### 第 4 页：我的

- 关于、版本信息、更新日志
- 权限管理、Root 授权状态
- 浅色 / 深色 / 跟随系统
- 动态取色（仅在真实支持时显示）
- 下载设置、缓存管理、日志、反馈
- 隐私说明、开源许可、第三方组件声明

---

## 3. 核心架构要求

### 3.1 Root 管理器适配层

统一定义能力接口，不要在 UI 和业务代码中散落管理器名称判断。至少区分：
- Root shell 执行
- 模块列表与模块目录
- 模块安装 / 启用 / 停用 / 卸载
- Root 授权状态 / 授权请求
- 挂载后端与模块 API 能力
- 管理器版本 / API 版本

每个适配器返回明确 capability 和 unsupported reason。先检测真实接口与版本，再决定调用。支持范围按实际验证矩阵发布，不要宣称“全 Root 管理器通用”。

### 3.2 统一任务与事件协议

所有下载、Payload 解析、镜像解包、备份等长任务统一有 requestId/taskId、状态机、进度、取消、错误、恢复能力。推荐事件结构：

```json
{
  "event": "payload.list.completed",
  "requestId": "unique-request-id",
  "taskId": "unique-task-id",
  "state": "completed",
  "data": {},
  "error": null
}
```

要求：
- 异步调用有 requestId；持续任务有 taskId。
- 前端只更新匹配的任务，不允许多个任务事件串线。
- 页面退出不取消任务；重新进入可通过 taskId 查询状态。
- 任务状态至少 queued / running / paused / cancelling / cancelled / failed / completed。
- 进度未知时显示“处理中/进度未知”，严禁伪造百分比。
- 取消必须终止相关子进程及其子进程树，并清理临时文件。
- 错误应包含阶段、可读原因和可操作建议，不吞异常。

### 3.3 UI 与原生桥接

- JS 只能通过明确、版本化的 Bridge API 调用原生能力。
- 所有异步返回均有 requestId；所有事件有 taskId。
- 对参数进行类型、范围、路径和权限校验。
- 避免同步执行长时间 Root 命令。
- 防止重复点击导致重复任务；提供幂等控制。
- 页面启动时优先呈现可用缓存，后台更新数据。
- WebView 不允许加载不可信网页后仍暴露高权限桥接接口。

---

## 4. 下载中心必须重做成单一服务

现有下载入口重复：`p-newdl` / `newdl.js`、`p-dl` 中另一处直链输入（`settings.js`）、`repo.js` 的 `dlStart()`。统一为 DownloadService + DownloadTask + DownloadCenter。所有功能入口只提交下载任务，不自行实现网络下载。

### 4.1 致命行为缺陷（必须先修）

当前审计发现：
- `Bridge.fetchFile(id,url,name)` 将手动下载任务统一设为 `source="repo"`，缺少 artifactType / postAction。
- 下载完成事件 `onDl()` 在没有 `dlWaiters` Promise waiter 时调用 `askInstall(path,name)`。
- 手动直链下载入口没有建立 waiter，导致下载普通 ROM / 镜像 ZIP 也可能触发默认安装流程。
- 禁止根据文件扩展名 `.zip` 判断 Root 模块。

修复原则：
1. 下载完成本身永远不能默认安装。
2. 每个任务必须有显式 artifactType 和 postAction。
3. ROM / OTA / Fastboot / payload / img / generic 默认 postAction=none。
4. 只有用户明确点击“安装模块”并再次确认，Root 模块 ZIP 才进入模块安装。
5. APK / Split APK 使用 PackageInstaller 流程。
6. 下载完成提示必须准确描述文件类型和下一步动作，不允许把“下载完成”写成“安装完成”。

### 4.2 artifactType 类型矩阵

至少支持：
- apk
- split_apk
- root_module_zip
- lsposed_plugin_apk
- lsposed_framework_zip
- rom_ota_zip
- fastboot_rom
- payload_bin
- partition_image
- mtz
- generic

行为：
- apk：PackageInstaller
- split_apk：先验证 split 集合完整性，再通过 PackageInstaller Session 安装
- root_module_zip：展示模块信息，用户确认后才安装
- lsposed_plugin_apk：PackageInstaller
- lsposed_framework_zip：明确确认后走 Root 模块安装
- rom_ota_zip：下载完成仅提示“可提取分区”
- fastboot_rom：下载完成仅提示“可提取镜像”
- payload_bin：提示“解析分区”
- partition_image：保存 / 分享 / SHA-256 校验，不自动刷写
- mtz：保存 / 分享 / 导入说明
- generic：保存 / 分享，不自动执行

### 4.3 网络下载能力

覆盖：
- HTTP 200、206 Range
- 服务器忽略 Range
- HEAD 不支持
- 302 / 307 重定向
- 无 Content-Length
- ETag / Last-Modified 变化
- 416、403、404、5xx
- 网络中断、进程被杀、重启后续传
- 长度 / 哈希错误
- 用户取消
- 存储空间不足
- 多任务并发与限速
- 下载目标重名和临时文件清理

下载记录必须保存 URL、最终 URL、文件名、类型、大小、已下载字节、校验值、时间、状态、错误、后续动作。

---

## 5. 官方固件链接 → 提取 init_boot.img 闭环

这是用户明确要实现的主流程：
**粘贴官方固件下载链接 → 识别包类型 → 下载/解析 → 选择 init_boot / boot / vendor_boot → 提取对应镜像文件。**

必须识别：
1. OTA ZIP（内部含 payload.bin）：下载 OTA 包，解析 payload manifest，列出真实存在的分区并提取。
2. 裸 payload.bin：下载或读取后解析。
3. Fastboot ROM（.tgz / .tar）：解包镜像目录，提取 images/ 下存在的分区镜像。
4. Factory image ZIP：检查包内目录和镜像结构。
5. 单独 .img：作为普通镜像下载，不调用 Payload Dumper。
6. 网页 URL 非直链：明确提示需要厂商页面解析或用户提供真实文件链接，不能把 HTML 交给解包器。

第一阶段优先做可靠闭环：
- HEAD/GET 探测重定向、Content-Type、Content-Length、文件名、Range。
- 按类型下载到临时目录。
- 校验长度及官方哈希（若有）。
- 解析包结构。
- 仅显示实际存在的分区。
- 用户选择分区后提取。
- 对输出镜像做 SHA-256，显示路径、大小、校验值。
- 支持取消、清理和失败恢复。
- 暂不要求远程 ZIP 随机读取优化；优先可靠下载后解析。

### Payload Dumper 专项审计

- APK 当前包含 `app/lib/arm64-v8a/libpayload_dumper.so`，约 19.36 MB。
- 现有代码涉及 `PayloadEngine.java`、`Bridge.java`、`payload.js`、`docs/PAYLOAD_ENGINE_SPIKE.md`。
- 当前已知风险：`Bridge.payloadList()` 收到 HTTP URL 后直接交给 `PayloadEngine.list(url)`；`PayloadEngine.list()` 将 URL 原样作为 CLI 输入。如果二进制不支持 HTTP URL，远程 OTA 就无法解析。
- 文档记录的 `ssut/payload-dumper-go` 参数（`-l/-m/-o/-p`）与 Java 当前调用的子命令形式（`list -j <input>`、`extract -o ... -c ... <input>`）不一致。
- 历史曾参考 `xishang0128/payload-dumper-go`，其接口使用 `list` / `extract` 子命令并声明支持 HTTP URL；仍须核对当前二进制来源、固定 commit、构建参数和真实 CLI，不能凭项目名猜测。
- 必须确认 APK 中二进制的来源仓库、commit、构建变体、license、ABI、Bionic/Android 兼容性、动态依赖和实际参数。
- 两种可选方案：
  A. 选用支持 HTTP URL 的实现，固定 commit，真机验证远程解析。
  B. 使用本地文件模式，先由统一下载服务完整下载 OTA ZIP，再将本地 payload.bin 传给引擎。
- 真机验证必须包含：ELF 类型、Android/Bionic 兼容性、动态依赖、执行权限、SELinux、ProcessBuilder.start()、--help、列分区、真实提取、取消。Linux ARM64 或 Termux 可执行不代表 Android App 一定可执行。
- 当前 `PayloadEngine.Proc.readStream()` 只把 stdout/stderr 收集到 StringBuilder，没有逐行转发给 ProgressCb；存在废弃 `if (false) {}`。按引擎真实输出解析进度，解析不到就显示未知。
- 取消操作要杀掉进程树，不能只停止 UI loading。

---

## 6. 必须修复的其他已知缺陷

### 6.1 下载完成误触发安装
按第 4 节处理，优先级 P0，必须增加回归测试。

### 6.2 下载入口重复
合并成唯一下载服务和唯一下载中心。删除重复实现，保留必要的业务入口。

### 6.3 Payload 参数与远程输入错误
查明二进制来源和 CLI；统一输入策略；为 OTA ZIP / payload.bin / Fastboot ROM 分别编写测试样本。

### 6.4 Payload 进度与取消
真实进度、未知进度状态、取消子进程、清理临时文件。

### 6.5 Bridge 事件错配
增加 requestId/taskId，前端任务关联，不允许依赖“最近一次请求”或全局单一 waiter。

### 6.6 页面卡顿 / 白屏
- 启动阶段只做必要初始化。
- 不在 UI 线程执行 Root 命令、扫描目录、下载、哈希、解包。
- 所有列表分页/增量加载；大目录扫描可取消。
- 页面恢复后查询任务状态，不重复创建任务。
- 加载失败要显示错误和重试，不可无限 spinner。
- 每个操作按钮有防重复点击和最终态恢复。

---

## 7. 测试与交付门槛

### 自动化构建与静态检查
- [ ] 干净 checkout 可一键构建。
- [ ] Java 编译、D8、资源打包、对齐、签名均通过。
- [ ] JS 全量语法检查。
- [ ] XML / Manifest 校验。
- [ ] Shell 脚本语法检查。
- [ ] 静态扫描禁止意外 lambda / 方法引用（若继续 no-desugaring）。
- [ ] 检查危险默认动作：下载完成不得安装；镜像不得自动刷写。
- [ ] APK ZIP 完整性、签名、DEX、ABI、Manifest、最低系统版本校验。
- [ ] 依赖来源与许可证清单。

### 模拟测试
- 下载器所有 HTTP 场景（见第 4.3 节）。
- artifactType × postAction 行为矩阵。
- Root 管理器适配器能力缺失、授权拒绝、命令失败、超时。
- Payload 不同输入类型、参数错误、损坏包、无目标分区、取消、进程异常退出。
- 多任务并发、事件乱序、页面切换、App 被杀后恢复。
- 临时目录权限、磁盘空间不足、文件重名、校验失败。

### 真机测试
至少使用真实 Xiaomi HyperOS 设备；覆盖当前目标设备和可获得的不同 Root 管理器。当前用户设备环境曾报告为 Redmi K100 Pro Max / HyperOS Android 17 / KernelSU 3.3.1-71-g8153c346 / hybrid_mount；这些是曾提供的环境资料，不代表已完成当前版本验证。测试时只读采集设备信息，任何写入动作均需用户明确确认。

### 交付物
1. 可复现源码提交（交接分支，不直接改 main）。
2. 构建脚本和固定版本工具链说明。
3. Debug APK（可测试签名）及 SHA-256。
4. 完整构建日志。
5. 自动化测试报告。
6. 已知问题清单与未覆盖平台矩阵。
7. 真机验证记录（明确区分未测 / 已测 / 失败）。
8. 更新 README 与用户使用说明。
9. 变更摘要与回滚方式。

---

## 8. 建议实施顺序（不要跳步）

**P0 — 安全与可构建**
1. 修好可复现构建链，先产出并验证 APK。
2. 修复下载完成误安装。
3. 统一下载任务模型和 Bridge requestId/taskId。
4. 审计 Payload CLI 与二进制兼容性。

**P1 — 核心闭环**
5. 完成固件链接识别、下载、OTA/Fastboot 解析、分区提取。
6. 完成统一下载中心、任务恢复和取消。
7. Root 管理器适配器能力模型与至少一个目标管理器的完整验证。

**P2 — 产品结构**
8. 四页 UI 重构。
9. 模块仓库/已安装/收藏/候选页面整合。
10. 工具分类和“我的”设置页面。

**P3 — 完整性**
11. 备份恢复、字体主题、应用管理、系统诊断逐项审计并迁移。
12. 完成测试矩阵、文档、发布包。

---

## 9. DSH Go 执行规则

- 先输出仓库现状清单与真实差异，再修改；不要先大规模重写。
- 每次改动按可独立 review 的小批次提交。
- 每批都跑对应自动化测试；失败必须修复，不得跳过或伪报通过。
- 不要把静态模拟结果说成真机结果。
- 不要为了“看起来完成”删掉复杂功能、隐藏错误或伪造进度。
- 不要把下载 ZIP 自动安装、镜像自动刷写、备份自动恢复作为默认行为。
- 不要提交签名私钥、密码、用户下载文件、个人数据、设备日志原文。
- 保留原始源码与回滚点。
- 不直接推送 main；先推交接分支并通过 Draft PR review。
- 遇到工具链/ABI/Root 管理器差异，必须用证据说明，不允许猜测。

**当前真实状态总结：源码 Java 编译与 DEX 生成已成功；完整 APK 尚未生成；核心业务缺陷仍待修复；交接分支此前与 main 相同。本文件提交只代表交接规格已入库，不代表上述任务已经完成。**
