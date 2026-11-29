# Lê pra Mim Android — Documentação técnica

Complementa a [`../DOCUMENTACAO-TECNICA.md`](../DOCUMENTACAO-TECNICA.md) (iOS), que continua valendo para regras,
máquinas de estado, telas e copy. Aqui fica **só o que muda no Android** e por quê. Alvo: equivalência de
comportamento, não de código.

## 1. Modelo de dados

| iOS | Android |
|---|---|
| SwiftData `SchemaV1` no App Group | Room `AppDatabase` versão 1, arquivo `lepramim.db` (`data/Entities.kt`) |
| Propriedades `lowerCamelCase` | Tabelas e colunas `snake_case` iguais ao `modelo-le-pra-mim.dbml`; campos Kotlin `lowerCamelCase` |
| Relações SwiftData | Chaves estrangeiras: `geracao_audio.item_id` CASCADE (nulo durante troca de voz, R14), `trecho.geracao_id` CASCADE, `sessao_escuta.item_id` SET NULL; índice único `(geracao_id, ordem)` |
| UUID | UUID em texto; datas em epoch millis |
| `texto`/`imagemCapa` em armazenamento externo | Colunas TEXT/BLOB (capa ≤ 300 px, JPEG 0,8) |
| UserDefaults do App Group | `SharedPreferences` "lepramim" (mesmas chaves: `vozPadrao`, `configProvedor.<p>`, `ouvirHoje`, `itensNovos`, `substituicoesDeGeracao`, …) |
| Keychain `ThisDeviceOnly` | Android Keystore: chave AES-256/GCM não exportável (`lepramim_api_keys`); a chave de API cifrada fica em `SharedPreferences` "lepramim_keys" |
| Pastas do App Group (`Audio/`, `Inbox/`, `Catalog/`) | `filesDir/Audio`, `filesDir/Inbox`, `filesDir/Catalog` |

Backup: `allowBackup=false` e `data_extraction_rules.xml` excluem tudo (nuvem e transferência entre aparelhos).

Os valores gravados dos enums são os do iOS; a voz do aparelho grava `voz_iphone` (o nome exibido é "Voz do aparelho").
Os índices `inicio_caractere`/`fim_caractere` dos trechos são em unidades UTF-16 (índice de `String` do Kotlin), não em `Character` como no Swift.

## 2. Mapa de tradução

| Parte | iOS | Android |
|---|---|---|
| UI | SwiftUI | Jetpack Compose, uma Activity; camadas por cima da Biblioteca (`ui/Navigator.kt`) |
| Share Extension (T22) | Extensão + App Group | `ShareActivity` (intent `SEND text/plain`) que só grava a caixa de entrada (R4) e mostra SH1/SH2 em toast |
| Extração de artigo | WKWebView + Readability.js | WebView fora da tela + o mesmo Readability.js (asset) |
| PDF | PDFKit | PdfBox-Android (Apache-2.0) |
| DOCX | ZIPFoundation + XML | `java.util.zip` + SAX |
| RTF/HTML | NSAttributedString | Conversores próprios em Kotlin (`RtfText`, `HtmlText`) |
| Idioma (R22) | NLLanguageRecognizer | `TextClassifier.detectLanguage` (Android 10+); antes disso, nulo (pt-BR) |
| Frases (R5, R20) | NLTokenizer | `java.text.BreakIterator` no idioma do item |
| Voz grátis | AVSpeechSynthesizer.write | `TextToSpeech.synthesizeToFile` → WAV → `.m4a` |
| Áudio | AVAudioFile/AVAssetWriter | MediaCodec + MediaMuxer (`AudioCodec`): AAC-LC 64 kbps mono `.m4a` |
| HTTP | URLSession efêmera | HttpURLConnection, 60 s, sem cache, sem seguir redirecionamento |
| Segundo plano (R12) | BGContinuedProcessingTask / beginBackgroundTask | Serviço em primeiro plano `dataSync` (`GenerationService`) com notificação de progresso |
| Player | AVQueuePlayer + MPNowPlayingInfoCenter | Media3 ExoPlayer + `MediaSessionService` (`PlaybackService`) |
| Notificação N1 | UserNotifications | Canal "avisos"; permissão `POST_NOTIFICATIONS` pedida uma vez, ao gerar texto longo |
| Exportar (R15) | Folha de compartilhamento | `ACTION_SEND` com `FileProvider` (`<applicationId>.files`, `cache/export/`) |

## 3. Divergências em relação ao iOS

**Voz do aparelho**
- Só entram vozes instaladas que não exigem rede (`isNetworkConnectionRequired == false`, sem `notInstalled`), e a
  síntese pede ao motor para não usar rede: a voz grátis nunca envia texto (P-1).
- Diferente do iPhone, um Android pode não ter voz em português baixada. A dica D1 ganhou o botão **"Instalar vozes"**
  (abre a tela de dados de voz do motor) e o texto aponta para Configurações > Acessibilidade > Saída de conversão de
  texto em voz.
- Nomes: os do Android são técnicos (`pt-br-x-afs-local`); o app mostra "Voz 1", "Voz 2"… (pt-BR) ou
  "<Idioma> · voz N". Qualidade: `QUALITY_VERY_HIGH` = Premium, `QUALITY_HIGH` = Aprimorada, resto = Padrão.

**Importação**
- Compartilhar: o Android não entrega o HTML da página (não há `SharePreprocessing.js`); a caixa de entrada recebe
  só o link e o título, e o app baixa a página. Páginas que dependem do login da pessoa no navegador chegam com texto curto (E3).
- Link em texto compartilhado: sem `NSDataDetector`, o detector reconhece `http(s)://…` e `www.…`; um `exemplo.com`
  solto no texto não é detectado. As regras de pontuação final são as mesmas.
- WebView: cookies recusados e apagados a cada extração (o iOS guarda em memória na sessão). Um site que precise de
  cookie de sessão pode falhar aqui e funcionar no iOS.
- Sem internet (E1) é decidido pelo ConnectivityManager; outras falhas de carga são E2. Há também um limite de 20 s
  para o Readability rodar.
- Parágrafos de PDF vêm da detecção do PdfBox; a regra de cabeçalho/rodapé repetido e a junção entre páginas são as do iOS.
- Idioma: abaixo do Android 10 não há detector no sistema; o item fica como pt-BR (mesmo efeito da confiança < 0,6).

**Geração**
- R12: serviço em primeiro plano começa no primeiro progresso e para quando a fila esvazia. Se o Android recusar o
  início (restrições do Android 14+), a geração segue enquanto o app estiver vivo; o resto retoma pela R11.
- Fim do tempo do serviço (`onTimeout`, Android 15): para de lançar trechos, espera até 5 s os que estão a caminho
  (o áudio já está sendo cobrado e é salvo, princípio 4) e deixa a geração `gerando` para a R11.
- Sem permissão de notificação (Android 13+), a notificação do serviço fica oculta; a geração continua.

**Player**
- Botões da tela de bloqueio/fones: anterior/próximo trocam de item só com o Ouvir hoje tocando (R25); fora dele,
  equivalem a −15/+15 s (o iOS troca os próprios botões).
- Interrupções: o ExoPlayer gerencia o foco de áudio; ligação e fone desconectado pausam, sem retomar sozinho.
- Sem botão de volume nem AirPlay (não há equivalente; o volume é o do aparelho).
- Fundo desfocado da capa só no Android 12+; antes, fundo preto.
- Item reaberto no mini player ainda "preparando" só começa sozinho quando o primeiro trecho fica pronto se a pessoa
  tiver tocado em tocar; a troca de voz (R14) começa sozinha do 0, como no iOS.

**Exportação (R15)**
- `MediaMuxer` não grava título/artista no `.m4a`; o nome do arquivo é o título.
- O Android não avisa quando o app de destino terminou de ler o arquivo. O temporário não é apagado ao voltar da
  folha: cada nova exportação e a abertura do app limpam `cache/export/`.

**Telas**
- "Gerar de novo com outra voz" abre a Revisar por cima do player; Cancelar volta ao player.
- Voltar do sistema fecha a camada de cima (player → Revisar → Ouvir hoje → Adicionar → Ajustes).
- Durante a importação em lote (T23), Voltar fecha a folha e para depois do link em andamento (o iOS bloqueia fechar).
- Ícones Material no lugar de SF Symbols; ±15 s desenhados com o "15" por cima da seta.

**Testes**
- 159 testes JVM (regras, provedores com transporte HTTP falso, importação, custos, linha do tempo, tracker) e 23
  instrumentados (Room + fila de geração com provedor falso). O que depende de hardware — MediaCodec, TextToSpeech,
  Keystore, ExoPlayer, WebView — foi verificado à mão no emulador (Android 15, Google APIs, Google TTS com voz pt-BR):
  link → Revisar → Criar áudio → tocar com transcrição, PDF, Compartilhar, Ouvir hoje, notificação de mídia, chave
  recusada (E7, chamada real à OpenAI com chave falsa), e o mesmo fluxo no APK de release (R8).
- Não verificado: geração com chave paga real (falta chave de teste), compra/saldo ElevenLabs, notificação N1 e
  comportamento em aparelho físico.

## 4. Publicação
- Release assinado com a chave de upload `~/keys/lepramim-upload.jks` (alias `lepramim`); Play App Signing gerencia a chave final.
- `versionCode` 1, `versionName` 1.0. Subir `versionCode` a cada envio.
- Ficha, textos e respostas dos formulários: `play-store/play-console-le-pra-mim.md` (fora do repositório público).
