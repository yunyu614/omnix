#!/usr/bin/env bash
# Omnix 构建脚本
# 依赖：JDK 8+（javac）、Android SDK 的 aapt / d8 / apksigner / zipalign
# 可用环境变量覆盖：ANDROID_JAR、D8_JAR、KEYSTORE、KS_PASS、KEY_ALIAS
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR=${ANDROID_JAR:-tools/android.jar}
D8_JAR=${D8_JAR:-tools/r8.jar}
KEYSTORE=${KEYSTORE:-keystore/release.jks}
KS_PASS=${KS_PASS:-omnix123}
KEY_ALIAS=${KEY_ALIAS:-omnix}
OUT=out/Omnix.apk

[ -f "$ANDROID_JAR" ] || { echo "缺少 $ANDROID_JAR（Android SDK 的 android.jar）"; exit 1; }

rm -rf build && mkdir -p build/classes build/dex out keystore

echo "[1/5] javac"
find app/src -name '*.java' > build/sources.txt
javac -source 8 -target 8 -nowarn -encoding UTF-8 \
  -classpath "$ANDROID_JAR" -d build/classes @build/sources.txt

echo "[2/5] d8"
if [ -f "$D8_JAR" ]; then
  # 关闭 desugaring 后 D8 不需要 android.jar 作为 --lib（新版 R8 也不接受高版本 class）
  java -cp "$D8_JAR" com.android.tools.r8.D8 --min-api 21 --no-desugaring --release \
    --output build/dex $(find build/classes -name '*.class')
else
  d8 --min-api 21 --no-desugaring --release --output build/dex $(find build/classes -name '*.class')
fi

echo "[3/5] aapt 打包资源"
aapt package -f -M app/AndroidManifest.xml -S app/res -A app/assets \
  -I "$ANDROID_JAR" -F build/unsigned.apk

echo "[4/5] 写入 classes.dex + 原生库 + 对齐"
(cd build/dex && aapt add ../unsigned.apk classes.dex >/dev/null)
# payload-dumper 作为 native lib 打包，安装时解压到 nativeLibraryDir 才可执行
# （app 数据目录在 Android 10+ 的 SELinux 下禁止 exec）
if [ -d app/lib ]; then
  (cd app && zip -qr ../build/unsigned.apk lib)
  echo "  已加入 lib/arm64-v8a/libpayload_dumper.so"
fi
zipalign -f -p 4 build/unsigned.apk build/aligned.apk

echo "[5/5] 签名"
if [ ! -f "$KEYSTORE" ]; then
  echo "  生成签名密钥：$KEYSTORE"
  keytool -genkeypair -keystore "$KEYSTORE" -alias "$KEY_ALIAS" \
    -storepass "$KS_PASS" -keypass "$KS_PASS" -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Omnix, OU=Dev, O=Omnix, C=CN" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "$OUT" build/aligned.apk

ls -l "$OUT"
echo "构建完成：$OUT"
