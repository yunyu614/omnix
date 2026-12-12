/* ROM / OTA 分区提取（只读，不刷写）
 * 依赖 Bridge: payloadPick / payloadList / payloadExtract / payloadCancel / payloadReady
 * 事件: otapicked / pay_list / pay_extract_start / pay_progress / pay_done
 */
(function () {
  var P = {
    uri: "", local: "", parts: [], picked: {}, conc: 4, running: false,
    outDir: "", reqId: ""
  };
  function newReq() { return "p" + Date.now() + Math.random().toString(36).slice(2, 6); }

  function $(id) { return document.getElementById(id); }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"]/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]; }); }
  function human(b) {
    if (!b || b < 0) return "—";
    if (b < 1024) return b + " B";
    var k = b / 1024;
    if (k < 1024) return k.toFixed(1) + " KB";
    var m = k / 1024;
    if (m < 1024) return m.toFixed(1) + " MB";
    return (m / 1024).toFixed(2) + " GB";
  }

  function renderParts() {
    var box = $("pay-parts");
    if (!box) return;
    if (!P.parts.length) { box.innerHTML = '<div class="note">没有分区</div>'; return; }
    var html = "";
    for (var i = 0; i < P.parts.length; i++) {
      var p = P.parts[i];
      var on = !!P.picked[p.name];
      var tag = p.supported ? "" : ' <span class="tag bad">不支持</span>';
      if (p.needsOld) tag += ' <span class="tag warn">需旧镜像</span>';
      html += '<label class="row chk"><input type="checkbox" data-p="' + esc(p.name) + '"' + (on ? " checked" : "") + '>' +
        '<span class="grow"><b>' + esc(p.name) + '</b><small>' + human(p.size) + ' · ' + esc(p.op) + tag + '</small></span></label>';
    }
    box.innerHTML = html;
    var cbs = box.querySelectorAll("input[data-p]");
    for (var j = 0; j < cbs.length; j++) {
      cbs[j].addEventListener("change", function () {
        var n = this.getAttribute("data-p");
        if (this.checked) P.picked[n] = 1; else delete P.picked[n];
      });
    }
    $("pay-parts-card").style.display = "";
  }

  function renderInfo(d) {
    var box = $("pay-info");
    if (!box) return;
    if (!d) { box.style.display = "none"; return; }
    var h = '<div class="set-row"><b>文件信息</b></div>';
    h += '<div class="note">来源：' + esc(d.local || P.uri) + '</div>';
    if (d.device) h += '<div class="note">设备：' + esc(d.device) + '</div>';
    if (d.version) h += '<div class="note">版本：' + esc(d.version) + '</div>';
    h += '<div class="note">分区数：' + (d.parts ? d.parts.length : 0) + '</div>';
    box.innerHTML = h;
    box.style.display = "";
  }

  function showResult(r) {
    var box = $("pay-result");
    if (!box) return;
    box.style.display = "";
    var h = '<div class="set-row"><b>' + (r.ok ? "提取完成" : "提取失败") + '</b></div>';
    if (!r.ok) {
      h += '<div class="note bad">' + esc(r.error || "未知错误") + '</div>';
      box.innerHTML = h;
      return;
    }
    h += '<div class="note">输出：' + esc(r.dir) + '</div>';
    var fs = r.files || [];
    if (!fs.length) {
      h += '<div class="note">目录为空（取消或未写入）</div>';
    } else {
      for (var i = 0; i < fs.length; i++) {
        var f = fs[i];
        h += '<div class="row"><span class="grow"><b>' + esc(f.name) + '</b><small>' + human(f.size) +
          '<br><span class="mono">' + esc(f.sha256 || "") + '</span></small></span></div>';
      }
    }
    box.innerHTML = h;
  }

  var probeTimer = null, probeT0 = 0;
  function stopProbeTimer() {
    if (probeTimer) { clearInterval(probeTimer); probeTimer = null; }
  }

  window.onProbeDone = function (d) {
    stopProbeTimer();
    try {
      var o = JSON.parse(d);
      if (o.reqId && P.reqId && o.reqId !== P.reqId) return;
      var box = $("pay-probe-box");
      if (!box) return;
      box.style.display = "";
      if (!o.ok && o.error) {
        box.innerHTML = '<span class="bad">' + esc(o.error) + '</span>';
        return;
      }
      var rows = [];
      var cost = probeT0 ? ((Date.now() - probeT0) / 1000).toFixed(1) + 's' : '';
      rows.push('<b>' + esc(o.hint || o.type || "未知") + '</b>' + (cost ? ' <span class="lbl">' + cost + '</span>' : ''));
      if (o.fileName) rows.push('文件名：' + esc(o.fileName));
      if (o.length > 0) rows.push('大小：' + human(o.length));
      rows.push('Range：' + (o.range ? "支持（可多线程 / 续传）" : "不支持（只能单线程）"));
      if (o.contentType) rows.push('类型：' + esc(o.contentType));
      if (o.finalUrl && o.finalUrl !== o.url) rows.push('重定向到：' + esc(o.finalUrl));
      box.innerHTML = rows.join('<br>');

      var parseBtn = $("pay-parse-url");
      var extractable = o.type === "rom_ota_zip" || o.type === "payload_bin";
      if (parseBtn) parseBtn.style.display = extractable ? "" : "none";
      if (!extractable) {
        if (o.type === "web_page") {
          box.innerHTML += '<br><span class="warn">这是网页，需要找到真实的文件直链</span>';
        } else if (o.type === "fastboot_rom" || o.type === "factory_image") {
          box.innerHTML += '<br><span class="lbl">Fastboot / Factory 包：先下载到本地，再走镜像提取（本轮尚未实现解包）</span>';
        }
      }
    } catch (e) { }
  };

  // ---- 事件 ----

  window.onOtaPicked = function (d) {
    try {
      var o = JSON.parse(d);
      P.uri = o.uri || "";
      $("pay-src-label").textContent = P.uri || "未选择";
      $("pay-parse").style.display = "";
      $("pay-info").style.display = "none";
      $("pay-parts-card").style.display = "none";
      $("pay-result").style.display = "none";
    } catch (e) { }
  };

  window.onPayList = function (d) {
    try {
      var o = JSON.parse(d);
      if (o.reqId && P.reqId && o.reqId !== P.reqId) return;   // 不是本次请求的结果
      if (!o.ok) {
        renderInfo({ local: P.uri, parts: [] });
        $("pay-result").style.display = "";
        $("pay-result").innerHTML = '<div class="note bad">解析失败：' + esc(o.error) + '</div>';
        return;
      }
      P.local = o.local || "";
      P.parts = o.partitions || [];
      P.picked = {};
      for (var i = 0; i < P.parts.length; i++) if (P.parts[i].supported && !P.parts[i].needsOld) P.picked[P.parts[i].name] = 1;
      renderInfo({ local: P.local, device: o.device, version: o.version, parts: P.parts });
      renderParts();
      $("pay-out-card").style.display = "";
      $("pay-out-label").textContent = "files/payload/" + Date.now();
      $("pay-conc-label").textContent = P.conc;
    } catch (e) { }
  };

  window.onPayExtractStart = function () {
    P.running = true;
    $("pay-prog-card").style.display = "";
    $("pay-cancel").style.display = "";
    $("pay-start").disabled = true;
  };

  window.onPayProgress = function (d) {
    var p = String(d || "").split("|");
    if (p[3] && P.reqId && p[3] !== P.reqId) return;
    var pct = parseInt(p[1], 10) || 0;
    $("pay-prog-label").textContent = pct + "%" + (p[2] ? " · " + p[2] : "");
    $("pay-prog-bar").style.width = Math.max(0, Math.min(100, pct)) + "%";
  };

  window.onPayState = function (d) {
    try {
      var o = JSON.parse(d);
      if (o.reqId && P.reqId && o.reqId !== P.reqId) return;
      var lbl = { queued: "排队中", running: "提取中", cancelling: "正在取消", cancelled: "已取消", failed: "失败", completed: "完成" };
      var el = $("pay-prog-label");
      if (el && o.state !== "running") el.textContent = (lbl[o.state] || o.state) + (o.error ? " · " + o.error : "");
      if (o.state === "completed" || o.state === "failed" || o.state === "cancelled") {
        P.running = false;
        $("pay-cancel").style.display = "none";
        $("pay-start").disabled = false;
      }
    } catch (e) { }
  };

  window.onPayDone = function (d) {
    try { var j = JSON.parse(d); if (j.reqId && P.reqId && j.reqId !== P.reqId) return; } catch (e) { }
    P.running = false;
    $("pay-cancel").style.display = "none";
    $("pay-start").disabled = false;
    try { showResult(JSON.parse(d)); } catch (e) { }
  };

  // ---- 绑定 ----

  document.addEventListener("DOMContentLoaded", function () {
    var pk = $("pay-pick"), ps = $("pay-parse"), st = $("pay-start"), cc = $("pay-cancel");
    var pb = $("pay-probe");
    if (pb) pb.addEventListener("click", function () {
      var u = ($("pay-url") && $("pay-url").value || "").trim();
      if (!/^https?:\/\//i.test(u)) { alert("先填 http(s) 直链"); return; }
      P.reqId = newReq();
      var box = $("pay-probe-box");
      box.style.display = "";
      probeT0 = Date.now();
      box.innerHTML = '<span class="lbl">探测中 0.0s…</span>';
      stopProbeTimer();
      probeTimer = setInterval(function () {
        var s = ((Date.now() - probeT0) / 1000).toFixed(1);
        box.innerHTML = '<span class="lbl">探测中 ' + s + 's…（只读响应头，不下载文件）</span>';
        if (Date.now() - probeT0 > 12000) {
          stopProbeTimer();
          box.innerHTML = '<span class="bad">探测超时。这类大文件服务端响应头可能要好几秒，'
            + '可以稍后重试，或直接把链接粘到「下载」里。</span>';
        }
      }, 100);
      if (window.Android) Android.probeUrl(u, P.reqId);
    });

    var pu = $("pay-parse-url");
    if (pu) pu.addEventListener("click", function () {
      var u = ($("pay-url") && $("pay-url").value || "").trim();
      if (!/^https?:\/\//i.test(u)) { alert("先填 http(s) 直链"); return; }
      P.uri = u; P.local = u;
      $("pay-src-label").textContent = u;
      $("pay-result").style.display = "none";
      $("pay-info").style.display = "";
      $("pay-info").innerHTML = '<div class="note">读取远程目录中…（按需分块，不整包下载）</div>';
      P.reqId = newReq();
      if (window.Android) Android.payloadList(u, P.reqId);
    });
    if (pk) pk.addEventListener("click", function () { if (window.Android) Android.payloadPick(); });
    if (ps) ps.addEventListener("click", function () {
      if (!P.uri) return;
      $("pay-result").style.display = "none";
      $("pay-info").style.display = "";
      $("pay-info").innerHTML = '<div class="note">解析中…</div>';
      P.reqId = newReq();
      if (window.Android) Android.payloadList(P.uri, P.reqId);
    });
    if (st) st.addEventListener("click", function () {
      if (!P.local) return;
      var names = [];
      for (var k in P.picked) if (P.picked[k]) names.push(k);
      if (!names.length) { alert("至少选一个分区"); return; }
      var total = 0;
      for (var i = 0; i < P.parts.length; i++) if (P.picked[P.parts[i].name]) total += P.parts[i].size;
      if (!confirm("将提取 " + names.length + " 个分区，约 " + human(total) + "\n\n只读操作，不会修改手机分区。继续？")) return;
      var base = "/storage/emulated/0/Download/ModRepo/payload/" + Date.now();
      P.outDir = base;
      P.reqId = newReq();
      if (window.Android) Android.payloadExtract(P.local, names.join(","), base, P.conc, P.reqId);
    });
    if (cc) cc.addEventListener("click", function () { if (window.Android) Android.payloadCancel(); });

    var sel = $("pay-selall"), non = $("pay-selnone");
    if (sel) sel.addEventListener("click", function () {
      P.picked = {};
      for (var i = 0; i < P.parts.length; i++) if (P.parts[i].supported && !P.parts[i].needsOld) P.picked[P.parts[i].name] = 1;
      renderParts();
    });
    if (non) non.addEventListener("click", function () { P.picked = {}; renderParts(); });

    var mi = $("pay-conc-minus"), pl = $("pay-conc-plus");
    if (mi) mi.addEventListener("click", function () { P.conc = Math.max(1, P.conc - 1); $("pay-conc-label").textContent = P.conc; });
    if (pl) pl.addEventListener("click", function () { P.conc = Math.min(8, P.conc + 1); $("pay-conc-label").textContent = P.conc; });
  });
})();

/* ---- Fastboot / Factory 镜像提取 ---- */
(function () {
  var F = { uri: "", path: "", items: [], picked: {}, reqId: "" };
  function $(id) { return document.getElementById(id); }
  // 注意：外层 IIFE 的 human 在这里不可见，必须自带一份
  function human(b) {
    if (!b || b < 0) return "—";
    if (b < 1024) return b + " B";
    var k = b / 1024;
    if (k < 1024) return k.toFixed(1) + " KB";
    var m = k / 1024;
    if (m < 1024) return m.toFixed(1) + " MB";
    return (m / 1024).toFixed(2) + " GB";
  }
  function newReq() { return "f" + Date.now() + Math.random().toString(36).slice(2, 6); }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"]/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]; }); }

  function render() {
    var box = $("fw-list");
    if (!box) return;
    if (!F.items.length) { box.innerHTML = '<div class="note">没有可提取的条目</div>'; box.style.display = ""; return; }
    var h = "";
    for (var i = 0; i < F.items.length; i++) {
      var it = F.items[i];
      var on = !!F.picked[it.path];
      var tag = it.image ? ' <span class="tag">镜像</span>' : "";
      h += '<label class="row chk"><input type="checkbox" data-fw="' + esc(it.path) + '"' + (on ? " checked" : "") + '>' +
        '<span class="grow"><b>' + esc(it.path) + '</b><small>' + (it.size > 0 ? human(it.size) : "大小未知") + tag + '</small></span></label>';
    }
    box.innerHTML = h;
    box.style.display = "";
    var cbs = box.querySelectorAll("input[data-fw]");
    for (var j = 0; j < cbs.length; j++) {
      cbs[j].addEventListener("change", function () {
        var p = this.getAttribute("data-fw");
        if (this.checked) F.picked[p] = 1; else delete F.picked[p];
      });
    }
    $("fw-actions").style.display = "";
  }

  window.onFwPicked = function (d) {
    try {
      var o = JSON.parse(d);
      F.uri = o.uri || "";
      $("fw-src-label").textContent = F.uri;
      F.path = "";
      F.items = []; F.picked = {};
      $("fw-list").style.display = "none";
      $("fw-actions").style.display = "none";
      $("fw-result").innerHTML = '<span class="lbl">读取中…</span>';
      // 本地 URI 需要先复制到 cache，复用 payload 的 localize：通过 payloadList 不合适，
      // 这里交给原生 fwList 处理 content:// 时需要本地路径，所以先让用户走 OTA 本地化
      if (window.Android) Android.fwList(F.uri, newReq());
    } catch (e) { }
  };

  window.onFwList = function (d) {
    try {
      var o = JSON.parse(d);
      if (!o.ok) { $("fw-result").innerHTML = '<span class="bad">' + esc(o.error || "读取失败") + '</span>'; return; }
      F.items = o.items || [];
      F.path = o.local || "";
      F.picked = {};
      for (var i = 0; i < F.items.length; i++) if (F.items[i].image) F.picked[F.items[i].path] = 1;
      $("fw-result").innerHTML = '共 ' + F.items.length + ' 个条目，已默认勾选镜像';
      render();
    } catch (e) { }
  };

  window.onFwDone = function (d) {
    try {
      var o = JSON.parse(d);
      var box = $("fw-result");
      if (!o.ok) { box.innerHTML = '<span class="bad">' + esc(o.error || "提取失败") + '</span>'; return; }
      var rs = o.results || [];
      var okN = 0, h = "";
      for (var i = 0; i < rs.length; i++) {
        var r = rs[i];
        if (r.error) h += '<div class="note bad">' + esc(r.path) + '：' + esc(r.error) + '</div>';
        else { okN++; h += '<div class="note good">' + esc(r.path) + ' → ' + human(r.bytes) + '</div>'; }
      }
      box.innerHTML = '<b>完成 ' + okN + '/' + rs.length + '</b><br>' + h;
    } catch (e) { }
  };

  document.addEventListener("DOMContentLoaded", function () {
    var pk = $("fw-pick");
    if (pk) pk.addEventListener("click", function () { if (window.Android) Android.fwPick(); });
    var ex = $("fw-extract");
    if (ex) ex.addEventListener("click", function () {
      var names = [];
      for (var k in F.picked) if (F.picked[k]) names.push(k);
      if (!names.length) { alert("至少选一个条目"); return; }
      var base = "/storage/emulated/0/Download/ModRepo/firmware/" + Date.now();
      F.reqId = newReq();
      $("fw-result").innerHTML = '<span class="lbl">提取中…</span>';
      if (!F.path) { alert("请先重新选择固件包"); return; }
      if (window.Android) Android.fwExtract(F.path, names.join(","), base, F.reqId);
    });
  });
})();
