/* 字体主题包制作（MTZ）——独立页面，与字库备份完全分离
 * 依赖 Bridge: pickFont / inspectFont / buildMtz / validateMtz
 * 事件: fontpicked（由 core.js 分发）
 */
(function () {
  var T = { fontPath: "", meta: null };

  function $(id) { return document.getElementById(id); }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; }); }

  function renderMeta(m) {
    var box = $("tm-meta");
    if (!box) return;
    if (!m || !m.ok) {
      box.innerHTML = '<span class="bad">无法解析：' + esc(m && m.error ? m.error : "未知") + '</span>';
      return;
    }
    var h = '<div class="row"><span class="grow"><b>' + esc(m.family || "?") + '</b><small>' +
      "字形 " + m.glyphs + " · ASCII " + m.ascii + " · CJK " + m.cjk + " · unitsPerEm " + m.unitsPerEm + '</small></span></div>';
    if (m.variable) h += '<div class="note warn">可变字体：MTZ 只保留默认字重，其他轴不会生效</div>';
    if (m.cjk && m.cjk.indexOf("/") > 0) {
      var p = m.cjk.split("/");
      if (parseInt(p[0], 10) < parseInt(p[1], 10)) h += '<div class="note warn">CJK 覆盖不完整（' + m.cjk + '），部分汉字可能回退</div>';
    }
    box.innerHTML = h;
  }

  window.onFontPicked = function (d) {
    try {
      var o = JSON.parse(d);
      if (!o.path) return;
      T.fontPath = o.path;
      $("tm-font-label").textContent = o.path;
      var r = window.Android ? Android.inspectFont(o.path) : "{}";
      T.meta = JSON.parse(r || "{}");
      renderMeta(T.meta);
    } catch (e) { }
  };

  document.addEventListener("DOMContentLoaded", function () {
    var pk = $("tm-pick"), bd = $("tm-build");
    if (pk) pk.addEventListener("click", function () { if (window.Android) Android.pickFont(); });
    if (bd) bd.addEventListener("click", function () {
      if (!T.fontPath) { alert("先选字体文件"); return; }
      var title = ($("tm-title").value || "").trim() || (T.meta && T.meta.family) || "自定义字体";
      var author = ($("tm-author").value || "").trim();
      var desc = ($("tm-desc").value || "").trim();
      $("tm-result").innerHTML = '<span class="lbl">生成中…</span>';
      var r = window.Android ? Android.buildMtz(T.fontPath, title, author, desc, "") : "{}";
      try {
        var o = JSON.parse(r || "{}");
        if (o.ok) {
          var v = o.valid ? "结构校验通过" : ("结构校验失败：" + (o.vError || ""));
          $("tm-result").innerHTML = '<span class="good">已生成：' + esc(o.path) + '</span><br><span class="lbl">' + esc(v) + '</span>' +
            '<br><span class="lbl">只是生成文件，未导入系统主题；导入需在系统主题商店手动操作。</span>';
        } else {
          $("tm-result").innerHTML = '<span class="bad">生成失败：' + esc(o.error) + '</span>';
        }
      } catch (e) {
        $("tm-result").innerHTML = '<span class="bad">返回异常</span>';
      }
    });
  });
})();
