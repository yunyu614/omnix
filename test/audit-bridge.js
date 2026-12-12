/* 检查前端调用的 A.xxx() 是否都有对应的 @JavascriptInterface 方法 */
const fs = require("fs");
const path = require("path");

const dir = "app/assets/www/js";
const js = fs.readdirSync(dir).filter(f => f.endsWith(".js"))
  .map(f => fs.readFileSync(path.join(dir, f), "utf8")).join("\n");

const bridge = fs.readFileSync("app/src/com/dsh/modrepo/Bridge.java", "utf8");

// 前端调用
const calls = [...new Set([...js.matchAll(/\bA\.([a-zA-Z_$][\w$]*)\s*(?:\(|=)/g)].map(m => m[1]))];

// 原生方法名
const natives = new Set(
  [...bridge.matchAll(/@JavascriptInterface\s+public\s+[\w<>\[\].]+\s+([a-zA-Z_$][\w$]*)\s*\(/g)].map(m => m[1])
);

// JS 侧本地对象属性（不是 Bridge），例如 A = {} 时定义的
const localA = [...new Set([...js.matchAll(/\bA\.([a-zA-Z_$][\w$]*)\s*=/g)].map(m => m[1]))];

const missing = calls.filter(n => !natives.has(n) && !localA.includes(n));
console.log(`前端调用 Bridge 方法 ${calls.length} 个，原生提供 ${natives.size} 个`);
if (missing.length) {
  console.log("  前端调用了但原生没有：" + missing.join(", "));
} else {
  console.log("  PASS  全部有原生实现");
}

// 反向：原生暴露但前端从没用过
const unused = [...natives].filter(n => !calls.includes(n));
if (unused.length) {
  console.log("\n  提示  原生暴露但前端未使用（" + unused.length + "）: " + unused.slice(0, 12).join(", "));
}

process.exit(missing.length === 0 ? 0 : 1);
