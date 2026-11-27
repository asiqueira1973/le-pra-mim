# Plano 00 — Épico 8.0: guardrails e esqueleto do projeto

Aprovado em 27/11/2026.

## Arquivos que mudam (em ordem)
1. Anexo C copiado literalmente: `.gitignore` (C.5), `LICENSE` (C.1), `CONTRIBUTING.md` (C.2), `.github/workflows/close-prs.yml` (C.3), `.github/workflows/segredos.yml` (C.6), `THIRD_PARTY_NOTICES.md` (C.7, versões preenchidas no 8.2).
2. `README.md` provisório: título, primeira frase, "Status: em desenvolvimento", Licença e Contribuições.
3. `project.yml` (XcodeGen): targets `LePraMim`, `LePraMimShare`, `LePraMimTests`, `LePraMimUITests`; bundle `com.dablab.lepramim`; App Group `group.com.dablab.lepramim` (variável `APP_GROUP_ID`); iOS 18.0; `TARGETED_DEVICE_FAMILY "1"` em cada target; Swift 6 com concorrência estrita; ZIPFoundation via SPM. Esquema `LePraMimScreenshots` separado para os testes de interface.
4. Esqueleto que compila: `App/LePraMimApp.swift`, `App/AppGroup.swift`, `LePraMimShare/ShareViewController.swift`, Info.plists manuais com `CFBundleIconName`, entitlements de App Group, ícone provisório 1024 opaco, `AccentColor` (#F0913C / #FF9F45), teste de fumaça em cada target, `.swiftlint.yml`.
5. `scripts/verify.sh` (seção 22.1) e `scripts/screenshots.sh` (esboço; completo no 8.11).
6. Anexo B copiado literalmente: `.claude/settings.json`, 4 hooks (`chmod +x`), `.claude/agents/verifier.md`, `REVIEW.md`.
7. `CLAUDE.md` em uma página.

## Riscos
- Só o runtime iOS 26.1 está instalado: PV3 (voz do iPhone no iOS 18) vai para o roteiro manual em aparelho.
- Os hooks só valem depois que a sessão recarrega `.claude/settings.json`: cada um é provado rodando o script com o JSON de entrada do Claude Code.
- O simulador "iPhone 17" não existia; foi criado com `simctl create` (iOS 26.1).

## Testes que provam
- `xcodegen generate && scripts/verify.sh` termina com código 0.
- Cada hook provocado uma vez e bloqueando com a mensagem esperada.
- `gitleaks detect` sobre o histórico sem achados antes do primeiro push.
- `.xcodeproj` no `.gitignore`, `project.yml` versionado.

## Decisões registradas
- P1 (OpenAI): spike de 1 dia com `gpt-realtime-2.1-mini` no épico 8.6; se não servir como leitor fiel, OpenAI sai do v1 atrás de `FeatureFlags.openAIEnabled = false`.
- P4 (Zerar histórico em Uso): não no v1.
