#!/bin/bash
# Builds dist/xzp-tune.apk without Gradle; signed with the standard Android debug key.
set -e
cd "$(dirname "$0")"; mkdir -p ../dist; OUT=../dist/xzp-tune.apk; SDK=${ANDROID_HOME:-$HOME/Android/Sdk}; T=$SDK/build-tools/${BUILD_TOOLS:-35.0.1}; J=$SDK/platforms/${PLATFORM:-android-34}/android.jar
O=$(mktemp -d); trap 'rm -rf "$O"' EXIT
$T/aapt2 compile --dir res -o $O/res.zip
$T/aapt2 link -I $J --java $O/gen --manifest AndroidManifest.xml -o $O/a.apk $O/res.zip
mkdir $O/c; javac --release 11 -Xlint:all,-options -cp $J -d $O/c src/local/xzp/tune/*.java $O/gen/local/xzp/tune/R.java
$T/d8 --release --min-api 26 --lib $J --output $O $O/c/local/xzp/tune/*.class
(cd $O && zip -qj a.apk classes.dex)
$T/zipalign -f 4 $O/a.apk $O/b.apk
$T/apksigner sign --ks ${KEYSTORE:-$HOME/.android/debug.keystore} --ks-pass pass:android --out $OUT $O/b.apk
rm -f $OUT.idsig; $T/apksigner verify $OUT; ls -l $OUT
