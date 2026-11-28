#!/bin/bash
# Gera as telas do README em telas/ (spec, seção 22.2).
# Roda LePraMimUITests (ScreenshotTests) com -demoData no simulador, modo
# claro, extrai os anexos do .xcresult e grava telas/<nome>.png.
# Não faz parte do verify.sh (é lento).
set -euo pipefail

SIMULATOR="${SIMULATOR:-iPhone 17}"
cd "$(dirname "$0")/.."
RESULT="build/screenshots.xcresult"
EXPORT="build/anexos"
rm -rf "$RESULT" "$EXPORT"
mkdir -p build telas

xcodegen generate --quiet
xcrun simctl boot "$SIMULATOR" 2>/dev/null || true
xcrun simctl ui "$SIMULATOR" appearance light
xcrun simctl ui "$SIMULATOR" content_size large
xcrun simctl status_bar "$SIMULATOR" override --time "9:41" --batteryState charged --batteryLevel 100 \
  --wifiBars 3 --cellularMode active --cellularBars 4 2>/dev/null || true

xcodebuild test -scheme LePraMimScreenshots \
  -destination "platform=iOS Simulator,name=${SIMULATOR}" \
  -resultBundlePath "$RESULT" -quiet

xcrun xcresulttool export attachments --path "$RESULT" --output-path "$EXPORT"

# O manifest liga o nome do anexo (01-biblioteca…) ao arquivo exportado.
jq -r '.[].attachments[] | "\(.suggestedHumanReadableName)\t\(.exportedFileName)"' "$EXPORT/manifest.json" |
while IFS=$'\t' read -r name file; do
  base="${name%%_*}"
  base="${base%.png}"
  case "$base" in
    0[1-6]-*) cp "$EXPORT/$file" "telas/$base.png"; echo "telas/$base.png" ;;
  esac
done

xcrun simctl status_bar "$SIMULATOR" clear 2>/dev/null || true
