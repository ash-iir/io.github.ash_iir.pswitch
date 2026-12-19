#!/bin/bash
# Linux (aarch64/x86_64) build without Gradle. TOOLS dir must hold:
# aapt2, zipalign, android-4.1.1.4.jar, api-102.jar, r8.jar, uber.jar, pswitch.jks
set -e
ROOT=$(cd "$(dirname "$0")" && pwd); MOD=$ROOT/module; OUT=$ROOT/out
T=${TOOLS:?set TOOLS}; JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java; JAVAC=${JAVA_HOME:+$JAVA_HOME/bin/}javac
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/obj" "$OUT/dex" "$OUT/apk"
$T/aapt2 compile --dir "$MOD/res" -o "$OUT/res.zip"
$T/aapt2 link -o "$OUT/apk/base.apk" -I "$T/android-4.1.1.4.jar" --manifest "$MOD/AndroidManifest.xml" \
  -R "$OUT/res.zip" --auto-add-overlay --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 37
$JAVAC -source 8 -target 8 -encoding UTF-8 -nowarn -cp "$T/api-102.jar:$T/android-4.1.1.4.jar" -d "$OUT/obj" $(find "$MOD/src" "$OUT/gen" -name '*.java')
$JAVA -cp "$T/r8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$T/android-4.1.1.4.jar" --output "$OUT/dex" $(find "$OUT/obj" -name '*.class')
python3 - "$OUT" "$MOD" <<'PY'
import sys, zipfile, os
out, mod = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(os.path.join(out,'apk','base.apk')) as zin, zipfile.ZipFile(os.path.join(out,'unsigned.apk'),'w') as zout:
    for it in zin.infolist(): zout.writestr(it, zin.read(it.filename))
    zout.write(os.path.join(out,'dex','classes.dex'),'classes.dex', compress_type=zipfile.ZIP_DEFLATED)
    meta=os.path.join(mod,'meta-inf','META-INF','xposed')
    for n in ('java_init.list','module.prop','scope.list'): zout.write(os.path.join(meta,n),'META-INF/xposed/'+n)
PY
$T/zipalign -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
$JAVA -jar "$T/uber.jar" -a "$OUT/aligned.apk" --ks "$T/pswitch.jks" --ksAlias pswitch --ksPass android --ksKeyPass android -o "$OUT/signed" --skipZipAlign >/dev/null
cp "$OUT"/signed/*.apk "$ROOT/PSwitch.apk"; ls -l "$ROOT/PSwitch.apk"; echo BUILD OK
