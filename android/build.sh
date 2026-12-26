#!/bin/bash
set -euo pipefail
: "${ANDROID_HOME:?}" "${NDK_HOME:?}" "${JAVA_HOME:?}" "${KEYSTORE:?}" "${KEYPASS:?}"
bt=${BUILD_TOOLS:-$ANDROID_HOME/build-tools/35.0.0}
jar=${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}
export PATH="$JAVA_HOME/bin:$bt:$PATH"
mkdir -p build/{classes,generated,lib/arm64-v8a,dex}
cargo build --locked --release --lib --target aarch64-linux-android
tool=$NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin
"$tool/aarch64-linux-android33-clang" -shared -fPIC -O2 -Wl,-z,max-page-size=16384,-z,defs,--gc-sections,--exclude-libs,ALL,-soname,libgoftar.so -o build/lib/arm64-v8a/libgoftar.so bridge.c target/aarch64-linux-android/release/libgoftar.a -ldl -lm -llog
"$tool/llvm-strip" --strip-all build/lib/arm64-v8a/libgoftar.so
aapt2 compile --dir res -o build/res.zip
mkdir -p build/assets
cp assets/models.tsv build/assets/
aapt2 link -I "$jar" --manifest AndroidManifest.xml --java build/generated -A build/assets -o build/base.apk build/res.zip
javac -encoding UTF-8 --release 8 -classpath "$jar" -d build/classes java/*.java build/generated/ir/goftar/voice/R.java
(cd build/classes && "$JAVA_HOME/bin/jar" cf ../classes.jar .)
d8 --release --min-api 33 --lib "$jar" --output build/dex build/classes.jar
(cd build; cp dex/classes.dex .; zip -q base.apk classes.dex lib/arm64-v8a/libgoftar.so)
sign(){
 zipalign -f -P 16 4 build/base.apk build/aligned.apk
 apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYPASS --key-pass env:KEYPASS --out "../$1.apk" build/aligned.apk
 apksigner verify --verbose "../$1.apk"
}
sign Goftar-1.1
if [ -n "${BUNDLED_MODEL:-}" ];then
 cp "$BUNDLED_MODEL" build/assets/bilingual.bin
 (cd build;zip -0q base.apk assets/bilingual.bin)
 sign Goftar-1.1-FA-EN
 rm build/assets/bilingual.bin
fi
