/* 审计 tools.js 的 openTool 分支：每个入口是否有真实实现 */
const fs = require("fs");
const path = require("path");

const dir = "app/assets/www/js";
const all = fs.readdirSync(dir).filter(f => f.endsWith(".js"))
  .map(f => fs.readFileSync(path.join(dir, f), "utf8")).join("\n");

const src = fs.readFileSync(path.join(dir, "tools.js"), "utf8");

// 提取 openTool 函数体
const start = src.indexOf("function openTool(id)");
let depth = 0, end = start;
for (let i = src.indexOf("{", start); i < src.length; i++) {
  if (src[i] === "{") depth++;
  else if (src[i] === "}") { depth--; if (depth === 0) { end = i; break; } }
}
const body = src.slice(start, end + 1);

// 每个 id 分支
const ids = [...body.matchAll(/id === "([a-z-]+)"/g)].map(m => m[1]);
const uniq = [...new Set(ids)];

// TOOLS 数组里声明的 id
const toolIds = [...src.matchAll(/\{\s*id:\s*"([a-z-]+)"/g)].map(m => m[1]);

let fail = 0;
console.log("工具入口实现检查：");
for (const id of toolIds) {
  const hasBranch = uniq.includes(id);
  // 分支里是否调用了某个已定义的函数
  const seg = body.split(/if \(id === /).find(s => s.startsWith(`"${id}"`)) || "";
  // 只取"裸调用"：前面不是 . 也不是 A.（A.xxx 是 Bridge）
  const calls = [...seg.matchAll(/(^|[^.\w$])([a-zA-Z_$][\w$]*)\s*\(/g)]
    .map(m => m[2])
    .filter(n => !["if", "return", "function", "JSON", "Number", "String", "parseInt", "parseFloat",
                   "alert", "confirm", "setTimeout", "Promise", "Object", "Math", "Date", "Array"].includes(n));
  const missing = calls.filter(n => {
    const esc = n.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
    const re = new RegExp(`(function\\s+${esc}\\s*\\(|${esc}\\s*=\\s*(async\\s*)?function|const\\s+${esc}\\s*=|let\\s+${esc}\\s*=|var\\s+${esc}\\s*=)`);
    return !re.test(all);
  });
  const ok = hasBranch && missing.length === 0;
  console.log(`  ${ok ? "PASS" : "FAIL"}  ${id}` + (missing.length ? " → 未定义: " + missing.join(", ") : (hasBranch ? "" : " → 无分支")));
  if (!ok) fail++;
}

// 每个 openSub 的 id 必须有对应页面 section
const html = fs.readFileSync("app/assets/www/index.html", "utf8");
const subs = [...new Set([...all.matchAll(/openSub\("([a-z0-9-]+)"/g)].map(m => m[1]))];
const missingPage = subs.filter(id => !html.includes(`id="p-${id}"`));
console.log("\n子页面对应检查：");
console.log(missingPage.length === 0 ? "  PASS  " + subs.length + " 个子页都有 section"
  : "  FAIL  缺页面: " + missingPage.join(", "));
if (missingPage.length) fail += missingPage.length;

// 分支存在但没在 TOOLS 里（死代码，仅提示）
const extra = uniq.filter(i => !toolIds.includes(i));
if (extra.length) console.log("  提示  分支未在 TOOLS 暴露: " + extra.join(", "));

console.log(fail === 0 ? "\n全部入口有实现" : "\n" + fail + " 个入口有问题");
process.exit(fail === 0 ? 0 : 1);
