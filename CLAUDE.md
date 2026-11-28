# CLAUDE.md — Lê pra Mim

App iOS (Swift 6 + SwiftUI, iOS 18+, iPhone, retrato) que transforma artigos e documentos em áudio. Fonte única de verdade: [`spec.md`](spec.md). Os princípios da seção 0 resolvem qualquer dúvida de produto.

## Repositório público
Este repositório é **público desde o primeiro commit**. Tudo que você escrever em commit, plano, issue ou comentário de código é lido por qualquer pessoa. Nunca use chave de API real, documento pessoal ou dado pessoal — nem em fixture, teste ou print. O desenvolvimento inteiro funciona com a voz do iPhone e com `URLProtocol` falso (seção 20.5).

## Convenções
- Entidades e propriedades SwiftData em **português** `lowerCamelCase` (assunção A4: `criadoEm` ↔ `criado_em` no `.dbml`). Todo o resto do código em inglês. A fronteira fica em `Data/`.
- Toda função, tipo e rotina tem comentário de cabeçalho em **português**: o que faz, o que recebe, o que devolve e qual regra implementa (ex.: `/// Fatia o texto em trechos (R5).`).
- Copy só da seção 15; regras R1–R22 da seção 11 literalmente. Não invente números nem textos.
- Telas nunca escrevem no `ModelContext`: só `LibraryRepository` e `GenerationStore` (seção 7.5).
- Dependências: só ZIPFoundation (SPM) e Readability.js embarcado. Nova dependência exige mudar o spec.
- Fora do escopo: tudo da seção 28. P1 decidida: OpenAI no v1 com a lista de modelos `tts` da conta (padrão `gpt-4o-mini-tts`); `FeatureFlags.openAIEnabled` continua existindo para desligar se o endpoint sumir (06/01/2027).

## Mapa
`LePraMim/` App · Data · Import · Providers · Generation · Player · Export · Features/<Feature> · Resources — `LePraMimShare/` (Share Extension, só grava em `Inbox/`, R4) — `LePraMimTests/` (+ `Fixtures/`, só domínio público) — `LePraMimUITests/` (só telas do README) — `plans/` (plano aprovado por épico) — `design/` (export do Claude Design).

## Verificação
```bash
scripts/verify.sh        # xcodegen → swiftlint --strict → build → test (iPhone 17)
```
Saída saudável termina em `==> verify.sh: tudo certo` com código 0. Nenhum épico está pronto sem colar essa saída e passar pelo subagente `verifier`.
- **Se um teste falhar, corrija o código, não o teste.** Nunca pule nem apague teste que falha.
- Bug: teste que reproduz primeiro (commitado falhando) → `touch .claude/fix-mode` → corrige → `rm .claude/fix-mode`.
- Antes de push: `gitleaks detect` sem achados.

## Pegadinhas
- Chave de API só no Keychain (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, service `lepramim.<provedor>`) e só no header da requisição ao host oficial. Nunca em log, URL (Gemini: `x-goog-api-key`, nunca `?key=`), UserDefaults, SwiftData, cache ou mensagem de erro.
- Schema SwiftData publicado é imutável: mudança vira `SchemaV2` + `MigrationStage` (hook `guard-schema.sh`).
- Gemini devolve áudio 24 kHz/16 bit/mono: PCM **sem cabeçalho** nos modelos antigos e com streaming, mas **WAV com cabeçalho RIFF** no 3.8 sem streaming (doc de 27/11/2026). Detectar os dois e converter para `.m4a` AAC 64 kbps (R17).
- `AVSpeechSynthesizer.write` com buffers `Float32` (PV3); voz do iPhone nunca é exportada (R15).
- `.xcodeproj` é gerado; edite `project.yml`. `TARGETED_DEVICE_FAMILY "1"` em cada target.
- Só há simulador iOS 26.1 instalado; iOS 18 se testa em aparelho (roteiro manual).
- Os hooks de `.claude/` só valem após recarregar a sessão; para provar um hook, rode o script com o JSON de entrada.
