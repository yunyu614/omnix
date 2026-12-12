/* 渲染冒烟测试：用假数据跑关键渲染函数，捕获运行期异常 */
const fs = require("fs");
const vm = require("vm");
const path = require("path");

const dir = "app/assets/www/js";
const html = fs.readFileSync("app/assets/www/index.html", "utf8");
const files = [];
const re = /<script src="js\/([^"]+)\.js"><\/script>/g;
let m;
while ((m = re.exec(html)) !== null) files.push(m[1] + ".js");

const ELS = {};
function el(id) {
  if (ELS[id]) return ELS[id];
  const e = {
    id, style: {}, dataset: {}, children: [], value: "", textContent: "", innerHTML: "",
    classList: { add() {}, remove() {}, toggle() {}, contains() { return false; } },
    addEventListener() {}, removeEventListener() {},
    appendChild() {}, removeChild() {},
    querySelectorAll() { return []; }, querySelector() { return null; },
    getAttribute() { return null; }, setAttribute() {}, removeAttribute() {},
    focus() {}, blur() {}, click() {},
    getBoundingClientRect() { return { top: 0, left: 0, width: 100, height: 100 }; },
    offsetWidth: 100, scrollTop: 0, scrollHeight: 100
  };
  ELS[id] = e;
  return e;
}

const doc = {
  getElementById(id) { return el(id); },
  querySelector() { return el("q"); },
  querySelectorAll() { return []; },
  addEventListener() {}, removeEventListener() {},
  createElement() { return el("tmp" + Math.random()); },
  body: el("body"), documentElement: el("html"), hidden: false
};

function mkBridge() {
  return {
    version: () => "2.5.0",
    env: () => {},
    permStatus: () => JSON.stringify({ root: true, storage: true, allFiles: null, install: true, notify: false, battery: null, autostart: null, overlay: false }),
    rootInfo: () => JSON.stringify({ channel: "window", ok: true }),
    romInfo: () => JSON.stringify({ vendor: "HyperOS", freeze: "window" }),
    rootCaps: () => JSON.stringify({ manager: "KernelSU", version: "3.3.1", caps: { shell: true }, unsupported: [], evidence: [] }),
    modules: () => JSON.stringify([]),
    listMem: () => "[]",
    cfgGet: (k, d) => d,
    cfgSet: () => {},
    downloadList: () => JSON.stringify([]),
    rootReset: () => {},
    localList: () => JSON.stringify([]),
    adaptReport: () => JSON.stringify({})
  };
}

const sandbox = {
  console, setTimeout, clearTimeout, setInterval: () => 0, clearInterval: () => {},
  document: doc, window: {}, navigator: { userAgent: "smoke" }, location: { href: "" },
  localStorage: { getItem: () => null, setItem() {}, removeItem() {} },
  requestAnimationFrame: () => 0, alert() {}, confirm: () => true,
  URL, JSON, Math, Date, parseInt, parseFloat, isNaN, encodeURIComponent, decodeURIComponent,
  Android: null
};
sandbox.window = sandbox;
sandbox.globalThis = sandbox;
sandbox.A = mkBridge();
sandbox.Android = sandbox.A;

let fail = 0;
const check = (name, fn) => {
  try { fn(); console.log("  PASS  " + name); }
  catch (e) { console.log("  FAIL  " + name + " → " + e.message); fail++; }
};

// 加载
for (const f of files) {
  try { vm.runInNewContext(fs.readFileSync(path.join(dir, f), "utf8"), sandbox, { filename: f }); }
  catch (e) { console.log("  FAIL  加载 " + f + " → " + e.message); fail++; }
}

if (sandbox.A && sandbox.A !== sandbox.Android) sandbox.Android = sandbox.A;

check("fillEnv", () => sandbox.fillEnv({
  brand: "Xiaomi", model: "M098FE", device: "songyuan", android: "17", sdk: "37",
  abi: "arm64-v8a", kernel: "5.15.149", screen: "1280 × 2772", density: "480",
  ram: "16 + 6 GB", cpu: "SM8750", rom: "OS4.0.9.0", fp: "Redmi/songyuan/songyuan:17",
  root: true, selinux: "Enforcing", romName: "HyperOS",
  managers: [{ name: "KernelSU", ver: "3.3.1" }]
}));

check("renderPerms", () => sandbox.renderPerms && sandbox.renderPerms());
check("renderHealth", () => sandbox.renderHealth && sandbox.renderHealth());
check("renderMods", () => sandbox.renderMods && sandbox.renderMods());
check("renderDl", () => sandbox.renderDl && sandbox.renderDl());
check("buildTools", () => sandbox.renderToolGrid && sandbox.renderToolGrid());

console.log(fail === 0 ? "\n渲染冒烟全部通过" : "\n失败 " + fail + " 项");
process.exit(fail === 0 ? 0 : 1);
