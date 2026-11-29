# Lê pra Mim — Especificação de Software (SDD)

| Campo | Valor |
|---|---|
| Produto | Lê pra Mim (nome de trabalho — ver assunção A1) |
| Versão do documento | 1.1 — publicação no GitHub desde o primeiro commit (seções 3, 4, 8.0, 8.11, 18.2, 20.5, 22.2, 24, 26, Anexo C) |
| Responsável de produto | Alexandre Siqueira (Dab Lab) |
| Status | pronto para revisão |
| Data | 27/11/2026 (v1.0 em 25/11/2026) |
| Referência de produto | Oyelo (iOS) — prints enviados em 25/11/2026 |

## Como usar este documento

Este `spec.md` é a fonte única de verdade do app. Ele será consumido pelo Claude Code para implementar o v1, épico por épico, na ordem da seção 8.

**Antes de gerar qualquer código, revise a seção 24 (Assunções declaradas) e a seção 25 (Perguntas abertas).** Assunção não revisada vira verdade no minuto em que o agente começa a codar. A pergunta P1 (provedor OpenAI) precisa de resposta antes do épico 8.6.

Numeração estável: prompts e conversas futuras citam "seção 11.3", "regra R7". Não renumere; para inserir, use subitens.

---

## 0. Princípios não-negociáveis

1. **Custo zero para quem publica.** O app não tem backend, servidor, banco remoto, analytics nem conta de usuário. Toda chamada paga sai do aparelho direto para o provedor, com a chave da própria pessoa. Qualquer solução que crie custo recorrente para o publicador está fora.
2. **A chave é da pessoa e não sai do aparelho por outro caminho.** A chave de API vive só no Keychain e só é enviada ao host oficial do provedor dela. Nunca em log, nunca em SwiftData, nunca em UserDefaults, nunca em backup.
3. **Sempre dá para ouvir, mesmo sem chave.** A voz do iPhone (AVSpeechSynthesizer) funciona sem configuração; chave de API é melhoria, não pré-requisito.
4. **Gerar é resumível.** O áudio é gerado em trechos persistidos um a um. Fechar o app, perder a rede ou estourar a cota nunca joga fora o que já foi pago.
5. **Mostrar o custo antes de gastar.** Nenhuma geração com provedor pago começa sem a pessoa ver a estimativa de custo e tocar em "Criar áudio".

## 1. Visão e problema

Lê pra Mim transforma artigos da web e documentos (PDF, Word, texto) em áudio para ouvir como podcast, com a voz e o provedor que a pessoa escolher: a voz nativa do iPhone (grátis) ou OpenAI, Google Gemini e ElevenLabs usando a própria chave de API.

Dor resolvida: quem acumula leitura (artigos salvos, PDFs de trabalho) e tem tempo de ouvir (deslocamento, academia, tarefas domésticas) não consegue transformar esse material em áudio de boa qualidade sem pagar assinatura de app. Os apps do mercado com vozes neurais cobram assinatura ou compra cara (o Oyelo cobra R$ 129,90 pelo Pro); a pessoa que já tem uma chave de API paga só o que consumir, direto ao provedor.

**Anti-escopo — o Lê pra Mim não é:**
- leitor de RSS nem agregador de blogs;
- app de podcast (não assina feeds de áudio);
- leitor de tela ou ferramenta de acessibilidade do sistema;
- app com conta, sincronização em nuvem ou backend;
- revendedor de crédito de voz — o app nunca intermedeia pagamento a provedor.

## 2. Personas e cenários de uso

| Persona | Contexto | Momento mais difícil |
|---|---|---|
| Profissional que lê muito para o trabalho | Recebe PDFs e links durante o dia; ouve no carro ou caminhando | Compartilhar um artigo do Safari em 2 toques e o áudio estar pronto quando ele sair de casa — com a tela bloqueada |
| Pessoa técnica com chave de API | Já usa OpenAI/Gemini/ElevenLabs; quer controlar o gasto | Saber quanto vai custar antes de gerar um PDF de 40 páginas |
| Pessoa sem chave | Instalou por curiosidade | Ouvir o primeiro artigo sem configurar nada |

O cenário que define a arquitetura: **gerar um texto longo enquanto o app vai para segundo plano e o aparelho bloqueia**. Por isso a geração é em trechos persistidos (princípio 4) e usa processamento contínuo em segundo plano quando o iOS permite (regra R12).

## 3. Escopo do MVP

### Dentro
1. Importar artigo por link (colar URL na tela Adicionar).
2. Importar artigo pelo menu Compartilhar do Safari e de outros apps (Share Extension).
3. Importar documento do app Arquivos: PDF com texto, .docx, .txt, .md, .rtf, .html.
4. Revisar antes de salvar: título, fonte, duração estimada, voz, custo estimado, editar texto, detalhes da importação.
5. Gerar áudio com 4 provedores: voz do iPhone, OpenAI, Google Gemini, ElevenLabs (OpenAI condicionado à pergunta P1).
6. Configurar chave por provedor (Keychain), validar a chave, escolher modelo e voz, ouvir amostra.
7. Biblioteca com busca, filtros (Todos / Não ouvidos / Ouvindo / Concluídos — "Ouvindo" no lugar de "Em andamento", que cortava na tela, 28/11/2026), ordenação, arquivar e apagar.
8. Player com mini player, tela cheia, transcrição sincronizada por frase, velocidade 0,75×–2×, pular ±15 s, AirPlay, controles na tela de bloqueio, retomada da posição.
9. Geração resumível em trechos, com retomada automática ao reabrir o app.
10. Tela de Uso: tempo ouvido e gasto estimado por provedor.
11. Armazenamento: espaço ocupado e remoção de áudios mantendo o texto.
12. Exportar o áudio como .m4a (exceto voz do iPhone — regra R15).
13. Aparência (sistema / claro / escuro).
14. Repositório público no GitHub desde o primeiro commit, no mesmo padrão dos outros apps iOS da Dab Lab: README com telas, licença de leitura e estudo, CONTRIBUTING (issues sim, pull requests não), fechamento automático de PRs, avisos de terceiros e verificação de segredos (seção 18.2).
15. Compartilhar a partir de outros apps (Substack, Medium, X, LinkedIn e quaisquer que mandem texto com link): a Share Extension aceita também texto e usa o primeiro link dele (R23). *(acrescentado em 28/11/2026)*
16. Importar em lote um arquivo `.txt`/`.csv` com um link por linha: até 20 links por arquivo, cada um vira um item só com texto (R24). *(acrescentado em 28/11/2026)*
17. Fila "Ouvir hoje": uma lista única de itens para ouvir em sequência (no trânsito, no transporte público), com "Tocar tudo" e "Limpar lista" (R25). *(acrescentado em 28/11/2026)*
18. Apresentação de 5 páginas no primeiro uso, com as funcionalidades principais, e "Ver apresentação" em Ajustes > Sobre. *(acrescentado em 28/11/2026)*

### Fora
| Item | Destino | Motivo / dependência |
|---|---|---|
| Seguir blogs (RSS/Atom) | v2 (seção 28.1) | Fora das fontes escolhidas para o MVP |
| Colar texto livre | v2 (seção 28.2) | Fora das fontes escolhidas; trivial depois |
| Navegador interno (aba "Browse" do Oyelo) | v2 (seção 28.3) | Share Extension do Safari cobre o caso no v1 |
| Coleções | v2 (seção 28.4) | Biblioteca com filtros basta no v1 |
| Fila "a seguir" e reprodução contínua | v2 (seção 28.5) | — |
| OCR de PDF escaneado | v2 (seção 28.6) | Vision resolve, mas aumenta escopo e casos de erro |
| EPUB | v2 (seção 28.7) | — |
| Widgets, conquistas, ícones alternativos | v2 (seção 28.8) | No Oyelo são itens Pro; aqui não há Pro |
| Timer de sono | v2 (seção 28.9) | — |
| Transferir biblioteca entre iPhones / iCloud | Descartado no v1 | Exigiria CloudKit; contraria o princípio 1 só se tiver custo — reavaliar em v2 |
| Compra no app / Pro | Descartado | App totalmente gratuito (decisão do responsável de produto) |
| iPad e Mac | v2 | v1 é iPhone, retrato |
| Clonagem de voz | Descartado | A pessoa usa a voz clonada que já tiver na conta ElevenLabs; o app não cria vozes |

## 4. Arquitetura

| Camada | Escolha | Por quê | Alternativa descartada |
|---|---|---|---|
| Linguagem / UI | Swift 6 + SwiftUI | Padrão dos apps standalone da Dab Lab | React Native — perde AVFoundation, Keychain e Share Extension nativos sem ponte |
| Persistência | SwiftData com `VersionedSchema` desde a V1, store no App Group | Local, grátis, compartilhável com a extensão | Core Data puro — mais código; SQLite manual — sem ganho |
| Arquivos de áudio | Pasta `Audio/` no container do App Group, um arquivo por trecho | Persistência por trecho viabiliza retomada | Um arquivo só por item — perde trabalho em falha |
| Segredos | Keychain, `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` | Permite gerar em segundo plano com tela bloqueada e não vai para backup | `WhenUnlocked` — quebra geração com aparelho bloqueado |
| Rede | `URLSession` com async/await, sem SDK de terceiros | Três APIs REST simples; zero dependência | SDKs oficiais — inexistentes em Swift para OpenAI/ElevenLabs, e Firebase AI Logic exigiria projeto Firebase |
| Extração de artigo | `WKWebView` fora da tela + Mozilla Readability.js (Apache-2.0) embarcado | Lida com páginas renderizadas por JavaScript | SwiftSoup sobre HTML bruto — falha em sites com conteúdo carregado por JS |
| PDF | PDFKit (`PDFDocument.string` por página) | Nativo | — |
| DOCX | ZIPFoundation (SPM) + `XMLParser` sobre `word/document.xml` | iOS não lê .docx via `NSAttributedString` | Converter no servidor — viola princípio 1 |
| RTF / HTML / MD / TXT | `NSAttributedString` (RTF, HTML) e leitura direta (MD sem marcação, TXT) | Nativo | — |
| Voz do iPhone | `AVSpeechSynthesizer.write(_:toBufferCallback:)` gravando em arquivo | Mesmo pipeline de player para todos os provedores | `speak()` em tempo real — sem seek nem segundo plano consistente |
| Player | `AVQueuePlayer` sobre os arquivos dos trechos + linha do tempo global calculada | Toca enquanto ainda gera | Concatenar antes de tocar — obriga esperar o fim |
| Tela de bloqueio | `MPNowPlayingInfoCenter` + `MPRemoteCommandCenter`; `AVAudioSession` categoria `.playback`, modo `.spokenAudio` | Padrão iOS | — |
| Segundo plano | `BGContinuedProcessingTask` (iOS 26+) para geração iniciada pela pessoa; em iOS 18–25, `beginBackgroundTask` + retomada ao reabrir | API feita para trabalho longo iniciado pelo usuário | `BGProcessingTask` — roda quando o sistema quer, não quando a pessoa pede |
| Projeto | XcodeGen (`project.yml` versionado, `.xcodeproj` não) | Padrão da Dab Lab | — |
| Alvo | iOS 18.0+, iPhone, retrato | Padrão recente dos apps da Dab Lab | iOS 26 mínimo — corta aparelhos sem ganho essencial |
| Repositório | GitHub `asiqueira1973/le-pra-mim`, **público desde o primeiro commit**, licença de leitura e estudo (seção 18.2) | Mesmo padrão de Carne Assada, Leitor.md, O que eu ando lendo, Bilhete e Hora do Remédio: código à vista como vitrine, desenvolvimento só pela Dab Lab | MIT, como o Assina — permite cópia e republicação na App Store por terceiros (ver A10) |
| Distribuição | App Store, grátis, mesma conta Apple Developer e prefixo de bundle ID dos outros apps | Sem custo adicional | — |

**Targets:** `LePraMim` (app), `LePraMimShare` (Share Extension), `LePraMimTests` (unit), `LePraMimUITests` (só geração das telas do README e da loja — seção 22.2).
**App Group:** `group.<prefixo>.lepramim`.

**Dependências externas (rede, todas chamadas do aparelho):**

| Serviço | Host | Uso |
|---|---|---|
| OpenAI | `api.openai.com` | TTS (condicionado a P1) e validação de chave |
| Google Gemini API | `generativelanguage.googleapis.com` | TTS, lista de modelos, validação |
| ElevenLabs | `api.elevenlabs.io` | TTS, lista de vozes e modelos, saldo de créditos |
| Sites dos artigos | qualquer | Download da página pelo `WKWebView` |

**Premissas a validar (ver riscos):**
- PV1 — Endpoint `/v1/audio/speech` da OpenAI é desligado em 06/01/2027 (aviso de depreciação de 01/10/2026); o substituto indicado (`gpt-realtime-2.1-mini`) não usa esse endpoint. Ver P1.
- PV2 — IDs de modelo TTS do Gemini mudam com frequência (2.5, 3.1, prévias). O app nunca fixa o ID no código: lista os modelos pela API (`GET /v1beta/models`) e filtra os que contêm `tts`.
- PV3 — `AVSpeechSynthesizer.write` teve bugs entre versões do iOS (formato de buffer). Validar em iOS 18 e 26 no épico 8.4; usar `.pcmFormatFloat32`.

### 4.1 Pipeline

```
Importar (link | Share | arquivo)
   → Extrair texto (Readability | PDFKit | DOCX | RTF/HTML/TXT/MD)
   → Limpar texto (regra R3)
   → Revisar e salvar (ItemBiblioteca)
   → [Criar áudio] → Fatiar em trechos (R5) → GeracaoAudio + Trechos (pendente)
   → Fila de geração (2 em paralelo, R7) → arquivo por trecho → status pronto
   → Player (AVQueuePlayer) toca assim que o trecho 1 estiver pronto
```

### 4.2 Camada de provedores

Protocolo único (`SpeechProvider`) com quatro implementações. O resto do app não sabe qual provedor está em uso.

```swift
/// Contrato que todo provedor de voz implementa (seção 13).
protocol SpeechProvider {
    var id: Provedor { get }
    var chunkLimit: Int { get }                 // regra R5
    func validateKey(_ key: String) async throws
    func listModels() async throws -> [VoiceModel]
    func listVoices(model: String) async throws -> [Voice]
    func synthesize(_ text: String, context: SynthesisContext) async throws -> SynthesizedAudio
    func estimateCost(characters: Int, model: String) -> CostEstimate   // regra R9
}
```

## 5. Perfis de usuário e matriz de permissões

Não se aplica: app de uso individual, sem login e sem perfis. Toda ação está disponível para quem tem o aparelho. A única restrição de acesso é a da seção 20 (chaves no Keychain).

## 6. Autenticação e identidade

Não se aplica: não há conta de usuário. A identidade junto a cada provedor é a chave de API da pessoa (seção 20.2).

## 7. Modelo de dados

**Convenção de idioma:** entidades e propriedades do SwiftData em **português**. Como Swift não usa `snake_case` em propriedades, os nomes ficam em português `lowerCamelCase` nas classes `@Model` e em `snake_case` no `.dbml` de documentação — o mapeamento é 1:1 e mecânico (`criadoEm` ↔ `criado_em`). Ver assunção A4.

**Versionamento:** `SchemaV1: VersionedSchema` + `LePraMimMigrationPlan: SchemaMigrationPlan` desde o primeiro commit. Um schema publicado é imutável; mudança vira `SchemaV2` com estágio de migração (guardrail G2).

**Onde ficam as preferências (não são tabela):** provedor padrão, velocidade padrão, aparência, onboarding visto → `UserDefaults` do App Group. Chaves de API → Keychain (nunca SwiftData).

### 7.1 Enums

| Enum | Valores | Significado |
|---|---|---|
| `origem_item` | `link`, `compartilhamento`, `documento` | Como o item entrou |
| `tipo_documento` | `pdf`, `docx`, `txt`, `md`, `rtf`, `html` | Formato do arquivo importado |
| `provedor` | `voz_iphone`, `openai`, `gemini`, `elevenlabs` | Quem gera a voz |
| `status_geracao` | `pendente`, `gerando`, `pausada`, `concluida`, `falhou`, `cancelada` | Ciclo de vida da geração (seção 12.1) |
| `status_trecho` | `pendente`, `gerando`, `pronto`, `falhou` | Ciclo de vida do trecho (seção 12.2) |
| `estado_leitura` | `nao_ouvido`, `em_andamento`, `concluido` | Progresso de escuta do item |
| `formato_audio` | `m4a`, `mp3`, `wav` | Formato do arquivo do trecho |

### 7.2 Entidades

#### `ItemBiblioteca`
| Campo | Tipo | Nulo | Default | Observação |
|---|---|---|---|---|
| `id` | UUID | não | gerado | `@Attribute(.unique)` |
| `titulo` | String | não | — | Extraído ou nome do arquivo; editável |
| `autor` | String | sim | — | Nulo quando a fonte não informa |
| `origem` | origem_item | não | — | |
| `urlOrigem` | String | sim | — | Nulo para documento |
| `dominio` | String | sim | — | Ex.: `alexandresiqueira.substack.com`; nulo para documento |
| `nomeArquivo` | String | sim | — | Nulo para link/compartilhamento |
| `tipoDocumento` | tipo_documento | sim | — | Nulo para link/compartilhamento |
| `texto` | String | não | — | Texto limpo (R3) que vai para a voz; `@Attribute(.externalStorage)` |
| `contagemCaracteres` | Int | não | — | Recalculado ao editar texto |
| `idioma` | String | sim | — | Código BCP-47 detectado (`NLLanguageRecognizer`); nulo se inconclusivo |
| `imagemCapa` | Data | sim | — | `og:image` reduzida a 300 px; nulo se não houver; `.externalStorage` |
| `estadoLeitura` | estado_leitura | não | `nao_ouvido` | R13 |
| `posicaoSegundos` | Double | não | 0 | Última posição tocada |
| `arquivado` | Bool | não | false | |
| `arquivadoEm` | Date | sim | — | Nulo enquanto não arquivado |
| `criadoEm` | Date | não | agora | |
| `atualizadoEm` | Date | não | agora | |
| `ultimaEscutaEm` | Date | sim | — | Nulo se nunca tocado |
| `geracao` | GeracaoAudio | sim | — | 0..1; nulo = só texto. Regra de exclusão: `.cascade` |

Índices: `criadoEm`, `arquivado`, `estadoLeitura`.

#### `GeracaoAudio`
| Campo | Tipo | Nulo | Default | Observação |
|---|---|---|---|---|
| `id` | UUID | não | gerado | unique |
| `item` | ItemBiblioteca | não | — | inversa de `geracao` |
| `provedor` | provedor | não | — | |
| `modelo` | String | sim | — | Nulo para `voz_iphone` |
| `vozId` | String | não | — | ID técnico da voz (ex.: `Kore`, voice_id da ElevenLabs, identifier da voz do iOS) |
| `vozNome` | String | não | — | Nome exibido |
| `status` | status_geracao | não | `pendente` | Seção 12.1 |
| `totalTrechos` | Int | não | — | |
| `trechosProntos` | Int | não | 0 | Desnormalizado para lista rápida; atualizado junto com o trecho |
| `caracteresEnviados` | Int | não | 0 | Soma dos trechos prontos (base do gasto real estimado) |
| `custoEstimadoMin` | Double | sim | — | Em USD; nulo para `voz_iphone` e ElevenLabs (usa créditos) |
| `custoEstimadoMax` | Double | sim | — | idem |
| `creditosEstimados` | Int | sim | — | Só ElevenLabs |
| `duracaoTotalSegundos` | Double | não | 0 | Soma das durações dos trechos prontos |
| `erroCodigo` | String | sim | — | Último erro (R8); nulo se não houve |
| `erroMensagem` | String | sim | — | Mensagem amigável (seção 15); nunca contém a chave |
| `iniciadaEm` | Date | não | agora | |
| `concluidaEm` | Date | sim | — | Nulo até `concluida` |
| `trechos` | [Trecho] | não | [] | `.cascade` |

#### `Trecho`
| Campo | Tipo | Nulo | Default | Observação |
|---|---|---|---|---|
| `id` | UUID | não | gerado | unique |
| `geracao` | GeracaoAudio | não | — | |
| `ordem` | Int | não | — | 0-based; unique por geração |
| `texto` | String | não | — | Texto exato enviado |
| `inicioCaractere` | Int | não | — | Offset no `ItemBiblioteca.texto` (para a transcrição) |
| `fimCaractere` | Int | não | — | exclusivo |
| `status` | status_trecho | não | `pendente` | Seção 12.2 |
| `tentativas` | Int | não | 0 | R8 |
| `arquivoAudio` | String | sim | — | Caminho relativo à pasta `Audio/`; nulo até `pronto` |
| `formato` | formato_audio | sim | — | Nulo até `pronto` |
| `duracaoSegundos` | Double | sim | — | Lida do arquivo gerado; nulo até `pronto` |
| `erroCodigo` | String | sim | — | |

#### `SessaoEscuta`
| Campo | Tipo | Nulo | Default | Observação |
|---|---|---|---|---|
| `id` | UUID | não | gerado | |
| `item` | ItemBiblioteca | sim | — | `.nullify`: apagar o item não apaga o histórico de uso |
| `dia` | Date | não | — | Meia-noite do fuso local; agrupamento da tela Uso |
| `segundosOuvidos` | Double | não | 0 | Tempo real tocado (não posição) |
| `iniciadaEm` | Date | não | agora | |

#### `RegistroGasto`
Mantém o gasto estimado mesmo depois que o item é apagado (a tela Uso não pode "desgastar").

| Campo | Tipo | Nulo | Default | Observação |
|---|---|---|---|---|
| `id` | UUID | não | gerado | |
| `provedor` | provedor | não | — | |
| `modelo` | String | sim | — | |
| `caracteres` | Int | não | — | Do trecho que ficou pronto |
| `custoEstimadoUsd` | Double | sim | — | Nulo para ElevenLabs e voz do iPhone |
| `creditosEstimados` | Int | sim | — | Só ElevenLabs |
| `criadoEm` | Date | não | agora | |

Um `RegistroGasto` é criado por trecho que fica `pronto` com provedor pago (R10).

### 7.3 Relacionamentos

```
ItemBiblioteca 1 ── 0..1 GeracaoAudio 1 ── N Trecho
ItemBiblioteca 1 ── N SessaoEscuta   (nullify ao apagar item)
RegistroGasto  (independente)
```

- Um item tem no máximo uma geração ativa; gerar de novo com outra voz substitui a anterior (R14).
- Uma geração tem um ou mais trechos, ordenados por `ordem`.

### 7.4 Exclusão

| Entidade | Estratégia | Efeito |
|---|---|---|
| ItemBiblioteca | hard delete | Apaga geração, trechos e arquivos de áudio; sessões ficam com `item = nil` |
| GeracaoAudio | hard delete (ao regenerar ou "Remover áudio") | Apaga trechos e arquivos; texto do item permanece |
| SessaoEscuta, RegistroGasto | nunca apagados pelo usuário no v1 | Base da tela Uso; ver P4 |

Arquivar não apaga nada: só oculta da Biblioteca.

### 7.5 Lógica que vive na camada de dados

Não há triggers (SwiftData). Toda regra de integridade fica em um único ponto: `LibraryRepository` (itens) e `GenerationStore` (gerações/trechos). Telas nunca escrevem direto no `ModelContext`.

| Rotina | Arquivo | O que faz |
|---|---|---|
| `LibraryRepository.save(_:)` | `Data/LibraryRepository.swift` | Valida limites (R2), recalcula `contagemCaracteres`, carimba `atualizadoEm` |
| `LibraryRepository.delete(_:)` | idem | Apaga arquivos de áudio do disco antes do registro (R14) |
| `GenerationStore.markChunkReady(_:)` | `Generation/GenerationStore.swift` | Grava arquivo/duração, incrementa `trechosProntos`, soma `caracteresEnviados` e `duracaoTotalSegundos`, cria `RegistroGasto` — numa transação |
| `GenerationStore.resumePending()` | idem | Na abertura do app, devolve trechos `gerando` para `pendente` e retoma gerações `pausada`/`gerando` (R11) |
| `AudioJanitor.sweep()` | `Data/AudioJanitor.swift` | Remove arquivos em `Audio/` sem trecho correspondente (órfãos de falha) |

### 7.6 Seed

Nenhum dado de seed. Primeiro uso começa com a Biblioteca vazia (estado vazio da seção 15).

### 7.7 Trade-offs declarados

- `trechosProntos`, `caracteresEnviados` e `duracaoTotalSegundos` são desnormalizados na geração para a lista não fazer agregação por linha. Custo: precisam ser atualizados na mesma transação (`markChunkReady`).
- Geração 0..1 por item: não guarda histórico de vozes. Simplifica armazenamento; impede comparar duas vozes do mesmo item lado a lado.

## 8. Épicos e critérios de aceite

Ordem de implementação: 8.0 → 8.11, depois 8.12, 8.13, 8.14 e 8.15 (acrescentados em 28/11/2026).

### 8.0 Guardrails e esqueleto do projeto
**Objetivo:** projeto compilando, com guardrails ativos antes de qualquer feature.
**Fluxo:** criar `project.yml` com os 4 targets e o App Group; `CLAUDE.md`; arquivos do Anexo B; arquivos do Anexo C (`.gitignore`, `LICENSE`, `CONTRIBUTING.md`, `THIRD_PARTY_NOTICES.md`, README provisório, workflows); `scripts/verify.sh`. Como o repositório é público desde o início, nada disso fica para o fim.
**Critérios de aceite:**
- [ ] `xcodegen generate && scripts/verify.sh` termina com código 0.
- [ ] O primeiro commit já contém `LICENSE`, `CONTRIBUTING.md`, `.gitignore` e os dois workflows do Anexo C; o README provisório mostra "Status: em desenvolvimento".
- [ ] `gitleaks detect` local sobre o histórico não encontra nada.
- [ ] Cada hook do Anexo B foi provocado uma vez e bloqueou com a mensagem esperada (saída colada no fechamento).
- [ ] `.xcodeproj` está no `.gitignore`; `project.yml` está versionado.

### 8.1 Modelo de dados e repositórios
**Objetivo:** `SchemaV1`, plano de migração, `LibraryRepository`, `GenerationStore`, `AudioJanitor`, store no App Group.
**Critérios de aceite:**
- [ ] Testes unitários cobrem: criar/apagar item com geração (arquivos somem do disco), `markChunkReady` atualiza os 3 campos desnormalizados e cria `RegistroGasto`, apagar item mantém `SessaoEscuta` com `item = nil`.
- [ ] A Share Extension e o app abrem o mesmo store (teste de caminho do App Group).

### 8.2 Importação e extração de texto
**Objetivo:** link, Share Extension e arquivo viram texto limpo + metadados.
**Fluxo (link):** Adicionar → colar link → Continuar → indicador "Lendo a página…" → tela Revisar e salvar.
**Fluxo (Share):** Safari → Compartilhar → Lê pra Mim → folha mínima "Salvo no Lê pra Mim" com botão OK → ao abrir o app, o item aparece na Biblioteca no topo, com selo "Novo".
**Fluxo (arquivo):** Adicionar → ícone de documento → seletor do Arquivos → tela Revisar e salvar.
**Estados:** carregando (indicador + "Cancelar"), erro (mensagens E1–E6 da seção 15), sucesso.
**Critérios de aceite:**
- [ ] URL com parâmetros de rastreamento (`utm_*`, `r=`) é salva sem eles em `urlOrigem` (R1).
- [ ] O artigo `https://alexandresiqueira.substack.com/p/testes-com-geracao-de-video-por-api` importa com título "Testes com geração de vídeo por API" e texto sem menu, rodapé ou botões de assinatura.
- [ ] PDF de 10 páginas com texto importa em menos de 3 s em iPhone 13 (alvo 17.1).
- [ ] PDF sem camada de texto mostra o erro E4 e não cria item.
- [ ] .docx com parágrafos, títulos e listas importa preservando a ordem dos parágrafos.
- [ ] Texto acima de 200.000 caracteres é recusado com E5 (R2).
- [ ] A Share Extension não usa mais de 100 MB de memória (medido no Instruments) e só grava na caixa de entrada do App Group (R4).
- [ ] Sem rede, colar link mostra E1.

### 8.3 Revisar e salvar
**Objetivo:** tela equivalente ao "Save to library" do Oyelo.
**Fluxo:** título e fonte no topo → linhas Voz (provedor · voz), Custo estimado → linhas Editar texto, Detalhes da importação → botões "Salvar" (só texto) e "Criar áudio".
**Critérios de aceite:**
- [ ] A duração estimada segue R6 e o custo segue R9, recalculados ao trocar voz ou editar texto.
- [ ] Tocar em Voz abre a escolha de provedor/voz só com provedores utilizáveis (voz do iPhone sempre; os outros só com chave válida).
- [ ] "Salvar" cria o item sem geração; "Criar áudio" cria item + geração e abre o player em estado "Preparando".
- [ ] Editar texto e salvar atualiza `contagemCaracteres`, duração e custo.
- [ ] Texto acima de 30.000 caracteres com provedor pago mostra o aviso A-CUSTO antes de criar áudio (R2).

### 8.4 Voz do iPhone
**Objetivo:** gerar áudio sem chave.
**Critérios de aceite:**
- [ ] Lista apenas vozes instaladas que falam o idioma do item (ou pt-BR quando idioma nulo), com qualidade (padrão / aprimorada / premium) indicada.
- [ ] Se só houver voz padrão, mostra a dica de como baixar vozes melhores (copy D1).
- [ ] Um artigo de 3.000 caracteres vira trechos `.m4a` tocáveis, em iOS 18 e iOS 26 (PV3).
- [ ] O botão Exportar áudio não aparece para itens gerados com voz do iPhone (R15).

### 8.5 Configuração de provedores e chaves
**Objetivo:** telas de provedor como "OpenAI" do Oyelo: Configurar chave, Obter chave, Modelo, Voz, Gerar amostra, Avançado.
**Critérios de aceite:**
- [ ] "Conectar" valida a chave com a chamada da tabela 13.4 antes de gravar; chave inválida mostra E7 e não é gravada.
- [ ] A chave gravada fica só no Keychain; a tela mostra apenas os 4 últimos caracteres (`••••a1B2`).
- [ ] "Remover chave" apaga do Keychain e, se aquele provedor era o padrão, o padrão volta para voz do iPhone.
- [ ] Modelos e vozes vêm da API do provedor (R16), com cache de 24 h; sem rede, usa o cache e mostra "Lista salva em <data>".
- [ ] "Gerar amostra" sintetiza a frase S1 (seção 15) e toca; custo da amostra é registrado em `RegistroGasto`.
- [ ] ElevenLabs mostra o saldo de créditos da conta (13.4).

### 8.6 Provedores pagos: Gemini, ElevenLabs e OpenAI
**Objetivo:** implementações de `SpeechProvider`.
**Critérios de aceite:**
- [ ] Gemini: resposta PCM 24 kHz/16 bit/mono é convertida em `.m4a` AAC 64 kbps mono (R17).
- [ ] Gemini: o texto vai com o preâmbulo da R18; nenhum áudio contém o preâmbulo lido (verificação manual em 3 artigos).
- [ ] ElevenLabs: envia `previous_text`/`next_text` dos trechos vizinhos quando o modelo aceitar (R19).
- [ ] OpenAI: implementado conforme a resposta de P1; se P1 = "fora do v1", o provedor não aparece na interface e o código fica atrás de `FeatureFlags.openAIEnabled = false`.
- [ ] Erro 401/403 interrompe a geração inteira com E7; 429 e 5xx seguem R8.
- [ ] Testes unitários com `URLProtocol` falso cobrem: sucesso, 401, 429 com retry, 500 com retry, corpo sem áudio (Gemini devolvendo texto).

### 8.7 Motor de geração
**Objetivo:** fatiar, enfileirar, gerar, retomar.
**Critérios de aceite:**
- [ ] Fatiamento segue R5: nenhum trecho passa do limite do provedor; nenhum trecho corta palavra; frases só são cortadas se sozinhas passarem do limite.
- [ ] No máximo 2 requisições simultâneas por geração e 1 geração ativa por vez (R7); outras ficam `pendente` em fila.
- [ ] Matar o app no meio de uma geração de 20 trechos e reabrir retoma do primeiro trecho não pronto sem regerar os prontos (R11).
- [ ] Em iOS 26, iniciar a geração e bloquear o aparelho: a geração continua com o progresso do sistema visível (R12).
- [ ] Pausar e retomar pelo player funcionam; cancelar apaga trechos e arquivos já gerados após confirmação.

### 8.8 Player e transcrição
**Objetivo:** mini player, tela cheia, transcrição sincronizada, tela de bloqueio.
**Critérios de aceite:**
- [ ] Item ouvido até o fim: "Tocar" recomeça do início e o mini player sai do rodapé da Biblioteca (volta ao abrir o item). *(28/11/2026, teste no aparelho)*
- [ ] Arrastar a barra de progresso leva o áudio à posição solta; o gesto de arrastar para fechar vale só no topo (alça e título). *(28/11/2026, teste no aparelho)*
- [ ] Começa a tocar quando o trecho 0 está pronto; se o trecho seguinte ainda não estiver pronto, mostra "Gerando…" e continua sozinho quando ficar.
- [ ] Barra de progresso usa a duração estimada total (R6) até a geração concluir, e a real depois.
- [ ] A frase em reprodução fica destacada e a transcrição rola sozinha; tocar numa frase pula para ela (R20).
- [ ] Velocidades 0,75 / 1 / 1,25 / 1,5 / 1,75 / 2 sem alterar o tom (`audioTimePitchAlgorithm = .timeDomain`).
- [ ] Tela de bloqueio e Central de Controle mostram título, fonte, capa e respondem a tocar/pausar/±15 s/arrastar.
- [ ] Fechar e reabrir o app retoma o item na posição salva (salva a cada 5 s e ao pausar).
- [ ] Ligação telefônica pausa e, ao terminar, não retoma sozinho.

### 8.9 Biblioteca, Uso, Armazenamento e Ajustes
**Critérios de aceite:**
- [ ] Biblioteca lista itens não arquivados, por `criadoEm` decrescente; filtros e busca por título/domínio funcionam juntos.
- [ ] Deslizar para a esquerda: Arquivar; menu de contexto: Arquivar, Apagar, Gerar de novo com outra voz, Remover áudio, Compartilhar link, Exportar áudio.
- [ ] Apagar pede confirmação (copy C2).
- [ ] Uso mostra tempo ouvido (total, hoje, semana — semana começa no domingo, fuso local), dias com escuta e gasto estimado por provedor no mês atual e total (R10).
- [ ] Armazenamento mostra o espaço de `Audio/` e "Remover todos os áudios" mantém os textos.
- [ ] Ajustes > Privacidade mostra o texto P-1 (seção 15).

### 8.10 Onboarding, exportação e polimento
**Critérios de aceite:**
- [ ] Primeiro uso mostra a apresentação (T1, copy O1–O6; 5 páginas desde o épico 8.15) com "Começar"; não aparece de novo.
- [ ] Exportar áudio gera um `.m4a` único com título como nome de arquivo e abre a folha de compartilhamento (R15).
- [ ] VoiceOver lê todos os controles do player com rótulo em português.
- [ ] Dynamic Type até AX3 sem texto cortado na Biblioteca e no Player.

### 8.11 Publicação do repositório (README final e telas)
**Objetivo:** deixar o repositório no padrão dos outros apps iOS da Dab Lab, com telas reais do app.
**Fluxo:** rodar `scripts/screenshots.sh` (seção 22.2) → PNGs em `telas/` → README final pelo modelo do Anexo C.4 → conferir links → após aprovação na App Store, trocar o status e incluir o link da loja.
**Critérios de aceite:**
- [ ] `telas/` tem os 6 PNGs da tabela 22.2, gerados pelo `LePraMimUITests` em iPhone 17, modo claro, com o conteúdo de demonstração (A13) — nenhum texto protegido por direito autoral, nenhuma chave, nenhum dado pessoal.
- [ ] README segue a ordem de seções do Anexo C.4 e todo link relativo abre (arquivo existe no repositório).
- [ ] "Créditos de terceiros" e `THIRD_PARTY_NOTICES.md` listam Readability.js (Apache-2.0, com o texto da licença em `LePraMim/Resources/Readability/LICENSE`) e ZIPFoundation (MIT) com as versões usadas.
- [ ] Os comandos da seção "Como rodar" do README funcionam numa cópia limpa do repositório (`git clone` em pasta nova → `xcodegen generate` → build → test), sem passo escondido.
- [ ] Workflow de segredos passa no último commit; um PR aberto por outra conta de teste é fechado com o comentário padrão.
- [ ] Ao publicar na App Store: status vira "Publicado na App Store (iOS)" e o link "Baixar na App Store" entra logo abaixo do subtítulo.

### 8.12 Compartilhar de outros apps *(acrescentado em 28/11/2026)*
**Objetivo:** o Lê pra Mim aparece e funciona no Compartilhar de apps que mandam o link dentro de um texto (X, LinkedIn) ou como link (Substack, Medium).
**Fluxo:** app → Compartilhar → Lê pra Mim → "Salvo no Lê pra Mim" → item no topo da Biblioteca com selo "Novo" (mesmo caminho da R4).
**Critérios de aceite:**
- [ ] Texto compartilhado com um link http(s) dentro grava a caixa de entrada com esse link (R23); sem link, mostra SH2.
- [ ] Link compartilhado como URL, texto ou dados funciona igual.
- [ ] Os links dos formatos de Substack, Medium, X e LinkedIn são reconhecidos (testes com exemplos escritos para o teste).
- [ ] Página que exige login vira item com o aviso de texto curto (E3) ao abrir, sem erro (manual, com os apps).

### 8.13 Importar links em lote *(acrescentado em 28/11/2026)*
**Objetivo:** criar vários itens de uma vez a partir de um arquivo com um link por linha.
**Fluxo:** Adicionar → documento → arquivo `.txt`/`.csv` que é uma lista de links (R24) → T23 Importar links ("N links encontrados", avisos B2/B3, [Importar]) → progresso B5 com Cancelar → resultado B6 → Biblioteca com os itens novos (selo "Novo").
**Critérios de aceite:**
- [ ] Arquivo em que as linhas não vazias são links abre a T23; arquivo de texto comum continua sendo importado como documento.
- [ ] No máximo 20 links por arquivo; links repetidos (depois da R1) contam uma vez; links que já estão na biblioteca são pulados.
- [ ] Cada link vira um item `link` só com texto, sem gerar áudio (princípio 5), na ordem do arquivo; falhas são contadas e não param o lote.
- [ ] Cancelar para depois do link em andamento; o que já entrou fica.

### 8.14 Ouvir hoje *(acrescentado em 28/11/2026)*
**Objetivo:** montar, antes de sair, uma lista de textos que tocam em sequência, sem mexer no celular no caminho.
**Fluxo:** Biblioteca → menu do item (ou … do player) → "Adicionar ao Ouvir hoje" → cartão "Ouvir hoje" no topo da Biblioteca → "Tocar tudo" → no fim de cada item, o próximo começa sozinho.
**Critérios de aceite:**
- [ ] Uma única fila, guardada no App Group, sem mudar o schema; o item entra uma vez só, no fim.
- [ ] Item sem áudio, ao entrar, gera com a voz padrão: voz do iPhone direto; voz paga abre a Revisar com o custo, e "Cancelar" deixa o item na fila "Sem áudio".
- [ ] "Tocar tudo" toca na ordem; no fim de um item, passa ao próximo com áudio (itens sem geração são pulados); se o próximo ainda gera, espera (G2); no fim da fila, para.
- [ ] Item já ouvido toca do início; os outros, da posição salva. Itens ouvidos continuam na fila.
- [ ] Na tela de bloqueio e nos fones, próximo/anterior trocam de item só com a fila tocando.
- [ ] T24: reordenar arrastando, remover deslizando, "Limpar lista" com confirmação (OH6); limpar não apaga itens nem áudio.
- [ ] Apagar ou arquivar tira o item da fila.

### 8.15 Apresentação no primeiro uso *(acrescentado em 28/11/2026)*
**Objetivo:** mostrar, na primeira abertura, o que o app faz: textos de qualquer lugar, sua própria voz de IA, Ouvir hoje e o player.
**Fluxo:** primeira abertura → 5 páginas (O1–O5), arrastando para o lado ou com "Continuar" → "Começar" (ou "Pular" a qualquer momento) → Biblioteca. Ajustes > Sobre > "Ver apresentação" abre de novo.
**Critérios de aceite:**
- [ ] 5 páginas na ordem O1–O5, com a copy da seção 15; a página 1 é a boas-vindas com a onda animada.
- [ ] "Pular" em todas as páginas menos a última; o botão principal é "Continuar" até a 4ª e "Começar" na 5ª.
- [ ] Aparece só no primeiro uso; "Ver apresentação" no Sobre abre de novo, sem mudar mais nada.
- [ ] Com "Reduzir movimento", nada se anima; em letras grandes (até AX3), as páginas rolam em vez de cortar o texto.

## 9. Fluxos principais ponta a ponta

### 9.1 Primeiro artigo sem chave
1. Abre o app → boas-vindas → Biblioteca vazia.
2. No Safari, Compartilhar → Lê pra Mim → "Salvo".
3. Volta ao app → item no topo com selo Novo → toca no item → Revisar e salvar (voz padrão: voz do iPhone, custo "Grátis") → Criar áudio.
4. Player abre, toca em ~2 s.
**Exceção:** página com paywall → texto curto demais (< 300 caracteres) → aviso E3 com opção "Salvar mesmo assim".

### 9.2 Conectar Gemini e gerar um PDF longo
1. Ajustes → Voz → Google Gemini → Configurar chave → colar → Conectar → validada.
2. Ajustes → Voz → Provedor padrão = Google Gemini.
3. Adicionar → documento → PDF de 25.000 caracteres → Revisar (≈ 28 min, custo ≈ US$ 0,6–1,1) → Criar áudio.
4. Bloqueia o aparelho → geração continua (iOS 26) → ouve no carro.
**Exceção:** cota estourada (429 repetido) → geração vai para `pausada`, notificação local "Geração pausada" (só se a pessoa autorizou notificações) → retoma ao tocar "Tentar de novo".

### 9.3 Trocar a voz de um item
Menu de contexto → Gerar de novo com outra voz → escolhe voz → vê custo → Criar áudio → o player para a voz antiga e começa do início com a nova quando o primeiro trecho dela estiver pronto (R14).

## 10. Inventário de telas

| # | Tela | Mostra | Ações | Lê | Escreve |
|---|---|---|---|---|---|
| T1 | Apresentação (primeiro uso) | 5 páginas (O1–O5); a 1 tem a onda animada | Pular, Continuar, Começar, arrastar para o lado | — | UserDefaults |
| T2 | Biblioteca | Lista de itens (capa, título, domínio, duração, progresso, status de geração), filtros, busca, mini player | Abrir item, adicionar (+), arquivar, menu de contexto, Ajustes | ItemBiblioteca, GeracaoAudio | ItemBiblioteca |
| T3 | Adicionar | Campo "Cole um link"; botões: colar, documento, com legenda embaixo (A1b) | Continuar, Cancelar | — | — |
| T4 | Lendo a página | Indicador e domínio | Cancelar | — | — |
| T5 | Revisar e salvar | Título, duração, fonte, Voz, Custo estimado, Editar texto, Detalhes da importação | Salvar, Criar áudio, Cancelar | Preferências, Keychain (existência) | ItemBiblioteca, GeracaoAudio, Trecho |
| T6 | Escolher voz (folha) | Provedores utilizáveis e vozes | Selecionar, ouvir amostra | cache de vozes | — |
| T7 | Editar texto | Editor de texto simples | Salvar, Cancelar | ItemBiblioteca | ItemBiblioteca |
| T8 | Detalhes da importação | Método, URL, arquivo, caracteres, idioma, data | Abrir URL no Safari | ItemBiblioteca | — |
| T9 | Custo estimado (detalhe) | Fórmula (R9), preços de referência e data, aviso de estimativa | — | TabelaPrecos | — |
| T10 | Player (tela cheia) | Título, fonte, transcrição sincronizada, progresso, controles, volume, AirPlay, velocidade, status de geração | Voltar ao início (28/11/2026), tocar/pausar, ±15 s, arrastar, velocidade, pausar/retomar/cancelar geração, menu (…) | ItemBiblioteca, GeracaoAudio, Trecho | ItemBiblioteca (posição, estado), SessaoEscuta, GeracaoAudio |
| T11 | Mini player | Capa, título, progresso, tocar/pausar | Abrir T10 | — | — |
| T12 | Ajustes | Seções Voz, Biblioteca, Aparência, Reprodução, Sobre | Navegar | Preferências | Preferências |
| T13 | Provedor (OpenAI / Gemini / ElevenLabs) | Status da chave, Obter chave, Modelo, Voz, Gerar amostra, Avançado, créditos (ElevenLabs) | Configurar/remover chave, escolher modelo/voz, amostra | Keychain, cache | Keychain, Preferências, RegistroGasto |
| T14 | Configurar chave | Campo seguro, colar | Conectar | — | Keychain |
| T15 | Avançado (por provedor) | Instruções de estilo (OpenAI/Gemini), estabilidade e similaridade (ElevenLabs) | Editar | Preferências | Preferências |
| T16 | Voz do iPhone | Vozes instaladas pt-BR por qualidade, dica D1 | Selecionar, amostra | AVSpeechSynthesisVoice | Preferências |
| T17 | Uso | Tempo ouvido (total, hoje, semana, dias), gasto estimado por provedor (mês, total) | — | SessaoEscuta, RegistroGasto | — |
| T18 | Armazenamento | Espaço ocupado, nº de itens com áudio | Remover todos os áudios | GeracaoAudio | GeracaoAudio, Trecho |
| T19 | Arquivados | Lista de arquivados | Desarquivar, apagar | ItemBiblioteca | ItemBiblioteca |
| T20 | Privacidade | Texto P-1 | — | — | — |
| T21 | Sobre | Texto SO1 (o que o app faz e "traga sua própria voz de IA", 28/11/2026), versão, link do repositório, créditos (Readability.js, ZIPFoundation) | Abrir links | — | — |
| T22 | Share Extension | "Salvo no Lê pra Mim" / erro | OK | — | Caixa de entrada do App Group |
| T24 | Ouvir hoje (folha, R25) | Itens da fila na ordem, com estado (pronto, gerando, sem áudio, ouvido) | Tocar num item, Tocar tudo, arrastar, deslizar para remover, Limpar lista, OK | ItemBiblioteca, GeracaoAudio | — (a fila fica no App Group) |
| T23 | Importar links (folha) | Quantidade de links, avisos de limite e de repetidos, progresso, resultado | Importar, Cancelar, OK | ItemBiblioteca (urlOrigem) | ItemBiblioteca |

## 11. Regras de negócio

| # | Regra | Valor / comportamento | Onde |
|---|---|---|---|
| R1 | Limpeza de URL | Remove `utm_*`, `r`, `ref`, `fbclid`, `gclid`, `mc_cid`, `mc_eid`; mantém o resto | `Import/URLCleaner` |
| R2 | Limites de texto | Mínimo 1 caractere útil para salvar; < 300 caracteres em link → aviso E3 com "Salvar mesmo assim"; > 30.000 com provedor pago → aviso A-CUSTO; > 200.000 → recusa E5 | `LibraryRepository` + T5 |
| R3 | Limpeza de texto antes da voz | Normaliza espaços e quebras; remove URLs soltas, marcas de nota (`[1]`, `¹`), linhas só com símbolos, cabeçalho/rodapé repetido de PDF (linha idêntica em ≥ 50% das páginas); títulos viram parágrafo próprio terminado em ponto | `Import/TextCleaner` |
| R4 | Share Extension | Grava `{url, html?, titulo?, recebidoEm}` em JSON na pasta `Inbox/` do App Group; não extrai nem gera; o app processa a caixa ao ficar ativo, em ordem de chegada | Extensão + `Import/InboxProcessor` |
| R5 | Fatiamento | Limite por trecho: voz do iPhone 2.000; OpenAI 1.500; Gemini 1.500; ElevenLabs 2.500 caracteres. Junta parágrafos inteiros até o limite; parágrafo maior que o limite é dividido em frases (`NLTokenizer(.sentence)`); frase maior que o limite é dividida no último `,`/`;`/`:` antes do limite, e na falta deles no último espaço | `Generation/Chunker` |
| R6 | Duração estimada | `caracteres / 900` minutos a 1× (≈ 150 palavras/min em pt-BR), arredondada para cima em minutos; < 1 min mostra "1 min" | `Domain/Estimates` |
| R7 | Concorrência | 1 geração ativa por vez no app; até 2 trechos em paralelo dentro dela; os trechos ficam prontos em qualquer ordem, mas o player só avança em ordem | `Generation/GenerationQueue` |
| R8 | Erros e tentativas | 429 e 5xx e timeout (60 s): até 3 tentativas com espera 2 s, 6 s, 18 s (ou o `Retry-After`, se maior). Esgotou → trecho `falhou` e geração `pausada` (não `falhou`), com E8. 401/403 → geração `falhou` imediatamente com E7, sem novas tentativas. 400 com texto rejeitado → trecho `falhou`, geração `pausada`, E9. Gemini devolvendo texto em vez de áudio conta como 5xx | `Generation/RetryPolicy` |
| R9 | Custo estimado | Voz do iPhone: "Grátis". OpenAI e Gemini: `minutos (R6) × preço por minuto` da `TabelaPrecos`, exibido como faixa `× 0,8` a `× 1,3`, em US$ com 2 casas. ElevenLabs: créditos = `caracteres × multiplicador do modelo` (1,0 padrão; 0,5 Flash/Turbo), exibido como "≈ N créditos" + saldo da conta | `Domain/Estimates`, `Providers/TabelaPrecos` |
| R10 | Registro de gasto | Um `RegistroGasto` por trecho pronto em provedor pago e por amostra; o gasto usa a mesma fórmula da R9 (ponto médio) sobre os caracteres do trecho. A tela Uso soma por provedor; mês = mês civil local | `GenerationStore.markChunkReady` |
| R11 | Retomada | Ao abrir o app: trechos `gerando` voltam para `pendente`; gerações `gerando` retomam sozinhas; `pausada` só retoma por ação da pessoa | `GenerationStore.resumePending` |
| R12 | Segundo plano | iOS 26+: ao tocar "Criar áudio", submete `BGContinuedProcessingTask` com título = título do item e progresso = trechos prontos / total. iOS 18–25: `beginBackgroundTask`; ao expirar, geração fica `gerando` e retoma por R11 | `Generation/BackgroundRunner` |
| R13 | Estado de leitura | `em_andamento` ao passar de 10 s tocados; `concluido` ao chegar a 95% da duração ou ao fim; voltar ao início não desmarca `concluido` | `Player/PlaybackTracker` |
| R14 | Regerar com outra voz | Cria nova geração; a antiga deixa de tocar na hora (o player mostra "Preparando o áudio…" e "Tocar" não volta para a voz antiga) e continua guardada até o trecho 0 da nova ficar pronto; então a antiga e seus arquivos são apagados, a posição volta a 0 e o player começa sozinho com a voz nova. Se a troca pausar por erro ou for cancelada, a voz antiga volta a tocar. *(revisada em 28/11/2026 após teste no aparelho: tocar a voz antiga enquanto a nova é gerada ficava estranho)* | `GenerationStore`, `PlayerController` |
| R15 | Exportar áudio | Só com geração `concluida` e provedor ≠ `voz_iphone`; concatena trechos em um `.m4a` AAC 64 kbps no diretório temporário; nome `<titulo sanitizado>.m4a` (máx. 80 caracteres); apaga o temporário ao fechar a folha | `Export/AudioExporter` |
| R16 | Catálogo de modelos e vozes | Vem da API do provedor; cache de 24 h por provedor em arquivo JSON no App Group. Gemini: modelos cujo nome contém `tts`; padrão = o mais recente "flash-lite" disponível, e na falta dele o mais recente "flash" (decisão de 27/11/2026: Flash-Lite é o feito para leitura em voz alta e custa menos). OpenAI: modelos aceitos pelo endpoint em uso (P1). ElevenLabs: modelos com `can_do_text_to_speech = true`; padrão `eleven_multilingual_v2`; vozes da conta. Voz padrão: Gemini `Kore`; OpenAI `marin`; ElevenLabs a primeira voz da conta | `Providers/*Catalog` |
| R17 | Formato de saída | OpenAI: `aac`. ElevenLabs: `mp3_44100_128`. Gemini: PCM → `.m4a` AAC 64 kbps mono. Voz do iPhone: buffers `Float32` → `.m4a` AAC 64 kbps mono | Provedores |
| R18 | Preâmbulo Gemini | Modelos anteriores ao 3.8: envia "Leia em voz alta, em português do Brasil, com ritmo natural de narração, exatamente o texto após a linha TEXTO:. Não acrescente nada.\nTEXTO:\n<trecho>"; se o idioma detectado não for pt, troca "português do Brasil" pelo nome do idioma. **Gemini 3.8 em diante: envia só o trecho**, porque o modelo lê o campo de texto ao pé da letra e falava o preâmbulo (visto no aparelho em 28/11/2026; doc da Google: texto "strictly as a verbatim transcript"). Nesses modelos, as instruções de estilo da T15 ficam sem efeito até o app passar a usar o campo `speech_metadata.style` da API de interações (pendência registrada) | `Providers/GeminiProvider` |
| R19 | Continuidade ElevenLabs | Envia `previous_text` (até 500 caracteres finais do trecho anterior) e `next_text` (até 500 iniciais do seguinte) quando o modelo aceitar | `Providers/ElevenLabsProvider` |
| R20 | Sincronia da transcrição | Dentro de cada trecho, o tempo de cada frase é proporcional ao número de caracteres da frase sobre o total do trecho, aplicado à duração real do trecho. Destaque por frase. Não é automático nem exato por palavra | `Player/TranscriptTimeline` |
| R21 | Pular | ±15 s; atravessa limites de trecho | `Player` |
| R22 | Idioma | Detectado com `NLLanguageRecognizer` sobre os primeiros 2.000 caracteres; confiança < 0,6 → nulo, trata como pt-BR | `Import/LanguageDetector` |
| R23 | Link no Compartilhar | A extensão aceita URL, página do Safari e texto; de texto, usa o primeiro link `http(s)` (detector de links do sistema), sem pontuação final; R1 se aplica no processamento | `Shared/SharedLinkExtractor` |
| R24 | Lista de links | Arquivo `.txt`/`.csv` é lista de links quando todas as linhas não vazias são um link (em `.txt`, a linha inteira; em `.csv`, a primeira coluna, respeitando aspas, com uma linha de cabeçalho aceita). Até 20 links novos por arquivo (os primeiros do arquivo, depois de pular os que já estão na biblioteca); repetidos depois da R1 contam uma vez; links já na biblioteca (mesmo `urlOrigem`) são pulados. Um link por vez; item salvo mesmo com texto curto (E3, como no Compartilhar); falha conta e segue | `Import/LinkListParser`, `Import/BatchImporter` |
| R25 | Ouvir hoje | Uma única fila de ids de itens, em ordem, no `UserDefaults` do App Group (sem mudar o schema). Entrar: no fim, sem duplicar; item sem geração gera com a voz padrão (voz do iPhone direto, voz paga pela Revisar com custo). Tocar: na ordem; item já ouvido do início, os outros da posição salva; no fim de um item, o próximo com geração (G2 se ainda gera); no fim da fila, para. Próximo/anterior no centro de controle só com a fila tocando; "anterior" depois de 3 s volta ao início do item. Itens ouvidos ficam na fila. Apagar ou arquivar tira da fila; "Limpar lista" só esvazia a fila | `Data/ListenTodayStore`, `Player/PlayerController`, `Features/ListenToday` |
| R26 | Última voz usada | "Criar áudio" (novo, existente ou troca de voz) grava a voz escolhida como voz padrão (Ajustes > Voz padrão). O próximo texto, a fila Ouvir hoje e a Revisar já sugerem essa voz; se a chave do provedor sumir ou a voz do iPhone não falar o idioma do item, vale a regra de sempre (voz do iPhone). *(28/11/2026, pedido após teste no aparelho)* | `Features/Review/ReviewModel` |

O que **não** é automático: o app nunca troca de provedor sozinho quando um falha; nunca gera áudio sem a pessoa tocar em "Criar áudio"; nunca apaga áudio por falta de espaço.

## 12. Máquinas de estado

### 12.1 GeracaoAudio

| De | Para | Gatilho |
|---|---|---|
| pendente | gerando | Fila libera (R7) |
| gerando | concluida | Todos os trechos `pronto` |
| gerando | pausada | Pessoa pausa; ou trecho esgota tentativas (R8) |
| pausada | gerando | Pessoa toca "Retomar"/"Tentar de novo" |
| gerando / pausada | falhou | 401/403 (R8) |
| falhou | gerando | Pessoa toca "Tentar de novo" após corrigir a chave |
| qualquer ≠ concluida | cancelada | Pessoa cancela (com confirmação C3) → trechos e arquivos apagados, geração removida em seguida |

Proibido: `concluida` → qualquer outro (regerar cria geração nova).

### 12.2 Trecho

| De | Para | Gatilho |
|---|---|---|
| pendente | gerando | Requisição enviada |
| gerando | pronto | Áudio gravado e duração lida |
| gerando | pendente | Falha com tentativa restante; ou app encerrado (R11) |
| gerando | falhou | Tentativas esgotadas, 400 ou 401/403 |
| falhou | pendente | Geração retomada |

## 13. Contratos de API e módulos

Formato exato dos corpos deve ser conferido na documentação oficial no momento da implementação (PV1, PV2). Abaixo, o contrato esperado.

### 13.1 OpenAI (condicionado a P1)
- `POST https://api.openai.com/v1/audio/speech` — header `Authorization: Bearer <chave>`; corpo `{ "model", "input", "voice", "response_format": "aac", "instructions"? }`. Resposta: bytes de áudio.
- Endpoint deixa de existir em 06/01/2027 (PV1).

### 13.2 Gemini
- `POST https://generativelanguage.googleapis.com/v1beta/models/<modelo>:generateContent` — header `x-goog-api-key: <chave>`; corpo `{ "contents":[{"parts":[{"text": <R18>}]}], "generationConfig": { "responseModalities":["AUDIO"], "speechConfig": { "voiceConfig": { "prebuiltVoiceConfig": { "voiceName": "<voz>" } } } } }`.
- Resposta: `candidates[0].content.parts[0].inlineData.data` = PCM base64, 24 kHz, 16 bit, mono.
- Lista de modelos: `GET .../v1beta/models` (paginado).
- Vozes: lista fixa de 30 nomes (Zephyr, Puck, Charon, Kore, …) em `Providers/GeminiVoices.swift`, conferida contra a documentação na implementação.

### 13.3 ElevenLabs
- `POST https://api.elevenlabs.io/v1/text-to-speech/<voice_id>?output_format=mp3_44100_128` — header `xi-api-key`; corpo `{ "text", "model_id", "previous_text"?, "next_text"?, "voice_settings"? }`.
- Vozes: `GET /v2/voices`. Modelos: `GET /v1/models`. Saldo: `GET /v1/user/subscription` (`character_count`, `character_limit`).

### 13.4 Validação de chave

| Provedor | Chamada | Válida se |
|---|---|---|
| OpenAI | `GET /v1/models` | 200 |
| Gemini | `GET /v1beta/models?pageSize=1` | 200 |
| ElevenLabs | `GET /v1/user/subscription` | 200 |

### 13.5 Módulos internos

| Módulo | Responsabilidade |
|---|---|
| `Import/` | `URLCleaner`, `ArticleExtractor` (WKWebView + Readability), `PDFExtractor`, `DocxExtractor`, `PlainExtractor`, `TextCleaner`, `LanguageDetector`, `InboxProcessor` |
| `Providers/` | `SpeechProvider`, 4 implementações, `KeychainStore`, `ProviderCatalog`, `TabelaPrecos` |
| `Generation/` | `Chunker`, `GenerationQueue`, `RetryPolicy`, `GenerationStore`, `BackgroundRunner` |
| `Player/` | `PlayerController`, `TranscriptTimeline`, `NowPlayingBridge`, `PlaybackTracker` |
| `Export/` | `AudioExporter` |
| `Data/` | `SchemaV1`, `MigrationPlan`, `LibraryRepository`, `AudioJanitor` |
| `Features/` | Telas por feature (Library, Add, Review, Player, Settings, Usage, Storage) |

## 14. Relatórios, exportação e importação

| Exportação | Formato | Nome | Observação |
|---|---|---|---|
| Áudio do item | `.m4a` AAC 64 kbps mono, um arquivo | `<titulo sanitizado>.m4a`, máx. 80 caracteres, sem `/ \ : * ? " < > |` | R15; metadados: título, artista = domínio ou nome do arquivo |

Importação aceita (UTType): `com.adobe.pdf`, `org.openxmlformats.wordprocessingml.document`, `public.plain-text`, `net.daringfireball.markdown`, `public.rtf`, `public.html`. Um arquivo por vez no v1.

## 15. Copy e tom de voz

Tom: direto, frases curtas, sem exclamações de marketing. Conteúdo final, não placeholder.

| ID | Onde | Texto |
|---|---|---|
| O1 | Apresentação, página 1 (boas-vindas) | **Lê pra Mim** / Transforme artigos e documentos em áudio, para ouvir quando não dá para ler. / Seus textos ficam no seu iPhone. *(revisada em 28/11/2026, épico 8.15: a frase das chaves foi para a O3)* |
| O2 | Apresentação, página 2 | **Traga qualquer texto** / Cole um link, escolha um PDF, Word ou arquivo de texto, ou compartilhe direto do Safari, Substack, Medium, X e LinkedIn. Dá até para importar uma lista de links de uma vez. *(28/11/2026: "ePub" trocado por "arquivo de texto" — o app não importa ePub, seção 3)* |
| O3 | Apresentação, página 3 | **Traga sua própria voz de IA** / Comece de graça com a voz do iPhone. Para vozes mais naturais, conecte sua chave da OpenAI, do Google Gemini ou da ElevenLabs e pague direto ao provedor só o que usar. Não gostou? Gere de novo com outra voz. |
| O4 | Apresentação, página 4 | **Ouvir hoje** / Monte a lista do dia e ouça tudo em sequência, no trânsito ou no transporte público, sem mexer no celular. |
| O5 | Apresentação, página 5 | **Ouça do seu jeito** / Acompanhe o texto destacado enquanto ouve, mude a velocidade, exporte o áudio e compartilhe o link do artigo. |
| O6 | Apresentação, botões | [Pular] · [Continuar] · [Começar] (na última) · "Ver apresentação" em Ajustes > Sobre |
| V1 | Biblioteca vazia | **Nada para ouvir ainda** / Toque em + para colar um link ou escolher um documento. Você também pode compartilhar uma página do Safari com o Lê pra Mim. |
| V2 | Arquivados vazio | Nenhum item arquivado. |
| A1 | Adicionar — campo | Cole um link |
| SO1 | Sobre (T21), pedido de 28/11/2026 | O Lê pra Mim transforma artigos e documentos em áudio, para você ouvir quando não dá para ler: no trânsito, no transporte público, na academia, cozinhando. / **Traga sua própria voz de IA** / Em vez de uma assinatura, você usa a voz do iPhone de graça ou conecta a sua própria chave da OpenAI, do Google Gemini ou da ElevenLabs. Você escolhe a voz, paga direto ao provedor só o que usar, e o app não fica no meio. / Seus textos ficam no seu iPhone. A chave fica no Keychain e só é enviada ao provedor que você escolheu. Sem conta, sem servidor nosso, sem rastreamento. |
| A1b | Adicionar — legendas dos botões (pedido de 28/11/2026, após teste no aparelho) | Documento · Colar |
| A2 | Lendo a página | Lendo a página… |
| S1 | Amostra de voz | Olá. Esta é a voz que vai ler seus artigos e documentos. |
| D1 | Dica vozes iPhone | Para vozes mais naturais, baixe uma voz aprimorada em Ajustes > Acessibilidade > Conteúdo Falado > Vozes > Português (Brasil). |
| CU1 | Custo — voz do iPhone | Grátis |
| CU2 | Custo — nota | Estimativa com preços de referência de <mês/ano>. A cobrança real é feita pelo provedor na sua conta. |
| A-CUSTO | Texto longo | Este texto é longo e deve custar cerca de <faixa>. Quer criar o áudio mesmo assim? [Criar áudio] [Cancelar] |
| G1 | Player gerando | Gerando áudio — parte <n> de <total> *(“parte” acrescentado em 28/11/2026 a pedido do responsável de produto)* |
| G2 | Player esperando trecho | Gerando o próximo trecho… |
| C1 | Remover chave | Remover a chave da <provedor>? Os áudios já criados continuam no app. |
| C2 | Apagar item | Apagar "<titulo>"? O texto e o áudio serão removidos deste iPhone. |
| C3 | Cancelar geração | Cancelar a geração? O que já foi gerado será descartado. O valor já cobrado pelo provedor não volta. |
| C4 | Remover todos os áudios | Remover todos os áudios? Os textos continuam na biblioteca e você pode gerar o áudio de novo. |
| E1 | Sem internet | Sem conexão. Verifique a internet e tente de novo. |
| E2 | Página não carregou | Não foi possível abrir esta página. |
| E3 | Texto curto | Encontramos pouco texto nesta página. Ela pode exigir login ou assinatura. [Salvar mesmo assim] [Cancelar] |
| E4 | PDF sem texto | Este PDF não tem texto selecionável (parece ser uma imagem escaneada). |
| E5 | Texto grande demais | Este texto passa de 200 mil caracteres. Divida o documento e importe as partes. |
| E6 | Formato | Este tipo de arquivo ainda não é aceito. |
| E7 | Chave inválida | A chave da <provedor> foi recusada. Confira a chave em Ajustes > Voz > <provedor>. |
| E8 | Limite / instabilidade | A <provedor> não respondeu depois de 3 tentativas. A geração foi pausada e nada do que já ficou pronto foi perdido. [Tentar de novo] |
| E9 | Texto recusado | A <provedor> recusou um trecho deste texto. [Ver trecho] [Pular trecho] |
| E10 | Provedor fora do ar (fora da geração: Ajustes, amostra) | A <provedor> não respondeu. Tente de novo em instantes. *(acrescentado e aprovado em 27/11/2026, épico 8.5)* |
| E11 | Modelo indisponível (RK2, 404 na geração) | O modelo escolhido não está mais disponível na <provedor>. Escolha outro em Ajustes > Voz > <provedor>. *(acrescentado em 28/11/2026 no épico 8.7; aprovado em 28/11/2026)* |
| E12 | Exportação falhou | Não foi possível exportar o áudio. Tente de novo. *(28/11/2026, texto escolhido pelo agente a pedido do responsável de produto)* |
| E13 | Conta sem saldo ou sem cota (OpenAI `insufficient_quota`, Gemini cota zero, ElevenLabs `quota_exceeded`; Ajustes, amostra e geração, que pausa sem repetir) | Sua conta na <provedor> está sem saldo ou sem cota para gerar voz. Confira o faturamento na sua conta. *(28/11/2026, aprovado pelo responsável de produto após teste no aparelho)* |
| B1 | Importar links — quantidade | <n> links encontrados (1 link encontrado) |
| B2 | Importar links — limite | Só os primeiros 20 serão importados. |
| B3 | Importar links — repetidos | <m> já estão na biblioteca e serão pulados. (1 já está na biblioteca e será pulado.) |
| B4 | Importar links — botão | Importar |
| B5 | Importar links — progresso | Importando <i> de <n>… |
| B6 | Importar links — resultado | <k> itens importados. <f> links não abriram. (1 item importado. 1 link não abriu.) — a segunda frase só aparece quando há falha |
| OH1 | Cartão e título da T24 | Ouvir hoje |
| OH2 | Subtítulo do cartão | <n> itens · <m> min (1 item · …); "cerca de <m> min" quando falta áudio |
| OH3 | Botão | Tocar tudo |
| OH4 | Menus | Adicionar ao Ouvir hoje / Remover do Ouvir hoje |
| OH5 | Botão da T24 | Limpar lista |
| OH6 | Confirmação | Limpar a lista Ouvir hoje? Os itens continuam na Biblioteca. [Limpar] [Cancelar] |
| OH7 | Player tocando a fila | Ouvir hoje · <n> de <total> |
| OH8 | Item da T24 sem áudio | Sem áudio |
| OH9 | Deslizar na T24 | Remover |
| N1 | Notificação | Geração pausada: <titulo> |
| SH1 | Share — sucesso | Salvo no Lê pra Mim |
| SH2 | Share — erro | Não foi possível salvar. Abra o Lê pra Mim e cole o link. |
| P-1 | Privacidade | O Lê pra Mim não tem servidor e não coleta dados. Seus textos e áudios ficam neste iPhone. Quando você cria um áudio com OpenAI, Gemini ou ElevenLabs, o texto é enviado direto do seu iPhone para esse provedor, usando a sua chave, e segue a política de privacidade dele. A voz do iPhone funciona sem enviar nada. Suas chaves ficam no Keychain do iPhone e não entram em backups. |
| K1 | Chave — rodapé | Sua chave fica no Keychain e é enviada só para a <provedor>. O uso da API é cobrado pelo provedor. |

Nota sobre E9 "Pular trecho": marca o trecho como pronto com 0,5 s de silêncio e segue; a transcrição mostra o trecho em cinza.

## 16. Direção visual

- **Referência:** Oyelo (prints de 25/11/2026) e apps de sistema do iOS 26 (Podcasts, Música). Visual monocromático: fundo do sistema, texto primário preto/branco, um único acento.
- **Componentes nativos, não vocabulário web:** `List` com estilo `.insetGrouped` em Ajustes e telas de provedor; `Section` com cabeçalho; `NavigationStack`; folhas (`.sheet`) com detents para Adicionar, Revisar e Escolher voz; SF Symbols; botões `.borderedProminent` em pílula para ação principal ("Criar áudio", "Conectar").
- **Tipografia:** só os estilos semânticos do sistema (`.largeTitle`, `.title2`, `.headline`, `.body`, `.callout`, `.footnote`, `.caption`). Transcrição do player em `.title2` semibold para a frase atual e `.title2` com opacidade 0,35 para as demais.
- **Cor:** acento laranja (próximo ao do Oyelo, `#F0913C` claro / `#FF9F45` escuro) só para: progresso de geração, botão de retomar, estado ativo. Cor semântica só para erro (vermelho do sistema). Player cheio usa fundo escuro com desfoque da capa.
- **Mini player:** barra flutuante acima da área segura inferior, com capa, título rolando, progresso fino, tocar/pausar e botão de fila oculto no v1.
- **Modo escuro:** obrigatório, segue o sistema; Ajustes permite forçar.
- **Reprovações automáticas:** cards com sombra pesada estilo web; gradientes decorativos; ícones que não sejam SF Symbols; texto em MAIÚSCULAS decorativas; mais de uma cor de acento.
- **Livre para o agente:** espaçamentos dentro dos padrões do sistema, animações de transição, ícone do app (provisório até o design final).
- Navegação lateral estilo App Store Connect: **não se aplica** (app mobile sem menu lateral).

## 17. Requisitos não-funcionais

| # | Requisito | Alvo |
|---|---|---|
| 17.1 | Importar PDF de 10 páginas | < 3 s em iPhone 13 |
| 17.2 | Extrair artigo por link | < 6 s em 4G, timeout 20 s |
| 17.3 | Abrir o app até Biblioteca interativa | < 1 s com 500 itens |
| 17.4 | Primeiro som após "Criar áudio" | < 4 s com Gemini/ElevenLabs em Wi-Fi; < 2 s com voz do iPhone |
| 17.5 | Offline | Biblioteca, player e itens com áudio funcionam sem rede |
| 17.6 | Acessibilidade | VoiceOver em todas as telas; Dynamic Type até AX3; área de toque ≥ 44 pt; contraste AA |
| 17.7 | Armazenamento | ≈ 0,5 MB por minuto de áudio (AAC 64 kbps); ≈ 1 MB/min para ElevenLabs mp3 |
| 17.8 | Binário | < 20 MB |
| 17.9 | Compatibilidade | iOS 18.0+, iPhone, retrato |
| 17.10 | Idioma da interface | pt-BR no v1, com String Catalog pronto para en |
| 17.11 | Bateria | Geração não mantém a tela acesa; sem polling |

## 18. Convenções de código, documentação e estrutura do repositório

- **Idioma:** entidades e propriedades SwiftData em português (A4); resto do código, tipos, funções e arquivos em inglês. A fronteira fica em `Data/`.
- **Comentários obrigatórios:** toda função, tipo, método de provedor e rotina de repositório tem comentário de cabeçalho em português dizendo o que faz, o que recebe, o que devolve e qual regra implementa (ex.: `/// Fatia o texto em trechos respeitando o limite do provedor (R5).`). Lógica não óbvia leva comentário inline.
- **Pastas:**
```
LePraMim/
  App/            (entrada, AppGroup, injeção)
  Data/           (SchemaV1, MigrationPlan, repositórios)
  Import/
  Providers/
  Generation/
  Player/
  Export/
  Features/<Feature>/   (View + ViewModel + componentes da tela)
  Resources/      (Readability.js, String Catalog, Assets)
LePraMimShare/
LePraMimTests/
  Fixtures/       (PDF, DOCX, HTML de teste — só conteúdo de domínio público ou escrito para o teste)
LePraMimUITests/  (ScreenshotTests)
scripts/verify.sh
scripts/screenshots.sh
plans/
design/           (export do Claude Design)
telas/            (PNGs do README — seção 22.2)
docs/teste-manual.md
.github/workflows/close-prs.yml
.github/workflows/segredos.yml
project.yml
spec.md
modelo-le-pra-mim.dbml
prompt-design-le-pra-mim.md
CLAUDE.md
README.md
DOCUMENTACAO-TECNICA.md
REVIEW.md
LICENSE
CONTRIBUTING.md
THIRD_PARTY_NOTICES.md
.gitignore
.claude/
```
- **Documentação viva:** README público no modelo do Anexo C.4 (seção 18.2); `DOCUMENTACAO-TECNICA.md` (seção 19); `CLAUDE.md`. Os três são atualizados no mesmo commit da mudança que os afeta.
- **`CLAUDE.md`:** convenções, mapa da arquitetura, comandos de verificação com exemplo de saída saudável, pegadinhas (o repositório é público — tudo que for escrito em commit, plano ou comentário é lido por qualquer pessoa; Keychain `AfterFirstUnlockThisDeviceOnly`; nunca logar chave; schema publicado é imutável; Gemini devolve PCM sem cabeçalho; `AVSpeechSynthesizer.write` em Float32). Cabe em uma página. Erro repetido duas vezes vira linha em "Pegadinhas".
- **Variáveis de ambiente:** nenhuma. Não há segredo do publicador. Chaves são da pessoa usuária e entram em tempo de execução.
- **Sem dependências além de:** ZIPFoundation (SPM) e Readability.js (arquivo embarcado com licença). Qualquer dependência nova exige atualização deste spec.

### 18.1 Guardrails executáveis

| Regra | Seção | Mecanismo |
|---|---|---|
| Chave de API nunca escrita no código, em UserDefaults/AppStorage, SwiftData ou log | 0, 20.2 | Hook `guard-secrets.sh` |
| Schema SwiftData publicado é imutável | 7 | Hook `guard-schema.sh` |
| Teste não se edita durante correção | 22.1 | Hook `guard-tests.sh` |
| Nenhum SDK de analytics, telemetria ou backend | 0, 20 | Hook `guard-no-telemetry.sh` |
| Critérios de aceite, regras R1–R22, copy | 8, 11, 15 | `verifier` + `REVIEW.md` |
| Convenções de idioma e comentários | 18 | `CLAUDE.md` + `REVIEW.md` |
| Nenhuma chave, certificado ou dado pessoal no repositório público | 18.2, 20.5 | Hook `guard-secrets.sh` (agente) + workflow `segredos.yml` com gitleaks (todo push) + `.gitignore` do Anexo C |
| Pull request externo não entra | 18.2 | Workflow `close-prs.yml` |

Conteúdo no Anexo B.

### 18.2 Publicação no GitHub

O repositório segue o padrão já usado nos apps iOS públicos da Dab Lab (Carne Assada, Leitor.md, O que eu ando lendo, Bilhete, Hora do Remédio, Manda em PDF):

| Item | Decisão |
|---|---|
| Visibilidade | Público desde o primeiro commit |
| Licença | Leitura e estudo, todos os direitos reservados — texto idêntico ao dos outros apps (Anexo C.1). Ver A10 |
| Contribuições | Issues bem-vindas; pull requests não são aceitos (Anexo C.2) |
| PR externo | Fechado automaticamente por `close-prs.yml` com `pull_request_target`, sem baixar nem rodar o código do PR (Anexo C.3) |
| Segredos | `segredos.yml` roda gitleaks em todo push e PR; `.gitignore` bloqueia `.env*`, `*.p8`, `*.p12`, `*.mobileprovision`, `secrets/` (Anexo C.5) |
| README | Modelo do Anexo C.4, em português, com fileira de telas no topo |
| Telas | 6 PNGs em `telas/`, gerados automaticamente (seção 22.2); README aponta para eles com `width="180"` |
| Terceiros | `THIRD_PARTY_NOTICES.md` + seção "Créditos de terceiros" no README; licença do Readability.js junto do arquivo embarcado |
| Arquivos de trabalho públicos | `spec.md`, `modelo-le-pra-mim.dbml`, `prompt-design-le-pra-mim.md`, `plans/`, `CLAUDE.md`, `REVIEW.md` e `.claude/` ficam versionados — mostram como o app foi construído, como nos outros repositórios |
| Fora do repositório | Export bruto do Claude Design acima de 1 MB (vai em `design/` só o que o README ou o código usam), certificados, perfis de provisionamento, notas internas de App Review com dados de conta |
| Time de assinatura | `DEVELOPMENT_TEAM` no `project.yml` é o da conta Dab Lab; o README explica que quem clona troca pelo próprio para rodar em aparelho |

**O que o README precisa dizer sobre a chave de API**, porque é o que quem chega ao repositório mais vai perguntar: o app não tem servidor; a chave é da pessoa, fica no Keychain e vai só para o provedor; o repositório não contém nenhuma chave e o desenvolvimento não precisa de chave (a voz do iPhone cobre todos os fluxos, e os provedores pagos são testados com `URLProtocol` falso).

## 19. Documento de documentação técnica (entregável)

Ao fim da implementação, gerar `DOCUMENTACAO-TECNICA.md` em português, descrevendo o sistema como ficou:

1. Modelo de dados explicado — cada entidade, cada campo em linguagem de negócio, valores dos enums.
2. Relacionamentos e cardinalidades no vocabulário do produto.
3. Regras que vivem na camada de dados — cada rotina de `LibraryRepository`, `GenerationStore`, `AudioJanitor`, com nome exato, quando roda e o que faz (no lugar de triggers/políticas).
4. Mapa tela → entidades lidas/escritas e rotinas usadas.
5. Lógica das funcionalidades por tela — validações, o que grava, o que calcula e onde, o que aparece em erro.
6. Divergências em relação a este spec, com motivo.

Inclui também: tabela de provedores (endpoint, modelo padrão, formato), e como atualizar a `TabelaPrecos`.

Regra: toda mudança em schema, rotina de dados, provedor ou lógica de tela atualiza este documento no mesmo commit.

## 20. Privacidade, segurança e conformidade

### 20.1 Dados
| Dado | Onde fica | Quem acessa | Retenção |
|---|---|---|---|
| Textos, áudios, metadados | App Group local | Só o app e a extensão | Até a pessoa apagar ou desinstalar |
| Histórico de escuta e gasto | SwiftData local | Só o app | Até desinstalar (P4) |
| Chaves de API | Keychain, `ThisDeviceOnly` | Só o app (o target da extensão não acessa) | Até remover a chave ou desinstalar |
| Texto enviado para gerar | Provedor escolhido | Provedor, conforme a política dele | Fora do controle do app — informado em P-1 |

- Privacy Nutrition Label da App Store: **Data Not Collected**.
- Sem analytics, sem crash reporter de terceiros (usar só o que a Apple já oferece ao desenvolvedor via App Store Connect, com consentimento do sistema).
- LGPD: o publicador não trata dado pessoal; o app é ferramenta local. A transferência ao provedor é feita pela pessoa, com a chave dela, e é informada antes do primeiro uso de provedor pago (P-1 também aparece como rodapé K1 na tela de chave).
- Documentos podem conter dado sensível (contratos, exames). Por isso: nada de cópia em pasta compartilhada fora do App Group; `Inbox/` é limpo após processar; temporários de exportação apagados ao fechar a folha.

### 20.2 Chaves
- Keychain com `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, `kSecAttrService = "lepramim.<provedor>"`.
- A chave só sai do Keychain para montar o header da requisição ao host oficial do provedor (seção 4). Nenhum outro host recebe a chave.
- Proibido: imprimir a chave, colocá-la em mensagem de erro, em `RegistroGasto`, em cache de catálogo, em URL (o Gemini aceita `?key=`; usar sempre o header `x-goog-api-key`).
- `URLSession` com `ephemeral` configuration para chamadas aos provedores (sem cache em disco de resposta).

### 20.3 Rede e conteúdo
- ATS padrão (só HTTPS). O `WKWebView` de extração usa `WKWebsiteDataStore.nonPersistent()` — não guarda cookies.
- Readability.js embarcado (não baixado em tempo de execução).

### 20.4 Licença das vozes do iPhone
As vozes do sistema são propriedade da Apple. O app usa a voz do iPhone só para reprodução dentro do app e **não permite exportar** áudio gerado com ela (R15). Ver risco RK4.

### 20.5 Repositório público
- Nenhuma chave real em código, fixture, teste, plano, issue ou print. Testes de provedor usam respostas gravadas sem cabeçalho de autenticação.
- Fixtures de documento são de domínio público (ex.: Machado de Assis) ou escritas para o teste. Nunca um documento pessoal ou de trabalho.
- Telas do README usam só o conteúdo de demonstração (A13) e a voz do iPhone; a tela de provedor aparece no estado "Sem chave".
- O `CLAUDE.md` avisa o agente de que o repositório é público: tudo que ele escreve em commit, plano ou comentário de código é lido por qualquer pessoa.

## 21. Métricas de sucesso e telemetria

Sem telemetria (princípio 1 e 20.1). Métricas observáveis sem coleta:
- Avaliações e notas na App Store (alvo: nota ≥ 4,5 com 20 avaliações em 6 meses).
- Downloads e retenção D7 do App Store Connect (dados agregados da Apple).
- Issues e estrelas no repositório público.

## 22. Estratégia de teste

**Automatizado (unit, `LePraMimTests`):** R1, R2, R3, R5, R6, R8, R9, R10, R11, R13, R14, R20, R22; repositórios (8.1); provedores com `URLProtocol` falso (8.6); `DocxExtractor` e `PDFExtractor` com arquivos de exemplo em `LePraMimTests/Fixtures/`.

**Manual (roteiro em `docs/teste-manual.md`):** Share Extension a partir do Safari, Chrome e Substack; geração com tela bloqueada em iOS 18 e 26; ligação no meio da reprodução; AirPlay; VoiceOver; sem rede; chave revogada no meio da geração; 3 artigos por provedor para conferir que o preâmbulo do Gemini não é lido.

**Tempo:** relógio injetável (`Clock` protocol) para R8, R10 e R13.

### 22.1 Loop de verificação
- **Comando único:** `scripts/verify.sh`, que roda em sequência e falha no primeiro erro:
  1. `xcodegen generate`
  2. `swiftlint --strict`
  3. `xcodebuild build -scheme LePraMim -destination 'platform=iOS Simulator,name=iPhone 17' -quiet`
  4. `xcodebuild test -scheme LePraMim -destination 'platform=iOS Simulator,name=iPhone 17' -quiet`
  (O nome do simulador é ajustado ao Xcode instalado; fica como variável no topo do script.)
- **Evidência:** nenhum épico é declarado pronto sem colar a saída do `verify.sh`.
- **Critério por épico:** os critérios da seção 8 viram testes onde forem automatizáveis; o resto entra no roteiro manual com a marcação feita.
- **Bug:** teste que reproduz primeiro, confirmado falhando e commitado; então `touch .claude/fix-mode`, correção sem tocar no teste, `rm .claude/fix-mode`.
- **UI:** capturar screenshot do simulador (`xcrun simctl io booted screenshot`) de cada tela tocada e comparar com o design aprovado no Claude Design.
- **Regra de ouro no `CLAUDE.md`:** se um teste falhar, corrija o código, não o teste; nunca pule nem apague teste que falha.

### 22.2 Telas do README e da loja
- `LePraMimUITests/ScreenshotTests.swift` abre o app com o argumento `-demoData` (só em build DEBUG), que cria um store temporário em memória com o conteúdo de demonstração (A13), e salva cada tela com `XCTAttachment`.
- `scripts/screenshots.sh` roda os testes no simulador iPhone 17 (modo claro), extrai os anexos do `.xcresult` e grava em `telas/` com os nomes abaixo. Não faz parte do `verify.sh` (é lento) e roda no épico 8.11 e sempre que uma dessas telas mudar.
- O modo `-demoData` nunca faz rede e não existe em build Release (`#if DEBUG`).

| Arquivo | Tela | Estado |
|---|---|---|
| `telas/01-biblioteca.png` | T2 Biblioteca | 5 itens, um em andamento, um gerando, mini player visível |
| `telas/02-adicionar.png` | T3 Adicionar | Link colado |
| `telas/03-revisar.png` | T5 Revisar e salvar | Voz do iPhone, "Grátis" |
| `telas/04-player.png` | T10 Player | Frase destacada no meio da transcrição |
| `telas/05-provedores.png` | T12 Ajustes | Seção Voz com os 4 provedores |
| `telas/06-uso.png` | T17 Uso | Tempo ouvido e gasto de exemplo |

Os mesmos testes servem de base para as telas da App Store (tamanhos 6,9" e 6,5"), geradas depois com o skill `app-store-dablab`.

## 23. Riscos e mitigação

| # | Risco | Impacto | Prob. | Mitigação |
|---|---|---|---|---|
| RK1 | OpenAI desliga `/v1/audio/speech` em 06/01/2027 e o substituto (`gpt-realtime-2.1-mini`) não é TTS de leitura fiel | Provedor OpenAI não funciona no lançamento | Alta | P1; camada `SpeechProvider` isola; feature flag desliga OpenAI sem afetar o resto |
| RK2 | Modelos TTS do Gemini são prévia e trocam de ID | Geração quebra com 404 | Média | R16: lista via API, nunca ID fixo; 404 de modelo → recarrega catálogo e pede nova escolha |
| RK3 | Gemini às vezes devolve texto em vez de áudio, ou lê o preâmbulo | Trecho falha ou áudio estranho | Média | R8 trata como 5xx; R18 com marcador `TEXTO:`; teste manual de 3 artigos |
| RK4 | Uso de vozes do iPhone gravadas em arquivo questionado na revisão da App Store | Rejeição | Baixa | Sem exportação (R15); arquivos só para reprodução interna; plano B: modo de fala em tempo real para voz do iPhone |
| RK5 | `AVSpeechSynthesizer.write` com bugs por versão do iOS | Voz do iPhone muda ou sai com ruído | Média | Float32; testar iOS 18 e 26 (PV3); plano B igual RK4 |
| RK6 | `BGContinuedProcessingTask` expira ou é parado pela pessoa | Geração para em segundo plano | Média | Progresso real por trecho; R11 retoma ao abrir; status claro no player |
| RK7 | Readability falha em sites com paywall/anti-bot | Texto ruim | Média | E3 com limite de 300 caracteres; Share Extension envia o HTML da página já aberta no Safari (com login da pessoa) |
| RK8 | Gasto estimado diverge do cobrado | Perda de confiança | Média | Faixa ×0,8–×1,3; nota CU2 com data dos preços; `TabelaPrecos` atualizada a cada release |
| RK9 | Revisão da App Store pede chave para testar | Rejeição/atraso | Média | Notas do App Review: o app funciona completo com a voz do iPhone, sem chave |
| RK10 | Share Extension estoura memória com página grande | Extensão fecha | Baixa | R4: só grava JSON; HTML truncado em 5 MB |
| RK11 | Chave real de teste ou dado pessoal entra num commit do repositório público | Chave exposta e cobrada por terceiros | Média | Desenvolvimento não precisa de chave (20.5); hook `guard-secrets.sh`; gitleaks em todo push; se vazar, revogar a chave no provedor antes de reescrever o histórico |
| RK12 | Alguém copia o código e publica um clone na App Store | Concorrência com o próprio código | Baixa | Licença de leitura e estudo dá base para pedido de remoção à Apple; app é gratuito, então o incentivo é baixo |

## 24. Assunções declaradas

> Assunção não revisada vira verdade no minuto em que o agente começa a codar.

| # | Assunção | Por quê | Se discordar |
|---|---|---|---|
| A1 | Nome "Lê pra Mim" | Curto, em português, diz o que faz | Me diga o nome e eu troco no spec, no bundle e na copy |
| A2 | iOS 18+, só iPhone, retrato | Padrão dos seus apps recentes | Subo para iOS 26 se quiser usar só APIs novas |
| A3 | Interface só em pt-BR no v1 | Público inicial brasileiro | Inglês é só traduzir o String Catalog |
| A4 | Propriedades SwiftData em português camelCase (não snake_case) | Idioma do Swift; mapeamento 1:1 documentado no `.dbml` | Dá para forçar snake_case nas propriedades, mas foge do padrão Swift |
| A5 | Geração 0..1 por item, sem histórico de vozes | Simplicidade e espaço em disco | Viro 1..N com "versões" se quiser comparar vozes |
| A6 | Velocidade de fala de referência 900 caracteres/min | Média de ~150 palavras/min em pt-BR | Ajusto o número |
| A7 | 2 requisições em paralelo por geração | Equilíbrio entre velocidade e limite de taxa dos planos de entrada | Aumento para 3–4 |
| A8 | Sem notificações por padrão; pede permissão só na primeira geração longa (> 10 trechos) | Não incomodar | Removo notificações de vez |
| A9 | ElevenLabs mostrado em créditos, não em US$ | A maioria usa plano mensal de créditos | Converto para US$ pela tabela de API |
| A10 | Licença de leitura e estudo, igual à dos seus outros apps iOS (Carne Assada, Leitor.md etc.) | Consistência com o portfólio; impede republicação do app por terceiros | MIT, como o Assina — vira open source no sentido estrito e permite forks livres |
| A11 | Selo "Novo" some ao abrir o item | — | — |
| A12 | Repositório `asiqueira1973/le-pra-mim`, público desde o primeiro commit | Pedido de já nascer aberto | Abrir só no lançamento, como nos apps anteriores |
| A13 | Conteúdo de demonstração (telas e fixtures): trechos de Machado de Assis (domínio público) e um texto curto escrito para o app explicando o Lê pra Mim | Sem risco de direito autoral nem dado pessoal nas telas públicas | Usar artigos seus do Substack, com sua autorização expressa |

## 25. Perguntas abertas

O agente de código deve **perguntar em vez de assumir** ao cruzar com qualquer item abaixo.

| # | Pergunta | Quem decide | Até quando |
|---|---|---|---|
| P1 | OpenAI: (a) incluir com `gpt-4o-mini-tts` sabendo que para de funcionar em 06/01/2027; (b) investigar o `gpt-realtime-2.1-mini` como leitor fiel num spike de 1 dia e decidir; (c) tirar OpenAI do v1 e deixar o provedor pronto atrás de feature flag. Recomendação: (b) com (c) como saída se o spike falhar **Decidido em 27/11/2026:** OpenAI entra no v1 com a lista de modelos da conta que contêm `tts` (hoje `gpt-4o-mini-tts`, `tts-1`, `tts-1-hd`, todos com desligamento em 06/01/2027); padrão `gpt-4o-mini-tts`. A pessoa escolhe e testa as opções; o `gpt-realtime-2.1-mini` fica fora porque não usa `/v1/audio/speech`. | Alexandre | Antes do épico 8.6 |
| P2 | Nome definitivo e ícone **Decidido em 28/11/2026:** nome final "Lê pra Mim"; ícone = linhas de texto que viram onda sonora, branco e azul discreto sobre preto. | Alexandre | Antes da submissão |
| P3 | Valores de preço de referência a exibir no lançamento (a `TabelaPrecos` precisa ser conferida na semana da submissão) | Alexandre | Antes da submissão |
| P4 | A tela Uso deve ter "Zerar histórico"? | Alexandre | Antes do épico 8.9 |

## 26. Definition of Done

- [ ] Todos os critérios de aceite da seção 8 marcados, com saída do `verify.sh` colada por épico.
- [ ] Relatório do subagente `verifier` sem item "não cumprido" em cada épico.
- [ ] Entidades e propriedades SwiftData em português conforme A4; nenhuma fora do padrão.
- [ ] Todas as funções e rotinas comentadas em português com a regra que implementam.
- [ ] `DOCUMENTACAO-TECNICA.md` gerado e conferido contra o código.
- [ ] `CLAUDE.md` (1 página) e README em dia.
- [ ] Guardrails do Anexo B instalados em `.claude/` e cada hook provocado uma vez.
- [ ] `plans/` com o plano aprovado de cada épico, consistente com o código.
- [ ] Busca no repositório por `sk-`, `AIza`, `xi-api-key:` seguido de valor literal retorna zero resultados.
- [ ] Teste manual (`docs/teste-manual.md`) executado em aparelho com iOS 18 e com iOS 26.
- [ ] App funciona de ponta a ponta sem nenhuma chave (voz do iPhone).
- [ ] Privacy label "Data Not Collected"; notas do App Review explicam que o app funciona sem chave.
- [ ] Nenhum custo recorrente para o publicador (sem servidor, domínio pago ou serviço externo além da conta Apple Developer já existente).
- [ ] Repositório público com `LICENSE`, `CONTRIBUTING.md`, `THIRD_PARTY_NOTICES.md` e os dois workflows do Anexo C; gitleaks sem achados no histórico inteiro.
- [ ] README no modelo do Anexo C.4, com as 6 telas de `telas/` e todos os links relativos funcionando.
- [ ] "Como rodar" do README testado numa cópia limpa do repositório.

## 27. Próximos passos operacionais

1. Revisar seções 24 e 25; responder P1.
2. Gerar o design das telas no Claude Design com `prompt-design-le-pra-mim.md`; salvar o export em `design/` no repositório.
3. Criar o repositório público `asiqueira1973/le-pra-mim` (vazio, sem README gerado pelo GitHub) e colar o prompt de implementação no Claude Code; o épico 8.0 faz o primeiro commit com licença, CONTRIBUTING e workflows.
4. Épicos 8.0 → 8.10, com aprovação de plano a cada um.
5. TestFlight interno; roteiro manual; submissão com notas do App Review.
6. Gerar a ficha da App Store com o skill `app-store-dablab`.
7. Depois da aprovação: link da loja e status "Publicado" no README (épico 8.11).

## 28. Roadmap: próximas releases

### 28.1 Seguir blogs (RSS/Atom)
Colar link de site ou feed; descobrir feed pelo `<link rel="alternate">`; novos posts entram na Biblioteca como itens só-texto (nunca geram áudio sozinhos — princípio 5); atualização ao abrir o app e por `BGAppRefreshTask`. Entidade nova `BlogSeguido` (url_feed, titulo, ultima_verificacao_em, ativo). Lista de blogs sugeridos opcional.

### 28.2 Colar texto livre
Campo de texto na tela Adicionar; título = primeira linha (máx. 80 caracteres); `origem = texto`.

### 28.3 Navegador interno
`WKWebView` com busca, histórico e favoritos; botão + importa a página aberta pelo mesmo `ArticleExtractor`.

### 28.4 Coleções
Entidade `Colecao` (nome, criada_em) N:N com itens; filtro na Biblioteca.

### 28.5 Fila e reprodução contínua
"Tocar em seguida", "Tocar por último"; ao terminar um item, toca o próximo da fila.

### 28.6 OCR de PDF escaneado
Vision `VNRecognizeTextRequest` página a página, com aviso de que pode ter erros.

### 28.7 EPUB
Extrair capítulos (XHTML dentro do zip) com ZIPFoundation; item por capítulo ou livro inteiro com marcadores.

### 28.8 Widgets e extras
Widget de "Continuar ouvindo"; Live Activity da geração; ícones alternativos.

### 28.9 Timer de sono
15/30/45/60 min ou fim do item.

## 29. Protocolo de mudanças incrementais

1. Commit de checkpoint antes de qualquer mudança.
2. Não colar o spec inteiro de novo: colar só o trecho novo ou um spec adicional da feature.
3. Escrever a instrução como diff: o app já existe e funciona.
4. Nomear o que **não** deve mudar.
5. Pedir plano em plan mode (arquivos, ordem, testes que provam) e salvar em `plans/<feature>.md` antes do código. Bug começa pelo teste que reproduz.
6. Revisar o `git diff` contra o plano; reverter o que passou do escopo.
7. Atualizar `DOCUMENTACAO-TECNICA.md` no mesmo commit.

Modelo de prompt:
```
O app Lê pra Mim já está implementado e funcionando. Leia CLAUDE.md e DOCUMENTACAO-TECNICA.md.
Mudança: <descrever>. Spec da mudança: <colar trecho ou caminho>.
Não altere: <listar módulos/telas que não devem mudar>.
Entre em plan mode, me mostre o plano (arquivos, ordem, testes) e salve em plans/<feature>.md depois que eu aprovar.
Ao terminar: rode scripts/verify.sh e cole a saída, acione o verifier e atualize DOCUMENTACAO-TECNICA.md no mesmo commit.
```

---

## Anexo A — Fontes (consultadas em 25/11/2026)

- OpenAI — GPT-4o mini TTS (limite de 2.000 tokens, preços): https://developers.openai.com/api/docs/models/gpt-4o-mini-tts
- OpenAI — guia Text to speech (13 vozes, formatos, depreciação): https://developers.openai.com/api/docs/guides/text-to-speech/index.html
- OpenAI — Deprecations (desligamento em 06/01/2027): https://developers.openai.com/docs/deprecations
- OpenAI — referência createSpeech: https://developers.openai.com/docs/api-reference/audio/createSpeech
- Google — Gemini API, geração de fala (modelos, 30 vozes, limitações): https://ai.google.dev/gemini-api/docs/interactions/speech-generation.md.txt
- Google — Gemini 2.5 Flash TTS (limites de tokens): https://ai.google.dev/gemini-api/docs/models/gemini-2.5-flash-preview-tts
- Google Cloud — preços Gemini-TTS (25 tokens de áudio por segundo): https://cloud.google.com/text-to-speech/pricing
- ElevenLabs — modelos e limites: https://elevenlabs.io/docs/models
- ElevenLabs — preços da API: https://elevenlabs.io/pricing/api
- Apple — AVSpeechSynthesizer: https://developer.apple.com/documentation/avfaudio/avspeechsynthesizer
- Apple Forums — gravação com `write` em iOS 18 (Float32): https://developer.apple.com/forums/thread/778670
- Apple Forums — licença das vozes do sistema: https://developer.apple.com/forums/thread/812285
- Apple — BGContinuedProcessingTask: https://developer.apple.com/documentation/backgroundtasks/bgcontinuedprocessingtask
- Repositórios de referência do padrão de publicação (consultados em 27/11/2026): https://github.com/asiqueira1973/carne-assada, https://github.com/asiqueira1973/leitor-md, https://github.com/asiqueira1973/o-que-eu-ando-lendo, https://github.com/asiqueira1973/assina

---

## Anexo B — Kit de guardrails do Claude Code

### `.claude/settings.json`
```json
{
  "hooks": {
    "PreToolUse": [
      {
        "matcher": "Write|Edit",
        "hooks": [
          { "type": "command", "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/guard-secrets.sh" },
          { "type": "command", "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/guard-schema.sh" },
          { "type": "command", "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/guard-tests.sh" },
          { "type": "command", "command": "\"$CLAUDE_PROJECT_DIR\"/.claude/hooks/guard-no-telemetry.sh" }
        ]
      }
    ]
  }
}
```

### `.claude/hooks/guard-secrets.sh`
```bash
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
```

### `.claude/hooks/guard-schema.sh`
```bash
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
```

### `.claude/hooks/guard-tests.sh`
```bash
#!/bin/bash
# Durante correção de bug, impede editar testes para "fazer passar".
# Ativo só com .claude/fix-mode presente. Implementa a seção 22.1.
[ -f "$CLAUDE_PROJECT_DIR/.claude/fix-mode" ] || exit 0
command -v jq >/dev/null || { echo "Guardrail inativo: jq não está instalado. Instale o jq (brew install jq) antes de continuar." >&2; exit 2; }
input=$(cat)
path=$(echo "$input" | jq -r '.tool_input.file_path // empty')

case "$path" in
  */LePraMimTests/*|*Tests.swift)
    echo "Bloqueado: modo de correção ativo (.claude/fix-mode). Corrija o código, não o teste (seção 22.1). Se o teste estiver errado de fato, pare e explique ao humano." >&2
    exit 2 ;;
esac
exit 0
```

### `.claude/hooks/guard-no-telemetry.sh`
```bash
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
```

### `.claude/agents/verifier.md`
```markdown
---
name: verifier
description: Confere em contexto limpo se o épico implementado cumpre os critérios de aceite do spec. Use ao terminar cada épico, antes de declarar pronto.
tools: Bash, Read, Grep
---
Você verifica; não corrige nada.

1. Leia no spec.md a seção 8.X do épico indicado, as regras da seção 11 que ele toca e a copy da seção 15 das telas envolvidas.
2. Leia o plano em plans/ correspondente e o git diff do épico.
3. Rode scripts/verify.sh e guarde a saída.
4. Para cada critério de aceite: cumprido / não cumprido / não verificável — com evidência (saída de comando ou arquivo:linha).
5. Confira a seção 20.2: procure no diff qualquer caminho em que a chave saia do KeychainStore para algo que não seja o header da requisição ao host oficial do provedor.
6. Confira se textos visíveis batem com a seção 15 (sem copy inventada).
7. Liste divergências entre o diff e o plano.

Termine com uma linha: PRONTO ou NÃO PRONTO, e os itens que impedem.
```

### `REVIEW.md`
```markdown
# Instruções de revisão

## Passes
Faça três passes e marque cada achado com o passe:
- Bugs: erro de lógica, caso de borda quebrado (R5 fatiamento, R8 tentativas, R11 retomada, R20 sincronia), regressão.
- Segurança e privacidade: chave só no Keychain e só no header ao host oficial (seção 20.2); nada de chave em log, URL, UserDefaults, SwiftData ou mensagem de erro; nenhum SDK de terceiros fora de ZIPFoundation; temporários apagados.
- Conformidade: bate com spec.md (épicos da seção 8, regras da seção 11, copy da seção 15), com o plano em plans/ e com a seção 18 — SwiftData em português, funções comentadas com a regra que implementam.

## O que é Importante
Importante é o que quebra comportamento, gasta dinheiro da pessoa sem ela pedir, perde trabalho já pago, vaza a chave ou viola regra do spec. Estilo e nome são detalhe.

## Limite de detalhes
No máximo cinco detalhes por revisão; resuma o resto como contagem.

## Não reportar
Arquivos gerados (.xcodeproj) e o que o swiftlint já garante.
```

---

## Anexo C — Arquivos de publicação no GitHub

Criados no épico 8.0 (C.1, C.2, C.3, C.5, C.6, C.7 e o README provisório) e finalizados no épico 8.11 (C.4). C.1, C.2 e C.3 têm o mesmo texto dos outros apps iOS da Dab Lab; não reescrever.

### C.1 `LICENSE`
```text
Copyright (c) 2026 Alexandre Siqueira / Dab Lab. Todos os direitos reservados.

Este código-fonte está publicado apenas para leitura e estudo.
Não é concedida nenhuma permissão para copiar, modificar, distribuir,
publicar em lojas de aplicativos ou usar este código, no todo ou em parte,
para fins comerciais ou não comerciais, sem autorização prévia por escrito.
```

### C.2 `CONTRIBUTING.md`
```markdown
# Como contribuir

Este repositório é uma vitrine: o código está aberto para leitura e estudo, mas o desenvolvimento acontece só do lado da Dab Lab.

## Issues: bem-vindas

Encontrou um bug, ficou com dúvida ou tem uma sugestão? Abra uma [issue](../../issues). Toda issue é lida.

## Pull requests: não são aceitos

Pull requests não são aceitos e são fechados automaticamente. Se você tem uma ideia de mudança, descreva-a numa issue.

Obrigado pelo interesse.
```

### C.3 `.github/workflows/close-prs.yml`
```yaml
name: Fechar pull requests externos

# Este repositório não aceita pull requests (veja CONTRIBUTING.md).
# pull_request_target roda no contexto do branch padrão; o código do PR
# nunca é baixado nem executado.
on:
  pull_request_target:
    types: [opened, reopened]

permissions:
  pull-requests: write

jobs:
  fechar:
    if: github.event.pull_request.user.login != github.repository_owner
    runs-on: ubuntu-latest
    steps:
      - name: Comentar e fechar o PR
        env:
          GH_TOKEN: ${{ secrets.GITHUB_TOKEN }}
          PR_URL: ${{ github.event.pull_request.html_url }}
        run: |
          gh pr close "$PR_URL" --comment "Obrigado pelo interesse! Este repositório é uma vitrine e não aceita pull requests, então este PR foi fechado automaticamente. Bugs, dúvidas e sugestões são bem-vindos como issue — veja o CONTRIBUTING.md."
```

### C.4 `README.md` (modelo final)

Mesma ordem de seções dos READMEs do Carne Assada e do Leitor.md. Texto entre `<>` é preenchido no épico 8.11; o resto é conteúdo final.

````markdown
# Lê pra Mim

App iOS que transforma artigos da web e documentos (PDF, Word, texto) em áudio para ouvir como podcast, com a voz do iPhone ou com a sua própria chave da OpenAI, do Google Gemini ou da ElevenLabs.

<Status em desenvolvimento: omitir a linha abaixo. Depois da aprovação:>
[Baixar na App Store](<link da App Store>)

<p>
  <img src="telas/01-biblioteca.png" width="180" alt="Biblioteca">
  <img src="telas/02-adicionar.png" width="180" alt="Adicionar um link">
  <img src="telas/03-revisar.png" width="180" alt="Revisar antes de criar o áudio">
  <img src="telas/04-player.png" width="180" alt="Player com transcrição">
  <img src="telas/05-provedores.png" width="180" alt="Provedores de voz">
  <img src="telas/06-uso.png" width="180" alt="Uso e gasto estimado">
</p>

Você compartilha uma página do Safari ou escolhe um PDF, confere o texto, vê quanto vai custar e toca em "Criar áudio". O áudio começa a tocar em segundos, com a transcrição acompanhando frase a frase, e continua sendo gerado mesmo com o iPhone bloqueado.

O app é gratuito e **não tem servidor**. Não há conta, assinatura nem crédito vendido pelo app: a voz do iPhone funciona sem configurar nada, e quem quiser vozes neurais usa a própria chave de API, pagando direto ao provedor só o que consumir.

## Principais funcionalidades

- Importa artigo por link ou pelo menu Compartilhar do Safari e de outros apps.
- Importa PDF com texto, Word (.docx), .txt, .md, .rtf e .html do app Arquivos.
- Quatro provedores de voz: voz do iPhone (grátis), OpenAI, Google Gemini e ElevenLabs, com escolha de modelo e voz e amostra antes de usar.
- Custo estimado antes de gerar e tela de Uso com o gasto estimado por provedor.
- Geração em trechos salvos um a um: fechar o app, perder a rede ou bater no limite do provedor não perde o que já foi pago.
- Player com transcrição sincronizada, velocidade de 0,75× a 2×, ±15 s, AirPlay e controles na tela de bloqueio.
- Biblioteca com busca, filtros e arquivo; exportação do áudio em .m4a.

## Sobre a chave de API

- A chave é sua. Fica no Keychain do iPhone, com acesso só neste aparelho, e não entra em backups.
- Ela é enviada apenas para o provedor dela (`api.openai.com`, `generativelanguage.googleapis.com` ou `api.elevenlabs.io`), no cabeçalho da requisição. Nenhum outro endereço recebe a chave.
- Este repositório não contém nenhuma chave, e você não precisa de uma para rodar o projeto: todos os fluxos funcionam com a voz do iPhone, e os provedores pagos são testados com respostas simuladas.

## Stack técnica

- Swift + SwiftUI, iOS 18+ (iPhone, retrato)
- SwiftData (armazenamento local, compartilhado com a Share Extension por App Group)
- AVFoundation (AVSpeechSynthesizer, AVQueuePlayer) e MediaPlayer (tela de bloqueio)
- WKWebView + [Readability.js](https://github.com/mozilla/readability) para extrair o texto dos artigos; PDFKit para PDF; [ZIPFoundation](https://github.com/weichsel/ZIPFoundation) para .docx
- BackgroundTasks (`BGContinuedProcessingTask` no iOS 26+)
- XcodeGen (`project.yml` gera o projeto Xcode); XCTest
- APIs REST da OpenAI, do Gemini e da ElevenLabs chamadas direto do aparelho, sem SDK

## Como foi construído

Desenvolvido com Claude (Anthropic) a partir de uma especificação SDD: [spec.md](spec.md). A spec é o documento-fonte do produto e define princípios, modelo de dados, regras de negócio, critérios de aceite e um protocolo de mudanças incrementais. O repositório tem estes guardrails:

- [`CLAUDE.md`](CLAUDE.md) com o contexto obrigatório para agentes: convenções, mapa da arquitetura e as pegadinhas que não podem ser quebradas (por exemplo, a chave nunca sai do Keychain para outro lugar que não seja o cabeçalho da requisição ao provedor).
- Hooks do Claude Code em [`.claude/`](.claude/) que bloqueiam chave de API no código, edição de schema já publicado, edição de teste durante correção de bug e qualquer SDK de analytics ou backend.
- Testes em [`LePraMimTests/`](LePraMimTests/) cobrindo as regras da seção 11 da spec: fatiamento do texto, tentativas e retomada da geração, estimativa de custo e sincronia da transcrição.

Documentação complementar:

| Arquivo | O que é |
|---|---|
| [`spec.md`](spec.md) | Documento-fonte do produto. Vence qualquer outro documento |
| [`CLAUDE.md`](CLAUDE.md) | Contexto para agentes: convenções, arquitetura, pegadinhas |
| [`DOCUMENTACAO-TECNICA.md`](DOCUMENTACAO-TECNICA.md) | O sistema como ele ficou, não como foi planejado |
| [`modelo-le-pra-mim.dbml`](modelo-le-pra-mim.dbml) | O modelo de dados em formato relacional, para dbdiagram.io |
| [`plans/`](plans/) | O plano aprovado de cada épico |
| [`telas/`](telas/) | As telas do app, geradas pelos testes de interface |

## Status

<Em desenvolvimento. | Publicado na App Store (iOS).>

## Como rodar

| | |
|---|---|
| Xcode | 26.1 ou mais novo |
| iOS | 18.0 ou mais novo (iPhone, retrato) |
| Ferramentas | [XcodeGen](https://github.com/yonaskolb/XcodeGen), SwiftLint e jq — `brew install xcodegen swiftlint jq` |
| Chave de API | **não precisa** |

O projeto Xcode **não é versionado**: ele é gerado a partir de `project.yml`.

```bash
xcodegen generate && open LePraMim.xcodeproj
```

Build, lint e testes de uma vez:

```bash
scripts/verify.sh
```

Telas do README:

```bash
scripts/screenshots.sh
```

Para rodar num aparelho, troque o `DEVELOPMENT_TEAM` e o prefixo do bundle ID no `project.yml` pelos seus (o App Group também muda).

### Privacidade

- O app não tem servidor e não coleta dados. Sem analytics, sem crash reporter, sem SDK de terceiro.
- Textos e áudios ficam no iPhone. Quando você cria um áudio com OpenAI, Gemini ou ElevenLabs, o texto vai direto do aparelho para esse provedor e segue a política de privacidade dele. A voz do iPhone não envia nada.
- A extração de artigos usa um navegador sem cookies persistentes.

## Créditos de terceiros

- [Readability.js](https://github.com/mozilla/readability) <versão> — Apache-2.0, © Mozilla. Embarcado em `LePraMim/Resources/Readability/` com a licença ao lado.
- [ZIPFoundation](https://github.com/weichsel/ZIPFoundation) <versão> — MIT, © Thomas Zoechling.

Detalhes em [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Licença

O código está disponível apenas para leitura e estudo. Veja [LICENSE](LICENSE). Isso vale para o código da Dab Lab; as bibliotecas de terceiros listadas acima continuam sob as licenças delas.

## Contribuições

Issues são bem-vindas; pull requests não são aceitos. Veja [CONTRIBUTING.md](CONTRIBUTING.md).

---

Feito pela [Dab Lab](https://www.dablab.com.br/) — product studio de software e IA que constrói apps para pequenas empresas, startups e áreas dentro de grandes empresas, partindo de uma especificação (Spec-Driven Development) e com as disciplinas de engenharia de software robusta.
````

**README provisório (épico 8.0):** título, a primeira frase do modelo acima, "Status: em desenvolvimento", e as seções Licença e Contribuições. Nada de telas nem de link da loja até o épico 8.11.

### C.5 `.gitignore`
```gitignore
# Projeto Xcode é gerado pelo XcodeGen a partir de project.yml
LePraMim.xcodeproj/
*.xcworkspace/
xcuserdata/
DerivedData/
build/
*.xcresult
.DS_Store

# Export bruto do Claude Design (só o necessário vai para design/)
handoff-claude-design/

# Modo de correção do guardrail de testes (seção 22.1)
.claude/fix-mode

# --- Segredos e credenciais (nunca versionar) ---
.env
.env.*
!.env.example
*.p8
*.p12
*.cer
*.mobileprovision
secrets/
```

### C.6 `.github/workflows/segredos.yml`
```yaml
name: Verificar segredos

# Repositório público: nenhuma chave de API, certificado ou token pode entrar no histórico (spec, seção 20.5).
on:
  push:
  pull_request:

permissions:
  contents: read

jobs:
  gitleaks:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with:
          fetch-depth: 0
      - uses: gitleaks/gitleaks-action@v2
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
```

### C.7 `THIRD_PARTY_NOTICES.md`
```markdown
# Avisos de terceiros

O código do Lê pra Mim é da Dab Lab e está publicado apenas para leitura e estudo (arquivo `LICENSE`). Os componentes abaixo vão junto com o app e continuam sob as licenças deles.

| Componente | Versão | Licença | Onde aparece |
|---|---|---|---|
| Readability.js, da Mozilla | <versão> | Apache-2.0 | `LePraMim/Resources/Readability/Readability.js`, com `LICENSE` ao lado; extrai o texto dos artigos dentro de um WKWebView |
| ZIPFoundation, de Thomas Zoechling | <versão> | MIT | Pacote SPM; abre arquivos .docx |

As vozes do iPhone são da Apple e só são usadas para reprodução dentro do app. As vozes da OpenAI, do Google Gemini e da ElevenLabs são geradas pela conta de quem usa o app, sob os termos de cada provedor.
```
