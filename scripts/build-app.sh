#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_NAME="Muse Switcher"
APP_DIR="$ROOT_DIR/dist/${APP_NAME}.app"
CONTENTS="$APP_DIR/Contents"
MACOS_DIR="$CONTENTS/MacOS"
RES_DIR="$CONTENTS/Resources"

echo "[1/4] Building Web UI & Mobile PWA (Vite)..."
cd "$ROOT_DIR"
npm run build:ui
npm run build:mobile

echo "[2/4] Rendering AppIcon.icns..."
swift "$ROOT_DIR/tools/render_icon.swift"
iconutil -c icns "$ROOT_DIR/icons/AppIcon.iconset" -o "$ROOT_DIR/icons/AppIcon.icns"

echo "[3/4] Compiling native macOS Swift binary (universal)..."
rm -rf "$APP_DIR"
mkdir -p "$MACOS_DIR" "$RES_DIR/ui" "$RES_DIR/mobile"

SOURCES=(
  "$ROOT_DIR/macos/Sources/Models.swift"
  "$ROOT_DIR/macos/Sources/CookieAndCrypto.swift"
  "$ROOT_DIR/macos/Sources/MuseScripts.swift"
  "$ROOT_DIR/macos/Sources/ExternalTransport.swift"
  "$ROOT_DIR/macos/Sources/GroupEngine.swift"
  "$ROOT_DIR/macos/Sources/TeamEngine.swift"
  "$ROOT_DIR/macos/Sources/Updater.swift"
  "$ROOT_DIR/macos/Sources/NativeHudToast.swift"
  "$ROOT_DIR/macos/Sources/RelayService.swift"
  "$ROOT_DIR/macos/Sources/AppController.swift"
  "$ROOT_DIR/macos/Sources/main.swift"
)
FRAMEWORKS=(
  -framework AppKit
  -framework WebKit
  -framework Network
  -framework CryptoKit
  -framework UniformTypeIdentifiers
  -framework UserNotifications
)

# One download for Apple Silicon and Intel Macs. The Intel CI runner
# already cross-compiled the arm64 slice, so both targets are proven;
# lipo joins them and the arch check fails the build if one is missing.
BUILD_TMP="$(mktemp -d)"
trap 'rm -rf "$BUILD_TMP"' EXIT
for ARCH in arm64 x86_64; do
  swiftc -O \
    -target "${ARCH}-apple-macosx14.0" \
    "${FRAMEWORKS[@]}" \
    "${SOURCES[@]}" \
    -o "$BUILD_TMP/MuseSwitcher-$ARCH"
done
lipo -create \
  "$BUILD_TMP/MuseSwitcher-arm64" \
  "$BUILD_TMP/MuseSwitcher-x86_64" \
  -output "$MACOS_DIR/MuseSwitcher"
ARCHS="$(lipo -archs "$MACOS_DIR/MuseSwitcher")"
echo "Binary architectures: $ARCHS"
for ARCH in arm64 x86_64; do
  case " $ARCHS " in
    *" $ARCH "*) ;;
    *) echo "Universal binary is missing the $ARCH slice: $ARCHS" >&2; exit 1 ;;
  esac
done

echo "[4/4] Assembling ${APP_NAME}.app bundle..."
cp "$ROOT_DIR/macos/Info.plist" "$CONTENTS/Info.plist"
cp "$ROOT_DIR/icons/AppIcon.icns" "$RES_DIR/AppIcon.icns"
cp "$ROOT_DIR/icons/trayTemplate.png" "$RES_DIR/trayTemplate.png"
cp "$ROOT_DIR/icons/trayTemplate@2x.png" "$RES_DIR/trayTemplate@2x.png"
cp -R "$ROOT_DIR/dist-renderer/." "$RES_DIR/ui/"
cp -R "$ROOT_DIR/dist-mobile/." "$RES_DIR/mobile/"

codesign --force --deep --sign - "$APP_DIR" >/dev/null 2>&1 || true

APP_SIZE="$(du -sh "$APP_DIR" | awk '{print $1}')"
echo "Done: $APP_DIR ($APP_SIZE)"
