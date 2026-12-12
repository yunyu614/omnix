/* Omnix 系统工具：冻结 / 分区 / 字库 / 应用备份 / 伪装 / 管理器 / 下载中心 */
"use strict";

const MANAGERS = [
  { n: "Magisk",        repo: "topjohnwu/Magisk",            pkg: "com.topjohnwu.magisk", d: "官方稳定版，系统级 root 与模块框架" },
  { n: "KernelSU",      repo: "tiann/KernelSU",            pkg: "me.weishu.kernelsu",   d: "内核级 root，官方稳定版" },
  { n: "KernelSU-Next", repo: "KernelSU-Next/KernelSU-Next", pkg: "com.rifsxd.ksunext",   d: "社区延续分支，支持 KPM" },
  { n: "SukiSU Ultra",  repo: "SukiSU-Ultra/SukiSU-Ultra",   pkg: "com.sukisu.ultra",     d: "基于 KernelSU 的增强分支，内置 SUSFS" },
  { n: "APatch",        repo: "bmax121/APatch",              pkg: "com.blink.apatch",     d: "boot 分区 patch 方案，免内核编译" }
];

/* 工具：不分类，平铺一行两个 */
const TOOLS = [
  { id: "payload",    icon: "🗜", n: "ROM 分区提取", d: "OTA ZIP / payload.bin 只读提取" },
  { id: "part",       icon: "💽", n: "镜像分区",     d: "分区导出 / 刷入 · by-name 表" },
  { id: "font",       icon: "🧬", n: "字库备份",     d: "persist / modem / nvdata" },
  { id: "appbackup",  icon: "📤", n: "应用备份",     d: "导出安装包（含 split）" },
  { id: "theme-maker",icon: "🎨", n: "字体主题包",   d: "TTF/OTF → MTZ" },
  { id: "apps",       icon: "🧊", n: "应用冻结",     d: "冻结或启用指定应用" },
  { id: "appcat",     icon: "🎁", n: "应用收录",     d: "Shizuku / Termux / MT" },
  { id: "mgr",        icon: "📦", n: "管理器收录",   d: "官方 Root 管理器" },
  { id: "spoof",      icon: "🎭", n: "机型伪装",     d: "改机型 / 品牌 / 指纹" },
  { id: "dl",         icon: "⬇️", n: "下载中心",     d: "进度 / 历史 / 安装" },
  { id: "localzip",   icon: "🧩", n: "本地刷入",     d: "选 zip 刷模块" },
  { id: "lsp",        icon: "🪝", n: "刷入 LSPosed", d: "一键刷入 + Zygisk Next" },
  { id: "datamgr",    icon: "🗂", n: "订阅与配置",   d: "订阅源 · 配置导入导出" },
 ];

function renderTools() {
  const box = $("tool-grid");
  if (!box) return;
  box.innerHTML = TOOLS.map(t => `
    <div class="glass tool-cell" data-t="${t.id}">
      <div class="ti">${t.icon}</div>
      <div class="tn">${esc(t.n)}</div>
      <div class="td">${esc(t.d)}</div>
    </div>`).join("");
  box.querySelectorAll(".tool-cell").forEach(el => {
    el.onclick = () => openTool(el.dataset.t);
  });
}

function openTool(id) {
  if (id === "payload") { openSub("payload", "ROM 分区提取", "只读提取，不刷写"); return; }
  if (id === "theme-maker") { openSub("theme-maker", "字体主题包制作", "TTF/OTF → MTZ"); return; }
  if (id === "mgr") {
    openSub("mgr", "管理器收录", "官方 Root 管理器");
    if (!$("mgr-list").children.length) renderManagers();
    return;
  }
  if (id === "apps") {
    openSub("apps", "应用冻结 / 启用", "pm disable / enable");
    if (A.apps) A.apps(); else renderApps();
    return;
  }
  if (id === "spoof") { openSpoof(); return; }
  if (id === "part") {
    openSub("part", "镜像分区", "导出 / 刷入");
    if (A.slot) A.slot();
    if (A.parts) A.parts();
    return;
  }
  if (id === "appbackup") {
    openSub("appbackup", "应用备份", "导出 APK");
    S.sel.ab.clear();
    if (A.apps) A.apps(); else renderAbList();
    return;
  }
  if (id === "font") {
    openSub("font", "字库备份", "关键数据 / 完整备份");
    if (A.fontEstimate) { A.fontEstimate("key"); A.fontEstimate("full"); }
    return;
  }
  if (id === "localzip") { pickLocalZip(); return; }
  if (id === "lsp") { flashLsposed(); return; }
  if (id === "appcat") { openSub("appcat", "应用收录", "常用玩机应用"); renderAppCat(); return; }
  if (id === "dl") { openSub("dl", "下载中心", "进度 · 历史 · 安装"); renderDl(); return; }
  if (id === "datamgr") { openSub("datamgr", "订阅与配置", "订阅源与配置"); renderSubs(); return; }
}

/* ================= 管理器 ================= */

function renderManagers() {
  const box = $("mgr-list");
  box.innerHTML = MANAGERS.map((m, i) => `
    <div class="glass mgr-card" data-i="${i}">
      <div class="mgr-head">
        <div class="mm">
          <div class="mn">${esc(m.n)} <span class="ver" data-ver="${i}">…</span></div>
          <div class="mr">github.com/${esc(m.repo)}</div>
        </div>
        <svg class="chev" viewBox="0 0 24 24"><path d="M6 9l6 6 6-6"/></svg>
      </div>
      <div class="mgr-body" data-body="${i}" style="display:none">
        <p class="mgr-desc">${esc(m.d)}</p>
        <div class="mgr-meta" data-meta="${i}">—</div>
        <div class="acts">
          <button class="btn sm" data-dl="${i}">下载最新版</button>
          <button class="btn sm ghost" data-gh="${i}">GitHub</button>
        </div>
      </div>
    </div>`).join("");
  $("mgr-cnt").textContent = MANAGERS.length + " 项";

  box.querySelectorAll(".mgr-head").forEach(h => {
    h.onclick = () => {
      const body = h.parentElement.querySelector(".mgr-body");
      const open = body.style.display !== "none";
      body.style.display = open ? "none" : "block";
      h.parentElement.classList.toggle("open", !open);
    };
  });
  box.querySelectorAll("[data-dl]").forEach(b => {
    b.onclick = ev => { ev.stopPropagation(); downloadManager(MANAGERS[+b.dataset.dl], b); };
  });
  box.querySelectorAll("[data-gh]").forEach(b => {
    b.onclick = ev => { ev.stopPropagation(); A.openUrl("https://github.com/" + MANAGERS[+b.dataset.gh].repo); };
  });
  MANAGERS.forEach((m, i) => loadManagerVersion(m, i));
}

async function loadManagerVersion(m, i) {
  const verEl = document.querySelector(`[data-ver="${i}"]`);
  const metaEl = document.querySelector(`[data-meta="${i}"]`);
  const inst = m.pkg ? S.installed[m.pkg] : "";
  const loc = localHit(m.n);
  const bits = [];
  if (inst) bits.push("已装 v" + inst);
  if (loc && loc.ver) bits.push("本地 v" + loc.ver);
  if (metaEl) metaEl.textContent = bits.length ? bits.join(" · ") : "未安装 · 无本地文件";
  try {
    const r = await releaseInfo(m.repo);
    m._latest = r;
    if (verEl) {
      verEl.textContent = "最新 " + (r.tag || ("v" + r.version));
      const cur = inst || (loc && loc.ver) || "";
      if (cur && r.version && cmpVer(r.version, cur) > 0) {
        verEl.textContent += " · 有更新";
        verEl.classList.add("upd");
      }
    }
  } catch (e) {
    if (verEl) verEl.textContent = "获取失败";
  }
}

async function downloadManager(m, btn) {
  btn.disabled = true; btn.textContent = "解析";
  try {
    const r = m._latest || await releaseInfo(m.repo, true);
    if (!r.url) throw new Error("无可用安装包");
    btn.textContent = "下载中";
    const res = await dlStart(r.url, m.n.replace(/\s+/g, "") + "-" + (r.version || "latest") + ".apk");
    btn.disabled = false; btn.textContent = "下载最新版";
    if (res.ok) askInstall(res.path, res.path.split("/").pop());
  } catch (e) {
    btn.disabled = false; btn.textContent = "下载最新版";
    toast("失败：" + e.message);
  }
}

/* ================= 应用冻结 ================= */

function appFilter(segSel, q) {
  const filt = (document.querySelector(segSel + " .chip.on") || {}).dataset
    ? document.querySelector(segSel + " .chip.on").dataset.v : "all";
  return (S.apps || []).filter(a => {
    if (filt === "user" && a.sys) return false;
    if (filt === "sys" && !a.sys) return false;
    return !q || (a.label + a.pkg).toLowerCase().indexOf(q) >= 0;
  });
}

function renderApps() {
  const box = $("app-list");
  if (!box) return;
  const q = ($("q-app").value || "").toLowerCase();
  const list = appFilter("#seg-app", q);
  $("app-cnt").textContent = list.length + " 个应用";
  if (!list.length) { box.innerHTML = emptyCard("没有匹配的应用"); return; }

  const shown = pageSlice("apps", list);
  box.innerHTML = shown.map(a => `
    <div class="glass mgr${S.sel.apps.has(a.pkg) ? " sel" : ""}" data-row="${esc(a.pkg)}">
      <div class="mm">
        <div class="mn">${esc(a.label)} ${a.sys ? '<span class="badge-src">系统</span>' : ""} ${a.frozen ? '<span class="tag warn">已冻结</span>' : ""}</div>
        <div class="mr">${esc(a.pkg)}${a.ver ? " · " + verLabel(a.ver) : ""}</div>
      </div>
      <button class="btn sm ${a.frozen ? "" : "ghost"}" data-pkg="${esc(a.pkg)}" data-dis="${a.frozen ? 0 : 1}">
        ${a.frozen ? "启用" : "冻结"}</button>
    </div>`).join("") + moreBtn("apps", list.length, shown.length);

  box.querySelectorAll("button[data-pkg]").forEach(b => {
    b.onclick = ev => {
      ev.stopPropagation();
      const pkg = b.dataset.pkg, dis = b.dataset.dis === "1";
      b.disabled = true; b.textContent = "…";
      A.freezePkg(pkg, dis);
    };
  });

  // 长按进多选：一次 SELinux 窗口批量处理
  box.querySelectorAll("[data-row]").forEach(el => {
    let timer = null;
    const start = () => { timer = setTimeout(() => toggleSelApp(el), 460); };
    const stop = () => { if (timer) { clearTimeout(timer); timer = null; } };
    el.addEventListener("touchstart", start, { passive: true });
    el.addEventListener("touchend", stop);
    el.addEventListener("touchmove", stop);
    el.addEventListener("contextmenu", e => { e.preventDefault(); toggleSelApp(el); });
  });
  renderSelBar();
}

function toggleSelApp(el) {
  const pkg = el.dataset.row;
  if (S.sel.apps.has(pkg)) S.sel.apps.delete(pkg); else S.sel.apps.add(pkg);
  el.classList.toggle("sel", S.sel.apps.has(pkg));
  renderSelBar();
}

function renderSelBar() {
  let bar = $("app-selbar");
  const n = S.sel.apps.size;
  if (!n) { if (bar) bar.remove(); return; }
  if (!bar) {
    bar = document.createElement("div");
    bar.id = "app-selbar";
    bar.style.cssText = "position:fixed;left:14px;right:14px;bottom:calc(96px + env(safe-area-inset-bottom));"
      + "display:flex;gap:8px;align-items:center;padding:10px 12px;border-radius:16px;z-index:30;"
      + "background:rgba(20,32,44,.92);backdrop-filter:blur(14px);color:#eaf2ff;font-size:13px";
    document.body.appendChild(bar);
  }
  bar.innerHTML = `<b style="flex:1">已选 ${n} 个</b>`
    + `<button class="btn sm" id="sel-freeze">冻结</button>`
    + `<button class="btn sm ghost" id="sel-enable">启用</button>`
    + `<button class="btn sm ghost" id="sel-clear">取消</button>`;
  bar.querySelector("#sel-freeze").onclick = () => batchFreeze(true);
  bar.querySelector("#sel-enable").onclick = () => batchFreeze(false);
  bar.querySelector("#sel-clear").onclick = () => { S.sel.apps.clear(); renderApps(); };
}

function batchFreeze(disable) {
  const pkgs = Array.from(S.sel.apps);
  if (!pkgs.length) return;
  showSheet(disable ? "批量冻结" : "批量启用",
    `将处理 ${pkgs.length} 个应用。\n本 ROM 若拦截 pm，会用一次 SELinux 窗口完成全部操作。`,
    [
      { label: disable ? "确认冻结" : "确认启用", pri: true, fn: () => {
          closeSheet();
          S.sel.apps.clear();
          if (A.freezeMany) A.freezeMany(pkgs.join(","), disable);
          else toast("当前版本不支持批量");
      }},
      { label: "取消", fn: closeSheet }
    ]);
}

$("q-app").oninput = debounce(renderApps);
$$("#seg-app .chip").forEach(b => {
  b.onclick = () => {
    $$("#seg-app .chip").forEach(x => x.classList.remove("on"));
    b.classList.add("on");
    renderApps();
  };
});

/* ================= 镜像分区 ================= */

function renderParts(list) {
  S.partsCache = list || [];
  const slot = S.slot || {};
  const abDevice = !!slot.ab;
  const cur = (slot.slot || "").toLowerCase();
  $("part-cnt").textContent = S.partsCache.length + " 个分区"
    + (abDevice ? " · A/B（当前 " + (cur ? cur.toUpperCase() : "未知") + " 槽）" : "");

  const box = $("part-list");
  if (!S.partsCache.length) { box.innerHTML = emptyCard("没有读到分区"); return; }

  // A/B 设备：把同一 base 的 _a/_b 排在一起
  const ordered = abDevice
    ? S.partsCache.slice().sort((x, y) => x.base === y.base ? (x.slot > y.slot ? 1 : -1) : (x.base > y.base ? 1 : -1))
    : S.partsCache;
  const shown = pageSlice("part", ordered);

  box.innerHTML = shown.map((p, i) => `
    <div class="glass mgr" data-i="${i}">
      <div class="mm">
        <div class="mn">${esc(p.name)}</div>
        <div class="mr">${esc(p.dev || "—")}${p.size ? " · " + esc(p.size) : ""}</div>
      </div>
      <div class="acts">
        <button class="btn sm ghost" data-exp="${i}">导出</button>
        <button class="btn sm" data-flash="${i}">刷入</button>
      </div>
    </div>`).join("") + moreBtn("part", ordered.length, shown.length);

  box.querySelectorAll("[data-exp]").forEach(b => {
    b.onclick = () => {
      const p = shown[+b.dataset.exp];
      b.disabled = true; b.textContent = "导出中";
      A.exportPart(p.name, p.dev);
    };
  });

  box.querySelectorAll("[data-flash]").forEach(b => {
    b.onclick = () => {
      const p = shown[+b.dataset.flash];
      const hasSlots = abDevice && (p.slot || (A.exists && A.exists(p.dev + "_a")));
      if (!hasSlots) { confirmFlash(p.name, p.dev); return; }

      const base = p.base || p.name;
      const devA = p.dev.replace(/_[ab]$/, "") + "_a";
      const devB = p.dev.replace(/_[ab]$/, "") + "_b";
      showSheet("选择槽位 · " + base,
        `分区：${base}  容量：${p.size || "未知"}\n当前活动槽位：${cur ? cur.toUpperCase() : "未知"}\n\n`
        + "请选择要写入的分区槽位；随后会弹出文件选择器。",
        [
          { label: `刷入 A 槽（${cur === "a" ? "当前" : "非活动"}）`, pri: true, fn: () => { closeSheet(); confirmFlash(base + "_a", devA); } },
          { label: `刷入 B 槽（${cur === "b" ? "当前" : "非活动"}）`, fn: () => { closeSheet(); confirmFlash(base + "_b", devB); } },
          { label: "取消", fn: closeSheet }
        ]);
    };
  });
}

function confirmFlash(name, dev) {
  showSheet("刷入分区 · 确认",
    `目标分区：${name}\n设备节点：${dev}\n\n下一步选择 .img 镜像，选好后会直接 dd 写入。\n`
    + "写错分区或镜像不匹配可能导致无法开机，请确认来源。",
    [
      { label: "选择镜像并刷入", pri: true, fn: () => { closeSheet(); A.flashPart(name, dev); } },
      { label: "取消", fn: closeSheet }
    ]);
}

/* ================= 字库备份 ================= */

function doFontBackup(mode) {
  const out = $("font-out");
  out.innerHTML = '<div class="glass card"><div class="empty">备份中…（'
    + (mode === "full" ? "完整备份分区较多，可能需要几分钟" : "关键分区，稍等") + '）</div></div>';
  A.fontBackup(mode);
}

$("btn-font-key").onclick = () => doFontBackup("key");
$("btn-font-full").onclick = () => {
  const est = S.fontEst["full"] || {};
  showSheet("完整备份 · 确认",
    `将备份 ${est.count || "?"} 个分区，预计占用 ${est.size || "未知"}。\n`
    + "保存位置：Download/ModRepo/font-store/full/\n\n确认剩余空间充足后开始。",
    [
      { label: "开始完整备份", pri: true, fn: () => { closeSheet(); doFontBackup("full"); } },
      { label: "取消", fn: closeSheet }
    ]);
};

/* ================= 应用备份（导出 APK） ================= */

function renderAbList() {
  const box = $("ab-list");
  if (!box) return;
  const q = ($("q-ab").value || "").toLowerCase();
  const list = appFilter("#seg-ab", q);
  set("ab-cnt", list.length + " 个应用");
  updateAbSel();
  if (!list.length) { box.innerHTML = emptyCard("没有匹配的应用"); return; }

  const shown = pageSlice("ab", list);
  const draw = () => {
    box.innerHTML = shown.map(a => {
      const on = S.sel.ab.has(a.pkg);
      return `<div class="use-item" data-pkg="${esc(a.pkg)}">
        ${iconImg(a.pkg, a.label)}
        <div class="use-b">
          <div class="use-top"><span>${esc(a.label)}</span>
            <span class="tag" style="${on ? "color:var(--acc1)" : ""}">${on ? "已选" : "选择"}</span></div>
          <div class="use-sub"><span>${esc(a.pkg)}${a.sys ? " · 系统" : ""}</span><span>${a.ver ? verLabel(a.ver) : ""}</span></div>
        </div>
      </div>`;
    }).join("") + moreBtn("ab", list.length, shown.length);
    box.querySelectorAll(".use-item").forEach(el => {
      el.onclick = () => {
        const pkg = el.dataset.pkg;
        if (S.sel.ab.has(pkg)) S.sel.ab.delete(pkg); else S.sel.ab.add(pkg);
        renderAbList();
      };
    });
  };
  draw();
  loadIcons(shown.slice(0, 80).map(a => a.pkg), () => {
    if (!box.querySelector(".use-ico img")) draw();
  });
}

function updateAbSel() {
  const n = S.sel.ab.size;
  set("ab-sel", "已选 " + n);
  const btn = $("ab-export");
  if (btn) btn.textContent = "导出所选安装包" + (n ? `（${n}）` : "");
}

$("q-ab").oninput = debounce(renderAbList);
$("ab-all").onclick = () => {
  const q = ($("q-ab").value || "").toLowerCase();
  appFilter("#seg-ab", q).forEach(a => S.sel.ab.add(a.pkg));
  renderAbList();
};
$("ab-none").onclick = () => { S.sel.ab.clear(); renderAbList(); };
$$("#seg-ab .chip").forEach(b => {
  b.onclick = () => {
    $$("#seg-ab .chip").forEach(x => x.classList.remove("on"));
    b.classList.add("on");
    renderAbList();
  };
});
$("ab-export").onclick = () => {
  const n = S.sel.ab.size;
  if (!n) { toast("先选择要备份的应用"); return; }
  showSheet("导出安装包", `将导出 ${n} 个应用到\nDownload/ModRepo/appbackup/`, [
    { label: "开始导出", pri: true, fn: () => {
        closeSheet();
        showSheet("导出中…", "正在复制安装包，请稍候", []);
        A.exportApks(Array.from(S.sel.ab).join(","));
    }},
    { label: "取消", fn: closeSheet }
  ]);
};

/* ================= 应用收录 ================= */

const APPCAT = [
  { n: "Shizuku",     repo: "RikkaApps/Shizuku", pkg: "moe.shizuku.privileged.api", d: "把系统 API 授权给普通应用，免 root 也能用高级功能" },
  { n: "Termux",      repo: "termux/termux-app", pkg: "com.termux",                d: "Android 上的终端与 Linux 环境" },
  { n: "MT 管理器",   pkg: "bin.mt.plus",        url: "https://mt2.cn/",           d: "文件管理 / APK 反编译 / 编辑" },
  { n: "Scene",       pkg: "com.omarea.vtools",  url: "https://omarea.com/#/",     d: "性能调度 / 温控 / 系统参数工具箱" },
  { n: "爱玩机工具箱", pkg: "com.byyoung.setting", url: "https://www.coolapk.com/apk/com.byyoung.setting", d: "玩机工具合集" },
  { n: "DSH Go",       repo: "ccch1mneyyy/dsh-Go", pkg: "io.github.ccch1mneyyy.dsh_app", d: "DeepSeek Harness 装进口袋：本机运行，也能遥控电脑" }
];

function renderAppCat() {
  const box = $("appcat-list");
  $("appcat-cnt").textContent = APPCAT.length + " 项";
  box.innerHTML = APPCAT.map((a, i) => {
    const ver = a.pkg && A.pkgVer ? (A.pkgVer(a.pkg) || "") : "";
    return `<div class="glass mgr" data-i="${i}">
      <div class="mm">
        <div class="mn">${esc(a.n)} ${ver ? '<span class="ver">已装 v' + esc(ver) + '</span>' : '<span class="tag">未安装</span>'}</div>
        <div class="mr">${esc(a.d)}</div>
      </div>
      <div class="acts">
        ${a.repo ? '<button class="btn sm" data-dl="' + i + '">下载</button>' : ""}
        <button class="btn sm ghost" data-go="${i}">${a.repo ? "GitHub" : "官网"}</button>
      </div>
    </div>`;
  }).join("");

  box.querySelectorAll("[data-dl]").forEach(b => {
    b.onclick = async () => {
      const a = APPCAT[+b.dataset.dl];
      b.disabled = true; b.textContent = "解析";
      try {
        const r = await releaseInfo(a.repo, true);
        if (!r.url) throw new Error("无 APK 资产");
        b.textContent = "下载中";
        const res = await dlStart(r.url, a.n.replace(/\s+/g, "") + "-" + (r.version || "latest") + ".apk");
        b.disabled = false; b.textContent = "下载";
        if (res.ok) askInstall(res.path, res.path.split("/").pop());
      } catch (e) {
        b.disabled = false; b.textContent = "下载";
        toast("失败：" + e.message);
      }
    };
  });
  box.querySelectorAll("[data-go]").forEach(b => {
    b.onclick = () => {
      const a = APPCAT[+b.dataset.go];
      A.openUrl(a.repo ? ("https://github.com/" + a.repo) : a.url);
    };
  });
}

/* ================= 机型伪装 ================= */

const SPOOF_PRESETS = [
  { n: "本机 · REDMI K100 Pro Max", p: {
    "ro.product.brand": "Redmi", "ro.product.model": "M098FE", "ro.product.device": "songyuan",
    "ro.product.manufacturer": "Xiaomi", "ro.product.name": "songyuan", "ro.product.board": "canoe",
    "ro.build.fingerprint": "Redmi/songyuan/songyuan:17/CP2A.260605.016/OS4.0.9.0.XGNCNXM:user/release-keys",
    "ro.build.display.id": "CP2A.260605.016", "ro.build.version.incremental": "OS4.0.9.0.XGNCNXM",
    "ro.board.platform": "canoe", "ro.soc.model": "SM8850",
    "ro.product.marketname": "REDMI K100 Pro Max" } },
  { n: "Google Pixel 9 Pro", p: {
    "ro.product.brand": "google", "ro.product.model": "GEC77", "ro.product.device": "caiman",
    "ro.product.manufacturer": "Google", "ro.product.name": "caiman", "ro.product.board": "caiman",
    "ro.build.fingerprint": "google/caiman/caiman:14/AP1A.240505.005/11671074:user/release-keys",
    "ro.build.display.id": "AP1A.240505.005", "ro.build.version.incremental": "11671074",
    "ro.board.platform": "zuma", "ro.soc.model": "Tensor G4" } },
  { n: "小米 15 Pro", p: {
    "ro.product.brand": "Xiaomi", "ro.product.model": "25101PNADC", "ro.product.device": "sheng",
    "ro.product.manufacturer": "Xiaomi", "ro.product.name": "sheng", "ro.product.board": "sun",
    "ro.build.fingerprint": "Xiaomi/sheng/sheng:15/AQ3A.240812.001/OS2.0.1.0:user/release-keys",
    "ro.build.display.id": "OS2.0.1.0", "ro.build.version.incremental": "OS2.0.1.0",
    "ro.board.platform": "sun", "ro.soc.model": "Snapdragon 8 Elite" } },
  { n: "ROG 游戏手机 9", p: {
    "ro.product.brand": "asus", "ro.product.model": "AI2501", "ro.product.device": "AI2501",
    "ro.product.manufacturer": "asus", "ro.product.name": "AI2501", "ro.product.board": "sun",
    "ro.build.fingerprint": "asus/AI2501/AI2501:15/AQ3A.240812.001/1.0.0:user/release-keys",
    "ro.build.display.id": "1.0.0", "ro.build.version.incremental": "1.0.0",
    "ro.board.platform": "sun", "ro.soc.model": "Snapdragon 8 Elite" } },
  { n: "一加 13", p: {
    "ro.product.brand": "OnePlus", "ro.product.model": "PJZ110", "ro.product.device": "ossi",
    "ro.product.manufacturer": "OnePlus", "ro.product.name": "PJZ110", "ro.product.board": "sun",
    "ro.build.fingerprint": "OnePlus/PJZ110/ossi:15/AQ3A.240812.001/1.0.0:user/release-keys",
    "ro.build.display.id": "1.0.0", "ro.build.version.incremental": "1.0.0",
    "ro.board.platform": "sun", "ro.soc.model": "Snapdragon 8 Elite" } }
];

const SPOOF_KEYS = [
  "ro.product.brand", "ro.product.model", "ro.product.device", "ro.product.manufacturer",
  "ro.product.name", "ro.product.board", "ro.build.fingerprint", "ro.build.display.id",
  "ro.build.version.incremental", "ro.board.platform", "ro.soc.model", "ro.product.marketname"
];

let spoofProps = {};

function openSpoof() {
  openSub("spoof", "机型伪装", "品牌 / 型号 / 指纹");
  if (A.spoofProps) A.spoofProps();
}

function renderSpoof(payload) {
  spoofProps = payload.data || {};
  set("sp-state", payload.masked ? "已伪装（可还原）" : "原始状态");
  set("sp-cur", (spoofProps["ro.product.brand"] || "?") + " " + (spoofProps["ro.product.model"] || "?"));
  set("sp-cnt", payload.masked ? "已伪装" : "未伪装");

  const ps = $("sp-presets");
  ps.innerHTML = `
    <div class="glass mgr sp-preset" data-own="1">
      <div class="mm">
        <div class="mn">本机当前值</div>
        <div class="mr">${esc((spoofProps["ro.product.brand"] || "?") + " " + (spoofProps["ro.product.model"] || ""))}</div>
      </div>
      <span class="ver">回填</span>
    </div>` + SPOOF_PRESETS.map((x, i) => `
    <div class="glass mgr sp-preset" data-p="${i}">
      <div class="mm">
        <div class="mn">${esc(x.n)}</div>
        <div class="mr">${esc(x.p["ro.soc.model"] || "")} · ${esc(x.p["ro.product.board"] || "")}</div>
      </div>
      <span class="ver">套用</span>
    </div>`).join("");

  const own = ps.querySelector("[data-own]");
  if (own) own.onclick = () => {
    renderSpoofFields(spoofProps);
    toast("已回填本机当前值");
  };
  ps.querySelectorAll("[data-p]").forEach(el => {
    el.onclick = () => {
      const preset = SPOOF_PRESETS[+el.dataset.p];
      renderSpoofFields(Object.assign({}, spoofProps, preset.p));
      toast("已填入 " + preset.n + "，点「应用伪装」生效");
    };
  });
  renderSpoofFields(spoofProps);
}

function renderSpoofFields(vals) {
  $("sp-fields").innerHTML = SPOOF_KEYS.map(k => `
    <div class="f-row">
      <span class="f-k">${esc(k.replace("ro.", ""))}</span>
      <input data-k="${esc(k)}" value="${esc(vals[k] || "")}" placeholder="留空不修改">
    </div>`).join("");
}

$("sp-apply").onclick = () => {
  const out = {};
  document.querySelectorAll("#sp-fields input[data-k]").forEach(i => {
    if (i.value.trim()) out[i.dataset.k] = i.value.trim();
  });
  if (!Object.keys(out).length) { toast("没有填任何参数"); return; }
  showSheet("应用伪装", `将写入 ${Object.keys(out).length} 项系统属性，原值会自动备份。`, [
    { label: "确认写入", pri: true, fn: () => { closeSheet(); A.spoofApply(JSON.stringify(out)); } },
    { label: "取消", fn: closeSheet }
  ]);
};

$("sp-restore").onclick = () => {
  showSheet("还原原始机型", "将从备份恢复所有被修改的属性。", [
    { label: "确认还原", pri: true, fn: () => { closeSheet(); A.spoofRestore(); } },
    { label: "取消", fn: closeSheet }
  ]);
};

/* ================= 下载中心 ================= */

/* 启动 / 回到下载页时，从原生侧同步任务（App 被杀后恢复的暂存任务） */
function syncDownloadTasks() {
  if (!A.downloadList) return;
  let list = [];
  try { list = JSON.parse(A.downloadList() || "[]"); } catch (e) { return; }
  if (!Array.isArray(list)) return;
  let changed = false;
  for (const t of list) {
    if (!t || !t.id) continue;
    const unfinished = t.state && t.state !== "done" && t.state !== "failed" && t.state !== "canceled";
    if (unfinished) {
      S.dlAct[t.id] = {
        id: t.id, name: t.name || "", url: t.url || "",
        done: Number(t.done) || 0, total: Number(t.total) || 0,
        state: t.state || "paused", speed: 0, threads: Number(t.threads) || 0,
        status: t.state === "paused" ? "已暂停" : "下载中"
      };
      changed = true;
    }
  }
  if (changed) renderDl();
}

function renderDl() {
  const act = Object.keys(S.dlAct).map(k => S.dlAct[k]);
  // 首页状态摘要里的「进行中任务」
  set("home-task", String(act.filter(k => k && k.state !== "paused").length || 0));
  const badge = $("dl-badge"), pill = $("dl-pill");
  if (badge) {
    badge.style.display = act.length > 1 ? "" : "none";
    badge.textContent = String(act.length);
  }
  if (pill) {
    pill.style.display = act.length ? "" : "none";
    const t = $("dl-pill-txt");
    if (t) {
      if (act.length === 1) {
        const d = act[0];
        t.textContent = (d.total > 0 ? Math.floor(d.done * 100 / d.total) : 0) + "%";
      } else t.textContent = "下载中";
    }
  }

  const box = $("dl-active");
  if (box) {
    box.innerHTML = act.length ? act.map(d => {
      const pct = d.total > 0 ? Math.min(100, Math.floor(d.done * 100 / d.total)) : 0;
      const paused = d.state === "paused";
      const failed = d.state === "failed";
      const speed = d.speed > 0 ? fmtBytes(Math.round(d.speed)) + "/s" : "";
      const dwell = (d.threads && d.threads > 0) ? d.threads + " 线程" : "";
      let eta = "";
      if (speed && d.total > 0 && d.done < d.total) {
        const sec = Math.round((d.total - d.done) / Math.max(1, d.speed));
        eta = sec < 60 ? sec + " 秒" : (sec < 3600 ? Math.round(sec / 60) + " 分钟" : Math.round(sec / 3600) + " 小时");
      }
      const sub2 = [speed, dwell, eta ? "剩余 " + eta : ""].filter(Boolean).join(" · ");
      return `<div class="glass dl-item">
        <div class="top"><span>${esc(d.name)}</span><span>${pct}%</span></div>
        <div class="bar"><i style="width:${pct}%"></i></div>
        <div class="st"><span>${fmtBytes(d.done)} / ${d.total > 0 ? fmtBytes(d.total) : "未知"}${sub2 ? " · " + sub2 : ""}</span><span>${esc(failed ? (d.error || "失败") : (paused ? "已暂停" : (d.status || "下载中")))}</span></div>
        <div class="acts">
          ${paused ? `<button class="ico-btn" data-dlresume="${d.id}">继续</button>` : `<button class="ico-btn" data-dlpause="${d.id}">暂停</button>`}
          <button class="ico-btn" data-dlcancel="${d.id}">取消</button>
        </div>
      </div>`;
    }).join("") : emptyCard("没有正在进行的下载");

    box.querySelectorAll("[data-dlpause]").forEach(b => {
      b.onclick = () => { if (A.downloadPause) A.downloadPause(b.dataset.dlpause); };
    });
    box.querySelectorAll("[data-dlresume]").forEach(b => {
      b.onclick = () => { if (A.downloadResume) A.downloadResume(b.dataset.dlresume); };
    });
    box.querySelectorAll("[data-dlcancel]").forEach(b => {
      b.onclick = () => { if (A.downloadCancel) A.downloadCancel(b.dataset.dlcancel); };
    });
  }

  const hist = $("dl-history");
  if (hist) {
    hist.innerHTML = S.dlHist.length ? S.dlHist.map((h, i) => {
      const act = actionOf(h);
      return `
      <div class="glass mod-row">
        <div class="mm">
          <div class="mn">${esc(h.name)}${h.type ? ' <span class="tag">' + esc(typeLabel(h.type)) + '</span>' : ""}</div>
          <div class="mr">${esc(h.path)}</div>
          <div class="mr">${fmtBytes(h.size || 0)} · ${esc(h.time || "")}${h.ok === false ? " · 失败" : ""}${h.typeDetail ? " · " + esc(h.typeDetail) : ""}</div>
        </div>
        <div class="acts">
          ${act ? `<button class="ico-btn" data-act="${i}">${esc(act.label)}</button>` : ""}
          <button class="ico-btn" data-delh="${i}">✕</button>
        </div>
      </div>`;
    }).join("") : emptyCard("暂无历史");

    hist.querySelectorAll("[data-act]").forEach(b => {
      b.onclick = () => {
        const h = S.dlHist[+b.dataset.act];
        const act = actionOf(h);
        if (act) act.fn(h);
      };
    });
    hist.querySelectorAll("[data-delh]").forEach(b => {
      b.onclick = () => {
        const i = +b.dataset.delh, h = S.dlHist[i];
        showSheet("删除这条记录", `文件：${h.name}\n路径：${h.path}`, [
          { label: "删除记录与文件", pri: true, fn: () => {
              const ok = A.deletePath ? A.deletePath(h.path) : false;
              S.dlHist.splice(i, 1); saveHist(); renderDl(); refreshLocal();
              closeSheet(); toast(ok ? "已删除" : "记录已删，文件删除失败");
          }},
          { label: "只删记录", fn: () => { S.dlHist.splice(i, 1); saveHist(); renderDl(); closeSheet(); } },
          { label: "取消", fn: closeSheet }
        ]);
      };
    });
  }
}

let dlRaf = 0;
function scheduleDlRender() {
  if (dlRaf) return;
  dlRaf = requestAnimationFrame(() => { dlRaf = 0; renderDl(); });
}

function onDl(d, ev) {
  const cur = S.dlAct[d.id];
  if (ev === "dlt") {
    // 新引擎的任务状态事件：state 字段
    if (cur) {
      cur.done = d.done; cur.total = d.total;
      cur.state = d.state || "";
      cur.speed = d.speed || 0;
      cur.threads = d.threads || 0;
      cur.error = d.error || "";
      scheduleDlRender();
    }
    if (d.state === "done") {
      delete S.dlAct[d.id];
      const name = (d.path || "").split("/").pop();
      S.dlHist.unshift({
        name: name, path: d.path, size: Number(d.total) || 0,
        time: timeLabel(Date.now()), ok: true,
        type: d.artifactType || "", post: d.postAction || "none",
        typeDetail: d.typeDetail || ""
      });
      saveHist(); renderDl(); refreshLocal();
      const w = dlWaiters.get(d.id);
      dlWaiters.delete(d.id);
      if (w) w({ ok: true, path: d.path, type: d.artifactType, post: d.postAction });
      else toast("下载完成：" + name + " · " + (d.typeDetail || "仅保存"));
    } else if (d.state === "failed") {
      delete S.dlAct[d.id];
      toast("下载失败：" + (d.error || "未知"));
      const w = dlWaiters.get(d.id);
      dlWaiters.delete(d.id);
      renderDl();
      if (w) w({ ok: false, err: d.error });
    } else if (d.state === "canceled" || d.state === "paused") {
      delete S.dlAct[d.id];
      renderDl();
    }
    return;
  }
  if (ev === "dlp") {
    if (cur) { cur.done = d.done; cur.total = d.total; scheduleDlRender(); }
    return;
  }
  delete S.dlAct[d.id];
  const w = dlWaiters.get(d.id);
  dlWaiters.delete(d.id);
  renderDl();
  if (d.ok) {
    const name = d.path.split("/").pop();
    S.dlHist.unshift({
      name: name, path: d.path, size: Number(d.size) || 0,
      time: timeLabel(Date.now()), ok: true
    });
    saveHist(); renderDl(); refreshLocal();
    if (w) w({ ok: true, path: d.path });
    else toast("下载完成：" + name);
  } else {
    toast("下载失败：" + (d.err || "未知"));
    if (w) w({ ok: false, err: d.err });
  }
}

$("dl-clear").onclick = () => {
  if (!S.dlHist.length) { toast("历史已经是空的"); return; }
  showSheet("清空下载记录",
    `共 ${S.dlHist.length} 条记录。\n\n可选择是否同时删除本地文件（Download/ModRepo 下的安装包）。`,
    [
      { label: "只清空记录（保留文件）", pri: true, fn: () => {
          S.dlHist = []; saveHist(); renderDl(); closeSheet(); toast("记录已清空");
      }},
      { label: "清空并删除本地文件", fn: () => {
          let ok = 0;
          S.dlHist.forEach(h => { if (A.deletePath && A.deletePath(h.path)) ok++; });
          S.dlHist = []; saveHist(); renderDl(); refreshLocal();
          closeSheet(); toast("已删除文件 " + ok + " 个");
      }},
      { label: "取消", fn: closeSheet }
    ]);
};

/* ================= 本地 zip 刷入 + 安装日志 ================= */

function pickLocalZip() {
  if (!A.pickZip) { toast("当前版本不支持"); return; }
  A.pickZip();
}

/** 打开日志面板（安装脚本可能等音量键，这里要能看见提示） */
function openInstallLog(title) {
  S.installing = true;
  S.instLog = "";
  const box = $("ilog");
  if (!box) return;
  $("ilog-title").textContent = title || "正在刷入模块";
  $("ilog-body").textContent = "准备中…\n";
  box.classList.remove("hidden");
}

function appendInstallLog(text) {
  const body = $("ilog-body");
  if (!body) return;
  S.instLog += text;
  body.textContent = S.instLog;
  body.scrollTop = body.scrollHeight;
}

function closeInstallLog() {
  S.installing = false;
  const box = $("ilog");
  if (box) box.classList.add("hidden");
}

$("ilog-x").onclick = () => { closeInstallLog(); };
$("ilog-vol-up").onclick = () => { if (A.keyEvent) A.keyEvent(24); appendInstallLog("\n[已按 音量+]\n"); };
$("ilog-vol-down").onclick = () => { if (A.keyEvent) A.keyEvent(25); appendInstallLog("\n[已按 音量−]\n"); };
$("ilog-cancel").onclick = () => {
  if (A.cancelInstall) A.cancelInstall();
  toast("正在取消安装…");
};

function onInstallLog(d) {
  if (!S.installing) openInstallLog();
  if (d && d.text) appendInstallLog(d.text);
}

function onInstallDone(d) {
  closeInstallLog();
  const ok = !!(d && d.ok);
  showSheet(ok ? "刷入完成" : "刷入失败",
    (ok ? "模块已刷入，重启后生效。\n\n" : "") + String((d && d.msg) || "").slice(0, 1200),
    [{ label: "好", pri: true, fn: closeSheet }]);
  if (A.modules) A.modules();
}

/* ================= 安装 / 刷入 ================= */

/* 下载产物类型 → 可执行动作。返回 null 表示只保存，不提供动作按钮。 */
function typeLabel(t) {
  const M = {
    apk: "应用", split_apk: "拆分包", lsposed_plugin_apk: "LSP 插件",
    root_module_zip: "Root 模块", lsposed_framework_zip: "LSP 框架",
    rom_ota_zip: "OTA", fastboot_rom: "Fastboot", payload_bin: "payload",
    partition_image: "镜像", mtz: "主题包", generic: "普通文件"
  };
  return M[t] || t || "未知";
}

function actionOf(h) {
  const t = h.type || "";
  if (t === "apk" || t === "split_apk" || t === "lsposed_plugin_apk") {
    return { label: "安装", fn: x => askInstall(x.path, x.name) };
  }
  if (t === "root_module_zip" || t === "lsposed_framework_zip") {
    return { label: "装为模块", fn: x => askInstall(x.path, x.name) };
  }
  if (t === "rom_ota_zip" || t === "payload_bin") {
    return { label: "提取分区", fn: x => {
      go("tools");
      openSub("payload", "ROM 分区提取", "只读提取，不刷写");
      const el = document.getElementById("pay-url");
      if (el && /^https?:/i.test(x.path)) el.value = x.path;
      toast("已打开分区提取，本地文件请点「选择文件」");
    }};
  }
  if (t === "partition_image") {
    return { label: "查看", fn: x => showSheet("镜像文件", x.name + "\n" + x.path + "\n\n不会自动刷写。", [{ label: "好", pri: true, fn: closeSheet }]) };
  }
  if (t === "mtz") {
    return { label: "说明", fn: x => showSheet("主题包", x.name + "\n" + x.path + "\n\n在系统主题商店手动导入。", [{ label: "好", pri: true, fn: closeSheet }]) };
  }
  return null;
}

function askInstall(path, name) {
  // 用真实文件判定，不看扩展名（交接单 4.1 第 4 条）
  let info = { type: "generic", postAction: "none", detail: "", hint: "" };
  try { info = JSON.parse(A.artifactOf ? A.artifactOf(path) : "{}") || info; } catch (e) {}

  const t = info.type;
  const isApk = t === "apk" || t === "split_apk" || t === "lsposed_plugin_apk";
  const isModule = t === "root_module_zip" || t === "lsposed_framework_zip";

  if (!isApk && !isModule) {
    showSheet("这个文件不是安装包",
      `文件：${name}\n类型：${typeLabel(t)}\n依据：${info.detail || "无法识别"}\n\n`
      + "只会保存，不会安装或刷入。需要安装请确认文件确实是 APK 或 Root 模块 ZIP。",
      [{ label: "好", pri: true, fn: closeSheet }]);
    return;
  }

  showSheet(isApk ? "安装应用" : "安装为 Root 模块",
    `文件：${name}\n类型：${typeLabel(t)}\n路径：${path}\n\n`
    + (isApk ? "将通过系统 PackageInstaller 安装。" : "将调用 Root 管理器的模块安装接口，需要 Root。"),
    [
      { label: isApk ? "开始安装" : "开始刷入", pri: true, fn: () => {
          closeSheet();
          if (isApk) {
            showSheet("正在安装…", path, []);
            A.installApk(path);
          } else {
            openInstallLog("正在刷入 " + name);
            A.installZip(path);
          }
      }},
      { label: "取消", fn: closeSheet }
    ]);
}


let installWaiter = null;

function flashZip(path) {
  return new Promise(resolve => {
    installWaiter = resolve;
    A.installZip(path);
  });
}

function onInstalled(d) {
  closeSheet();
  showSheet(d.ok ? "完成" : "失败",
    `文件：${String(d.path).split("/").pop()}\n路径：${d.path}\n\n${String(d.msg || "").slice(0, 1200)}`,
    [{ label: "好", pri: true, fn: closeSheet }]);
  refreshLocal();
  if (installWaiter) { const w = installWaiter; installWaiter = null; w(d); }
}

function onBatchDone(d) {
  toast((d && d.ok ? "" : "部分失败：") + ((d && d.msg) || ""));
  if (A.modules) A.modules();
}

function onFrozen(d) {
  if (d && d.batch) {
    showSheet(d.ok ? "批量完成" : "批量结束", String(d.msg || "").slice(0, 900),
      [{ label: "好", pri: true, fn: closeSheet }]);
  } else if (d.ok) {
    toast((d.disable ? "已冻结：" : "已启用：") + d.pkg);
  } else {
    showSheet("操作失败", errText(d), [{ label: "好", pri: true, fn: closeSheet }]);
  }
  if (A.apps) A.apps();
}

function onOpDone(d) {
  if (d.kind === "export") {
    showSheet(d.ok ? "导出完成" : "导出失败",
      `分区镜像：${d.path}\n\n${String(d.msg || "").slice(0, 900)}`,
      [{ label: "好", pri: true, fn: closeSheet }]);
    if (A.parts) A.parts();
  } else if (d.kind === "flash") {
    showSheet(d.ok ? "刷入完成" : "刷入失败",
      `分区：${d.path}\n\n${String(d.msg || "").slice(0, 900)}`,
      [{ label: "好", pri: true, fn: closeSheet }]);
  } else if (d.kind === "toggle") {
    toast((d.enabled ? "已启用：" : "已禁用：") + d.id + (d.ok ? "" : "（失败）"));
    if (A.modules) A.modules();
  } else if (d.kind === "action") {
    showSheet(d.ok ? "动作已执行" : "执行失败", String(d.msg || "").slice(0, 1200),
      [{ label: "好", pri: true, fn: closeSheet }]);
    if (A.modules) A.modules();
  } else if (d.kind === "uninstall") {
    showSheet(d.ok ? "已卸载" : "卸载失败", String(d.msg || "").slice(0, 900),
      [{ label: "好", pri: true, fn: closeSheet }]);
    if (A.modules) A.modules();
  } else if (d.kind === "spoof") {
    showSheet(d.ok ? "完成" : "失败", String(d.msg || ""), [{ label: "好", pri: true, fn: closeSheet }]);
    if (A.spoofProps) A.spoofProps();
  } else if (d.kind === "appbackup") {
    showSheet(d.ok ? "导出完成" : "导出失败",
      `目录：${d.path}\n\n${String(d.msg || "").slice(0, 1200)}`,
      [{ label: "好", pri: true, fn: closeSheet }]);
  } else if (d.kind === "diag") {
    showSheet(d.ok ? "诊断已导出" : "导出失败",
      d.ok ? ("文件：" + d.path + "\n\n可直接把这个文件发给开发者。") : "写入 Download/Omnix 失败，请检查存储权限。",
      [{ label: "好", pri: true, fn: closeSheet }]);
  } else if (d.kind === "font") {
    const out = $("font-out");
    if (out) {
      out.innerHTML = `<div class="glass card">
        <div class="kv"><span class="lbl">结果</span><b>${d.ok ? "成功" : "失败"}</b></div>
        <div class="kv"><span class="lbl">目录</span><b style="word-break:break-all;text-align:right">${esc(d.path)}</b></div>
        <pre class="sheet-body" style="margin-top:8px;white-space:pre-wrap">${esc(d.msg || "")}</pre></div>`;
    }
    toast(d.ok ? "字库备份完成" : "字库备份失败");
  }
}

/* ================= sys 事件分发 ================= */

function onSys(d) {
  if (!d || !d.id) return;
  if (S.probe) A.log("SYS " + d.id + " n=" + (Array.isArray(d.data) ? d.data.length : Object.keys(d.data || {}).length));

  if (d.id === "detail") renderDetail(d.data || {});
  else if (d.id === "apps") {
    S.apps = d.data || [];
    if (S.sub === "apps") renderApps();
    else if (S.sub === "appbackup") renderAbList();
  } else if (d.id === "modules") {
    S.mods = d.data || [];
    const roots = S.mods.filter(m => m.kind !== "xposed").length;
    const xps = S.mods.filter(m => m.kind === "xposed").length;
    set("mc-root", String(roots));
    set("mc-xp", String(xps));
    renderModsList();
  } else if (d.id === "lspbundle") renderLspBundle(d);
  else if (d.id === "spoofprops") renderSpoof(d);
  else if (d.id === "parts") renderParts(d.data || []);
  else if (d.id === "fontest") {
    S.fontEst[d.mode] = d.data || {};
    set("est-" + (d.mode === "full" ? "full" : "key"), "预估 " + ((d.data || {}).size || "—"));
  } else if (d.id === "versions") {
    S.versions = d.data || {};
    renderUpdates();
  } else if (d.id === "slot") {
    S.slot = d.data || { ab: false };
    if (S.sub === "part") renderParts(S.partsCache);
  }
}
