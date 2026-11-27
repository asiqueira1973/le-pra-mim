#!/bin/bash
# Gera as telas do README em telas/ (spec, seção 22.2).
# Não faz parte do verify.sh (é lento). Esboço do épico 8.0; completo no 8.11.
set -euo pipefail

SIMULATOR="${SIMULATOR:-iPhone 17}"
cd "$(dirname "$0")/.."
RESULT="build/screenshots.xcresult"
rm -rf "$RESULT"
mkdir -p build telas

xcodegen generate --quiet
xcrun simctl ui "$SIMULATOR" appearance light 2>/dev/null || true
xcodebuild test -scheme LePraMimScreenshots \
  -destination "platform=iOS Simulator,name=${SIMULATOR}" \
  -resultBundlePath "$RESULT" -quiet

# Extrai os anexos do .xcresult para telas/ (nomes da tabela 22.2).
xcrun xcresulttool export attachments --path "$RESULT" --output-path build/anexos
echo "Anexos em build/anexos; cópia para telas/ entra no épico 8.11."
