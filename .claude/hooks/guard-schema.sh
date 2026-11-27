#!/bin/bash
# Impede editar um schema SwiftData já versionado no git; mudança vira SchemaV<n+1> + estágio de migração.
# Implementa a regra de versionamento da seção 7.
command -v jq >/dev/null || { echo "Guardrail inativo: jq não está instalado. Instale o jq (brew install jq) antes de continuar." >&2; exit 2; }
input=$(cat)
path=$(echo "$input" | jq -r '.tool_input.file_path // empty')

case "$path" in
  */LePraMim/Data/Schema/SchemaV*.swift) ;;
  *) exit 0 ;;
esac

rel="${path#"$CLAUDE_PROJECT_DIR"/}"
if git -C "$CLAUDE_PROJECT_DIR" ls-files --error-unmatch "$rel" >/dev/null 2>&1; then
  echo "Bloqueado: $rel já está versionado. Schema publicado é imutável; crie SchemaV<n+1> e um MigrationStage no LePraMimMigrationPlan (seção 7). Antes do primeiro release, peça autorização ao humano para editar o V1." >&2
  exit 2
fi
exit 0
