/* Omnix product site interactions */
(function(){
  "use strict";
  var root=document.documentElement;
  var key="omnix.site.theme";
  function applyTheme(mode){
    root.setAttribute("data-theme",mode);
    var meta=document.querySelector('meta[name="theme-color"]');
    if(meta)meta.setAttribute("content",mode==="dark"?"#0d1420":"#f7f9fc");
    var button=document.getElementById("themeBtn");
    if(button){button.textContent=mode==="dark"?"☀":"◐";button.setAttribute("aria-label",mode==="dark"?"切换到浅色主题":"切换到深色主题");}
  }
  var saved=null;
  try{saved=localStorage.getItem(key);}catch(e){}
  var prefersDark=window.matchMedia&&window.matchMedia("(prefers-color-scheme: dark)").matches;
  applyTheme(saved||(prefersDark?"dark":"light"));
  var themeBtn=document.getElementById("themeBtn");
  if(themeBtn)themeBtn.addEventListener("click",function(){
    var next=root.getAttribute("data-theme")==="dark"?"light":"dark";
    applyTheme(next);
    try{localStorage.setItem(key,next);}catch(e){}
  });

  var lightbox=document.getElementById("lightbox");
  var lightboxImage=document.getElementById("lbImg");
  function closeLightbox(){
    if(!lightbox)return;
    lightbox.classList.remove("open");
    lightbox.setAttribute("aria-hidden","true");
    document.body.style.overflow="";
  }
  document.querySelectorAll(".screenshot img").forEach(function(img){
    img.addEventListener("click",function(){
      if(!lightbox||!lightboxImage)return;
      lightboxImage.src=img.src;
      lightboxImage.alt=img.alt||"Omnix 界面预览";
      lightbox.classList.add("open");
      lightbox.setAttribute("aria-hidden","false");
      document.body.style.overflow="hidden";
    });
  });
  var closeButton=document.getElementById("lbClose");
  if(closeButton)closeButton.addEventListener("click",closeLightbox);
  if(lightbox)lightbox.addEventListener("click",function(event){if(event.target===lightbox)closeLightbox();});
  document.addEventListener("keydown",function(event){if(event.key==="Escape")closeLightbox();});

  document.querySelectorAll('a[href^="http"]').forEach(function(link){
    try{if(new URL(link.href,location.href).origin!==location.origin){link.target="_blank";link.rel="noopener noreferrer";}}catch(e){}
  });
})();