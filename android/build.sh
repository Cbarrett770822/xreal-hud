#!/bin/sh
# Builds android/build/glasses-hud.apk with Ubuntu's own packages:
#   apt install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 default-jdk
# Signs with $HUD_KEYSTORE (password in $HUD_KEYPASS). Keep that file private and reuse it, or updates will not install.
set -e
cd "$(dirname "$0")"
: "${HUD_KEYSTORE:?}" "${HUD_KEYPASS:?}"
export HUD_KEYPASS
JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
rm -rf build; mkdir -p build/classes build/assets/web/ocr
cp ../site/ocr/* build/assets/web/ocr/; cp ../site/icon-192.png native.js build/assets/web/
mv build/assets/web/ocr/eng.traineddata.gz build/assets/web/ocr/eng.traineddata.gz.bin
python3 - <<'P'
import re
V=re.search(r'versionName="([^"]+)"',open("AndroidManifest.xml").read())[1]
s=open("../site/index.html").read()
s=s.replace("<head>",'<head><script src="native.js"></script>',1).replace('<link rel="manifest" href="manifest.webmanifest">','')
s,n=re.subn(r" To open this like an app[^<]*","",s); assert n==1
s,n=re.subn(r"<p>On an XREAL Beam Pro.*?</p>\n","",s); assert n==1
s,n=re.subn(r"<p>Version (\d+)</p>",r"<p>Android app "+V+r", display version \1</p>",s); assert n==1
open("build/assets/web/index.html","w").write(s)
P
javac -nowarn -source 8 -target 8 -bootclasspath "$JAR" -d build/classes src/com/glasseshud/*.java
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes
aapt package -f -M AndroidManifest.xml -S res -A build/assets -I "$JAR" -F build/raw.apk
(cd build && aapt add raw.apk classes.dex >/dev/null)
zipalign -f 4 build/raw.apk build/aligned.apk
apksigner sign --ks "$HUD_KEYSTORE" --ks-pass env:HUD_KEYPASS --min-sdk-version 26 --out build/glasses-hud.apk build/aligned.apk
apksigner verify --min-sdk-version 26 --print-certs build/glasses-hud.apk | head -2
