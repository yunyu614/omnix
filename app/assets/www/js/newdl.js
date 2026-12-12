/* 链接下载：粘贴直链 + 选线程，交给统一下载任务中心 */
(function () {
  var D = { threads: 8, busy: false };
  function $(id) { return document.getElementById(id); }

  function guessName(url) {
    try {
      var u = new URL(url);
      var p = decodeURIComponent(u.pathname.split("/").pop() || "");
      if (p && p.indexOf(".") > 0) return p;
    } catch (e) { }
    return "download-" + Date.now() + ".bin";
  }

  document.addEventListener("DOMContentLoaded", function () {
    var seg = $("nd-threads");
    var lbl = $("nd-threads-label");
    if (seg) {
      var saved = 8;
      try { saved = parseInt(A.cfgGet ? A.cfgGet("dlthreads", "8") : "8", 10) || 8; } catch (e) { }
      D.threads = saved;
      if (lbl) lbl.textContent = String(saved);
      seg.querySelectorAll("button").forEach(function (b) {
        b.classList.toggle("on", +b.dataset.v === saved);
        b.onclick = function () {
          seg.querySelectorAll("button").forEach(function (x) { x.classList.remove("on"); });
          b.classList.add("on");
          D.threads = +b.dataset.v;
          if (lbl) lbl.textContent = String(D.threads);
          if (A.downloadThreads) A.downloadThreads(D.threads);
        };
      });
    }

    var btn = $("nd-start");
    if (btn) btn.onclick = function () {
      if (D.busy) { toast("上一个任务还在提交中"); return; }
      var url = ($("nd-url") && $("nd-url").value || "").trim();
      if (!url) { toast("先填下载链接"); return; }
      if (!/^https?:\/\//i.test(url)) { toast("只支持 http(s) 直链"); return; }
      var name = ($("nd-name") && $("nd-name").value || "").trim();
      if (!name) name = guessName(url);
      if (!A.fetchFile) { toast("原生桥不可用"); return; }

      D.busy = true;
      try {
        var taskId = A.fetchFile("nd" + Date.now(), url, name);
        if (!taskId) { toast("提交失败"); D.busy = false; return; }
        if (A.downloadThreads) A.downloadThreads(D.threads);
        if (A.cfgSet) A.cfgSet("dlthreads", String(D.threads));
        $("nd-result").innerHTML = '<span class="good">已加入下载：' + esc(name) + '（' + D.threads + ' 线程）</span>';
        toast("已加入下载中心");
        if ($("nd-url")) $("nd-url").value = "";
        if ($("nd-name")) $("nd-name").value = "";
      } catch (e) {
        toast("提交失败：" + (e && e.message ? e.message : ""));
      }
      D.busy = false;
    };
  });
})();
