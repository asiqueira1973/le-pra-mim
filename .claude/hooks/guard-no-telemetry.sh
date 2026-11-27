#!/bin/bash
# Impede adicionar SDK de analytics, telemetria, crash reporter ou backend.
# Implementa os princípios 1 e 2 e a seção 20.1.
command -v jq >/dev/null || { echo "Guardrail inativo: jq não está instalado. Instale o jq (brew install jq) antes de continuar." >&2; exit 2; }
input=$(cat)
path=$(echo "$input" | jq -r '.tool_input.file_path // empty')
content=$(echo "$input" | jq -r '.tool_input.content // .tool_input.new_string // empty')

case "$path" in
  *.swift|*/project.yml|*/Package.swift|*/Package.resolved) ;;
  *) exit 0 ;;
esac

if echo "$content" | grep -qiE '(import (Firebase|FirebaseAnalytics|Mixpanel|Amplitude|Sentry|PostHog|Supabase|Segment|AppCenter|Bugsnag|TelemetryDeck)|firebase-ios-sdk|mixpanel|amplitude|sentry-cocoa|posthog|supabase-swift|telemetrydeck)'; then
  echo "Bloqueado: SDK de analytics/telemetria/backend (seções 0 e 20.1). O app não coleta dados e não tem servidor. Se for indispensável, pare e peça ao humano para atualizar o spec." >&2
  exit 2
fi
exit 0
