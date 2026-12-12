/* Omnix 启动流程 */
"use strict";

window.onerror = function (m, s, l) {
  if (A.log) A.log("JSERR " + m + " @" + l);
};

(function boot() {
  loadCfg();

  try { if (A.systemDark) S.sysDark = A.systemDark() === "1"; } catch (e) {}

  applyTheme();
  renderThemes();
  renderSubs();
  renderTools();

  const verEl = $("ab-ver");
  if (verEl) verEl.textContent = A.version ? A.version() : "—";

  refreshLocal();
  renderDl();
  // 上次未完成的任务（App 被杀 / 重启）从原生侧拉回来，标成已暂停
  if (typeof syncDownloadTasks === "function") syncDownloadTasks();
  updateDepth();

  // 首页环境快照（原生异步推 env 事件）
  if (A.env) A.env();
  else fillEnv({ root: false });

  // 适配策略（设置页与设备详情共用）
  renderAdapt(false);

  // 已安装模块计数 + 版本表（用于模块页更新检测）
  if (A.modules) A.modules();
  if (A.installedVersions) A.installedVersions();

  // 等原生桥就绪后做一次事件契约自检
  setTimeout(contractCheck, 1200);

  // 首次进入的免责提示
  if (A.cfgGet && A.cfgGet("agreed", "") !== "1") {
    $("welcome").classList.remove("hidden");
  }
  $("welcome-ok").onclick = () => {
    if (A.cfgSet) A.cfgSet("agreed", "1");
    $("welcome").classList.add("hidden");
  };

  if (S.probe) {
    setTimeout(() => {
      if (A.detail) A.detail();
      if (A.parts) A.parts();
      if (A.apps) A.apps();
    }, 1500);
  }
})();
