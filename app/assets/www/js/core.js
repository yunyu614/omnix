/* Omnix 前端核心：状态 / 配置 / 网络 / 导航 / 事件
   所有页面脚本共享这里的全局对象与函数。 */
"use strict";

const A = window.Android || {};

/* ================= 状态 ================= */
const S = {
  // 外观
  mode: "auto", theme: "celadon", bar: "float", tr: "auto", autoTr: "on",
  // 数据
  subs: [], cache: {}, trCache: {}, dlHist: [], installed: {}, local: {},
  // 当前视图
  page: "home", sub: null, sheetOpen: false, modKind: "root", tab: "mod", srcFilter: "all",
  view: "all", fav: [], blocked: [], versions: {}, instLog: "", installing: false,
  // 异步数据
  apps: [], mods: [], mod: [], lsp: [], detail: {}, slot: { ab: false, slot: "", count: 0 },
  lspPage: 0, lspPageCount: 0, lspTotal: 0, lspLoading: false,
  dlAct: {}, fontEst: {}, partsCache: [],
  sel: { apps: new Set(), ab: new Set() },
  step: {},            // 各列表的分批渲染步长
  probe: false,        // 诊断探针（设置里打开后多打日志）
  sysDark: null
};

const TITLES = {
  home:  ["首页", "Root 环境与设备概览"],
  mod:   ["模块", "KernelSU 与 LSPosed 模块索引"],
  tools: ["多功能", "系统工具与模块管理"],
  set:   ["设置", "外观、翻译与关于"]
};

/* ================= 小工具 ================= */
const $  = id => document.getElementById(id);
const $$ = sel => Array.prototype.slice.call(document.querySelectorAll(sel));
const esc = s => String(s == null ? "" : s).replace(/[&<>"']/g,
  c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const unesc = s => String(s == null ? "" : s)
  .replace(/&amp;/g, "&").replace(/&lt;/g, "<").replace(/&gt;/g, ">")
  .replace(/&quot;/g, '"').replace(/&#39;/g, "'");

/** 写文本，空值统一显示 — */
function set(id, v) {
  const el = $(id);
  if (el) el.textContent = v == null || v === "" ? "—" : v;
}

function num(s) {
  const n = parseFloat(String(s == null ? "" : s).trim());
  return isNaN(n) ? 0 : n;
}

/** 版本号比较：1.2.3 > 1.2 */
function cmpVer(a, b) {
  const pa = String(a || "").replace(/^[^\d]*/, "").split(/[.\-_+ (]/).map(x => parseInt(x, 10) || 0);
  const pb = String(b || "").replace(/^[^\d]*/, "").split(/[.\-_+ (]/).map(x => parseInt(x, 10) || 0);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] || 0) - (pb[i] || 0);
    if (d) return d;
  }
  return 0;
}

function fmtBytes(b) {
  b = Number(b) || 0;
  if (b >= 1073741824) return (b / 1073741824).toFixed(2) + " GB";
  if (b >= 1048576) return (b / 1048576).toFixed(1) + " MB";
  if (b >= 1024) return (b / 1024).toFixed(0) + " KB";
  return b + " B";
}

/** 搜索防抖：大列表每次按键全量重绘会卡，250ms 合并一次 */
function debounce(fn, ms) {
  let t = null;
  return function () {
    const args = arguments, self = this;
    clearTimeout(t);
    t = setTimeout(() => fn.apply(self, args), ms || 250);
  };
}

function verLabel(v) {
  if (!v) return "";
  const s = String(v);
  return /^[vV]/.test(s) ? s : "v" + s;
}

/** 本地时间：yyyy-MM-dd HH:mm */
function timeLabel(ms) {
  try {
    return new Date(Number(ms) || Date.now()).toLocaleString("zh-CN", { hour12: false }).slice(0, 16);
  } catch (e) { return ""; }
}

/* ================= 配置 ================= */
function loadCfg() {
  const g = (k, d) => { try { return A.cfgGet ? A.cfgGet(k, d) : d; } catch (e) { return d; } };
  S.mode  = g("mode", "auto");
  S.theme = g("theme", "celadon");
  S.bar   = g("bar", "float");
  S.tr    = g("tr", "auto");
  S.autoTr = g("autoTr", "on");
  S.probe = g("probe", "0") === "1";
  try { S.subs = JSON.parse(g("subs", "[]")) || []; } catch (e) { S.subs = []; }
  try { S.cache = JSON.parse(g("relCache", "{}")) || {}; } catch (e) { S.cache = {}; }
  try { S.trCache = JSON.parse(g("trCache", "{}")) || {}; } catch (e) { S.trCache = {}; }
  try { S.dlHist = JSON.parse(g("dlHist", "[]")) || []; } catch (e) { S.dlHist = []; }
  try { S.fav = JSON.parse(g("fav", "[]")) || []; } catch (e) { S.fav = []; }
  try { S.blocked = JSON.parse(g("blocked", "[]")) || []; } catch (e) { S.blocked = []; }
}

function saveCfg() {
  if (!A.cfgSet) return;
  A.cfgSet("mode", S.mode);
  A.cfgSet("theme", S.theme);
  A.cfgSet("bar", S.bar);
  A.cfgSet("tr", S.tr);
  A.cfgSet("autoTr", S.autoTr);
  A.cfgSet("subs", JSON.stringify(S.subs));
}

const saveCache  = () => { if (A.cfgSet) A.cfgSet("relCache", JSON.stringify(S.cache)); };
const saveFav    = () => { if (A.cfgSet) A.cfgSet("fav", JSON.stringify(S.fav)); };
const saveBlock  = () => { if (A.cfgSet) A.cfgSet("blocked", JSON.stringify(S.blocked)); };

/** 模块唯一键：优先包名，其次仓库，最后退化成名字 */
function modKey(m) {
  if (!m) return "";
  return m.pkg || m.repo || m.id || ("name:" + m.name);
}

const isFav = m => S.fav.indexOf(modKey(m)) >= 0;
const isBlocked = m => S.blocked.indexOf(modKey(m)) >= 0;

function toggleFav(m) {
  const k = modKey(m);
  const i = S.fav.indexOf(k);
  if (i >= 0) S.fav.splice(i, 1); else S.fav.push(k);
  saveFav();
  return i < 0;
}

function toggleBlock(m) {
  const k = modKey(m);
  const i = S.blocked.indexOf(k);
  if (i >= 0) S.blocked.splice(i, 1); else S.blocked.push(k);
  saveBlock();
  return i < 0;
}
const saveHist   = () => {
  if (S.dlHist.length > 100) S.dlHist.length = 100;
  if (A.cfgSet) A.cfgSet("dlHist", JSON.stringify(S.dlHist));
};

/* ================= 网络 ================= */
const CACHE_TTL = 6 * 3600 * 1000;
let seq = 0;
const pending = new Map();

/** GET → Promise<body>；正文由原生暂存，前端用 body(id) 取，避免超长字符串过 JS */
function http(url) {
  return new Promise((res, rej) => {
    if (!A.fetch) { rej(new Error("原生桥不可用")); return; }
    const id = "r" + (++seq);
    pending.set(id, { res, rej, at: Date.now() });
    A.fetch(id, url);
    setTimeout(() => { if (pending.has(id)) { pending.delete(id); rej(new Error("超时")); } }, 30000);
  });
}

function httpPost(url, payload, ctype) {
  return new Promise((res, rej) => {
    if (!A.post) { rej(new Error("原生桥不可用")); return; }
    const id = "p" + (++seq);
    pending.set(id, { res, rej, at: Date.now() });
    A.post(id, url, payload, ctype || "application/json");
    setTimeout(() => { if (pending.has(id)) { pending.delete(id); rej(new Error("超时")); } }, 30000);
  });
}

/** 失败重试一次 */
async function httpRetry(url) {
  try { return await http(url); }
  catch (e) { return await http(url); }
}

function onHttp(d) {
  const p = pending.get(d.id);
  if (!p) return;
  pending.delete(d.id);
  const body = A.body ? String(A.body(d.id) || "") : "";
  if (d.code >= 200 && d.code < 400) p.res(body);
  else p.rej(new Error("HTTP " + d.code));
}

/** 仓库索引本地缓存：命中即渲染，后台静默刷新（stale-while-revalidate） */
function cacheGet(key) {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return null;
    const o = JSON.parse(raw);
    if (!o || !Array.isArray(o.data) || !o.data.length) return null;
    return o;
  } catch (e) { return null; }
}

/** 只保留列表需要的字段，控制 localStorage 体积（alt 模块的 code / 图标 URL 必须留着） */
function cacheSet(key, data, meta) {
  try {
    const slim = data.slice(0, 3000).map(m => ({
      name: m.name, desc: m.desc, ver: m.ver, src: m.src, sk: m.sk, kind: m.kind,
      url: m.url, repo: m.repo, stars: m.stars, author: m.author, id: m.id,
      code: m.code, icon: m.icon, pkg: m.pkg
    }));
    localStorage.setItem(key, JSON.stringify({ t: Date.now(), data: slim, meta: meta || {} }));
  } catch (e) {}
}

/* ================= 列表分批 ================= */
/** 首屏只渲染 120 行，避免一次插 400+ 卡片造成掉帧；每个列表各自记步长 */
function pageSlice(key, list) {
  const step = S.step[key] || 120;
  return list.length > step ? list.slice(0, step) : list;
}

function moreBtn(key, total, shown) {
  if (total <= shown) return "";
  return `<button class="btn wide" data-more="${key}" style="margin:10px 0 0">加载更多（${shown}/${total}）</button>`;
}

function stepMore(key, rerender) {
  S.step[key] = (S.step[key] || 120) + 120;
  rerender();
}

/* ================= 导航 ================= */
let viewStack = [{ kind: "main", page: "home" }];

function showPage(id, title, sub, keepScroll) {
  $$(".page").forEach(s => s.classList.toggle("on", s.id === "p-" + id));
  $("pg-title").textContent = title;
  $("pg-sub").textContent = sub || "";
  const sc = $("scroll");
  if (!keepScroll) { sc.scrollTop = 0; return; }
  const cur = viewStack[viewStack.length - 1];
  const target = (cur && cur.scroll) || 0;
  requestAnimationFrame(() => { sc.scrollTop = target; });
  setTimeout(() => { if (Math.abs(sc.scrollTop - target) > 4) sc.scrollTop = target; }, 90);
}

function saveScroll() {
  const sc = $("scroll");
  const cur = viewStack[viewStack.length - 1];
  if (sc && cur) cur.scroll = sc.scrollTop;
}

function updateDepth() {
  const d = (S.sub ? 1 : 0) + (S.page !== "home" ? 1 : 0) + (S.sheetOpen ? 1 : 0);
  if (A.setDepth) A.setDepth(d);
}

function renderView(v) {
  if (v.kind === "main") {
    S.page = v.page; S.sub = null;
    $$("#nav button").forEach(b => b.classList.toggle("on", b.dataset.p === v.page));
    const t = TITLES[v.page] || TITLES.home;
    showPage(v.page, t[0], t[1], !!v.scroll);
  } else {
    S.sub = v.id;
    showPage(v.id, v.title, v.sub || "", !!v.scroll);
  }
  updateDepth();
}

function go(p) {
  closeSheet();
  S.step = {};
  viewStack = [{ kind: "main", page: p }];
  renderView(viewStack[viewStack.length - 1]);
  if (p === "mod") loadTab(false);
  if (p === "tools") renderTools();
}

function openSub(id, title, sub) {
  saveScroll();
  S.step = {};
  viewStack.push({ kind: "sub", id: id, title: title, sub: sub });
  renderView(viewStack[viewStack.length - 1]);
}

function goBack() {
  if (S.sheetOpen) { closeSheet(); return; }
  if (viewStack.length > 1) {
    saveScroll();
    viewStack.pop();
    renderView(viewStack[viewStack.length - 1]);
    return;
  }
  if (S.page !== "home") { go("home"); return; }
  if (A.finishApp) A.finishApp();
}

window.__back = goBack;

/* ================= 事件 ================= */
const EVENTS = {
  env:       d => fillEnv(d),
  http:      d => onHttp(d),
  dl:        d => onDl(d, "dl"),
  dlp:       d => onDl(d, "dlp"),
  dlt:       d => onDl(d, "dlt"),
  fontpicked: d => { if (typeof onFontPicked === "function") onFontPicked(d); },
  otapicked:  d => { if (typeof onOtaPicked === "function") onOtaPicked(d); },
  pay_list:   d => { if (typeof onPayList === "function") onPayList(d); },
  pay_list_start: d => { },
  pay_extract_start: d => { if (typeof onPayExtractStart === "function") onPayExtractStart(d); },
  pay_progress: d => { if (typeof onPayProgress === "function") onPayProgress(d); },
  pay_done:   d => { if (typeof onPayDone === "function") onPayDone(d); },
  pay_state:  d => { if (typeof onPayState === "function") onPayState(d); },
  probe_done: d => { if (typeof onProbeDone === "function") onProbeDone(d); },
  fwpicked:  d => { if (typeof onFwPicked === "function") onFwPicked(d); },
  fw_list:   d => { if (typeof onFwList === "function") onFwList(d); },
  fw_done:   d => { if (typeof onFwDone === "function") onFwDone(d); },
  sys:       d => onSys(d),
  installed: d => onInstalled(d),
  frozen:    d => onFrozen(d),
  opdone:    d => onOpDone(d),
  batchdone: d => onBatchDone(d),
  toast:     raw => toast(String(raw)),
  config:    raw => importConfigText(raw),
  ilog:      d => onInstallLog(d),
  idone:     d => onInstallDone(d)
};

/** 与原生 SYS_IDS 对齐 */
const SYS_IDS = new Set([
  "detail", "apps", "battery", "parts", "modules", "slot", "fontest", "lspbundle",
  "spoofprops", "versions"
]);

window.onNativeEvent = function (ev, data) {
  let d = {};
  try { d = JSON.parse(data || "{}"); } catch (e) {}
  const h = EVENTS[ev];
  if (!h) { console.warn("EVENT-UNHANDLED " + ev); return; }
  try { h(ev === "toast" || ev === "config" ? data : d); }
  catch (e) { console.warn("EVENT-ERR " + ev + " " + (e && e.message)); }
};

/** 启动自检：原生契约表与前端处理表做差集，漏接立刻可见 */
function contractCheck() {
  try {
    if (!A.contract) return;
    const c = JSON.parse(A.contract());
    const sysMiss = (c.sys || []).filter(id => !SYS_IDS.has(id));
    const chMiss = (c.channels || []).filter(id => !(id in EVENTS));
    const sysExtra = Array.from(SYS_IDS).filter(id => (c.sys || []).indexOf(id) < 0);
    if (sysMiss.length || chMiss.length || sysExtra.length)
      console.warn("CONTRACT-MISS sys=" + sysMiss.join(",") +
                   " chan=" + chMiss.join(",") + " extra=" + sysExtra.join(","));
    else
      console.log("CONTRACT-OK " + (c.sys || []).length + " sys / " + (c.channels || []).length + " chan");
  } catch (e) {}
}

/** 统一错误码 → 人话 */
const ERR_TEXT = {
  OK: "",
  NO_ROOT:     "需要 Root 授权，请到管理器里允许",
  NO_PERM:     "权限不足，可能被 SELinux 拦住",
  ROM_BLOCKED: "当前 ROM 拦截了该操作",
  NOT_FOUND:   "目标不存在",
  TIMEOUT:     "操作超时，可以重试",
  UNSUPPORTED: "当前环境不支持该操作",
  INVALID:     "参数不合法"
};

function errText(d) {
  if (!d) return "操作失败";
  if (d.ok) return d.msg || "完成";
  const base = ERR_TEXT[d.code] || "操作失败";
  return d.msg ? (base + " · " + d.msg) : base;
}

/* ================= 全局绑定 ================= */
$$("#nav button").forEach(b => { b.onclick = () => go(b.dataset.p); });
$$("[data-back]").forEach(b => { b.onclick = goBack; });
$("dl-pill").onclick = () => { openSub("dl", "下载中心", "进度 · 历史 · 安装"); renderDl(); };

/** 「加载更多」统一入口 */
document.addEventListener("click", e => {
  const btn = e.target.closest ? e.target.closest("[data-more]") : null;
  if (!btn) return;
  const key = btn.dataset.more;
  if (key === "apps") stepMore(key, renderApps);
  else if (key === "ab") stepMore(key, renderAbList);
  else if (key === "mod") stepMore(key, renderMods);
  else if (key === "part") stepMore(key, () => renderParts(S.partsCache));
});
