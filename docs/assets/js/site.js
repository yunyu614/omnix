/* Omnix 官网交互：主题、灯箱、滚动高亮、进入动画 */
(function () {
  "use strict";

  var root = document.documentElement;

  /* ---------------- 主题 ---------------- */
  var KEY = "omnix.site.theme";

  function prefersDark() {
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
  }

  function apply(mode) {
    root.setAttribute("data-theme", mode);
    var meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute("content", mode === "dark" ? "#05161c" : "#0c6e8c");
  }

  var saved = null;
  try { saved = localStorage.getItem(KEY); } catch (e) {}
  apply(saved || (prefersDark() ? "dark" : "light"));

  var btn = document.getElementById("themeBtn");
  if (btn) {
    btn.textContent = root.getAttribute("data-theme") === "dark" ? "☀" : "◐";
    btn.addEventListener("click", function () {
      var next = root.getAttribute("data-theme") === "dark" ? "light" : "dark";
      apply(next);
      btn.textContent = next === "dark" ? "☀" : "◐";
      try { localStorage.setItem(KEY, next); } catch (e) {}
    });
  }

  /* ---------------- 灯箱 ---------------- */
  var lb = document.getElementById("lightbox");
  var lbImg = document.getElementById("lbImg");
  var lbClose = document.getElementById("lbClose");

  function closeLb() {
    if (!lb) return;
    lb.classList.remove("on");
    document.body.style.overflow = "";
  }

  document.querySelectorAll(".shot img").forEach(function (img) {
    img.addEventListener("click", function () {
      if (!lb || !lbImg) return;
      lbImg.src = img.src;
      lbImg.alt = img.alt || "界面大图";
      lb.classList.add("on");
      document.body.style.overflow = "hidden";
    });
  });

  if (lbClose) lbClose.addEventListener("click", closeLb);
  if (lb) lb.addEventListener("click", function (e) { if (e.target === lb) closeLb(); });
  document.addEventListener("keydown", function (e) {
    if (e.key === "Escape") closeLb();
  });

  /* ---------------- 导航高亮 ---------------- */
  var links = Array.prototype.slice.call(document.querySelectorAll("#navLinks a"));
  var sections = links
    .map(function (a) { return document.querySelector(a.getAttribute("href")); })
    .filter(Boolean);

  if ("IntersectionObserver" in window && sections.length) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (!en.isIntersecting) return;
        var id = "#" + en.target.id;
        links.forEach(function (a) {
          a.classList.toggle("active", a.getAttribute("href") === id);
        });
      });
    }, { rootMargin: "-45% 0px -50% 0px", threshold: 0 });
    sections.forEach(function (s) { io.observe(s); });
  }

  /* ---------------- 卡片进入动画 ---------------- */
  if ("IntersectionObserver" in window && !window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    var reveal = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (!en.isIntersecting) return;
        en.target.style.opacity = "1";
        en.target.style.transform = "none";
        reveal.unobserve(en.target);
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.06 });

    document.querySelectorAll(".card, .adv-item, .shot, .step-item, .tl-item").forEach(function (el, i) {
      el.style.opacity = "0";
      el.style.transform = "translateY(14px)";
      el.style.transition = "opacity .5s ease " + (i % 4) * 60 + "ms, transform .5s ease " + (i % 4) * 60 + "ms";
      reveal.observe(el);
    });
  }

  /* ---------------- 外链统一新窗口 ---------------- */
  document.querySelectorAll('a[href^="http"]').forEach(function (a) {
    if (a.hostname && a.hostname !== location.hostname) {
      a.setAttribute("target", "_blank");
      a.setAttribute("rel", "noopener noreferrer");
    }
  });
})();
