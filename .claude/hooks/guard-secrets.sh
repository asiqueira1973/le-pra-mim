#!/bin/bash
# Bloqueia chave de API literal no código e chave guardada fora do Keychain ou impressa em log.
# Implementa o princípio 2 e a seção 20.2 do spec.
command -v jq >/dev/null || { echo "Guardrail inativo: jq não está instalado. Instale o jq (brew install jq) antes de continuar." >&2; exit 2; }
input=$(cat)
path=$(echo "$input" | jq -r '.tool_input.file_path // empty')
content=$(echo "$input" | jq -r '.tool_input.content // .tool_input.new_string // empty')

# Só código e configuração do app e da extensão.
case "$path" in
  */LePraMim/*.swift|*/LePraMimShare/*.swift|*.plist|*/project.yml) ;;
  *) exit 0 ;;
esac

# 1) Chave literal (OpenAI sk-..., Google AIza..., ElevenLabs sk_...).
if echo "$content" | grep -qE '(sk-[A-Za-z0-9_-]{20,}|AIza[0-9A-Za-z_-]{30,}|sk_[A-Za-z0-9]{30,})'; then
  echo "Bloqueado: parece uma chave de API literal no código (seção 20.2). Chaves são da pessoa usuária e só entram em tempo de execução, via KeychainStore." >&2
  exit 2
fi

# 2) Chave em UserDefaults/AppStorage.
if echo "$content" | grep -qiE '(@AppStorage|UserDefaults).*(apikey|api_key|chave)'; then
  echo "Bloqueado: chave de API em UserDefaults/AppStorage (seção 20.2). Use KeychainStore." >&2
  exit 2
fi

# 3) Chave em log ou print.
if echo "$content" | grep -qiE '(print|debugPrint|NSLog|logger\.[a-z]+|os_log)\([^)]*(apikey|api_key|chave)'; then
  echo "Bloqueado: chave de API em log (seção 20.2). Nunca registre a chave, nem parcial." >&2
  exit 2
fi

# 4) Gemini com chave na URL.
if echo "$content" | grep -qE '[?&]key='; then
  echo "Bloqueado: chave na URL (seção 20.2). Use o header x-goog-api-key." >&2
  exit 2
fi
exit 0
