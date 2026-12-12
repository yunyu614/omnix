/* Omnix 设置：外观 / 翻译 / 订阅 / 配置导入导出 / 权限 / 关于 */
"use strict";

/* ================= 本地文件 ================= */

function refreshLocal() {
  try { S.local = JSON.parse(A.localFiles ? A.localFiles() : "[]") || []; } catch (e) { S.local = []; }
  try { S.installed = JSON.parse(A.installed ? A.installed() : "{}") || {}; } catch (e) { S.installed = {}; }
}

const normName = s => String(s || "").toLowerCase().replace(/[\s\-_.]/g, "");

/** 在 Download/ModRepo 里找同名安装包，返回版本最高的一份 */
function localHit(name) {
  const key = normName(name);
  let best = null;
  for (const f of S.local) {
    const fn = normName(f.name);
    if (fn.startsWith(key) || (key.length > 4 && fn.indexOf(key) >= 0)) {
      const m = f.name.match(/(\d+(?:\.\d+){0,3})/);
      const ver = m ? m[1] : "";
      if (!best || cmpVer(ver, best.ver) > 0) best = { ver: ver, name: f.name, size: f.size };
    }
  }
  return best;
}

/* ================= 机型 / 管理器适配 ================= */

let adaptCache = null;

function renderAdapt(force) {
  const line = $("adapt-line");
  const box = $("adapt-quirks");
  if (!line || !box) return;

  const paint = a => {
    adaptCache = a;
    const order = (a.freezeOrder || []).join(" → ") || "—";
    line.textContent = (a.backend || "未检测") + " · " + (a.rom || "未知 ROM")
      + " · 冻结 " + order;
    const quirks = a.quirks || [];
    box.innerHTML = quirks.length
      ? quirks.map(q => `<div class="quirk">${esc(q)}</div>`).join("")
      : '<div class="quirk">没有检测到特殊适配项</div>';
    const seg = $("seg-freeze");
    if (seg) {
      const cur = a.freezeOverride || "auto";
      seg.querySelectorAll("button").forEach(b => b.classList.toggle("on", b.dataset.v === cur));
    }
  };

  if (!force && adaptCache) { paint(adaptCache); return; }
  line.textContent = "检测中…";
  try {
    paint(JSON.parse(A.adaptReport ? A.adaptReport() : "{}"));
  } catch (e) {
    line.textContent = "读取失败";
  }
}

$("adapt-refresh").onclick = () => {
  if (A.rootReset) A.rootReset();
  if (A.rootReset && A.env) A.env();
  setTimeout(() => renderAdapt(true), 600);
};

(function bindFreeze() {
  const seg = $("seg-freeze");
  if (!seg) return;
  seg.querySelectorAll("button").forEach(b => {
    b.onclick = () => {
      seg.querySelectorAll("button").forEach(x => x.classList.remove("on"));
      b.classList.add("on");
      if (A.setFreezeChannel) A.setFreezeChannel(b.dataset.v);
      setTimeout(() => renderAdapt(true), 300);
    };
  });
})();

/* ================= 外观绑定 ================= */
bindSeg("seg-mode", "mode", applyTheme);
bindSeg("seg-bar", "bar", applyTheme);
bindSeg("seg-tr", "tr");
bindSeg("seg-autotr", "autoTr");

/* ================= 订阅源 ================= */

function renderSubs() {
  const box = $("sub-list");
  if (!box) return;
  if (!S.subs.length) { box.innerHTML = '<div class="empty">还没有订阅源</div>'; return; }
  box.innerHTML = S.subs.map((s, i) => `
    <div class="sub ${s.on === false ? "off" : ""}">
      <div class="si"><div class="sn">${esc(s.name)} ${s.on === false ? '<span class="tag">停用</span>' : ""}</div>
        <div class="su">${esc(s.url)}</div></div>
      <div class="ob">
        <button class="mini" data-a="toggle" data-i="${i}">${s.on === false ? "启用" : "停用"}</button>
        <button class="mini" data-a="edit" data-i="${i}">编辑</button>
        <button class="mini del" data-a="del" data-i="${i}">删除</button>
      </div></div>`).join("");
  box.querySelectorAll(".mini").forEach(b => {
    b.onclick = () => {
      const i = +b.dataset.i, a = b.dataset.a;
      if (a === "toggle") S.subs[i].on = S.subs[i].on === false;
      else if (a === "del") { if (!confirm("删除「" + S.subs[i].name + "」？")) return; S.subs.splice(i, 1); }
      else if (a === "edit") {
        const s = S.subs[i];
        const name = prompt("订阅名称", s.name);
        if (name === null) return;
        const url = prompt("链接 / owner/repo", s.url);
        if (url === null) return;
        S.subs[i] = { name: name.trim() || url.trim(), url: url.trim(), on: s.on !== false };
      }
      saveCfg();
      renderSubs();
    };
  });
}

$("add-sub").onclick = () => {
  const url = prompt("输入 GitHub 仓库（owner/repo）或 JSON 索引链接");
  if (!url || !url.trim()) return;
  const u = url.trim();
  const gh = u.match(/github\.com\/([\w.-]+)\/([\w.-]+)/);
  S.subs.push({
    name: gh ? gh[1] + "/" + gh[2].replace(/\.git$/, "") : u.replace(/^https?:\/\//, "").slice(0, 40),
    url: u, on: true
  });
  saveCfg();
  renderSubs();
  toast("已添加订阅");
};

/* ================= 配置导出 / 导入 ================= */

$("btn-export").onclick = () => {
  if (!A.exportConfig) { toast("当前版本不支持"); return; }
  const payload = JSON.stringify({
    app: "Omnix", version: A.version ? A.version() : "", time: new Date().toISOString(),
    mode: S.mode, theme: S.theme, bar: S.bar, tr: S.tr, subs: S.subs
  }, null, 2);
  const r = String(A.exportConfig(payload)).split("\u0001");
  toast(r[0] === "ok" ? "已导出：" + r[1] : "导出失败：" + r[1]);
};

$("btn-import").onclick = () => {
  if (A.importConfig) A.importConfig();
  else toast("当前版本不支持");
};

/** 导入配置（事件 config 推过来的文本） */
function importConfigText(txt) {
  try {
    const j = JSON.parse(txt);
    if (j.app !== "Omnix" && j.app !== "ModRepo") { toast("不是 Omnix 配置文件"); return; }
    ["mode", "theme", "bar", "tr"].forEach(k => { if (j[k]) S[k] = j[k]; });
    if (Array.isArray(j.subs)) S.subs = j.subs;
    saveCfg();
    applyTheme();
    renderThemes();
    renderSubs();
    $$("#seg-mode button").forEach(b => b.classList.toggle("on", b.dataset.v === S.mode));
    $$("#seg-bar button").forEach(b => b.classList.toggle("on", b.dataset.v === S.bar));
    $$("#seg-tr button").forEach(b => b.classList.toggle("on", b.dataset.v === S.tr));
    toast("配置已导入");
  } catch (e) {
    toast("导入失败：格式错误");
  }
}

/* ================= 权限 ================= */

const PERMS = [
  { k: "root",      n: "Root 授权",     d: "刷入模块、冻结应用、分区操作、字库替换都依赖它" },
  { k: "storage",   n: "存储读写",      d: "下载文件、导出 APK / 备份到 Download" },
  { k: "allFiles",  n: "所有文件访问",  d: "Android 11+ 访问 Download/DSH-Go 等真实目录；不授权只能写私有目录" },
  { k: "install",   n: "安装未知应用",  d: "下载 APK 后直接调用系统安装器" },
  { k: "notify",    n: "通知",          d: "下载完成、模块安装结果、后台任务提示" },
  { k: "battery",   n: "电池优化白名单", d: "长任务（下载大 ROM、解包）不被系统中途冻结" },
  { k: "autostart", n: "自启动 / 后台", d: "小米等 ROM 需单独允许，否则进程被系统清理" },
  { k: "overlay",   n: "悬浮窗",        d: "可选：需要浮层提示时才授权" }
];

function renderPerms() {
  const box = $("perm-list");
  if (!box) return;
  let st = {};
  try { st = JSON.parse(A.permStatus ? A.permStatus() : "{}"); } catch (e) { st = {}; }

  const tri = v => v === true ? "ok" : (v === false ? "no" : "unknown");
  const label = v => v === true ? "已授权" : (v === false ? "未授权" : "未知");
  const granted = PERMS.filter(p => st[p.k] === true).length;
  const known = PERMS.filter(p => st[p.k] !== undefined && st[p.k] !== null).length;
  set("perm-cnt", granted + "/" + PERMS.length + " 已授权" + (known < PERMS.length ? "（" + (PERMS.length - known) + " 项系统不可查）" : ""));

  box.innerHTML = PERMS.map(p => {
    const v = st[p.k];
    const cls = tri(v);
    const btn = v === true ? "查看" : "去授权";
    const note = v === null || v === undefined ? '<span class="lbl">该系统版本无法查询，可直接点开确认</span>' : "";
    return `<div class="glass mgr">
      <div class="mm">
        <div class="mn">${esc(p.n)}
          <span class="perm-state ${cls === "ok" ? "ok" : ""}"><i></i>${label(v)}</span></div>
        <div class="mr">${esc(p.d)}</div>
        ${note}
      </div>
      <button class="btn sm ${v === true ? "ghost" : ""}" data-perm="${p.k}">${btn}</button>
    </div>`;
  }).join("");
  box.querySelectorAll("[data-perm]").forEach(b => {
    b.onclick = () => {
      A.openPerm(b.dataset.perm);
      setTimeout(renderPerms, 1500);
    };
  });
}

$("btn-perms").onclick = () => {
  openSub("perms", "权限管理", "存储 / Root");
  renderPerms();
};

document.addEventListener("visibilitychange", () => {
  if (document.hidden) return;
  if (S.sub === "perms") renderPerms();
  if (S.mode === "auto" && A.env) A.env();
});

/* ================= 关于 / 支持 ================= */

$("btn-support").onclick = () => openSub("support", "打赏与交流群", "");

$("btn-diag").onclick = () => {
  if (!A.exportDiag) { toast("当前版本不支持"); return; }
  A.exportDiag();
  toast("正在生成诊断报告…");
};

$("btn-copy-group").onclick = () => {
  if (A.copyText) A.copyText("1137331073");
  toast("群号已复制：1137331073");
};

$("btn-open-group").onclick = () => A.openUrl("https://qm.qq.com/q/moshovKCSk");

$("gh-link").onclick = () => A.openUrl("https://github.com/yunyu614/omnix");

/* ================= 翻译 ================= */
/* 必应：先取页面里的 IG 与防滥用 token，再 POST ttranslatev3。
   腾讯 transmart 接口已失效，必应目前是国内外都能走通的免费源。 */
let bingTok = null;

async function trBing(text) {
  const now = Date.now();
  if (!bingTok || now - bingTok.t > 5 * 60 * 1000) {
    const html = await http("https://cn.bing.com/translator");
    const ig = (html.match(/IG:"([A-F0-9]{32})"/) || [])[1];
    const pp = html.match(/params_AbusePreventionHelper\s*=\s*\[(\d+),\s*"([^"]+)"/);
    if (!ig || !pp) throw new Error("必应令牌获取失败");
    bingTok = { t: now, ig: ig, key: pp[1], tok: pp[2] };
  }
  const body = "fromLang=auto-detect&text=" + encodeURIComponent(text)
    + "&to=zh-Hans&token=" + encodeURIComponent(bingTok.tok)
    + "&key=" + encodeURIComponent(bingTok.key);
  const r = await httpPost(
    "https://cn.bing.com/ttranslatev3?isVertical=1&&IG=" + bingTok.ig + "&IID=translator.5023.1",
    body, "application/x-www-form-urlencoded");
  const j = JSON.parse(r);
  if (j.statusCode) { bingTok = null; throw new Error("必应返回 " + j.statusCode); }
  const out = j && j[0] && j[0].translations && j[0].translations[0] && j[0].translations[0].text;
  if (!out) throw new Error("必应无结果");
  return out;
}

async function trGoogle(text) {
  const r = await http("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=zh-CN&dt=t&q="
    + encodeURIComponent(text));
  const j = JSON.parse(r);
  if (!j || !j[0]) throw new Error("Google 无结果");
  return j[0].map(s => s[0]).join("");
}

async function trMyMemory(text) {
  const r = await http("https://api.mymemory.translated.net/get?q="
    + encodeURIComponent(text.slice(0, 480)) + "&langpair=en|zh-CN");
  const j = JSON.parse(r);
  const out = j.responseData && j.responseData.translatedText;
  if (!out) throw new Error("MyMemory 无结果");
  return out;
}

/** 翻译缓存最多留 200 条，避免配置越写越大 */
function saveTrCache() {
  const keys = Object.keys(S.trCache);
  if (keys.length > 200) {
    keys.slice(0, keys.length - 200).forEach(k => { delete S.trCache[k]; });
  }
  if (A.cfgSet) A.cfgSet("trCache", JSON.stringify(S.trCache));
}

async function translate(text) {
  if (!text) return "";
  const key = text.slice(0, 60) + "|" + S.tr;
  if (S.trCache[key]) return S.trCache[key];
  const chain = S.tr === "cn" ? ["bing"]
    : S.tr === "intl" ? ["google", "mymemory"]
    : ["bing", "google", "mymemory"];
  let lastErr = null;
  for (const ch of chain) {
    try {
      const out = ch === "bing" ? await trBing(text)
        : ch === "google" ? await trGoogle(text)
        : await trMyMemory(text);
      S.trCache[key] = out;
      saveTrCache();
      return out;
    } catch (e) { lastErr = e; }
  }
  throw lastErr || new Error("翻译失败");
}

/* ================= 协议文本 ================= */

const TERMS = `一、协议范围
本协议是你与 Omnix（奥米，下称"本应用"）之间的使用约定。安装或使用本应用，即视为你已阅读并同意本协议全部内容。

二、功能说明
本应用提供：模块仓库检索与下载（KernelSU / LSPosed 等）、模块安装与刷入、Root 管理器收录、应用冻结/启用、设备与分区信息、分区导出与刷入、字库（关键分区）备份、应用安装包导出、文本翻译、下载管理等功能。

三、使用要求
1. 本应用需要 Root 权限才能使用部分功能，请确认你已理解相关风险；
2. 你应确保所安装、刷入的模块来源可信，并自行备份数据；
3. 你不得将本应用用于违反所在地法律法规的用途。

四、免责声明
1. 刷入模块、冻结应用、写分区、备份关键分区等操作均由你主动触发，属高危行为，可能导致系统异常、数据丢失、设备无法开机；
2. 因使用本应用产生的任何直接或间接损失，由你自行承担，开发者不承担法律或经济责任；
3. 本应用不生产、不托管、不修改任何模块文件，模块内容由第三方作者负责。

五、赞赏说明
应用内赞赏入口为自愿行为，金额固定，不构成购买服务、解锁功能或任何形式的对价关系。

六、协议变更
功能调整时本协议会同步更新，更新后的协议随应用版本发布即生效。`;

const LEGAL = `侵权与内容说明
1. 本应用仅在设备本地请求各模块仓库（如 modules.kernelsu.org、modules.lsposed.org、GitHub 上的公开仓库）的公开索引与下载地址，不存储、不镜像任何模块文件；
2. 应用内展示的模块名称、简介、图标版权归各自作者所有，本应用仅作展示用途；
3. 若你是权利人对某条目有异议，可通过交流群（1137331073）或项目 GitHub 提出，核实后将移除相关引用。

隐私说明
1. 本应用不上传、不收集你的设备信息；
2. 已安装模块、应用列表、分区信息仅在本机内存中读取并展示，不做外发；
3. 下载记录、主题、订阅源等配置仅保存在本机，可随配置文件导出。

风险提示
分区刷入、字库备份、模块刷入等操作会直接写入系统分区，请务必确认目标分区与镜像匹配。因误操作造成的设备损坏由使用者自行承担。`;

$("btn-terms").onclick = () => showSheet("用户协议", TERMS);
$("btn-legal").onclick = () => showSheet("侵权与免责说明", LEGAL);

/* ================= 下载设置（线程 / 缓存） ================= */

(function bindDlSettings() {
  function applyThreads(n) {
    const lbl = $("set-threads-label");
    if (lbl) lbl.textContent = String(n);
    if (A.downloadThreads) A.downloadThreads(n);
    if (A.cfgSet) A.cfgSet("dlthreads", String(n));
  }

  document.addEventListener("DOMContentLoaded", function () {
    const seg = $("seg-threads");
    if (seg) {
      let cur = 8;
      try { cur = parseInt(A.cfgGet ? A.cfgGet("dlthreads", "8") : "8", 10) || 8; } catch (e) {}
      seg.querySelectorAll("button").forEach(b => {
        b.classList.toggle("on", +b.dataset.v === cur);
        b.onclick = () => {
          seg.querySelectorAll("button").forEach(x => x.classList.remove("on"));
          b.classList.add("on");
          applyThreads(+b.dataset.v);
        };
      });
      applyThreads(cur);
    }
    const cc = $("btn-clear-cache");
    if (cc) cc.onclick = () => {
      let freed = 0;
      try { freed = A.clearCache ? A.clearCache() : 0; } catch (e) {}
      if (freed > 0) toast("已清理 " + fmtBytes(freed));
      else toast("缓存为空或清理失败");
      fillCacheSize();
    };
    fillCacheSize();
  });

  function fillCacheSize() {
    const el = $("set-cache");
    if (!el) return;
    try { el.textContent = fmtBytes(A.cacheSize ? A.cacheSize() : 0); } catch (e) { el.textContent = "—"; }
  }
  window.fillCacheSize = fillCacheSize;
})();

/* ================= 下载中心：手动输入链接 ================= */
(function bindDlUrlInput() {
  var TH = 8;
  function $(id) { return document.getElementById(id); }
  function guess(url) {
    try {
      var u = new URL(url);
      var p = decodeURIComponent(u.pathname.split("/").pop() || "");
      if (p && p.indexOf(".") > 0) return p;
    } catch (e) { }
    return "download-" + Date.now() + ".bin";
  }

  document.addEventListener("DOMContentLoaded", function () {
    var seg = $("seg-dl-threads");
    if (seg) {
      seg.querySelectorAll("button").forEach(function (b) {
        b.onclick = function () {
          seg.querySelectorAll("button").forEach(function (x) { x.classList.remove("on"); });
          b.classList.add("on");
          TH = +b.dataset.v;
          if (A.downloadThreads) A.downloadThreads(TH);
          if (A.cfgSet) A.cfgSet("dlthreads", String(TH));
        };
      });
      var saved = 8;
      try { saved = parseInt(A.cfgGet ? A.cfgGet("dlthreads", "8") : "8", 10) || 8; } catch (e) { }
      TH = saved;
      seg.querySelectorAll("button").forEach(function (b) { b.classList.toggle("on", +b.dataset.v === saved); });
    }

    var btn = $("dl-url-start");
    if (btn) btn.onclick = function () {
      var url = ($("dl-url") && $("dl-url").value || "").trim();
      if (!url) { toast("先填下载链接"); return; }
      if (!/^https?:\/\//i.test(url)) { toast("只支持 http(s) 直链"); return; }
      var name = ($("dl-name") && $("dl-name").value || "").trim() || guess(url);
      if (!A.fetchFile) { toast("原生桥不可用"); return; }
      try {
        var taskId = A.fetchFile("u" + Date.now(), url, name, "manual");
        if (!taskId) { toast("提交失败"); return; }
        // 用真实 taskId 建 UI 任务，dlt 事件按 id 精确匹配，不会串任务
        S.dlAct[taskId] = { id: taskId, name: name, url: url, done: 0, total: 0, status: "准备中", state: "waiting" };
        if (A.downloadThreads) A.downloadThreads(TH);
        if (A.cfgSet) A.cfgSet("dlthreads", String(TH));
        if (typeof renderDl === "function") renderDl();
        $("dl-url-result").innerHTML = '<span class="good">已加入：' + (typeof esc === "function" ? esc(name) : name) + ' · ' + TH + ' 线程</span>';
        toast("已加入下载");
        if ($("dl-url")) $("dl-url").value = "";
        if ($("dl-name")) $("dl-name").value = "";
      } catch (e) {
        toast("提交失败：" + (e && e.message ? e.message : ""));
      }
    };
  });
})();

/* ================= Root 管理器能力矩阵 ================= */
(function bindRootCaps() {
  function $(id) { return document.getElementById(id); }
  function yn(v) { return v ? '<span class="good">可用</span>' : '<span class="bad">不可用</span>'; }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"]/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]; }); }

  function render() {
    var box = $("caps-box");
    if (!box) return;
    var c = {};
    try { c = JSON.parse(A.rootCaps ? A.rootCaps() : "{}"); } catch (e) { c = {}; }
    if (!c || !c.manager) { box.innerHTML = '<span class="bad">无法探测</span>'; return; }

    var h = '<div class="row-head" style="margin-bottom:8px"><b>' + esc(c.manager) +
      '</b><span class="lbl">' + esc(c.version || "") + '</span></div>';
    h += '<div class="metric-grid">';
    h += '<div class="metric"><span>Shell</span><b>' + (c.shell ? "有" : "无") + '</b></div>';
    h += '<div class="metric"><span>模块列表</span><b>' + (c.list ? "可" : "否") + '</b></div>';
    h += '<div class="metric"><span>安装</span><b>' + (c.install ? "可" : "否") + '</b></div>';
    h += '<div class="metric"><span>启停</span><b>' + (c.toggle ? "可" : "否") + '</b></div>';
    h += '<div class="metric"><span>卸载</span><b>' + (c.uninstall ? "可" : "否") + '</b></div>';
    h += '<div class="metric"><span>挂载</span><b>' + esc(c.mountBackend || "—") + '</b></div>';
    h += '</div>';

    if (c.moduleDir) h += '<div class="note">模块目录：' + esc(c.moduleDir) + '</div>';
    if (c.installer) h += '<div class="note">安装命令：' + esc(c.installer) + '</div>';

    if (c.unsupported && c.unsupported.length) {
      h += '<div class="note warn">不支持：' + c.unsupported.map(esc).join("；") + '</div>';
    }
    if (c.evidence && c.evidence.length) {
      h += '<details class="fold"><summary>检测依据（' + c.evidence.length + ' 条）</summary><div class="note">' +
        c.evidence.map(esc).join("<br>") + '</div></details>';
    }
    box.innerHTML = h;
  }

  document.addEventListener("DOMContentLoaded", function () {
    var b = $("caps-refresh");
    if (b) b.onclick = render;
    if (A.rootCaps) render();
  });
})();
