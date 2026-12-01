# Omnix 2.2 重构规划

> 目标：把「能跑」变成「稳、可维护、跨管理器跨厂商一致」。
> 现状：Java 2700 行 / 前端 1870 行 JS + 419 行 HTML，19 个页面，19 类原生事件，75 个 JS 接口。

---

## 一、当前结构盘点

### 页面

```
底栏主页   p-home    环境卡片 + 设备信息 + 模块统计
          p-mod     模块仓库（KernelSU / Alt / KSUN / LSPosed 聚合）
          p-tools   多功能（9 个入口）
          p-set     设置（外观 / 翻译 / 关于）

子页      p-dev  p-modules  p-dl  p-mdetail  p-mgr  p-apps  p-part
          p-mdet  p-appbackup  p-font  p-appcat  p-spoof  p-perms
          p-support  p-datamgr
```

### 已知结构性问题

| 问题 | 表现 | 根因 |
|---|---|---|
| 事件断链 | 机型伪装、刷入 LSPosed 页面空白 | Java `push("sys", {id})` 与 `onSys` 分支不同步，无人校验 |
| 空引用 | 电池事件抛 `null.innerHTML` | 页面已删，渲染函数还在 |
| 死接口 | `startTuneNotify` 等 11 个事件无人接收 | 功能移除时只删了前端 |
| 硬编码 | 管理器包名散落 3 处 | 无单一数据源 |
| 滚动丢失 | 详情返回跳顶部 | 全局 `#scroll` 无条件归零（已修） |
| 能力重复探测 | 每次进首页都跑 `getenforce` / `pm` | 无缓存层 |

---

## 二、UI 重构

### 2.1 信息架构

保持四标签，但重新分配职责，减少层级：

```
首页    环境状态（Root 后端 / ROM / SELinux / 存储）
        + 能力体检条（pm 冻结 / 分区读写 / 模块安装 各自是否可用）
        + 快捷四宫格（模块 / 冻结 / 伪装 / 诊断）
        + 设备详情入口

模块    顶部双段：仓库 | 已安装
        仓库：搜索 + 排序（热门/最新）+ 来源筛选（KSU/KSUN/Alt/LSPosed）+ 无限滚动
        已安装：Root / Xposed 切换 + 批量开关 + 状态筛选

工具    分组卡片（按使用频次排序）
        系统：应用冻结 / 镜像分区 / 应用备份 / 字库备份
        模块：刷入 LSPosed / 管理器收录 / 应用收录
        改造：机型伪装 / 订阅与备份

设置    外观（主题/深浅/底栏）
        翻译（渠道 + 测试按钮）
        权限（逐项跳转）
        诊断（一键导出 + 能力矩阵）
        关于
```

### 2.2 组件规范化

统一 6 个基础件，替换现有零散写法：

```css
.card         玻璃卡片容器（现有 .glass 收敛）
.row          列表行：左标题+副标题，右值/箭头/开关
.empty        空状态：图标 + 一句原因 + 一个动作
.skeleton     加载骨架（替换「读取中…」文本）
.sheet        底部弹层（现有 showSheet 保留）
.banner       顶部状态条（成功绿 / 警告黄 / 错误红，可关闭）
```

### 2.3 交互约定

```
长按列表项        复制关键信息（包名 / 模块 ID）
下拉刷新          仓库页、已安装页
滑动删除          下载历史、备份记录（二次确认）
返回键            优先关弹层 → 再退导航栈 → 最后退出
滚动位置          每个视图独立记忆（已实现）
```

### 2.4 状态与数据

```
导航     viewStack（已有）+ 每视图 scroll
数据     state 单对象，字段命名统一：modRepo / modInstalled / apps / parts / dl
缓存     cache(key, ttl, fetcher) 统一封装，替代散落的 localStorage 调用
事件     EVENTS 表：Java 事件 id ↔ JS handler，启动自检
```

---

## 三、逻辑层重构

### 3.1 事件契约（解决断链的根本办法）

新增 `app/assets/www/contract.js`：

```js
const EVENTS = {
  env:          fillEnv,
  http:         onHttp,
  sys:          onSys,
  installed:    onInstalled,
  frozen:       onFrozen,
  opdone:       onOpDone,
  batchdone:    onBatchDone,
  dl:           onDl, dlp: onDl,
  toast:        (d)=>toast(String(d)),
  backup:       doImportText
};

const SYS_IDS = {
  detail, apps, battery, parts, modules, slot, fontest,
  lspbundle, spoofprops, cpu, thermal, usage, charge,
  chargestate, chargenodes, chargeprobe, guardstatus, tunestatus
};
```

启动时执行自检：

```js
// Java 侧暴露 contract() 返回它实际会 push 的 id 列表
const native = JSON.parse(A.contract());
const missing = native.filter(id => !SYS_IDS[id] && !EVENTS[id]);
if (missing.length) console.warn("未处理事件:", missing);
```

对应 Java 侧：把 `push("sys", {id:"xxx"})` 集中成常量表，`contract()` 直接返回该表。这样两边任何一侧新增事件而另一侧没接，启动日志立刻可见。

### 3.2 死代码清理

```
Java 侧删除：cpu / thermal / usage / charge* / guardstatus / tunestatus 相关推送
             （对应前端功能已按需求移除）
前端删除：   startTuneNotify / stopTuneNotify 调用、batt-body 渲染、btn-tune-notify 绑定
```

### 3.3 统一错误模型

原生返回统一三段式（现有 `ok\u0001msg` 扩展为四段）：

```
状态 \u0001 用户可读信息 \u0001 技术细节 \u0001 错误码

错误码：OK / NO_ROOT / NO_PERM / ROM_BLOCKED / NOT_FOUND / TIMEOUT / UNSUPPORTED
```

前端按错误码决定展示方式：`ROM_BLOCKED` 显示具体替代方案，`TIMEOUT` 提示重试，其余直接展示信息。

---

## 四、底层重构（Root / Rom）

### 4.1 Root 层：能力矩阵 + 串行队列

```
探测（一次，进程内缓存 + SharedPreferences 持久化）
  bin 路径探测 → 实现目录 → 管理器包名 → 版本号 → 能力位

能力位
  CAN_INSTALL_MODULE   ksud install / magisk --install-module / apd
  CAN_TOGGLE_MODULE    disable 标记文件（ksud 3.x 起通用）
  CAN_ACTION           action.sh 直接执行
  CAN_UNINSTALL        ksud uninstall / magisk --remove-modules / rm -rf
  CAN_READ_MODULES     /data/adb/modules 可读

串行队列
  所有 su 调用进单线程队列，串行执行，间隔 50ms
  避免：KernelSU 授权弹窗风暴、su 进程互斥、并发读 /data/adb 抖动
```

### 4.2 Rom 层：厂商能力矩阵

每种厂商预置一条策略记录，不再运行时试探：

| 厂商 | pm 冻结 | 推荐替代 | 分区目录 | 特殊处理 |
|---|---|---|---|---|
| 小米 HyperOS | ✗ 被 SELinux 挡 | SELinux 窗口（实测可用） | /dev/block/by-name | 需 `ro.mi.os.version` 判版 |
| 小米 MIUI | 部分可用 | pm 直连 | 同上 | — |
| OPPO/一加/realme | ✗ | SELinux 窗口 / NoActive | 同上 | `ro.build.version.oplusrom` |
| vivo/iQOO | ✗ | SELinux 窗口 / NoActive | 同上 | `ro.vivo.os.version` |
| 荣耀 MagicOS | ✗ | SELinux 窗口 | 同上 | `ro.build.version.magic` |
| 华为 EMUI/Harmony | ✗ | 仅提示 | 同上 | 无 GMS 相关路径 |
| 三星 OneUI | ✓ | pm 直连 | 同上 | Knox 不干预普通冻结 |
| 魅族 / 摩托 / Nothing / 努比亚 | ✓ | pm 直连 | 同上 | — |
| 原生 AOSP / Pixel | ✓ | pm 直连 | 同上 | — |

能力探测结果缓存 24 小时，进入「设置 → 诊断」可强制重测。

### 4.3 SELinux 窗口的安全化

现有实现已保证单条命令内恢复。补两点：

```
1. 窗口前后各记一次 getenforce，若恢复失败，弹窗强提示并提供「立即恢复」按钮
2. 批量冻结时只开一次窗口（当前逐个开，改成一次窗口处理 N 个包）
```

### 4.4 刷写安全

现有四道闸保留，补一项：

```
刷前校验镜像头（magic / 分区识别），与目标分区类型不符直接拒绝
（例如把 boot.img 刷进 dtbo）
```

---

## 五、实施顺序

| 阶段 | 内容 | 影响面 | 风险 |
|---|---|---|---|
| P1 | 事件契约表 + 启动自检 + 死代码清理 | 中等 | 低（纯增益） |
| P2 | Root 能力矩阵 + su 串行队列 + 探测缓存 | 核心 | 中（影响所有 root 操作） |
| P3 | Rom 能力矩阵 + 批量冻结单窗口 + 结果缓存 | 核心 | 中 |
| P4 | 统一错误模型 + 前端错误展示 | 全站 | 低 |
| P5 | UI 组件规范化（card/row/empty/skeleton/banner） | 视觉 | 低 |
| P6 | 首页能力体检条 + 快捷四宫格 | 首页 | 低 |
| P7 | 刷写镜像头校验 | 危险操作 | 低 |

每阶段独立可发布，每阶段结束都出测试包并真机验证。

---

## 六、验收标准

```
1. 启动日志无「未处理事件」告警
2. 19 个页面全部可达，无空屏、无 null 异常（logcat 无 AndroidRuntime）
3. 任何管理器/厂商组合下，模块安装、开关、卸载、action 四条路都有明确结果
4. 冻结在 HyperOS/ColorOS/vivo 上走 SELinux 窗口成功，其他 ROM 走 pm
5. 所有列表滑到底都能继续加载，返回详情保持位置
6. 设置 → 诊断 能导出完整能力矩阵
```
