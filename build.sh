#!/bin/bash
# Carbit 探测器 构建脚本（无 Gradle，直接用 build-tools 手工打包）
# 依赖: JDK (javac) + build-tools(aapt2/d8/zipalign/apksigner) + android.jar
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
JDK="${JDK_HOME:-/tmp/cpbuild/jdk-21.0.2.jdk/Contents/Home}"
export PATH="$JDK/bin:$PATH"
BT="${BUILD_TOOLS:-/tmp/bt/android-14}"
ANDROID_JAR="${ANDROID_JAR:-/tmp/cpbuild/android.jar}"
ZXING_JAR="${ZXING_JAR:-/tmp/cpbuild/zxing.jar}"
OUT="$ROOT/build"

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== 1/6 资源编译 =="
"$BT/aapt2" compile --dir "$ROOT/res" -o "$OUT/res/resources.zip"

echo "== 2/6 资源链接 =="
"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --auto-add-overlay \
  --custom-package io.carbit.plus \
  "$OUT/res/resources.zip"

echo "== 3/6 javac =="
find "$ROOT/src" -name '*.java' > "$OUT/sources.txt"
"$JDK/bin/javac" -encoding UTF-8 -source 8 -target 8 -nowarn \
  -bootclasspath "$ANDROID_JAR" -classpath "$ZXING_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== 4/6 dex =="
java -cp "${R8_JAR:-/tmp/cpbuild/r8.jar}" com.android.tools.r8.D8 --min-api 26 --lib "$ANDROID_JAR" --release \
  --output "$OUT/dex" $(find "$OUT/classes" -name '*.class') "$ZXING_JAR"

echo "== 5/6 合入 dex =="
cd "$OUT" && cp base.apk unsigned.apk
zip -q -j unsigned.apk dex/classes.dex

echo "== 6/6 对齐 + 签名 =="
"$BT/zipalign" -f -p 4 unsigned.apk aligned.apk
KS="$ROOT/keystore.jks"
if [ ! -f "$KS" ]; then
  "$JDK/bin/keytool" -genkeypair -keystore "$KS" -alias carbprobe \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass 000000 -keypass 000000 \
    -dname "CN=CarbitPlus, O=DIY, C=CN"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:000000 --key-pass pass:000000 \
  --ks-key-alias carbprobe --out "$ROOT/CarbitPlus.apk" aligned.apk

echo
echo "OK -> $ROOT/CarbitPlus.apk"
ls -lh "$ROOT/CarbitPlus.apk"
