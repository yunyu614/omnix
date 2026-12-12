/* Omnix 首页 / 设备详情 */
"use strict";

function fillEnv(e) {
  if (typeof e.dark === "boolean") {
    const changed = S.sysDark !== e.dark;
    S.sysDark = e.dark;
    if (changed && S.mode === "auto") applyTheme();
  }
  const root = !!e.root;
  const mgrs = e.managers || [];
  const mgr = mgrs[0];
  // 首页重构为信息面板后不再渲染管理器图标（mgr-icon/mgr-fallback/mgr-dot 已移除）

  // 环形里空间只有 64px，只放第一个管理器名，避免被截成 "Kern..."
  set("e-mgr", mgr ? mgr.name : (root ? "未知" : "无"));

  // 封面副标题 + Root 环形
  const bm = [e.brand, e.model].filter(Boolean).join(" ");
  set("home-sub", bm || "未识别设备");
  const ring = $("root-ring");
  if (ring) {
    const pct = root ? 100 : 0;
    // 新环形 r=32 → 周长 2πr ≈ 201
    ring.style.strokeDashoffset = String(201 - 201 * pct / 100);
    ring.style.stroke = root ? "var(--acc1)" : "var(--mut)";
  }
  set("set-hero-sub", "Omnix " + (A.version ? A.version() : "") + " · " + (mgrs.length ? mgrs[0].name : "无 Root"));
  set("d-android", e.android || "—");
  set("home-rom", [e.romName, e.rom].filter(Boolean).slice(0, 2).join(" · ") || "—");
  set("d-kernel", e.kernel);
  set("d-ram", e.ram);
  set("d-swap", e.swap || "无");
  set("d-screen", e.screen);
  set("d-cpu", e.cpu);
}




/* ================= 设备详情 ================= */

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
