#!/bin/bash
# Loop de verificação do Lê pra Mim (spec, seção 22.1).
# Roda em sequência e para no primeiro erro:
#   1. xcodegen generate  2. swiftlint --strict  3. build  4. test
set -euo pipefail

# Simulador usado no build e nos testes; ajuste ao Xcode instalado.
SIMULATOR="${SIMULATOR:-iPhone 17}"
DESTINATION="platform=iOS Simulator,name=${SIMULATOR}"

cd "$(dirname "$0")/.."

echo "==> 1/4 xcodegen generate"
xcodegen generate --quiet

echo "==> 2/4 swiftlint --strict"
swiftlint --strict --quiet

echo "==> 3/4 xcodebuild build (${SIMULATOR})"
xcodebuild build -scheme LePraMim -destination "$DESTINATION" -quiet

echo "==> 4/4 xcodebuild test (${SIMULATOR})"
xcodebuild test -scheme LePraMim -destination "$DESTINATION" -quiet

echo "==> verify.sh: tudo certo"
