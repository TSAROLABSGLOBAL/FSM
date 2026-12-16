#!/bin/bash
set -euo pipefail

cd "$(dirname "$0")"

export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
export PATH="$JAVA_HOME/bin:$PATH"
export NODE_ENV=production

echo "Using Java:"
java -version

npm install
npx expo install expo-font
npx expo prebuild --platform android

cd android
./gradlew --stop
# Avoid Gradle clean on New Architecture builds, which can fail while cleaning
# stale native CMake paths before codegen directories exist.
if ! ./gradlew assembleRelease; then
  echo "First release build attempt failed. Clearing native build caches and retrying..."
  rm -rf app/.cxx app/build/generated/autolinking
  ./gradlew assembleRelease
fi

echo ""
echo "APK generated at:"
echo "$(pwd)/app/build/outputs/apk/release/app-release.apk"
