# Lê pra Mim — Android

Versão Android nativa (Kotlin + Jetpack Compose) do app iOS da raiz deste repositório. Mesmo produto, mesmas regras
(R1–R26 do [`../spec.md`](../spec.md)) e mesma copy, com a tecnologia do Android. O app iOS não depende de nada daqui.

- Pacote `com.dablab.lepramim`, Android 8.0+ (minSdk 26), targetSdk 36, celular em retrato.
- Sem servidor, sem conta, sem analytics. Textos, áudios e chaves ficam no aparelho e fora de qualquer backup.
- Voz do aparelho (TextToSpeech, só vozes instaladas que funcionam sem internet) grátis; OpenAI, Google Gemini e
  ElevenLabs com a chave da própria pessoa.

## Como rodar

Requisitos: JDK 17 ou 21 (o Android Gradle Plugin não aceita JDK 25) e o Android SDK (plataforma 36).

```bash
cd android
./gradlew :app:assembleDebug          # APK de teste (id com.dablab.lepramim.debug)
./gradlew :app:testDebugUnitTest      # testes JVM (regras, provedores com HTTP falso, importação)
./gradlew :app:connectedDebugAndroidTest   # testes instrumentados (Room, fila de geração) num emulador
./gradlew :app:bundleRelease          # AAB assinado — exige android/keystore.properties (não versionado)
```

No emulador, a voz do aparelho precisa de uma voz em português instalada no Google TTS
(Configurações > Acessibilidade > Saída de conversão de texto em voz, ou o botão "Instalar vozes" do app).

## Mapa

`app/src/main/java/com/dablab/lepramim/`

| Pasta | O quê |
|---|---|
| `data/` | Room (entidades em português `snake_case`, como o `.dbml`), DAOs, `LibraryRepository`, pasta `Audio/`, listas nas preferências (Ouvir hoje, selo Novo, troca de voz) |
| `domain/` | Preferências, custos (`Estimates`), uso, política de exportação |
| `importing/` | Link (WebView + Readability.js), PDF (PdfBox-Android), DOCX, TXT/MD/RTF/HTML, lista de links, caixa de entrada do Compartilhar |
| `providers/` | OpenAI, Gemini, ElevenLabs (HttpURLConnection), voz do aparelho (TextToSpeech), `KeyStore` (Android Keystore), catálogo, `AudioCodec` (MediaCodec → `.m4a`) |
| `generation/` | `Chunker`, `GenerationStore`, `GenerationQueue`, `RetryPolicy`, serviço em primeiro plano |
| `player/` | `PlayerController` (Media3 ExoPlayer + MediaSession), linha do tempo, transcrição, acompanhamento |
| `export/` | `AudioExporter` (R15) |
| `ui/` | Telas Compose (T1–T24) |

Documentação técnica das diferenças em relação ao iOS: [`DOCUMENTACAO-TECNICA-ANDROID.md`](DOCUMENTACAO-TECNICA-ANDROID.md).
Contratos entre módulos: [`CONTRACTS.md`](CONTRACTS.md). Imagens da Play: `play-store/` (montadas por `play-store/fonte/montar.py`).
