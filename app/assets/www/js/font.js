/* ================= 字体主题包（MTZ） ================= */

const MTZ = { font: null, meta: null };

(function bindMtz() {
  const pick = document.getElementById("mtz-pick");
  const build = document.getElementById("mtz-build");
  if (!pick || !build) return;

  pick.onclick = () => {
    if (!A.pickFont) { toast("原生桥不可用"); return; }
    A.pickFont();
  };

  build.onclick = () => {
    const f = MTZ.font;
    if (!f) { toast("先选择字体文件"); return; }
    const title = (document.getElementById("mtz-title").value || "").trim();
    if (!title) { toast("主题名称不能为空"); document.getElementById("mtz-title").focus(); return; }
    const author = (document.getElementById("mtz-author").value || "").trim();
    if (!A.buildMtz) { toast("原生桥不可用"); return; }
    const st = document.getElementById("mtz-state");
    if (st) st.textContent = "生成中…";
    const outPath = "";
    const r = A.buildMtz(f, title, author, "", outPath);
    let j = {};
    try { j = JSON.parse(r || "{}"); } catch (e) {}
    if (st) st.textContent = j.ok ? "已生成" : "失败";
    if (!j.ok) { toast("生成失败：" + (j.error || "未知")); return; }
    if (j.valid === false) {
      toast("生成但校验未通过：" + (j.vError || ""));
      return;
    }
    toast("已生成 " + j.path);
    const info = document.getElementById("mtz-info");
    if (info) {
      info.innerHTML = `输出：<code>${j.path}</code><br>结构校验通过（description.xml + fonts/Roboto-Regular.ttf）`;
    }
  };
})();

/** 被 core.js 的 fontpicked 事件调用 */
function onFontPicked(d) {
  const st = document.getElementById("mtz-state");
  const info = document.getElementById("mtz-info");
  if (!d || !d.ok) {
    if (st) st.textContent = "读取失败";
    if (info) info.textContent = "无法读取所选文件";
    return;
  }
  MTZ.font = d.path;
  if (st) st.textContent = "已选";
  if (!A.inspectFont) {
    if (info) info.textContent = d.path;
    return;
  }
  let m = {};
  try { m = JSON.parse(A.inspectFont(d.path) || "{}"); } catch (e) {}
  MTZ.meta = m;
  if (!m.ok) {
    if (info) info.innerHTML = `<b style="color:var(--bad)">字体不可用</b>：${m.error || ""}`;
    return;
  }
  const expanded = (m.cjk || 0) + "/120 常用字";
  const warn = [];
  if ((m.cjk || 0) < 100) warn.push("中文覆盖可能不全");
  if ((m.ascii || 0) < 90) warn.push("ASCII 覆盖不足");
  if (m.variable) warn.push("可变字体，MTZ 只保留默认字重");
  const lines = [
    `家族：${m.family || "—"}`,
    `字形：${m.glyphs}　cmap：${m.cmap}`,
    `覆盖：ASCII ${m.ascii}/95，${expanded}`,
    warn.length ? `<b style="color:var(--warn)">注意：${warn.join("；")}</b>` : ""
  ].filter(Boolean);
  if (info) info.innerHTML = lines.join("<br>");
  // 自动填标题
  const t = document.getElementById("mtz-title");
  if (t && !t.value) t.value = (m.family || "").trim();
}
