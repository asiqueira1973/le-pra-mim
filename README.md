# Lê pra Mim

App iOS que transforma artigos da web e documentos (PDF, Word, texto) em áudio para ouvir como podcast, com a voz do iPhone ou com a sua própria chave da OpenAI, do Google Gemini ou da ElevenLabs.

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

- Importa artigo por link ou pelo menu Compartilhar do Safari e de outros apps, como Substack, Medium, X e LinkedIn.
- Importa em lote um arquivo `.txt` ou `.csv` com até 20 links, um por linha.
- Importa PDF com texto, Word (.docx), .txt, .md, .rtf e .html do app Arquivos.
- Quatro provedores de voz: voz do iPhone (grátis), OpenAI, Google Gemini e ElevenLabs, com escolha de modelo e voz e amostra antes de usar.
- Custo estimado antes de gerar e tela de Uso com o gasto estimado por provedor.
- Geração em trechos salvos um a um: fechar o app, perder a rede ou bater no limite do provedor não perde o que já foi pago.
- Player com transcrição sincronizada, velocidade de 0,75× a 2×, ±15 s, AirPlay e controles na tela de bloqueio.
- Biblioteca com busca, filtros e arquivo; exportação do áudio em .m4a.

## Android

Há uma versão Android nativa (Kotlin + Jetpack Compose) em [`android/`](android/), com o mesmo produto e as mesmas regras, adaptada à tecnologia do Android: voz do aparelho pelo TextToSpeech (só vozes que funcionam sem internet), chave no Android Keystore, Media3 no player e Room no armazenamento. Como rodar e o que muda em relação ao iOS: [`android/README.md`](android/README.md) e [`android/DOCUMENTACAO-TECNICA-ANDROID.md`](android/DOCUMENTACAO-TECNICA-ANDROID.md).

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

Em desenvolvimento.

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

- [Readability.js](https://github.com/mozilla/readability) 0.6.0 — Apache-2.0, © Mozilla. Embarcado em `LePraMim/Resources/Readability/` com a licença ao lado.
- [ZIPFoundation](https://github.com/weichsel/ZIPFoundation) 0.9.21 — MIT, © Thomas Zoechling.

Detalhes em [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Licença

O código está disponível apenas para leitura e estudo. Veja [LICENSE](LICENSE). Isso vale para o código da Dab Lab; as bibliotecas de terceiros listadas acima continuam sob as licenças delas.

## Contribuições

Issues são bem-vindas; pull requests não são aceitos. Veja [CONTRIBUTING.md](CONTRIBUTING.md).

---

Feito pela [Dab Lab](https://www.dablab.com.br/) — product studio de software e IA que constrói apps para pequenas empresas, startups e áreas dentro de grandes empresas, partindo de uma especificação (Spec-Driven Development) e com as disciplinas de engenharia de software robusta.
