#!/usr/bin/env bash
# Omnix 静态检查 + 产物校验
# 用法： bash test/check.sh [apk路径]
set -uo pipefail
cd "$(dirname "$0")/.."
APK=${1:-out/Omnix.apk}
FAIL=0
pass() { echo "  PASS  $1"; }
fail() { echo "  FAIL  $1"; FAIL=$((FAIL+1)); }

echo "[1] JS 语法"
for f in app/assets/www/js/*.js; do
  if node --check "$f" 2>/dev/null; then pass "$f"; else fail "$f"; fi
done

echo "[1b] JS 运行时加载（按 index.html 顺序 + DOM 桩）"
if node test/jsload.js > build-logs/jsload.log 2>&1; then
  pass "10 个脚本加载无异常"
else
  fail "JS 加载异常（见 build-logs/jsload.log）"
fi

echo "[1c] 渲染冒烟（假数据驱动关键渲染函数）"
if node test/smoke.js > build-logs/smoke.log 2>&1; then
  pass "fillEnv / perms / health / mods / dl / tools"
else
  fail "渲染冒烟（见 build-logs/smoke.log）"
fi

echo "[2] 禁止 Java lambda / 方法引用（no-desugaring）"
LAM=$(grep -rn --include="*.java" -E '(\([^)]*\)|[A-Za-z_][A-Za-z0-9_]*)\s*->|::' app/src 2>/dev/null | grep -v '^\s*//' | wc -l)
[ "$LAM" -eq 0 ] && pass "无 lambda/方法引用" || fail "发现 $LAM 处 lambda/方法引用"

echo "[3] 危险默认动作"
AUTO=$(grep -rn "else askInstall" app/assets/www/js 2>/dev/null | wc -l)
[ "$AUTO" -eq 0 ] && pass "下载完成不自动安装" || fail "仍有 $AUTO 处自动安装"

# 只检查 onDl（下载完成事件处理）里是否直接刷入，合法入口 askInstall/flashZip 不在此范围
AUTOFLASH=$(awk '/^function onDl\(/,/^}/' app/assets/www/js/tools.js 2>/dev/null | grep -c "installZip\|installApk")
[ "$AUTOFLASH" -eq 0 ] && pass "onDl 无隐式安装/刷入" || fail "onDl 内仍有 $AUTOFLASH 处安装调用"

echo "[4] Shell 语法"
for f in build.sh test/*.sh; do
  [ -f "$f" ] || continue
  if bash -n "$f" 2>/dev/null; then pass "$f"; else fail "$f"; fi
done

echo "[5] 下载产物类型矩阵"
mkdir -p build/test
if javac -source 8 -target 8 -nowarn -d build/test -cp build/classes test/ArtifactMatrix.java 2>/dev/null \
   && java -cp build/classes:build/test ArtifactMatrix > build-logs/artifact-matrix.log 2>&1; then
  pass "类型矩阵 8 项"
else
  fail "类型矩阵（见 build-logs/artifact-matrix.log）"
fi

echo "[6] 链接探测类型矩阵"
if javac -source 8 -target 8 -nowarn -d build/test -cp build/classes test/ProbeMatrix.java 2>/dev/null \
   && java -cp build/classes:build/test ProbeMatrix > build-logs/probe-matrix.log 2>&1; then
  pass "探测分类 10 项"
else
  fail "探测分类（见 build-logs/probe-matrix.log）"
fi

echo "[7] 固件包解包矩阵"
if javac -source 8 -target 8 -nowarn -d build/test -cp build/classes test/FirmwareMatrix.java 2>/dev/null \
   && java -cp build/classes:build/test FirmwareMatrix > build-logs/firmware-matrix.log 2>&1; then
  pass "解包矩阵 9 项"
else
  fail "解包矩阵（见 build-logs/firmware-matrix.log）"
fi

echo "[7b] 工具入口与子页面审计"
if node test/audit-tools.js > build-logs/audit-tools.log 2>&1; then
  pass "14 个入口 + 18 个子页"
else
  fail "入口审计（见 build-logs/audit-tools.log）"
fi

echo "[7c] 按钮绑定 / 幽灵引用审计"
if node test/audit-buttons.js > build-logs/audit-buttons.log 2>&1; then
  pass "按钮全部绑定，无幽灵引用"
else
  fail "按钮审计（见 build-logs/audit-buttons.log）"
fi

echo "[7d] Bridge 接口审计"
if node test/audit-bridge.js > build-logs/audit-bridge.log 2>&1; then
  pass "前端 70 个调用都有原生实现"
else
  fail "Bridge 审计（见 build-logs/audit-bridge.log）"
fi

echo "[8] APK 结构"
if [ -f "$APK" ]; then
  apksigner verify "$APK" >/dev/null 2>&1 && pass "签名校验" || fail "签名校验"
  unzip -t "$APK" >/dev/null 2>&1 && pass "ZIP 完整性" || fail "ZIP 完整性"
  LIST=$(unzip -l "$APK")
  echo "$LIST" | grep -q "classes.dex" && pass "classes.dex 存在" || fail "classes.dex 缺失"
  echo "$LIST" | grep -q "AndroidManifest.xml" && pass "Manifest 存在" || fail "Manifest 缺失"
  if echo "$LIST" | grep -q "lib/arm64-v8a/libpayload_dumper.so"; then
    pass "payload 引擎已打包"
  else
    echo "  WARN  payload 引擎未打包（lite 构建可忽略）"
  fi
  echo "  SHA-256: $(sha256sum "$APK" | cut -d' ' -f1)"
else
  fail "APK 不存在：$APK"
fi

echo
if [ "$FAIL" -eq 0 ]; then echo "全部通过"; exit 0; else echo "失败 $FAIL 项"; exit 1; fi
