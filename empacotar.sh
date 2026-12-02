#!/bin/zsh
# Gera o Signalo.apk assinado, pronto pra instalar em qualquer Android 8+.
set -e
cd "$(dirname "$0")"
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
./gradlew assembleRelease -q
cp app/build/outputs/apk/release/app-release.apk Signalo.apk
$ANDROID_HOME/build-tools/35.0.0/apksigner verify --print-certs Signalo.apk | head -1
ls -lh Signalo.apk
