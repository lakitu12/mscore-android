#!/usr/bin/env bash
# Apply the Android port patches to upstream MuseScore Studio and muse_framework,
# then configure and build an APK. ARCH=x86_64 builds the native emulator ABI,
# which is what waydroid (x86_64) runs without the ARM translator.
#
# Usage:
#   bash scripts/build.sh deps       # clone upstream at the pinned commits
#   bash scripts/build.sh patch      # apply patches + copy new files
#   bash scripts/build.sh locale     # compile translations (.qm) for the APK
#   bash scripts/build.sh configure  # cmake configure
#   bash scripts/build.sh build      # ninja build -> APK
#   bash scripts/build.sh sign       # sign the APK (debug key unless ANDROID_KEYSTORE* is set)
#   bash scripts/build.sh all        # deps + patch + configure + build + sign
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

MUSESCORE_SRC="${MUSESCORE_SRC:-$HOME/code/MuseScore}"
MUSE_FRAMEWORK_SRC="${MUSE_FRAMEWORK_SRC:-$HOME/code/muse_framework}"

# ARCH is the target ABI: arm64 (default, phones) or x86_64 (waydroid / emulator).
ARCH="${ARCH:-arm64}"
if [ "$ARCH" = "x86_64" ]; then
    ABI="x86_64"
    QT_ARCH_DIR="android_x86_64"
    DEFAULT_BUILD_DIR="$HOME/build/mscore-x86_64"
else
    ABI="arm64-v8a"
    QT_ARCH_DIR="android_arm64_v8a"
    DEFAULT_BUILD_DIR="$HOME/build/mscore-android"
fi

QT_ANDROID="${QT_ANDROID:-$HOME/Qt/6.11.2/$QT_ARCH_DIR}"
QT_HOST="${QT_HOST:-$HOME/Qt/6.11.2/gcc_64}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$ANDROID_SDK_ROOT/ndk/30.0.14904198}"
BUILD_DIR="${BUILD_DIR:-$DEFAULT_BUILD_DIR}"
JOBS="${JOBS:-$(nproc)}"
QT_LRELEASE="${QT_LRELEASE:-$QT_HOST/bin/lrelease}"

export ANDROID_SDK_ROOT ANDROID_NDK_ROOT
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}"

MUSESCORE_BASE="$(cat "$ROOT/patches/BASE_COMMIT")"
FRAMEWORK_BASE="$(cat "$ROOT/patches/FRAMEWORK_BASE")"

step_deps() {
    if [ ! -d "$MUSESCORE_SRC/.git" ]; then
        git clone --filter=blob:none https://github.com/musescore/MuseScore "$MUSESCORE_SRC"
    fi
    git -C "$MUSESCORE_SRC" fetch --depth 1 origin "$MUSESCORE_BASE"
    git -C "$MUSESCORE_SRC" checkout "$MUSESCORE_BASE"
    git -C "$MUSESCORE_SRC" submodule update --init --depth 1 muse_deps

    if [ ! -d "$MUSE_FRAMEWORK_SRC/.git" ]; then
        git clone --filter=blob:none https://github.com/musescore/muse_framework "$MUSE_FRAMEWORK_SRC"
    fi
    git -C "$MUSE_FRAMEWORK_SRC" fetch --depth 1 origin "$FRAMEWORK_BASE"
    git -C "$MUSE_FRAMEWORK_SRC" checkout "$FRAMEWORK_BASE"
}

step_patch() {
    git -C "$MUSESCORE_SRC" apply "$ROOT/patches/0001-android-platform.patch"
    git -C "$MUSE_FRAMEWORK_SRC" apply "$ROOT/patches/0002-android-framework.patch"

    # New files that a diff cannot introduce on its own
    install -Dm644 "$ROOT/patches/SetupAndroidDependencies.cmake" \
        "$MUSESCORE_SRC/buildscripts/cmake/SetupAndroidDependencies.cmake"
    install -d "$MUSESCORE_SRC/src/appshell/qml/MuseScore/AppShell/platform/android"
    cp -a "$ROOT/patches/qml/android/." \
        "$MUSESCORE_SRC/src/appshell/qml/MuseScore/AppShell/platform/android/"
    install -Dm644 "$ROOT/patches/android/AndroidManifest.xml" \
        "$MUSESCORE_SRC/android/AndroidManifest.xml"
    # Official MuseScore launcher icons, one per Android density
    install -d "$MUSESCORE_SRC/android/res"
    cp -a "$ROOT/patches/android/res/." "$MUSESCORE_SRC/android/res/"
    # Java sources the native MIDI and file bridges call into
    install -d "$MUSESCORE_SRC/android/src"
    cp -a "$ROOT/patches/android/src/." "$MUSESCORE_SRC/android/src/"
    # Native Android shell: Gradle file with AndroidX/Kotlin dependencies and
    # the instrument catalog the native picker reads from assets.
    install -Dm644 "$ROOT/patches/android/build.gradle" \
        "$MUSESCORE_SRC/android/build.gradle"
    install -d "$MUSESCORE_SRC/android/assets"
    cp -a "$ROOT/patches/android/assets/." "$MUSESCORE_SRC/android/assets/"
}

#
# Notes on the flags:
#  - QT_CHAINLOAD_TOOLCHAIN_FILE: Qt's android toolchain needs the NDK one
#  - -O2 instead of the default -O3: clang miscompiles a couple of engraving
#    translation units at -O3, and the notation path is not where CPU time goes
#  - MUSE_MODULE_AUDIO_EXPORT=OFF: pulls ogg/flac/opus/lame/fdk-aac, which have
#    no Android prebuilt in muse_deps
#  - MUSE_MODULE_DOCKWINDOW=ON: the app shell links muse::dockwindow_qml
#  - MUSE_MODULE_NETWORK/CLOUD=ON: the QML of the Scores page references cloud
#    types unconditionally
#  - MUSE_MODULE_ACTIONS_SUPPORT=OFF: upstream is removing the old actions
#    layer. In the current upstream state the ui module no longer compiles its
#    UiActionsRegister (the config header is not included there any more) while
#    AbstractMenuModel still dereferences it, so every menu model would crash.
#    Turning the whole support off is what upstream's own default does since
#    "remove actions. step 1"; passing it explicitly keeps an older build tree
#    from quietly reusing a cached ON.
#
# The Android app has no writable share/locale directory, so the translations
# are linked into the binary as Qt resources. lrelease runs on the host (the
# target Qt has no LinguistTools) and writes into the build directory, where
# src/app/CMakeLists.txt picks the .qm files up at configure time.
step_locale() {
    local ts_dir="$MUSESCORE_SRC/share/locale"
    local out="$BUILD_DIR/android-locale"
    mkdir -p "$out"

    if [ ! -x "$QT_LRELEASE" ]; then
        echo "missing lrelease: $QT_LRELEASE" >&2
        exit 1
    fi

    local list
    list="$(mktemp)"
    for ts in "$ts_dir"/*.ts; do
        local name qm
        name="$(basename "$ts" .ts)"
        qm="$out/$name.qm"
        if [ ! -f "$qm" ] || [ "$ts" -nt "$qm" ]; then
            printf '%s\0%s\0' "$ts" "$qm" >> "$list"
        fi
    done
    if [ -s "$list" ]; then
        xargs -0 -n2 -P8 sh -c '"$0" -silent -qm "$2" "$1"' "$QT_LRELEASE" < "$list"
    fi
    rm -f "$list"

    echo "locale: $(find "$out" -name '*.qm' | wc -l) qm files in $out"
}

step_configure() {
    step_locale

    cmake -S "$MUSESCORE_SRC" -B "$BUILD_DIR" -GNinja \
        -DCMAKE_TOOLCHAIN_FILE="$QT_ANDROID/lib/cmake/Qt6/qt.toolchain.cmake" \
        -DQT_CHAINLOAD_TOOLCHAIN_FILE="$ANDROID_NDK_ROOT/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI=$ABI \
        -DANDROID_PLATFORM=android-29 \
        -DQT_HOST_PATH="$QT_HOST" \
        -DANDROID_SDK_ROOT="$ANDROID_SDK_ROOT" \
        -DQT_ANDROID_MIN_SDK_VERSION=29 \
        -DANDROID_NDK_ROOT="$ANDROID_NDK_ROOT" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_CXX_FLAGS_RELEASE="-O2 -DNDEBUG" \
        -DCMAKE_C_FLAGS_RELEASE="-O2 -DNDEBUG" \
        -DMUSE_FRAMEWORK_PATH="$MUSE_FRAMEWORK_SRC" \
        -DMUSESCORE_BUILD_CONFIGURATION=app-android \
        -DMUSE_APP_BUILD_MODE=dev \
        -DCMAKE_BUILD_NUMBER=0 \
        -DMUSESCORE_REVISION=android \
        -DMUE_DOWNLOAD_SOUNDFONT=OFF \
        -DMUSE_COMPILE_USE_UNITY=ON \
        -DMUE_ENABLE_UNIT_TESTS=OFF \
        -DMUSE_MODULE_ACTIONS_SUPPORT=OFF \
        -DMUSE_MODULE_AUDIO_EXPORT=OFF \
        -DMUSE_MODULE_DRAW_USE_QTTEXTDRAW=ON \
        -DMUSE_MODULE_DOCKWINDOW=ON \
        -DMUSE_MODULE_NETWORK=ON \
        -DMUSE_MODULE_CLOUD=ON \
        -DMUE_BUILD_IMPEXP_AUDIOEXPORT_MODULE=OFF
}

step_build() {
    # The Qt OpenSSL backend on Android dlopens the suffixed names
    # (libssl_3.so / libcrypto_3.so) and rejects the system BoringSSL with
    # "runtime version is < 3.x", so ship OpenSSL 3 from patches/android/libs.
    local jni="$BUILD_DIR/src/app/android-build/libs/$ABI"
    if [ -d "$ROOT/patches/android/libs/$ABI" ]; then
        mkdir -p "$jni"
        cp -f "$ROOT/patches/android/libs/$ABI/"*.so "$jni/"
    fi

    # The playback engine looks for a soundfont named "MS Basic" (the file name
    # must match exactly). Ship the one from the source tree inside the APK as
    # an asset; the app unpacks it into its private data dir on first start.
    local assets="$BUILD_DIR/src/app/android-build/assets"
    mkdir -p "$assets/sound"
    cp -f "$MUSESCORE_SRC/share/sound/MS Basic.sf3" "$assets/sound/MS Basic.sf3"

    cmake --build "$BUILD_DIR" --parallel "$JOBS"
}

step_sign() {
    local unsigned="$BUILD_DIR/src/app/android-build/build/outputs/apk/release/android-build-release-unsigned.apk"
    local signed="$ROOT/out/MuseScoreStudio-android-$ARCH.apk"
    mkdir -p "$ROOT/out"
    local keystore="${ANDROID_KEYSTORE:-$HOME/.android/debug.keystore}"
    local alias="${ANDROID_KEYSTORE_ALIAS:-androiddebugkey}"
    local ks_pass="pass:android"
    local key_pass="pass:android"
    if [ -n "${ANDROID_KEYSTORE_STOREPASS_FILE:-}" ]; then
        ks_pass="file:$ANDROID_KEYSTORE_STOREPASS_FILE"
    fi
    if [ -n "${ANDROID_KEYSTORE_KEYPASS_FILE:-}" ]; then
        key_pass="file:$ANDROID_KEYSTORE_KEYPASS_FILE"
    fi
    "$ANDROID_SDK_ROOT/build-tools/37.0.0/apksigner" sign \
        --ks "$keystore" \
        --ks-key-alias "$alias" \
        --ks-pass "$ks_pass" \
        --key-pass "$key_pass" \
        --out "$signed" "$unsigned"
    echo "APK: $signed"
}

case "${1:-all}" in
    deps) step_deps ;;
    patch) step_patch ;;
    locale) step_locale ;;
    configure) step_configure ;;
    build) step_build ;;
    sign) step_sign ;;
    all) step_deps; step_patch; step_configure; step_build; step_sign ;;
    *) echo "usage: $0 [deps|patch|configure|build|sign|all]" >&2; exit 2 ;;
esac
