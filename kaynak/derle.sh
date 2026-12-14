#!/bin/bash
# Akıllı Kumanda'yı Mac'te derler. Kullanım: bash derle.sh
set -e
cd "$(dirname "$0")"
[ -f "$HOME/Android/ortam.sh" ] && source "$HOME/Android/ortam.sh"
if [ -z "$ANDROID_HOME" ] && [ -d "$HOME/Library/Android/sdk" ]; then export ANDROID_HOME="$HOME/Library/Android/sdk"; fi
[ -z "$ANDROID_HOME" ] && { echo "Android SDK bulunamadı."; exit 1; }
echo "sdk.dir=$ANDROID_HOME" > local.properties
if [ -z "$JAVA_HOME" ] && [ -d "/Applications/Android Studio.app/Contents/jbr/Contents/Home" ]; then
  export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
fi
chmod +x gradlew
./gradlew --no-daemon -q assembleRelease
cp app/build/outputs/apk/release/app-release.apk ../AkilliKumanda.apk
echo "TAMAM: $(cd ..; pwd)/AkilliKumanda.apk"
