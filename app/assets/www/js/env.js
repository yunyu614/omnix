/* Omnix 首页 / 设备详情 */
"use strict";

function fillEnv(e) {
  if (typeof e.dark === "boolean") {
    const changed = S.sysDark !== e.dark;
    S.sysDark = e.dark;
    if (changed && S.mode === "auto") applyTheme();
  }
  const root = !!e.root;
  const img = $("mgr-icon"), fb = $("mgr-fallback"), dot = $("mgr-dot");
  const mgrs = e.managers || [];
  const mgr = mgrs[0];

  // 首页已改为信息面板，图标容器可能不存在；全部判空，避免整个 fillEnv 崩掉
  if (img && fb) {
    if (mgr && mgr.icon) {
      img.src = "data:image/png;base64," + mgr.icon;
      img.style.display = "";
      fb.style.display = "none";
    } else {
      img.style.display = "none";
      fb.style.display = "";
    }
  }
  if (dot) dot.className = "dot " + (root ? "ok" : (e.su ? "wait" : ""));

  set("e-mgr", mgrs.length ? mgrs.map(m => m.name).join(" / ") : (root ? "未知实现" : "无"));
  set("e-mgrver", mgrs.length ? mgrs[0].ver : "—");
  set("e-selinux", e.selinux);
  const romTxt = (e.romName && e.romName.trim()) ? e.romName.trim() : (e.rom || "—");
  set("e-rom", romTxt + (e.vendorLabel ? " · " + e.vendorLabel : ""));

  $("env-chips").innerHTML = [["Android", e.android], ["SDK", e.sdk], ["架构", e.abi]]
    .filter(x => x[1]).map(([k, v]) => `<span class="c">${esc(k)} <b>${esc(v)}</b></span>`).join("");

  renderHealth();
  // 封面副标题 + Root 环形
  const bm = [e.brand, e.model].filter(Boolean).join(" ");
  set("home-sub", (bm || "未识别设备") + (e.rom ? " · " + e.rom : ""));
  const ring = $("root-ring");
  if (ring) {
    const pct = root ? 100 : 0;
    ring.style.strokeDashoffset = String(264 - 264 * pct / 100);
    ring.style.stroke = root ? "var(--acc1)" : "var(--mut)";
  }
  set("set-hero-sub", "Omnix " + (A.version ? A.version() : "") + " · " + (mgrs.length ? mgrs[0].name : "无 Root"));
  set("d-model", bm || "未识别");
  set("d-device", e.device || "未识别");
  set("e-mgrname", mgrs.length ? mgrs.map(m => m.name).join(" / ") : (root ? "未知实现" : "无"));
  set("d-fp", e.fp || "未识别");
  set("home-refresh-time", new Date().toLocaleTimeString());
  set("d-android", "Android " + (e.android || "未识别"));
  set("d-kernel", e.kernel);
  set("d-abi", e.abi);
  set("d-ram", e.ram);
  set("d-screen", e.screen);
  set("d-cpu", e.cpu);
  set("d-rom", e.rom);
}

/** 首页能力体检：把「现在能做什么」直接摆出来 */
function renderHealth() {
  const box = $("health-chips");
  if (!box) return;
  let root = {}, rom = {};
  try { root = JSON.parse(A.rootInfo ? A.rootInfo() : "{}"); } catch (e) {}
  try { rom = JSON.parse(A.romInfo ? A.romInfo() : "{}"); } catch (e) {}

  const chip = (name, val, ok) =>
    `<span class="c">${esc(name)} <b style="${ok === false ? "color:#d9534f" : ""}">${esc(val)}</b></span>`;

  // 优先看厂商策略：HyperOS / ColorOS / OriginOS / MagicOS 一律走 SELinux 窗口
  const winVendors = ["xiaomi", "oppo", "vivo", "honor"];
  let freezeTxt;
  if (rom.pmBlocked || winVendors.indexOf(rom.vendor) >= 0) freezeTxt = "SELinux 窗口";
  else if (rom.vendor) freezeTxt = "pm 直连";
  else freezeTxt = "未知";

  box.innerHTML = [
    chip("Root", root.root ? (root.name || "已授权") : "未授权", !!root.root),
    chip("模块安装", root.canInstall ? "可用" : "不可用", !!root.canInstall),
    chip("模块开关", root.canToggle ? "可用" : "不可用", !!root.canToggle),
    chip("冻结", freezeTxt, true),
    chip("分区", rom.blockBy ? "可读" : "未知", !!rom.blockBy)
  ].join("");
}

$("btn-recheck").onclick = () => {
  if (!A.rootReset) { toast("当前版本不支持"); return; }
  toast("正在重新检测…");
  A.rootReset();
  setTimeout(() => { if (A.env) A.env(); if (A.modules) A.modules(); }, 1600);
};

/* ================= 设备详情 ================= */
$("dev-more").onclick = () => {
  openSub("dev", "设备详情", "厂商 / 屏幕 / 网络 / 系统");
  if (A.detail) A.detail();
};
$("dev-grid").onclick = () => $("dev-more").click();

function kvRows(obj) {
  return Object.keys(obj).filter(k => obj[k] != null && String(obj[k]).length)
    .map(k => `<div class="kv"><span class="lbl">${esc(k)}</span><b>${esc(obj[k])}</b></div>`).join("");
}

function renderDetail(j) {
  const v = j.vendor || {}, s = j.screen || {}, n = j.net || {},
        sy = j.system || {}, st = j.storage || {}, ad = j.adapt || {};
  $("dev-body").innerHTML = `
    <div class="glass card"><h2 class="sec first">厂商信息</h2>
      ${kvRows({ "品牌": v.brand, "厂商": v.manufacturer, "机型": v.model, "设备代号": v.device,
                 "产品": v.product, "主板": v.board, "硬件": v.hardware })}</div>
    <div class="glass card"><h2 class="sec first">屏幕</h2>
      ${kvRows({ "分辨率": s.res, "DPI": s.dpi, "密度": s.density, "刷新率": s.fps })}</div>
    <div class="glass card"><h2 class="sec first">网络</h2>
      ${kvRows({ "连接类型": n.type, "状态": n.state, "本机 IP": n.ip, "接口": n.iface, "运营商": n.operator })}</div>
    <div class="glass card"><h2 class="sec first">系统数据</h2>
      ${kvRows({ "Android": sy.android, "SDK": sy.sdk, "安全补丁": sy.patch, "版本号": sy.build,
                 "内核": sy.kernel, "架构": sy.arch, "SELinux": sy.selinux, "运行时长": sy.uptime,
                 "引导程序": sy.bootloader, "CPU": j.cpu })}</div>
    <div class="glass card"><h2 class="sec first">存储 / 内存</h2>
      ${kvRows({ "数据分区总量": st.total, "可用空间": st.free, "内存": j.meminfo })}</div>
    <div class="glass card"><h2 class="sec first">机型 / 管理器适配</h2>
      ${kvRows({
        "Root 后端": ad.backend || "未检测到",
        "管理器": ad.managerPkg || "—",
        "CLI": ad.cli || "—",
        "装模块": ad.install,
        "卸载模块": ad.uninstall,
        "ksud action": ad.ksudAction ? "可用" : "无（ksud 3+ 已移除）",
        "分区目录": ad.partitionDir,
        "当前槽位": ad.ab ? (String(ad.slot || "?").toUpperCase() + " 槽（A/B）") : "单槽",
        "冻结顺序": (ad.freezeOrder || []).join(" → ") || "—"
      })}
      <div class="quirk-list">${(ad.quirks || []).map(q =>
        `<div class="quirk">${esc(q)}</div>`).join("")}</div>
    </div>
    <div class="glass card"><h2 class="sec first">指纹</h2>
      <p class="note" style="margin:0;word-break:break-all">${esc(v.fingerprint || "—")}</p></div>`;
}

/* 首页两个模块计数卡 → 已安装模块页 */
$$(".mcounts .mcount").forEach(card => {
  card.onclick = () => {
    S.modKind = card.dataset.kind === "xposed" ? "xposed" : "root";
    openSub("modules",
      S.modKind === "xposed" ? "Xposed 模块" : "Root 模块",
      S.modKind === "xposed" ? "LSPosed 模块清单" : "KSU / Magisk 模块清单");
    renderModsList();
    if (A.modules) A.modules();
  };
});
