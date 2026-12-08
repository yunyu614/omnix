/* Omnix 已安装模块：列表 / 详情 / 批量开关 / LSPosed 一键刷入 */
"use strict";

function renderModsList() {
  const box = $("mods-list");
  if (!box) return;
  const all = S.mods || [];
  const roots = all.filter(m => m.kind !== "xposed");
  const xps = all.filter(m => m.kind === "xposed");
  set("mc-root", String(roots.length));
  set("mc-xp", String(xps.length));

  const kind = S.modKind || "root";
  const list = kind === "xposed" ? xps : roots;
  set("mods-title", kind === "xposed" ? "Xposed 模块" : "Root 模块");
  set("mods-cnt", list.length + " 个");
  const batch = $("seg-batch");
  if (batch) batch.style.display = kind === "xposed" ? "none" : "";

  if (!list.length) {
    box.innerHTML = emptyCard("没有 " + (kind === "xposed" ? "Xposed" : "Root") + " 模块");
    return;
  }

  const draw = () => {
    box.innerHTML = list.map((m, i) => {
      const icon = kind === "xposed" ? iconCache.get(m.id) : null;
      return `<div class="glass mod-row" data-i="${i}">
        ${icon ? `<div class="use-ico"><img src="data:image/png;base64,${icon}" alt=""></div>` : ""}
        <div class="mm">
          <div class="mn">${esc(m.name)}
            ${m.enabled ? "" : '<span class="tag warn">已禁用</span>'}${m.pending ? '<span class="tag">待生效</span>' : ""}</div>
          <div class="mt" style="display:flex;gap:10px;font-size:11px;color:var(--mut);margin-top:3px">
            ${m.ver ? "<span>" + verLabel(m.ver) + "</span>" : ""}${m.size ? "<span>" + esc(m.size) + "</span>" : ""}
            ${kind === "xposed" ? "<span>" + esc(m.id) + "</span>" : ""}
          </div>
        </div>
      </div>`;
    }).join("");
    box.querySelectorAll(".mod-row").forEach(el => {
      el.onclick = () => openModuleDetail(list[+el.dataset.i]);
    });
  };
  draw();
  if (kind === "xposed") {
    loadIcons(xps.map(m => m.id).slice(0, 80), () => {
      if (!box.querySelector(".use-ico img")) draw();
    });
  }
}

/* 批量启用 / 停用：一次 SELinux 窗口处理多个 */
(function bindBatch() {
  const box = $("seg-batch");
  if (!box) return;
  box.querySelectorAll("button").forEach(b => {
    b.onclick = () => {
      const wantOn = b.dataset.v === "on";
      const list = (S.mods || []).filter(m => m.kind !== "xposed");
      const need = list.filter(m => !!m.enabled !== wantOn);
      if (!need.length) { toast("所有模块已是目标状态"); return; }
      showSheet((wantOn ? "启用" : "停用") + "模块 · 确认",
        `将处理 ${need.length} 个模块，重启后完全生效。`,
        [
          { label: "确认" + (wantOn ? "启用" : "停用"), pri: true, fn: () => {
              closeSheet();
              if (A.batchModules) A.batchModules(need.map(m => m.id).join(","), wantOn);
              else toast("当前版本不支持批量操作");
          }},
          { label: "取消", fn: closeSheet }
        ]);
    };
  });
})();

/* ================= 已安装模块详情 ================= */

let curModItem = null;

function openModuleDetail(m) {
  curModItem = m;
  openSub("mdet", m.name, m.kind === "xposed" ? "Xposed 模块" : "Root 模块");
  set("md-title2", m.name);
  set("md-n", m.name);
  set("md-v", m.ver ? (verLabel(m.ver) + (m.verCode ? " (" + m.verCode + ")" : "")) : "—");
  set("md-s", m.size);
  set("md-k", m.kind === "xposed" ? "Xposed / LSPosed" : "Root（KSU / Magisk）");
  $("md-d2").textContent = m.desc || "（该模块没有提供介绍）";

  const acts = [];
  if (m.kind !== "xposed") {
    acts.push({
      label: m.enabled ? "禁用模块" : "启用模块",
      ghost: !m.enabled,
      fn: () => { A.setModuleEnabled(m.id, !m.enabled); closeSheet(); }
    });
  }
  if (m.action) {
    acts.push({ label: "运行动作脚本", fn: () => {
      showSheet("正在执行…", "action.sh", []);
      A.moduleAction(m.id);
    }});
  }
  if (m.kind === "xposed") {
    acts.push({ label: "在 LSPosed 中管理", ghost: true, fn: () => { if (A.openManager) A.openManager(); } });
  }
  acts.push({ label: "卸载", danger: true, fn: () => {
    showSheet("卸载模块 · 确认",
      `模块：${m.name}\n${m.kind === "xposed" ? "包名：" + m.id : "目录：" + m.dir}\n\n此操作不可撤销。`,
      [
        { label: "确认卸载", pri: true, fn: () => { closeSheet(); A.uninstallModule(m.id, m.kind || "root"); } },
        { label: "取消", fn: closeSheet }
      ]);
  }});

  const box = $("md-acts");
  box.innerHTML = "";
  acts.forEach(a => {
    const b = document.createElement("button");
    b.className = "btn wide" + (a.ghost ? " ghost" : "");
    if (a.danger) {
      b.style.background = "transparent";
      b.style.color = "#d9534f";
      b.style.border = "1px solid rgba(217,83,79,.4)";
    }
    b.textContent = a.label;
    b.onclick = a.fn;
    box.appendChild(b);
  });
}

/* ================= LSPosed 一键刷入 ================= */

const LSP_LOCAL = "/storage/emulated/0/Download/advanced/Magisk模块/LSPosed_7948.zip";
let lspBundleInfo = null;

function renderLspBundle(d) {
  if (d.error) { toast("内置模块解包失败：" + d.error); return; }
  lspBundleInfo = d;
  showSheet("刷入 LSPosed · " + (d.ver || ""),
    `内置模块：${d.name || "LSPosed"}  ${d.ver || ""}（versionCode ${d.verCode || "-"}）\n`
    + `大小：${fmtBytes(d.size || 0)}\n\n是否同时刷入 Zygisk Next（LSPosed 的 Zygisk 支持依赖它）？`,
    [
      { label: "只刷 LSPosed", fn: () => { closeSheet(); doFlashLsp(false); } },
      { label: "同时刷 Zygisk Next", pri: true, fn: () => { closeSheet(); doFlashLsp(true); } },
      { label: "取消", fn: closeSheet }
    ]);
}

function flashLsposed() {
  showSheet("准备内置模块…", "正在解包 LSPosed", []);
  if (A.lspBundle) A.lspBundle();
  else showSheet("不可用", "当前版本没有内置模块", [{ label: "好", pri: true, fn: closeSheet }]);
}

async function doFlashLsp(withZygisk) {
  showSheet("准备刷入…", "解析文件…", []);
  try {
    let lspPath = null;
    if (lspBundleInfo && lspBundleInfo.path) lspPath = lspBundleInfo.path;
    else if (A.exists && A.exists(LSP_LOCAL)) lspPath = LSP_LOCAL;
    else {
      const r = await releaseInfo("LSPosed/LSPosed", true);
      if (!r.url) throw new Error("LSPosed 无 zip 资产");
      const d1 = await dlStart(r.url, "LSPosed-" + (r.version || "latest") + ".zip");
      if (!d1.ok) throw new Error("LSPosed 下载失败");
      lspPath = d1.path;
    }

    let zp = null;
    if (withZygisk) {
      $("sheet-body").textContent = "下载 Zygisk Next…";
      const z = await releaseInfo("Dr-TSNG/ZygiskNext", true);
      if (!z.url) throw new Error("Zygisk Next 无 zip 资产");
      const d2 = await dlStart(z.url, "ZygiskNext-" + (z.version || "latest") + ".zip");
      if (!d2.ok) throw new Error("Zygisk Next 下载失败");
      zp = d2.path;
    }

    let log = "";
    $("sheet-body").textContent = "刷入 LSPosed…";
    const r1 = await flashZip(lspPath);
    log += "LSPosed: " + (r1.ok ? "成功" : "失败") + "\n" + String(r1.msg || "").slice(0, 600) + "\n";
    if (zp) {
      $("sheet-body").textContent = "刷入 Zygisk Next…";
      const r2 = await flashZip(zp);
      log += "\nZygisk Next: " + (r2.ok ? "成功" : "失败") + "\n" + String(r2.msg || "").slice(0, 600);
    }
    showSheet("刷入结果", log + "\n\n重启后生效。", [{ label: "好", pri: true, fn: closeSheet }]);
    if (A.modules) A.modules();
  } catch (e) {
    showSheet("刷入失败", String(e.message || e), [{ label: "好", pri: true, fn: closeSheet }]);
  }
}
