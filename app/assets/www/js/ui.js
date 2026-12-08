/* Omnix 界面层：主题、弹层、提示、图标缓存 */
"use strict";

const THEMES = [
  { id: "mist",     n: "雾泉", c: ["#006699", "#167F94"] },
  { id: "celadon",  n: "青瓷", c: ["#2F7966", "#487565"] },
  { id: "violet",   n: "暮云", c: ["#6750A4", "#8A6B91"] },
  { id: "sakura",   n: "樱粉", c: ["#B5546E", "#C97F92"] },
  { id: "amber",    n: "琥珀", c: ["#B0703A", "#C98A45"] },
  { id: "mocha",    n: "摩卡", c: ["#8B5E3C", "#A67C52"] },
  { id: "graphite", n: "石墨", c: ["#3C4854", "#55636F"] },
  { id: "ocean",    n: "深海", c: ["#0C6E8C", "#1D8FA6"] }
];

/* ================= 主题 ================= */
function prefNight() {
  if (typeof S.sysDark === "boolean") return S.sysDark;
  return !!(window.matchMedia && window.matchMedia("(prefers-color-scheme:dark)").matches);
}

const isNight = () => S.mode === "night" || (S.mode === "auto" && prefNight());

function applyTheme() {
  const night = isNight(), html = document.documentElement;
  html.dataset.theme = S.theme;
  html.dataset.mode = night ? "night" : "day";
  $("nav").className = S.bar;
  requestAnimationFrame(() => {
    const bg = getComputedStyle(html).getPropertyValue("--bg").trim();
    if (A.bars && bg) A.bars(bg, !night);
    if (A.setIcon) A.setIcon(S.theme);
  });
}

if (window.matchMedia) {
  try {
    window.matchMedia("(prefers-color-scheme:dark)")
      .addEventListener("change", () => { if (S.mode === "auto") applyTheme(); });
  } catch (e) {}
}

/** 分段控件：把按钮组绑到 state 的某个键 */
function bindSeg(id, key, after) {
  const box = $(id);
  if (!box) return;
  box.querySelectorAll("button").forEach(b => {
    b.classList.toggle("on", b.dataset.v === S[key]);
    b.onclick = () => {
      box.querySelectorAll("button").forEach(x => x.classList.remove("on"));
      b.classList.add("on");
      S[key] = b.dataset.v;
      saveCfg();
      if (after) after();
    };
  });
}

function renderThemes() {
  const box = $("theme-grid");
  if (!box) return;
  box.innerHTML = THEMES.map(t => `
    <button class="theme-b ${t.id === S.theme ? "on" : ""}" data-t="${t.id}" style="--t1:${t.c[0]};--t2:${t.c[1]}">
      <i></i><span>${t.n}</span></button>`).join("");
  box.querySelectorAll(".theme-b").forEach(b => {
    b.onclick = () => {
      S.theme = b.dataset.t;
      saveCfg(); renderThemes(); applyTheme();
    };
  });
}

/* ================= 弹层 ================= */
function showSheet(title, body, acts) {
  $("sheet-title").textContent = title;
  $("sheet-body").textContent = body;
  const box = $("sheet-act");
  box.innerHTML = "";
  (acts || []).forEach(a => {
    const b = document.createElement("button");
    b.className = "btn wide" + (a.pri ? "" : " ghost");
    b.textContent = a.label;
    b.onclick = a.fn;
    box.appendChild(b);
  });
  $("sheet").classList.remove("hidden");
  S.sheetOpen = true;
  updateDepth();
}

function closeSheet() {
  $("sheet").classList.add("hidden");
  S.sheetOpen = false;
  updateDepth();
}

$("sheet-x").onclick = closeSheet;
$("sheet").onclick = e => { if (e.target.id === "sheet") closeSheet(); };

/* ================= 提示 ================= */
let toastTimer = null;

function toast(msg) {
  let el = $("toast");
  if (!el) {
    el = document.createElement("div");
    el.id = "toast";
    el.style.cssText = "position:fixed;left:50%;bottom:calc(96px + env(safe-area-inset-bottom));"
      + "transform:translateX(-50%);background:var(--glass);color:var(--txt);border:1px solid var(--line);"
      + "padding:10px 18px;border-radius:14px;font-size:13px;font-weight:600;z-index:80;"
      + "box-shadow:0 16px 36px -18px rgba(var(--shadow),.9);-webkit-backdrop-filter:blur(20px);"
      + "backdrop-filter:blur(20px);max-width:86%;text-align:center;opacity:0;transition:opacity .2s";
    document.body.appendChild(el);
  }
  el.textContent = msg;
  el.style.opacity = "1";
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.style.opacity = "0"; }, 2600);
}

let bannerTimer = null;

/** 顶部状态条：成功 / 警告 / 错误，3 秒自动收起 */
function banner(text, tone) {
  let el = $("omnix-banner");
  if (!el) {
    el = document.createElement("div");
    el.id = "omnix-banner";
    document.body.appendChild(el);
  }
  el.className = "banner" + (tone ? " " + tone : "");
  el.textContent = String(text || "");
  el.onclick = () => el.classList.remove("on");
  requestAnimationFrame(() => el.classList.add("on"));
  clearTimeout(bannerTimer);
  bannerTimer = setTimeout(() => el.classList.remove("on"), 3000);
}

/* ================= 骨架屏 ================= */
function skeleton(rows) {
  const n = rows || 4;
  return '<div class="glass skeleton">' +
    Array.from({ length: n }, () => '<div class="sk-row"></div>').join("") + "</div>";
}

function emptyCard(text) {
  return '<div class="glass card"><div class="empty">' + esc(text) + "</div></div>";
}

/* ================= 应用图标 ================= */
const iconCache = new Map();

/** 批量取图标（原生一次调用最多 80 个），已有缓存的跳过 */
function loadIcons(pkgs, cb) {
  const need = pkgs.filter(p => p && !iconCache.has(p));
  if (!need.length) { cb(); return; }
  try {
    const map = JSON.parse(A.pkgIcons ? A.pkgIcons(need.join(",")) : "{}");
    Object.keys(map).forEach(k => iconCache.set(k, map[k]));
  } catch (e) {}
  cb();
}

function iconImg(pkg, label) {
  const b64 = iconCache.get(pkg);
  if (b64) return `<div class="use-ico"><img src="data:image/png;base64,${b64}" alt=""></div>`;
  const ch = String(label || "?")[0];
  return `<div class="use-ico"><span class="ph">${esc(ch)}</span></div>`;
}
