/* 检查 index.html 里的按钮是否都有事件绑定（防止空按钮） */
const fs = require("fs");
const path = require("path");

const html = fs.readFileSync("app/assets/www/index.html", "utf8");
const dir = "app/assets/www/js";
const js = fs.readdirSync(dir).filter(f => f.endsWith(".js"))
  .map(f => fs.readFileSync(path.join(dir, f), "utf8")).join("\n");

// 所有带 id 的 button
const btns = [...html.matchAll(/<button[^>]*id="([a-zA-Z0-9_-]+)"/g)].map(m => m[1]);
const uniq = [...new Set(btns)];

// 不算按钮的：纯展示型（da-、seg- 等分段按钮由容器统一绑定）
const skipPrefix = ["seg-", "tab-", "chip-"];
const candidates = uniq.filter(id => !skipPrefix.some(p => id.startsWith(p)));

let fail = 0, checked = 0;
const missing = [];
for (const id of candidates) {
  checked++;
  // 被 JS 引用的任意形式：$("id") / getElementById("id") / querySelector("#id") / data-* 选择器
  const used = js.includes(`"${id}"`) || js.includes(`'${id}'`) || js.includes(`#${id}`);
  if (!used) missing.push(id);
}

console.log(`按钮绑定检查：共 ${checked} 个，未绑定 ${missing.length} 个`);
if (missing.length) {
  console.log("  未绑定：" + missing.join(", "));
  fail = missing.length;
} else {
  console.log("  PASS  全部按钮有 JS 引用");
}

// 反向：JS 里 querySelector 的 id 是否存在于 HTML
const idsInHtml = new Set([...html.matchAll(/id="([a-zA-Z0-9_-]+)"/g)].map(m => m[1]));
const referenced = [...new Set([...js.matchAll(/\$\("([a-zA-Z0-9_-]+)"\)/g)].map(m => m[1]))];
// 动态创建的元素：JS 里有 el.id = "xxx" 之类的赋值，不算幽灵
const ghost = referenced.filter(id => {
  if (idsInHtml.has(id)) return false;
  const dyn = new RegExp(`\\.id\\s*=\\s*["']${id}["']`);
  // 也会通过 innerHTML 字符串创建，例如 <button id="upd-list">
  const viaHtml = js.includes(`id="${id}"`) || js.includes(`id=\'${id}\'`);
  return !dyn.test(js) && !viaHtml;
});
console.log(`\nJS 引用的元素 ${referenced.length} 个，HTML 中不存在 ${ghost.length} 个`);
if (ghost.length) {
  console.log("  幽灵引用：" + ghost.slice(0, 20).join(", "));
} else {
  console.log("  PASS  无幽灵引用");
}

process.exit(fail === 0 && ghost.length === 0 ? 0 : 1);
