/* 在线 OTA 分区提取（只读，不刷写）
 *
 * 依赖 Bridge: payloadPick / payloadList / payloadExtract / payloadCancel / probeUrl / fwPick ...
 * 事件: otapicked / probe_done / pay_list / pay_progress / pay_state / pay_done
 *
 * 设计要点（对应交接单）：
 *   1. 分区列表完全由 payload manifest 返回，不硬编码任何分区名
 *   2. 每个分区独立进度、独立取消；并发数可配
 *   3. 只提取勾选的分区，绝不下载无关数据
 */
(function () {
  var P = {
    src: "",          // 远程 URL 或本地路径
    name: "",         // 显示用文件名
    parts: [],        // [{name, size}]
    picked: {},       // name -> true
    jobs: {},         // name -> {reqId, state, pct, error, file, bytes}
    conc: 4,
    running: false,
    outDir: "",
    remote: false
  };
  var CHECKSUM = {};   // name -> sha256（提取完成后算）

  function $(id) { return document.getElementById(id); }
  function esc(s) {
    return String(s == null ? "" : s).replace(/[&<>"]/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c];
    });
  }
  function human(b) {
    if (!b || b < 0) return "—";
    if (b < 1024) return b + " B";
    var k = b / 1024;
    if (k < 1024) return k.toFixed(1) + " KB";
    var m = k / 1024;
    if (m < 1024) return m.toFixed(1) + " MB";
    return (m / 1024).toFixed(2) + " GB";
  }
  function newReq() { return "p" + Date.now() + Math.random().toString(36).slice(2, 6); }
  function set(id, v) { var e = $(id); if (e) e.textContent = v == null ? "—" : v; }

  /* ---------------- 渲染 ---------------- */

  function pickedList() {
    return P.parts.filter(function (x) { return P.picked[x.name]; });
  }

  function renderSel() {
    var sel = pickedList();
    var bytes = sel.reduce(function (a, b) { return a + (b.size || 0); }, 0);
    set("pay-sel-count", sel.length + " / " + P.parts.length);
    set("pay-m-sel", sel.length + " 个");
    set("pay-m-dl", sel.length ? human(bytes) : "—");
  }

  function renderParts() {
    var box = $("pay-parts");
    if (!box) return;
    box.innerHTML = P.parts.map(function (p) {
      var job = P.jobs[p.name] || {};
      var on = !!P.picked[p.name];
      var st = job.state || "";
      var stTxt = st === "running" ? (job.pct > 0 ? job.pct + "%" : "提取中")
        : st === "done" ? "完成"
        : st === "failed" ? "失败"
        : st === "cancelled" ? "已取消"
        : on ? "待提取" : "";
      var cls = st === "done" ? "done" : (st === "failed" ? "fail" : "");
      return '<label class="ota-row' + (on ? " on" : "") + '">'
        + '<input type="checkbox" data-pay="' + esc(p.name) + '"' + (on ? " checked" : "") + '>'
        + '<span class="ota-name"><b>' + esc(p.name) + '</b><span>' + human(p.size) + '</span></span>'
        + '<span class="ota-st ' + cls + '">' + esc(stTxt) + '</span>'
        + '</label>'
        + (st === "running" ? '<div class="ota-bar"><i style="width:' + Math.max(0, Math.min(100, job.pct || 0)) + '%"></i></div>' : '');
    }).join("");
    box.querySelectorAll("input[data-pay]").forEach(function (cb) {
      cb.onchange = function () {
        var n = cb.getAttribute("data-pay");
        if (cb.checked) P.picked[n] = true; else delete P.picked[n];
        renderParts();
        renderSel();
      };
    });
    renderSel();
  }

  function showParts() {
    var c = $("pay-parts-card"), o = $("pay-out-card"), i = $("pay-info");
    if (c) c.style.display = "";
    if (o) o.style.display = "";
    if (i) i.style.display = "";
  }

  /* ---------------- 解析 ---------------- */

  function resetAll() {
    P.parts = []; P.picked = {}; P.jobs = {}; P.running = false;
    CHECKSUM = {};
    ["pay-info", "pay-parts-card", "pay-out-card", "pay-result"].forEach(function (id) {
      var e = $(id); if (e) e.style.display = "none";
    });
    var r = $("pay-result"); if (r) r.innerHTML = "";
  }

  function startParse(src, isRemote, label) {
    if (P.running) { toast("正在提取，先取消"); return; }
    resetAll();
    P.src = src; P.remote = !!isRemote;
    P.name = label || src;
    set("pay-src-label", P.name);
    var box = $("pay-probe-box");
    if (box) {
      box.style.display = "";
      box.innerHTML = '<span class="lbl">读取 Manifest 中…（只读元数据，不下载整包）</span>';
    }
    var reqId = newReq();
    P.reqId = reqId;
    if (!window.Android) { if (box) box.innerHTML = '<span class="bad">原生桥不可用</span>'; return; }
    Android.payloadList(src, reqId);
  }

  window.onPayList = function (d) {
    try {
      var o = JSON.parse(d);
      if (o.reqId && P.reqId && o.reqId !== P.reqId) return;
      var box = $("pay-probe-box");
      if (!o.ok) {
        if (box) box.innerHTML = '<span class="bad">' + esc(o.error || "解析失败") + '</span>';
        return;
      }
      // content:// 已被原生落地成 cache 路径，后续提取复用，避免重复复制
      if (o.local) P.src = o.local;
      P.parts = (o.partitions || []).map(function (p) {
        return { name: p.name || p.partition_name, size: Number(p.size) || 0 };
      }).filter(function (p) { return p.name; });

      if (box) {
        box.innerHTML = '<span class="good">解析成功：' + P.parts.length + ' 个分区</span>';
      }
      set("pay-type", o.device ? ("设备 " + o.device) : (P.name.indexOf("payload") >= 0 ? "payload.bin" : "OTA ZIP"));
      var total = P.parts.reduce(function (a, b) { return a + (b.size || 0); }, 0);
      set("pay-m-size", human(total));
      set("pay-m-count", P.parts.length + " 个");
      P.outDir = "/storage/emulated/0/Download/ModRepo/ota/" + (o.device || "ota") + "_" + Date.now();
      set("pay-out-label", P.outDir);
      showParts();
      renderParts();
    } catch (e) { }
  };

  /* ---------------- 提取 ---------------- */

  function queueExtract() {
    var sel = pickedList();
    if (!sel.length) { toast("至少选一个分区"); return; }
    P.running = true;
    P.jobs = {};
    sel.forEach(function (p) { P.jobs[p.name] = { state: "queued", pct: 0 }; });
    renderParts();
    var st = $("pay-start"); if (st) st.disabled = true;
    var cc = $("pay-cancel"); if (cc) cc.style.display = "";

    var queue = sel.slice();
    var active = 0;
    var doneCount = 0;
    var totalCount = sel.length;

    function pump() {
      while (active < P.conc && queue.length) {
        var item = queue.shift();
        active++;
        runOne(item, function () {
          active--;
          doneCount++;
          if (doneCount >= totalCount) finishAll();
          else pump();
        });
      }
    }

    function runOne(item, next) {
      var reqId = newReq();
      P.jobs[item.name].reqId = reqId;
      P.jobs[item.name].state = "running";
      P.jobs[item.name].pct = 0;
      renderParts();
      Android.payloadExtract(P.src, item.name, P.outDir, P.conc, reqId);
      // 完成回调由 onPayDone 按 reqId 分发
      PENDING[reqId] = function (ok, err, files) {
        var job = P.jobs[item.name];
        job.state = ok ? "done" : (err && err.indexOf("取消") >= 0 ? "cancelled" : "failed");
        job.pct = ok ? 100 : job.pct;
        job.error = err || "";
        if (ok && files && files.length) {
          job.file = files[0].path;
          job.bytes = files[0].size;
        }
        renderParts();
        next();
      };
    }

    function finishAll() {
      P.running = false;
      var st = $("pay-start"); if (st) st.disabled = false;
      var cc = $("pay-cancel"); if (cc) cc.style.display = "none";
      renderResult();
    }

    pump();
  }

  var PENDING = {};

  function renderResult() {
    var box = $("pay-result");
    if (!box) return;
    box.style.display = "";
    var okN = 0, failN = 0;
    var rows = P.parts.filter(function (p) { return P.jobs[p.name]; }).map(function (p) {
      var j = P.jobs[p.name];
      if (j.state === "done") {
        okN++;
        return '<div class="note good">✓ ' + esc(p.name) + '.img · ' + human(j.bytes)
          + (CHECKSUM[p.name] ? '<br><span class="lbl" style="word-break:break-all">SHA-256 ' + esc(CHECKSUM[p.name]) + '</span>' : '')
          + '</div>';
      }
      failN++;
      return '<div class="note bad">✗ ' + esc(p.name) + '：' + esc(j.error || j.state) + '</div>';
    });
    box.innerHTML = '<div class="row-head"><b>提取结果</b><span class="lbl">成功 ' + okN + ' · 失败 ' + failN + '</span></div>'
      + rows.join("")
      + (okN ? '<div class="note">输出目录：' + esc(P.outDir) + '</div>' : '');
  }

  /* ---------------- 事件 ---------------- */

  window.onPayProgress = function (d) {
    try {
      var s = String(d || "");
      var seg = s.split("|");
      var pct = parseInt(seg[1], 10);
      var reqId = seg[3];
      if (!reqId) return;
      for (var n in P.jobs) {
        if (P.jobs[n].reqId === reqId) {
          if (!isNaN(pct) && pct >= 0) P.jobs[n].pct = pct;
          P.jobs[n].state = "running";
          renderParts();
          break;
        }
      }
    } catch (e) { }
  };

  window.onPayDone = function (d) {
    try {
      var o = JSON.parse(d);
      var reqId = o.reqId || "";
      var cb = PENDING[reqId];
      if (cb) {
        delete PENDING[reqId];
        var files = [];
        try { files = JSON.parse(o.files || "[]"); } catch (e) { files = []; }
        if (o.ok) {
          files.forEach(function (f) {
            if (f && f.sha256) CHECKSUM[f.name.replace(/\.img$/, "")] = f.sha256;
          });
        }
        cb(o.ok, o.error || "", files);
      }
    } catch (e) { }
  };

  window.onPayState = function (d) {
    try {
      var o = JSON.parse(d);
      if (!o.reqId) return;
      for (var n in P.jobs) {
        if (P.jobs[n].reqId === o.reqId) {
          if (o.state === "failed") P.jobs[n].state = "failed";
          renderParts();
          break;
        }
      }
    } catch (e) { }
  };

  window.onOtaPicked = function (d) {
    // 本地文件：content:// 需要先落地，Bridge 已处理 localize
    try {
      var o = JSON.parse(d || "{}");
      var uri = o.uri || o.path || "";
      if (!uri) return;
      startParse(uri, false, o.name || "本地文件");
    } catch (e) { }
  };

  /* ---------------- 绑定 ---------------- */

  document.addEventListener("DOMContentLoaded", function () {
    var pu = $("pay-parse-url");
    if (pu) pu.onclick = function () {
      var u = ($("pay-url") && $("pay-url").value || "").trim();
      if (!/^https?:\/\//i.test(u)) { toast("先填 http(s) 直链"); return; }
      startParse(u, true, u.split("/").pop() || u);
    };

    var pk = $("pay-pick");
    if (pk) pk.onclick = function () { if (window.Android) Android.payloadPick(); };

    var sa = $("pay-selall");
    if (sa) sa.onclick = function () {
      P.parts.forEach(function (p) { P.picked[p.name] = true; });
      renderParts();
    };
    var sn = $("pay-selnone");
    if (sn) sn.onclick = function () { P.picked = {}; renderParts(); };

    var mi = $("pay-conc-minus");
    if (mi) mi.onclick = function () {
      P.conc = Math.max(1, P.conc - 1);
      set("pay-conc-label", P.conc);
    };
    var pl = $("pay-conc-plus");
    if (pl) pl.onclick = function () {
      P.conc = Math.min(8, P.conc + 1);
      set("pay-conc-label", P.conc);
    };

    var st = $("pay-start");
    if (st) st.onclick = function () {
      if (!P.src) { toast("先解析来源"); return; }
      queueExtract();
    };

    var cc = $("pay-cancel");
    if (cc) cc.onclick = function () {
      if (window.Android && Android.payloadCancel) Android.payloadCancel();
      toast("已请求取消");
    };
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
