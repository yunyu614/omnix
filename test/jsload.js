/* 用最小 DOM 桩加载所有前端 JS，捕获加载期与立即执行期的错误 */
const fs = require("fs");
const vm = require("vm");
const path = require("path");

const dir = "app/assets/www/js";
// 按 index.html 的真实加载顺序，而不是文件名字母序
const html = fs.readFileSync("app/assets/www/index.html", "utf8");
const files = [];
const re = /<script src="js\/([^"]+)\.js"><\/script>/g;
let m;
while ((m = re.exec(html)) !== null) files.push(m[1] + ".js");
if (files.length === 0) {
  console.error("没有从 index.html 解析到任何脚本");
  process.exit(1);
}

function el() {
  const e = {
    style: {}, classList: { add() {}, remove() {}, toggle() {}, contains() { return false; } },
    dataset: {}, children: [], textContent: "", innerHTML: "", value: "",
    addEventListener() {}, removeEventListener() {}, appendChild() {},
    querySelectorAll() { return []; }, querySelector() { return null; },
    getAttribute() { return null; }, setAttribute() {}, focus() {}, click() {},
    getBoundingClientRect() { return { top: 0, left: 0, width: 0, height: 0 }; }
  };
  return e;
}

const doc = {
  getElementById() { return el(); },
  querySelector() { return el(); },
  querySelectorAll() { return []; },
  addEventListener() {},
  createElement() { return el(); },
  body: el(), documentElement: el()
};

const sandbox = {
  console, setTimeout, clearTimeout, setInterval, clearInterval,
  document: doc,
  window: {},
  navigator: { userAgent: "test" },
  location: { href: "" },
  localStorage: { getItem() { return null; }, setItem() {}, removeItem() {} },
  requestAnimationFrame(fn) { return 0; },
  alert() {}, confirm() { return true; },
  URL, JSON, Math, Date, parseInt, parseFloat, isNaN, encodeURIComponent, decodeURIComponent,
  Android: null
};
sandbox.window = sandbox;
sandbox.globalThis = sandbox;

let fail = 0;
for (const f of files) {
  const code = fs.readFileSync(path.join(dir, f), "utf8");
  try {
    vm.runInNewContext(code, sandbox, { filename: f, timeout: 3000 });
    console.log("  PASS  " + f);
  } catch (e) {
    console.log("  FAIL  " + f + " → " + e.message);
    fail++;
  }
}
console.log(fail === 0 ? "\n全部加载通过" : "\n失败 " + fail + " 个");
process.exit(fail === 0 ? 0 : 1);
