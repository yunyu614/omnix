# Omnix（奥米）

> 一个跑在手机本地的 Android 模块仓库与 Root 工具箱：聚合模块索引、管理已装模块、冻结应用、读写分区、备份应用数据，全部在一屏里完成。

<p align="left">
  <img alt="version" src="https://img.shields.io/badge/version-2.4.8-0c8f9e">
  <img alt="android" src="https://img.shields.io/badge/Android-8.0%2B%20(API%2021)-3ddc84">
  <img alt="size" src="https://img.shields.io/badge/APK-9.5%20MB-4a7">
  <img alt="license" src="https://img.shields.io/badge/license-MIT-blue">
</p>

---

## 它解决什么问题

玩机的人通常要装四五个 App 才能干完这些事：找模块（浏览器+论坛）、装模块（管理器）、冻应用（各种工具）、备份数据（另一套工具）。Omnix 把这些收进一个 9 MB 的 App，并且针对国产 ROM 的实际限制做了适配——比如 HyperOS 和 ColorOS 上用普通方式跑 `pm` 会被 SELinux 拦下来，Omnix 会自动改用 SELinux 窗口完成。

**不需要联网账号，不上传任何设备信息，所有操作在本机完成。**

---

## 功能

### 模块仓库

| 来源 | 数量 | 说明 |
|---|---|---|
| KernelSU 官方 | 81 | 解析官方仓库页面 |
| KernelSU-Next | 25 | 官方 modules.json |
| Magisk Alt Repo | 117 | 社区维护的大型索引 |
| LSPosed 官方 | 1531 | 分页加载，滑到底自动续拉 |

三个 KernelSU 源自动合并去重，共 223 个模块。支持搜索、按热门/最新排序、来源筛选、本地文件匹配、版本对比。

### 已安装模块

- Root 模块与 Xposed 模块分列显示
- 单个开关、批量开关、执行 action、卸载
- 识别 9 种管理器后端：Magisk、KernelSU、KernelSU-Next、SukiSU Ultra、APatch、APatch Next 等
- 版本号、体积、启用状态一目了然

### 系统工具

| 工具 | 能力 | 适配要点 |
|---|---|---|
| 应用冻结 | 冻结 / 启用 / 长按多选批量 | 三级策略：`pm` → `cmd package` → SELinux 窗口；批量只开一次窗口 |
| 镜像分区 | 167 个分区导出与刷入 | 四道闸：容量校验、刷前自动备份、镜像头校验、刷后校验 |
| 机型伪装 | 预设机型 + 自定义属性 | 写 system.prop，支持 Pixel / 小米 / ROG / 一加 等预设 |
| 刷入 LSPosed | 离线模块包 + Zygisk Next 可选 | 内置官方 zip，无需联网 |
| 字库备份 | persist / modem / nvdata 关键分区 | 逐分区校验 |
| 应用备份 | APK 导出到本地 | 支持系统应用 |

### 数据备份

这是 2.3 之后新增的一整块能力：

```
备份对象   应用数据（shared_prefs / databases / files，跳过 cache）
          短信、通话记录、联系人数据库（含 -wal / -shm，保证一致）
          自定义文件夹（多路径，保留绝对路径结构）

压缩方式   gzip / zstd（比 gzip 快 3–5 倍）/ 不压缩

执行方式  单个备份、长按多选批量、排除模式（选中即黑名单）
          定时自动备份（每天固定时间，开机自动重排）

远程      WebDAV 上传 / 下载 / 建目录 / 整目录上传

管理      列表、恢复（恢复前自动另存现状）、改名、导出、删除
```

所有读写都在 SELinux 窗口内完成，恢复后会自动 `chown` 回原 uid 并 `restorecon` 重建标签，避免恢复完应用打不开。

### 其他

- **翻译**：国内走必应，国外走 Google，受限时回退 MyMemory，结果本地缓存
- **主题**：8 套配色（雾泉 / 青瓷 / 暮云 / 樱粉 / 琥珀 / 摩卡 / 石墨 / 深海），深浅模式跟随系统
- **诊断**：一键导出环境报告，含 root 后端、ROM、能力矩阵

---

## 适配范围

### Root 后端

Magisk · KernelSU · KernelSU-Next · SukiSU Ultra · APatch · APatch Next 等 9 种，自动探测可执行文件与版本，能力位（安装/开关/action/卸载）按后端类型判定，结果缓存 30 分钟。

### ROM 厂商

| 厂商 | 冻结路径 | 说明 |
|---|---|---|
| 小米 HyperOS | SELinux 窗口 | `pm` 被拦在 ksu 域外 |
| MIUI | pm 直连 / 窗口 | 视版本而定 |
| OPPO / 一加 / realme | SELinux 窗口 | ColorOS 拦截 |
| vivo / iQOO | SELinux 窗口 | OriginOS 拦截 |
| 荣耀 MagicOS | SELinux 窗口 | |
| 华为 EMUI / HarmonyOS | 仅提示 | 建议用 NoActive |
| 三星 / 魅族 / 摩托 / Nothing / 努比亚 / AOSP | pm 直连 | |

开机槽位（A/B）、分区表、SELinux 状态均自动识别。

---

## 技术架构

```
原生层 (Java)          WebView 层 (HTML/CSS/JS)
├── Root.java          模块仓库聚合、列表渲染
├── Rom.java           导航栈、滚动位置记忆
├── AppData.java       主题、翻译、设置
├── Remote.java        ← 事件表驱动
├── BackupScheduler
├── SysInfo / Env
└── Res（统一返回格式）
```

三条设计约束，都是踩过坑之后加的：

**事件契约**　原生侧 `contract()` 返回它实际会推送的事件表，前端启动时做差集。任何一边新增事件另一边没接，logcat 立刻打印 `CONTRACT-MISS`，不用等用户点开某个页面发现空白。

**能力矩阵**　root 后端和 ROM 厂商各有能力位，一次探测缓存 24 小时。不再每次操作前现问「这个能不能做」。

**统一返回格式**　`状态 \u0001 用户信息 \u0001 技术细节 \u0001 错误码`，错误码含 `NO_ROOT / NO_PERM / ROM_BLOCKED / NOT_FOUND / TIMEOUT / UNSUPPORTED / INVALID`，前端按码翻成人话。

---

## 安装

前往 [Releases](https://github.com/yunyu614/omnix/releases) 下载最新 APK，直接安装。

首次使用需要授予 Root 权限。应用不申请任何联网上传，网络只用于拉取模块索引与下载模块。

---

## 构建

需要 JDK 8+、Android SDK Build Tools（`aapt`、`d8`、`apksigner`）。

```bash
./build.sh
```

脚本会依次执行：`aapt` 打包资源 → `javac` 编译（`-source 8 -target 8`）→ `d8` 转 dex（`--min-api 21`）→ 对齐 → 签名，产物在 `out/Omnix.apk`。

签名用的 keystore 在 `keystore/release.jks`，如需自行发布请替换成自己的。

图标与主题由脚本生成：

```bash
python3 tools/gen_themes.py      # 8 套主题 CSS
python3 tools/gen_icon_omnix.py  # 8 套主题图标
```

---

## 权限说明

| 权限 | 用途 |
|---|---|
| 存储读写 | 下载模块、导出备份、写入 Download |
| Root（su） | 刷入模块、冻结应用、读写分区、备份应用数据、伪装属性 |
| 网络 | 拉取模块索引、下载模块、WebDAV 远程备份 |
| 查询已安装应用 | 列出应用清单、匹配模块与本地文件 |
| 精确闹钟 / 开机启动 | 定时自动备份 |

---

## 更新日志

### 2.4.x

- 全面代码审查：清理 19 个已下线接口，`SysTune` 从 791 行精简到 281 行
- 模块源改为 raw 直连优先，模块总数从 81 恢复到 223（此前 GitHub API 限流导致静默失败）
- 搜索防抖 250ms，三个大列表首屏只渲染 120 行
- 修复数据备份页应用列表不刷新、页面结构错乱
- 首页能力体检：Root / 模块安装 / 模块开关 / 冻结方式 / 分区 一眼可见
- 返回列表保持原滚动位置

### 2.3.x

- 新增应用数据备份体系：应用数据、短信通话、自定义文件夹
- 支持 gzip / zstd / 不压缩
- 批量备份、排除模式、定时自动备份
- WebDAV 远程上传下载
- 备份包管理：恢复、改名、导出、删除

### 2.2.x

- 事件契约与启动自检
- root 能力矩阵、su 串行队列、探测结果缓存
- ROM 厂商策略矩阵、批量冻结单窗口
- 统一错误模型（四段式 + 错误码）
- 骨架屏、状态条、首页能力体检

### 2.1.x

- 模块仓库支持 KernelSU-Next / Alt Repo 双源
- LSPosed 分页加载与无限滚动
- 机型伪装、刷入 LSPosed 事件接线修复
- 应用冻结三级策略（含 SELinux 窗口）

---

## 常见问题

**Q：为什么模块数量和网页上看到的不一样？**
LSPosed 是分页的，首屏 150 条，滑到底自动续拉。KernelSU 三源合并后 223 个，与各源官方数量一致。

**Q：冻结应用提示失败？**
国产 ROM 的 `pm` 常被 SELinux 拦住。Omnix 会自动改用 SELinux 窗口重试，如果仍失败，看提示里的错误码：`ROM_BLOCKED` 表示系统层面禁止，可以改用 NoActive 等冻结工具。

**Q：数据备份恢复后应用打不开？**
Omnix 恢复后会自动修 uid 和 SELinux 标签。如果仍异常，多半是应用本身有 keystore 绑定（微信、银行类），这类数据恢复后需要重新登录，任何备份工具都绕不过。

**Q：WebDAV 连不上？**
如果填的是局域网地址（192.168.x.x），需要把 Omnix 加入代理绕过名单，否则请求会被系统代理吞掉。

**Q：刷入模块安全吗？**
有自动备份和刷后校验，但刷模块本身依然有风险。请确认模块来源可信，并保证电量充足。

---

## 打赏与交流

纯自愿，不影响任何功能。

<table>
<tr>
<td align="center"><img src="app/assets/www/img/pay.png" width="180" alt="支付宝赞赏码"><br><sub>支付宝赞赏</sub></td>
<td align="center"><img src="app/assets/www/img/group.png" width="180" alt="QQ 群二维码"><br><sub>QQ 群 1137331073</sub></td>
</tr>
</table>

QQ 群：[点此加群](https://qm.qq.com/q/moshovKCSk) · 群内提供问题反馈、版本内测与使用交流。

---

## 免责声明

- 本应用是本地工具，不生产、不托管、不修改任何模块文件，模块内容由第三方作者负责。
- **刷入模块、写分区、冻结应用、伪装属性均属高危操作**，可能导致系统异常、数据丢失或设备无法开机。请提前备份，确认来源可信。
- 因使用本应用造成的任何直接或间接损失，由使用者自行承担。

## 协议

MIT License。第三方组件（LSPosed 模块包、zstd 二进制）的许可证见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
