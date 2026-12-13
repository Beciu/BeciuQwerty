#!/bin/sh
# Runs inside the tasta-build container: copies /src to /b (fast local disk) and builds.
# usage: build-in-docker.sh <gradle task...>   e.g. assembleDebugNoMinify
set -e
mkdir -p /b
cd /src
tar --exclude=./.git --exclude=./app/build --exclude=./build --exclude=./.gradle --exclude=./app/.cxx -cf - . | (cd /b && tar -xf -)
cd /b
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
[ -f local.properties ] || echo "sdk.dir=/opt/android-sdk" > local.properties
sed -i "s/\r$//" gradlew; chmod +x gradlew
./gradlew --no-daemon -Dorg.gradle.jvmargs=-Xmx3g "$@"
mkdir -p /src/out
find app/build/outputs/apk -name '*.apk' -newer /b/build.gradle.kts -exec cp {} /src/out/ \; 2>/dev/null || true
cp app/build/outputs/apk/*/*.apk /src/out/ 2>/dev/null || true
ls -la /src/out
