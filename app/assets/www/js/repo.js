/* Omnix 模块仓库：KernelSU / KernelSU-Next / Magisk Alt / LSPosed / Xposed */
"use strict";

const SRC = {
  ksu:    { n: "KernelSU 官方",   kind: "ksuHtml", url: "https://modules.kernelsu.org/en/" },
  ksunext:{ n: "KernelSU-Next",   kind: "json", repo: "KernelSU-Next/KernelSU-Next-Modules-Repo", path: "modules.json" },
  alt:    { n: "Magisk Alt Repo", kind: "alt",  repo: "Magisk-Modules-Alt-Repo/json-v2", path: "json/modules.json" },
  lsp:    { n: "LSPosed 官方",    kind: "lspPage", base: "https://modules.lsposed.org/module-list/" },
  xposed: { n: "Xposed 模块组织", kind: "org", org: "Xposed-Modules-Repo" }
};

const CACHE_MOD = "cache_mod_v6";
const CACHE_LSP = "cache_lsp_v6";

/* ================= 解析 ================= */

/** 模块名清理：部分仓库把哈希或 slug 拼在名字前面 */
function cleanModName(n) {
  return String(n || "").replace(/^[0-9a-f]{10,24}\s*[·•:|-]\s*/i, "").trim();
}

function parseKsu(html) {
  const out = [];
  const chunks = html.split('data-stars="');
  for (let i = 1; i < chunks.length; i++) {
    const c = chunks[i];
    const mSlug = c.match(/\/en\/modules\/([^/"']+)\//);
    const mName = c.match(/class="link">([^<]+)<\/a>/);
    if (!mSlug || !mName) continue;
    const mDesc = c.match(/line-clamp-3 text-muted">([^<]*)</);
    const mVer = c.match(/label-success"[^>]*>([^<]+)</);
    const mIcon = c.match(/<img src="([^"]+)"/);
    out.push({
      name: cleanModName(unesc(mName[1])) || unesc(mName[1]),
      desc: unesc(mDesc ? mDesc[1] : ""),
      ver: unesc(mVer ? mVer[1] : ""),
      stars: parseInt(c, 10) || 0,
      src: SRC.ksu.n, sk: "ksu", kind: "ksu",
      icon: mIcon ? (mIcon[1].startsWith("http") ? mIcon[1] : "https://modules.kernelsu.org" + mIcon[1]) : "",
      url: "https://modules.kernelsu.org/en/modules/" + mSlug[1] + "/"
    });
  }
  return out;
}

function parseModulesJson(body) {
  let j;
  try { j = JSON.parse(body); } catch (e) { return []; }
  const arr = Array.isArray(j) ? j : (j.modules || []);
  return arr.filter(m => m && m.name).map(m => ({
    name: m.name,
    desc: m.description || m.summary || "",
    ver: String(m.latestVersion || m.version || ""),
    stars: 0, author: m.author || "", src: SRC.ksunext.n, sk: "ksunext", kind: "repo",
    repo: (String(m.repoUrl || m.sourceUrl || "").match(/github\.com\/([\w.-]+\/[\w.-]+)/) || [])[1] || "",
    icon: "", url: m.repoUrl || ""
  }));
}

function parseAlt(body) {
  let j;
  try { j = JSON.parse(body); } catch (e) { return []; }
  return (j.modules || []).filter(m => m && m.id).map(m => ({
    name: m.name || m.id,
    desc: m.description || "",
    ver: String(m.version || ""),
    stars: 0, author: m.author || "", src: SRC.alt.n, sk: "alt", kind: "alt",
    id: m.id, code: m.versionCode || 0, repo: "", icon: "", url: ""
  }));
}

function parseLspPage(body) {
  let j;
  try { j = JSON.parse(body); } catch (e) { return { list: [], page: 0, pages: 0, total: 0 }; }
  const list = (j.modules || []).map(m => ({
    name: (m.description || "").trim() || m.name,
    pkg: m.name,
    desc: m.summary || "",
    ver: String(m.latestRelease || "").replace(/^\d+[-_]/, ""),
    stars: m.stargazerCount || 0,
    author: m.firstContributor || "",
    src: SRC.lsp.n, sk: "lsp", kind: "repo", icon: "",
    repo: (String(m.url || "").match(/github\.com\/([\w.-]+\/[\w.-]+)/) || [])[1] || "",
    url: m.url || ""
  }));
  return { list: list, page: j.page || 0, pages: j.pageCount || 0, total: j.total || 0 };
}

function parseOrg(body) {
  let j;
  try { j = JSON.parse(body); } catch (e) { return []; }
  if (!Array.isArray(j)) return [];
  return j.map(r => {
    const owner = (r.owner && r.owner.login) || "";
    return {
      name: r.name, desc: r.description || "", ver: "", stars: r.stargazers_count || 0,
      author: owner, src: SRC.xposed.n, sk: "xposed", kind: "repo",
      repo: owner + "/" + r.name, url: r.html_url,
      icon: owner ? "https://github.com/" + owner + ".png?size=96" : ""
    };
  });
}

/* ================= 来源筛选 ================= */

/** 源是否启用（默认全开，存 cfg） */
function srcEnabled(key) {
  if (key === "all") return true;
  try {
    const v = A.cfgGet ? A.cfgGet("src." + key, "1") : "1";
    return v !== "0";
  } catch (e) { return true; }
}
function setSrcEnabled(key, on) {
  if (key === "all") return;
  try { if (A.cfgSet) A.cfgSet("src." + key, on ? "1" : "0"); } catch (e) { }
}

const SRC_LABELS = {
  all: "全部",
  ksu: "KernelSU 官方",
  ksunext: "KernelSU-Next",
  alt: "Magisk Alt",
  lsp: "LSPosed 官方",
  xposed: "Xposed 组织"
};

function srcKeysForTab() {
  const base = S.tab === "mod" ? ["all", "ksu", "ksunext", "alt"] : ["all", "lsp", "xposed"];
  // all 永远在；其余按开关过滤（全关时退回 all，避免空列表）
  const on = base.filter(k => k === "all" || srcEnabled(k));
  return on.length > 1 ? on : ["all"];
}

/**
 * 模块来源键：新数据带 sk，老缓存只有 src / kind，这里统一反推。
 * 少了这层兜底，从旧版本升上来的缓存按来源筛选会一条都不剩。
 */
function srcKeyOf(m) {
  if (!m) return "";
  if (m.sk) return m.sk;
  const src = String(m.src || "");
  if (src.indexOf("KernelSU-Next") >= 0) return "ksunext";
  if (src.indexOf("KernelSU") >= 0) return "ksu";
  if (src.indexOf("Alt") >= 0) return "alt";
  if (src.indexOf("LSPosed") >= 0) return "lsp";
  if (src.indexOf("Xposed") >= 0) return "xposed";
  if (m.kind === "ksu") return "ksu";
  if (m.kind === "alt") return "alt";
  if (m.kind === "lsp") return "lsp";
  return "";
}

/** 已装模块的键集合（用版本表 + 已装列表推） */
function installedKeys() {
  const set = new Set();
  Object.keys(S.versions || {}).forEach(k => set.add(k));
  (S.mods || []).forEach(m => {
    if (m.kind === "xposed") set.add(m.id);
    else set.add(m.id);
  });
  return set;
}

function isInstalled(m) {
  const k = modKey(m);
  if (!k) return false;
  if (S.versions && S.versions[k]) return true;
  const keys = installedKeys();
  if (keys.has(k)) return true;
  const name = normName(cleanModName(m.name));
  return (S.mods || []).some(x => x.kind !== "xposed" && normName(x.name) === name);
}

/** 当前 tab 下按 视图 + 来源 过滤后的列表 */
function currentList() {
  const all = S.tab === "mod" ? S.mod : S.lsp;
  const view = S.view || "all";
  let list = all;
  if (view === "fav") list = list.filter(isFav);
  else if (view === "installed") list = list.filter(isInstalled);
  else if (view === "blocked") list = list.filter(isBlocked);
  else list = list.filter(m => !isBlocked(m));      // 默认隐藏已屏蔽

  if (S.updOnly) {
    const ids = new Set(findUpdates().map(u => normName(u.name)));
    list = list.filter(m => ids.has(normName(cleanModName(m.name))));
  }

  const f = S.srcFilter || "all";
  return f === "all" ? list : list.filter(m => srcKeyOf(m) === f);
}

function fillModStats() {
  const all = S.tab === "mod" ? S.mod : S.lsp;
  const set = (id, v) => { const e = document.getElementById(id); if (e) e.textContent = v == null ? "—" : v; };
  set("mod-stat-total", all.filter(m => !isBlocked(m)).length || "—");
  set("mod-stat-inst", all.filter(isInstalled).length || 0);
  set("mod-stat-fav", all.filter(isFav).length || 0);
}

function renderViewFilter() {
  const box = $("view-filter");
  if (!box) return;
  fillModStats();
  const all = S.tab === "mod" ? S.mod : S.lsp;
  const counts = {
    all: all.filter(m => !isBlocked(m)).length,
    fav: all.filter(isFav).length,
    installed: all.filter(isInstalled).length,
    blocked: all.filter(isBlocked).length
  };
  // 交接单 2：模块页二级切换 = 发现 / 已安装 / 收藏（已屏蔽放最后作为筛选）
  const labels = { all: "发现", installed: "已安装", fav: "收藏", blocked: "已屏蔽" };
  if (!counts[S.view] && S.view !== "all") S.view = "all";
  box.innerHTML = ["all", "installed", "fav", "blocked"].map(v =>
    `<button class="chip ${S.view === v ? "on" : ""}" data-view="${v}">`
    + labels[v] + (counts[v] ? `<em>${counts[v]}</em>` : "") + `</button>`).join("");
  box.querySelectorAll(".chip").forEach(b => {
    b.onclick = () => { S.view = b.dataset.view; S.updOnly = false; S.step = {}; renderMods(); };
  });
}

function renderSrcFilter() {
  const box = $("src-filter");
  if (!box) return;
  const keys = srcKeysForTab();
  if (keys.indexOf(S.srcFilter) < 0) S.srcFilter = "all";
  const all = S.tab === "mod" ? S.mod : S.lsp;
  box.innerHTML = keys.map(k => {
    const n = k === "all" ? all.length : all.filter(m => srcKeyOf(m) === k).length;
    return `<button class="chip ${S.srcFilter === k ? "on" : ""}" data-src="${k}">`
      + SRC_LABELS[k] + (n ? `<em>${n}</em>` : "") + `</button>`;
  }).join("");
  box.querySelectorAll(".chip").forEach(b => {
    b.onclick = () => {
      S.srcFilter = b.dataset.src;
      S.step = {};
      renderMods();
    };
  });
}

/* ================= 加载 ================= */

async function loadModTab(force) {
  if (S.mod.length && !force) { renderMods(); return; }
  const cache = cacheGet(CACHE_MOD);
  if (cache && !S.mod.length) {
    S.mod = cache.data;
    renderMods();                                    // 先用缓存出画面，不等网络
    if (!force && Date.now() - cache.t < CACHE_TTL) return;
  }
  if (!S.mod.length) $("mod-list").innerHTML = skeleton(5);

  const [a, b, c] = await Promise.all([
    srcEnabled("ksu") ? httpRetry(SRC.ksu.url).then(parseKsu).catch(() => []) : Promise.resolve([]),
    srcEnabled("ksunext") ? ghFile(SRC.ksunext.repo, SRC.ksunext.path).then(parseModulesJson).catch(() => []) : Promise.resolve([]),
    srcEnabled("alt") ? ghFile(SRC.alt.repo, SRC.alt.path).then(parseAlt).catch(() => []) : Promise.resolve([])
  ]);
  const merged = [].concat(a, b, c);
  if (merged.length) { S.mod = merged; cacheSet(CACHE_MOD, merged); }
  renderMods();
}

async function loadLspTab(force, more) {
  if (!more && S.lsp.length && !force) { renderMods(); return; }
  if (!more) {
    const cache = cacheGet(CACHE_LSP);
    if (cache && !S.lsp.length) {
      S.lsp = cache.data;
      const mt = cache.meta || {};
      S.lspTotal = mt.total || 0;
      S.lspPageCount = mt.pages || 0;
      S.lspPage = mt.page || 0;
      renderMods();
      if (!force && Date.now() - cache.t < CACHE_TTL) return;
    }
    if (!S.lsp.length) $("mod-list").innerHTML = skeleton(6);
  }
  const batch = more ? 10 : 5;
  const from = S.lspPage + 1;
  const tasks = [];
  for (let i = from; i < from + batch; i++) {
    if (S.lspPageCount && i > S.lspPageCount) break;
    tasks.push(http(SRC.lsp.base + i + ".json").then(parseLspPage).catch(() => null));
  }
  if (!S.lsp.length) {
    tasks.push(http("https://api.github.com/orgs/" + SRC.xposed.org + "/repos?per_page=100&sort=updated")
      .then(parseOrg).catch(() => []));
  }
  const res = await Promise.all(tasks);
  for (const r of res) {
    if (!r) continue;
    if (Array.isArray(r)) { if (r.length) S.lsp = S.lsp.concat(r); continue; }
    if (r.list && r.list.length) {
      S.lspPage = Math.max(S.lspPage, r.page || 0);
      S.lspPageCount = r.pages || 0;
      S.lspTotal = r.total || 0;
      S.lsp = S.lsp.concat(r.list);
    }
  }
  if (S.lsp.length) {
    cacheSet(CACHE_LSP, S.lsp,
      { total: S.lspTotal, pages: S.lspPageCount, page: S.lspPage });
  }
  renderMods();
}

function loadTab(force) {
  if (S.tab === "mod") loadModTab(force); else loadLspTab(force, false);
}

/* 滚动到底自动续拉（只有 LSPosed 源是分页的；真正滚动的是 #scroll） */
(function bindInfinite() {
  const scroller = $("scroll");
  if (!scroller) return;
  scroller.addEventListener("scroll", () => {
    if (S.tab !== "lsp" || S.lspLoading) return;
    if (S.lspPageCount && S.lspPage >= S.lspPageCount) return;
    const nearBottom = scroller.scrollTop + scroller.clientHeight >= scroller.scrollHeight - 320;
    if (!nearBottom) return;
    S.lspLoading = true;
    loadLspTab(false, true).catch(() => {}).then(() => { S.lspLoading = false; });
  }, { passive: true });
})();

/* ================= 渲染 ================= */

function renderMods() {
  renderViewFilter();
  renderSrcFilter();
  renderUpdates();
  const list = currentList();
  const allCount = S.tab === "mod" ? S.mod.length : S.lsp.length;
  $("src-line").textContent = S.tab === "mod"
    ? "来源：KernelSU 官方 · KernelSU-Next · Magisk Alt Repo"
    : "来源：LSPosed 官方 · Xposed 模块组织";
  $("src-total").textContent = S.tab === "mod"
    ? (S.srcFilter === "all" ? allCount + " 个模块"
        : list.length + " / " + allCount + " 个模块")
    : (S.lspTotal ? "已加载 " + S.lsp.length + " / 共 " + S.lspTotal : allCount + " 个模块");

  const box = $("mod-list");
  if (!list.length) { box.innerHTML = emptyCard("暂无数据"); return; }
  const shown = pageSlice("mod", list);
  box.innerHTML = shown.map((m, i) => {
    const ico = m.icon
      ? `<div class="mi"><img src="${esc(m.icon)}" loading="lazy" onerror="this.parentElement.style.display='none'"></div>`
      : "";
    const descTxt = m.desc || m.pkg || (m.author ? "作者 " + m.author : "") || "";
    return `<div class="glass mod ${m.icon ? "" : "noicon"}" data-i="${i}">
      ${ico}
      <div class="b">
        <div class="nm">${esc(cleanModName(m.name))} ${m.ver ? `<span class="ver">${esc(m.ver)}</span>` : ""}</div>
        <div class="ds"${m.desc ? ` data-desc="${esc(m.desc)}"` : ""}>${esc(descTxt)}</div>
        <div class="mt"><span class="badge-src">${esc(m.src)}</span>${m.stars ? `<span>★ ${m.stars}</span>` : ""}${m.pkg ? `<span>${esc(m.pkg)}</span>` : ""}</div>
      </div>
      <div class="mod-acts">
        <button class="mod-tiny fav ${isFav(m) ? "on" : ""}" data-fav="${i}" title="收藏">${isFav(m) ? "★" : "☆"}</button>
        <button class="mod-tiny" data-block="${i}" title="${isBlocked(m) ? "取消屏蔽" : "屏蔽该来源"}">${isBlocked(m) ? "↺" : "⊘"}</button>
        <button class="dl"><svg viewBox="0 0 24 24"><path d="M12 4v11M7 11l5 5 5-5M5 20h14"/></svg></button>
      </div>
    </div>`;
  }).join("") + moreBtn("mod", list.length, shown.length);

  box.querySelectorAll(".mod").forEach(el => {
    const m = list[+el.dataset.i];
    el.querySelector(".dl").onclick = ev => { ev.stopPropagation(); downloadModule(m, ev.currentTarget); };
    const fb = el.querySelector("[data-fav]");
    if (fb) fb.onclick = ev => {
      ev.stopPropagation();
      const on = toggleFav(m);
      fb.textContent = on ? "★" : "☆";
      fb.classList.toggle("on", on);
      toast(on ? "已收藏 " + cleanModName(m.name) : "已取消收藏");
    };
    const bb = el.querySelector("[data-block]");
    if (bb) bb.onclick = ev => {
      ev.stopPropagation();
      const on = toggleBlock(m);
      toast(on ? "已屏蔽该来源：" + (m.repo || m.name) : "已取消屏蔽");
      renderMods();
    };
    el.onclick = () => openModule(m);
  });

  const more = $("more-btn");
  const showMore = S.tab === "lsp" && S.lspPage < S.lspPageCount;
  more.style.display = showMore ? "" : "none";
  more.textContent = showMore ? `加载更多（${S.lspPage}/${S.lspPageCount} 页）` : "";
  filterMods();
  observeDescs();
}

function filterMods() {
  const q = ($("q-mod").value || "").trim().toLowerCase();
  const sort = (document.querySelector("#sort-mod .chip.on") || {}).dataset
    ? document.querySelector("#sort-mod .chip.on").dataset.s : "all";
  const box = $("mod-list");
  const list = currentList();
  const items = Array.from(box.querySelectorAll(".mod"));

  if (sort !== "all") {
    items.sort((a, b) => {
      const ma = list[+a.dataset.i], mb = list[+b.dataset.i];
      if (!ma || !mb) return 0;
      return sort === "hot" ? (mb.stars || 0) - (ma.stars || 0) : cmpVer(mb.ver, ma.ver);
    });
    items.forEach(el => box.appendChild(el));
  }
  items.forEach(el => {
    const m = list[+el.dataset.i];
    if (!m) { el.style.display = "none"; return; }
    const hay = ((m.name || "") + (m.desc || "") + (m.author || "") + (m.repo || "") + (m.pkg || "")).toLowerCase();
    el.style.display = (!q || hay.indexOf(q) >= 0) ? "" : "none";
  });
}

/* ================= 详情 ================= */

let curMod = null;

function openModule(m) {
  curMod = m;
  openSub("mdetail", m.name, m.src || "");
  $("md-title").textContent = m.name;

  const ico = m.icon
    ? `<div class="mi"><img src="${esc(m.icon)}" alt="" onerror="this.parentNode.textContent='${esc((m.name[0] || "M").toUpperCase())}'"></div>`
    : `<div class="mi">${esc((m.name[0] || "M").toUpperCase())}</div>`;
  $("md-head").innerHTML = `${ico}
    <div class="b">
      <div class="nm">${esc(m.name)}</div>
      <div class="sub">${esc(m.pkg || m.repo || "")}${m.ver ? " · v" + esc(m.ver) : ""}</div>
    </div>`;

  $("md-desc").textContent = m.desc || "（暂无简介）";
  const tro = $("md-trout");
  tro.classList.add("hidden");
  tro.textContent = "";
  $("md-tr").textContent = "翻译成中文";

  $("md-meta").innerHTML = [
    ["来源仓库", m.src], ["包名", m.pkg], ["版本", m.ver], ["作者", m.author],
    ["Star", m.stars || ""], ["GitHub", m.repo]
  ].filter(x => x[1]).map(([k, v]) =>
    `<div class="kv"><span class="lbl">${esc(k)}</span><b style="word-break:break-all;text-align:right">${esc(v)}</b></div>`
  ).join("") || '<div class="empty">无更多信息</div>';

  const gh = $("md-gh");
  gh.style.display = (m.url || m.repo) ? "" : "none";
  gh.onclick = () => A.openUrl(m.url || ("https://github.com/" + m.repo));

  $("md-dl").onclick = ev => downloadModule(m, ev.currentTarget);

  // 打开预览就直接带翻译；关掉开关或已经是中文时不动
  if (S.autoTr === "on") translateDesc(m, true);
}

/* ================= 已装模块更新检测 ================= */

/** 仓库索引：规范化名字 / 仓库 / 包名 → 最新版本 */
function latestIndex() {
  const map = new Map();
  (S.mod || []).forEach(m => {
    const v = String(m.ver || "").replace(/^[vV]/, "");
    if (!v) return;
    const keys = [normName(cleanModName(m.name)), normName(m.repo || ""), normName(m.pkg || "")];
    keys.forEach(k => {
      if (!k) return;
      const cur = map.get(k);
      if (!cur || cmpVer(v, cur.ver) > 0) map.set(k, { ver: v, code: Number(m.code) || 0, m: m });
    });
  });
  return map;
}

/** 已装且有更新的模块列表 */
function findUpdates() {
  const idx = latestIndex();
  const out = [];
  (S.mods || []).forEach(installed => {
    if (installed.kind === "xposed") return;
    const nm = normName(installed.name);
    const hit = idx.get(nm) || idx.get(normName(installed.id));
    if (!hit || !hit.m) return;
    const cur = String(installed.ver || "").replace(/^[vV]/, "");
    const instCode = Number(installed.verCode) || 0;
    let newer;
    if (hit.code > 0 && instCode > 0) newer = hit.code > instCode;
    else if (cur) newer = cmpVer(hit.ver, cur) > 0;
    else newer = false;
    if (newer) out.push({ id: installed.id, name: installed.name, from: cur || "?", to: hit.ver, mod: hit.m });
  });
  return out;
}

/** 模块页顶部：可更新模块置顶卡 */
function renderUpdates() {
  const box = $("upd-box");
  if (!box) return;
  if (S.tab !== "mod") { box.innerHTML = ""; return; }
  const ups = findUpdates();
  if (!ups.length) { box.innerHTML = ""; return; }
  box.innerHTML = `<div class="upd-card">
    <span class="upd-ico">⬆️</span>
    <div class="upd-b">
      <div class="upd-t">${ups.length} 个已装模块有更新</div>
      <div class="upd-s">${esc(ups.slice(0, 3).map(u => u.name + " " + u.from + "→" + u.to).join(" · "))}</div>
    </div>
    <div class="upd-a"><button class="btn sm" id="upd-list">查看</button></div>
  </div>`;
  const btn = $("upd-list");
  if (btn) btn.onclick = () => showUpdates(ups);
}

function showUpdates(ups) {
  showSheet("已装模块可更新",
    ups.map(u => u.name + "  " + u.from + " → " + u.to).join("\n")
    + "\n\n从模块列表里找到对应模块，重新下载即可。",
    [
      { label: "只看这些模块", pri: true, fn: () => {
          closeSheet();
          S.view = "all";
          S.srcFilter = "all";
          S.updOnly = true;
          renderMods();
      }},
      { label: "关闭", fn: closeSheet }
    ]);
}

/* ---------- 列表简介：滑到可见再翻，避免一屏几十条把免费接口打限流 ---------- */

let trObserver = null;
const trQueue = [];
let trRunning = 0;
const TR_MAX = 2;                 // 同时在译的条数

function ensureObserver() {
  if (trObserver || !window.IntersectionObserver) return;
  const scroller = $("scroll");
  trObserver = new IntersectionObserver(function (entries) {
    for (let i = 0; i < entries.length; i++) {
      if (!entries[i].isIntersecting) continue;
      trObserver.unobserve(entries[i].target);
      enqueueDesc(entries[i].target);
    }
  }, { root: scroller || null, rootMargin: "260px 0px" });
}

function observeDescs() {
  if (S.autoTr !== "on") return;
  const nodes = $$("#mod-list .ds[data-desc]");
  if (!window.IntersectionObserver) {           // 老 WebView：先翻前几条
    nodes.slice(0, 8).forEach(enqueueDesc);
    return;
  }
  ensureObserver();
  nodes.forEach(el => {
    const text = (el.dataset.desc || "").trim();
    if (!text || looksChinese(text)) return;
    const key = text.slice(0, 60) + "|" + S.tr;
    if (S.trCache[key]) { paintDesc(el, S.trCache[key]); return; }
    trObserver.observe(el);
  });
}

function enqueueDesc(el) {
  const text = (el.dataset.desc || "").trim();
  if (!text || looksChinese(text)) return;
  const key = text.slice(0, 60) + "|" + S.tr;
  if (S.trCache[key]) { paintDesc(el, S.trCache[key]); return; }
  trQueue.push({ el: el, text: text });
  pumpTr();
}

function pumpTr() {
  while (trRunning < TR_MAX && trQueue.length) {
    const job = trQueue.shift();
    if (!job.el.isConnected) continue;
    trRunning++;
    translate(job.text)
      .then(out => paintDesc(job.el, out))
      .catch(() => {})
      .then(() => { trRunning--; pumpTr(); });
  }
}

function paintDesc(el, out) {
  if (!out || !el || !el.isConnected) return;
  el.textContent = out;
  el.classList.add("tr");
}

/** 中文字符占比够高就不用再翻（避免拿中文去翻中文，白跑一次请求） */
function looksChinese(t) {
  const s = String(t || "").replace(/\s/g, "");
  if (!s) return true;
  let cjk = 0;
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i);
    if (c >= 0x4e00 && c <= 0x9fff) cjk++;
  }
  return cjk / s.length > 0.25;
}

/**
 * 预览页简介翻译。
 * auto=true 时是打开页面自动触发：失败不打扰用户，按钮仍可手动重试。
 */
async function translateDesc(m, auto) {
  const box = $("md-trout"), btn = $("md-tr");
  if (!box || !btn) return;
  const text = String((m && m.desc) || "").trim();
  if (!text || looksChinese(text)) {
    box.classList.add("hidden");
    box.textContent = "";
    btn.textContent = "翻译成中文";
    return;
  }
  const key = text.slice(0, 60) + "|" + S.tr;
  if (S.trCache[key]) {
    box.classList.remove("hidden");
    box.textContent = S.trCache[key];
    btn.textContent = "重新翻译";
    return;
  }
  box.classList.remove("hidden");
  box.textContent = "翻译中…";
  try {
    const out = await translate(text);
    if (curMod !== m) return;                 // 已经切到别的模块了
    box.textContent = out;
    btn.textContent = "重新翻译";
  } catch (e) {
    if (curMod !== m) return;
    if (auto) { box.classList.add("hidden"); box.textContent = ""; }
    else box.textContent = "翻译失败：" + e.message;
  }
}

$("md-tr").onclick = () => { if (curMod) translateDesc(curMod, false); };

$("md-copy").onclick = () => {
  if (!curMod) return;
  try { if (A.copyText) A.copyText(curMod.desc || curMod.name); toast("已复制"); }
  catch (e) { toast("复制失败"); }
};

/* ================= 下载 ================= */

const dlWaiters = new Map();

/** 原生解析最新发布；桥不支持时回退到 API */
function releaseInfo(repo, force) {
  const key = "gh:" + repo, now = Date.now();
  if (!force && S.cache[key] && now - S.cache[key].t < 3600e3) return Promise.resolve(S.cache[key].v);
  return new Promise((res, rej) => {
    const done = j => {
      if (!j || (!j.url && !j.tag)) { rej(new Error("无发布资产")); return; }
      S.cache[key] = { t: now, v: j };
      saveCache();
      res(j);
    };
    if (A.release) {
      const id = "rel" + (++seq);
      pending.set(id, { res: raw => { try { done(JSON.parse(raw)); } catch (e) { rej(e); } }, rej: rej });
      A.release(id, repo);
      setTimeout(() => {
        if (pending.has(id)) { pending.delete(id); rej(new Error("解析超时")); }
      }, 30000);
      return;
    }
    // 兜底：直接问 API
    http("https://api.github.com/repos/" + repo + "/releases/latest").then(body => {
      let j;
      try { j = JSON.parse(body); } catch (e) { rej(new Error("解析失败")); return; }
      if (!j || j.message) { rej(new Error((j && j.message) || "无发布")); return; }
      const assets = j.assets || [];
      const pick = assets.find(a => /\.apk$/i.test(a.name) && !/debug/i.test(a.name))
                || assets.find(a => /\.apk$/i.test(a.name))
                || assets.find(a => /\.zip$/i.test(a.name)) || null;
      const tag = String(j.tag_name || "");
      done({
        tag: tag,
        version: tag.replace(/^v/i, ""),
        url: pick ? pick.browser_download_url : "",
        file: pick ? pick.name : "",
        size: pick ? pick.size : 0
      });
    }).catch(rej);
  });
}

function b64utf8(b64) {
  const bin = atob(String(b64).replace(/\s/g, ""));
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  try { return new TextDecoder("utf-8").decode(bytes); } catch (e) { return decodeURIComponent(escape(bin)); }
}

/** raw 直连没有速率限制，先走它；失败再回退 API */
async function ghFile(repo, path) {
  try {
    const raw = await http("https://raw.githubusercontent.com/" + repo + "/main/" + path);
    if (raw && raw.length > 20) return raw;
  } catch (e) {}
  const j = JSON.parse(await http("https://api.github.com/repos/" + repo + "/contents/" + path + "?ref=main"));
  if (!j || !j.content) throw new Error((j && j.message) || "读取失败");
  return b64utf8(j.content);
}

function dlStart(url, name) {
  return new Promise(resolve => {
    const uiId = "d" + (++seq);
    S.dlAct[uiId] = { id: uiId, name: name, url: url, done: 0, total: 0, status: "下载中" };
    renderDl();
    if (!A.fetchFile) { delete S.dlAct[uiId]; resolve({ ok: false, err: "原生桥不可用" }); return; }
    // 新引擎返回任务 ID；UI 状态以任务 ID 为 key，和 dlp/dlt 事件对齐
    const taskId = A.fetchFile(uiId, url, name);
    if (taskId && taskId !== uiId) {
      // 迁移到 taskId 下，等待原生事件
      S.dlAct[taskId] = S.dlAct[uiId] || { id: taskId, name: name, url: url, done: 0, total: 0, status: "下载中" };
      delete S.dlAct[uiId];
      dlWaiters.set(taskId, resolve);
    } else {
      dlWaiters.set(uiId, resolve);
    }
  });
}

async function altZipFor(id, code) {
  if (!S.altZip) {
    try {
      const j = JSON.parse(await ghFile("Magisk-Modules-Alt-Repo/json", "modules.json"));
      S.altZip = {};
      (j.modules || []).forEach(x => { S.altZip[x.id] = x.zip_url; });
    } catch (e) { S.altZip = {}; }
  }
  return S.altZip[id]
    || ("https://github.com/Magisk-Modules-Alt-Repo/" + id + "/archive/" + (code || "HEAD") + ".zip");
}

async function downloadModule(m, btn) {
  if (btn) { btn.disabled = true; btn.textContent = ""; }
  try {
    let url = "", name = "";
    if (m.kind === "ksu") {
      const page = await http(m.url);
      const z = page.match(/https:\/\/github\.com\/[^"'\s]+\/releases\/download\/[^"'\s]+\.(?:zip|apk)/);
      if (!z) throw new Error("模块页无直链");
      url = z[0];
      name = z[0].split("/").pop();
    } else if (m.kind === "alt") {
      url = await altZipFor(m.id, m.code);
      name = (m.id || "module") + "-" + (m.ver || "latest") + ".zip";
    } else {
      if (!m.repo) throw new Error("缺少仓库地址");
      const r = await releaseInfo(m.repo);
      if (!r.url) throw new Error("无发布资产");
      url = r.url;
      name = m.name.replace(/\s+/g, "").slice(0, 40) + "-" + (r.version || "latest")
        + (/\.apk$/i.test(r.file || "") ? ".apk" : ".zip");
    }
    toast("开始下载 " + name);
    const res = await dlStart(url, name);
    if (btn) { btn.disabled = false; btn.innerHTML = DL_ICON; }
    if (res.ok) askInstall(res.path, res.path.split("/").pop());
  } catch (e) {
    if (btn) { btn.disabled = false; btn.innerHTML = DL_ICON; }
    toast("下载失败：" + e.message);
  }
}

const DL_ICON = '<svg viewBox="0 0 24 24"><path d="M12 4v11M7 11l5 5 5-5M5 20h14"/></svg>';

/* ================= 绑定 ================= */
$("q-mod").oninput = debounce(filterMods);
$$("#sort-mod .chip").forEach(b => {
  b.onclick = () => {
    $$("#sort-mod .chip").forEach(x => x.classList.remove("on"));
    b.classList.add("on");
    filterMods();
  };
});
$$("#seg-tab button").forEach(b => {
  b.onclick = () => {
    $$("#seg-tab button").forEach(x => x.classList.remove("on"));
    b.classList.add("on");
    S.tab = b.dataset.v;
    S.step = {};
    S.srcFilter = "all";
    $("q-mod").value = "";
    loadTab(false);
  };
});
$("more-btn").onclick = () => loadLspTab(false, true);

/* ================= 候选来源页 ================= */

const SRC_META = [
  { key: "ksu",     name: "KernelSU 官方",  kind: "mod", desc: "官方模块仓库（HTML 索引）" },
  { key: "ksunext", name: "KernelSU-Next", kind: "mod", desc: "GitHub modules.json" },
  { key: "alt",     name: "Magisk Alt",     kind: "mod", desc: "社区聚合列表" },
  { key: "lsp",     name: "LSPosed 官方",   kind: "lsp", desc: "LSPosed 模块索引（分页）" },
  { key: "xposed",  name: "Xposed 组织",    kind: "lsp", desc: "Xposed Modules 组织" }
];

(function bindSrcCand() {
  document.addEventListener("DOMContentLoaded", function () {
    var b = document.getElementById("src-cand-btn");
    if (b) b.onclick = function () {
      openSub("src", "候选来源", "选择要收录的模块源");
      renderSrcCand();
    };
  });
})();

function renderSrcCand() {
  const box = $("src-cand-list");
  if (!box) return;
  const counts = { mod: S.mod.length, lsp: S.lsp.length };
  box.innerHTML = SRC_META.map(m => {
    const on = srcEnabled(m.key);
    return `<div class="set-row" style="padding:10px 0">
      <div class="set-l"><b>${esc(m.name)}</b><span class="lbl">${esc(m.desc)}</span></div>
      <label class="switch"><input type="checkbox" data-src-key="${m.key}"${on ? " checked" : ""}><i></i></label>
    </div>`;
  }).join("") + '<div class="note" style="margin-top:8px">关闭后回到模块页下拉刷新才会生效。</div>';

  box.querySelectorAll("input[data-src-key]").forEach(cb => {
    cb.onchange = () => {
      setSrcEnabled(cb.dataset.srcKey, cb.checked);
      toast(cb.checked ? "已启用" : "已关闭");
    };
  });
}
