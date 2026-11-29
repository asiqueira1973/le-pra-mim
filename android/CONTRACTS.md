# Contratos entre módulos (Android) — fonte para quem implementa cada parte

Pacote raiz `com.dablab.lepramim`, em `app/src/main/java/com/dablab/lepramim/`. Já existem (NÃO mudar assinaturas
sem necessidade; se mudar, atualize este arquivo): `data/` (Enums, Entities, Daos, AppDatabase, AudioStorage,
LibraryRepository, ListStores), `domain/Preferences.kt` (VoiceSelection, ProviderConfig, Preferences, TextLimits,
FeatureFlags), `providers/SpeechProvider.kt` (VoiceModel, Voice, SynthesisContext, SynthesizedAudio, ProviderError,
SpeechProvider).

Regras: código Kotlin em inglês, comentários KDoc em português citando a regra (R1..R26) — mesma convenção do iOS.
Copy em português exatamente como na seção 15 do `../spec.md`, trocando "iPhone" por "aparelho"/"celular",
"Keychain" por "armazenamento seguro do Android", "Safari" por "navegador", "app Arquivos" por "arquivos".
Repositório PÚBLICO: nunca chave real, dado pessoal, ou nada sensível em código, teste ou comentário.
Sem dependências novas além das do `gradle/libs.versions.toml` (Room, Media3, pdfbox-android, kotlinx-serialization,
coroutines, org.json só em teste). Para HTTP use `java.net.HttpURLConnection` (sem OkHttp). JSON em produção:
`org.json` do Android (`JSONObject`) ou kotlinx-serialization.

## importing/ (Importação — agente A)
```kotlin
object URLCleaner { fun parse(text: String): String?   // R1 + validação da T3 (sem espaços, http/https, host com ponto; sem esquema → https://)
                    fun clean(url: String): String      // R1: tira utm_*, r, ref, fbclid, gclid, mc_cid, mc_eid
                    fun domain(url: String): String? }  // host sem "www."
object TextCleaner { fun clean(text: String, kind: TextKind = TextKind.PLAIN, pages: List<String>? = null): String } // R3
enum class TextKind { PLAIN, MARKDOWN, PDF, HTML }
object LanguageDetector { fun detect(context: Context?, text: String): String? }  // R22; BCP-47 ou null
sealed class ImportException(val userMessage: String) : Exception(userMessage)   // E1 SemConexao, E2 PaginaNaoCarregou, E4 PdfSemTexto, E5 TextoGrandeDemais, E6 FormatoNaoAceito
data class ImportedText(val titulo: String, val texto: String, val origem: OrigemItem, val autor: String? = null,
    val urlOrigem: String? = null, val dominio: String? = null, val nomeArquivo: String? = null,
    val tipoDocumento: TipoDocumento? = null, val idioma: String? = null, val imagemCapa: ByteArray? = null,
    val importadoEm: Long = System.currentTimeMillis())
object DocumentImporter { suspend fun importDocument(context: Context, uri: Uri): ImportedText }  // PDF/DOCX/TXT/MD/RTF/HTML
class ArticleExtractor(context: Context) {
    suspend fun extract(url: String): ImportedText                    // T4: WebView fora da tela + assets/Readability.js, 20 s
    suspend fun extract(html: String, url: String, fallbackTitle: String?): ImportedText }
object SharedLinkExtractor { fun firstWebURL(text: String): String? }  // R23
object LinkListParser { fun isLinkList(text: String, isCSV: Boolean): Boolean
    fun parse(text: String, existing: Set<String>, isCSV: Boolean): LinkListResult }  // R24
class BatchImporter(...)    // R24, T23: progresso por StateFlow; cancel()
object InboxFolder { fun write(context, url: String, titulo: String?): Boolean; fun entries(context): List<File> } // R4: filesDir/Inbox
class InboxProcessor(...)   { suspend fun process(): InboxResult }  // salva com origem COMPARTILHAMENTO + NewBadgeStore.mark
```

## providers/ + domain/ (Provedores, áudio, custos — agente B)
```kotlin
class KeyStore(context: Context) { fun save(p: Provedor, key: String); fun read(p: Provedor): String?; fun delete(p: Provedor)
                                   fun has(p: Provedor): Boolean; fun masked(p: Provedor): String? }  // "••••" + 4 últimos
object AudioCodec {
    fun encodePcm16ToM4a(pcm: ByteArray, sampleRate: Int, channels: Int, out: File)  // AAC 64 kbps mono .m4a
    fun transcodeToM4a(input: File, out: File)      // qualquer áudio que MediaExtractor lê (ADTS, WAV, MP3) → .m4a AAC 64 kbps mono
    fun durationSeconds(file: File): Double
    fun writeSilence(out: File, seconds: Double = 0.5)  // "Pular trecho"
    fun concatToM4a(inputs: List<File>, out: File) }    // Exportar (R15)
object PCMAudio { fun isWav(bytes: ByteArray): Boolean; fun pcmFromWav(bytes: ByteArray): Triple<ByteArray, Int, Int> } // Gemini
data class CostEstimate(val usdMin: Double?, val usdMax: Double?, val creditos: Int?, val precoPorMinuto: Double?, val referencia: Long?)
data class ChunkCost(val usd: Double?, val creditos: Int?)
object Estimates { const val CARACTERES_POR_MINUTO = 900.0
    fun minutos(caracteres: Int): Int; fun segundos(caracteres: Int): Double; fun duracaoTexto(caracteres: Int): String // "N min"
    fun custo(caracteres: Int, provedor: Provedor, modelo: String?, em: Long = now): CostEstimate
    fun gastoDoTrecho(caracteres: Int, provedor: Provedor, modelo: String?, em: Long = now): ChunkCost
    fun custoTexto(e: CostEstimate, saldoCreditos: Int? = null): String; fun faixaTexto(e: CostEstimate): String?
    fun mesAno(millis: Long): String; fun centavos(v: Double): String }
object TabelaPrecos { ... }  // portar Providers/TabelaPrecos.swift literalmente
object Chunker { data class Draft(val texto: String, val inicio: Int, val fim: Int)
                 fun chunk(text: String, limit: Int, language: String?): List<Draft> }  // R5 (BreakIterator de frases)
object GenerationErrorCode { CHAVE_RECUSADA="chave_recusada", TENTATIVAS_ESGOTADAS, TEXTO_RECUSADO, SEM_CONEXAO, MODELO_INDISPONIVEL, SEM_SALDO="sem_saldo", PULADO="pulado" }
object GenerationMessages { fun outcome(error: ProviderError, provedor: Provedor): Outcome(pause: Boolean, code: String, message: String)
    fun progresso(prontos: Int, total: Int): String /* G1 */; fun notificacaoPausada(titulo: String): String /* N1 */
    fun messageOutsideGeneration(error: Throwable, provedor: Provedor): String /* E7/E1/E13/E10 */ }
object ProviderDirectory {  // catálogo e validação (T13/T14, R16, tabela 13.4)
    suspend fun validate(p: Provedor, key: String)                        // lança ProviderError
    suspend fun fetchCatalog(p: Provedor, key: String): ProviderCatalogData // modelos + vozes (+ créditos ElevenLabs)
    fun defaultModel(p: Provedor, models: List<VoiceModel>): String?; fun defaultVoice(p: Provedor, voices: List<Voice>): Voice?
    fun keyPageUrl(p: Provedor): String }
@Serializable data class ProviderCatalogData(val models: List<VoiceModel>, val voices: List<Voice>, val savedAt: Long,
    val creditsRemaining: Int? = null, val creditsLimit: Int? = null)
class ProviderCatalog(dir: File) { fun load(p): ProviderCatalogData?; fun isFresh(d): Boolean /*24 h*/; fun save(p, d); fun clear(p) }
object DeviceVoices {   // equivalente IphoneVoices (TextToSpeech do Android; SÓ vozes offline — sem rede, princípio 3)
    data class Info(val id: String, val name: String, val language: String, val quality: Quality)
    enum class Quality(val title: String) { PREMIUM("Premium"), APRIMORADA("Aprimorada"), PADRAO("Padrão") }
    suspend fun voices(context: Context, language: String?): List<Info>; suspend fun best(context, language): Info?
    fun grouped(v: List<Info>): List<Pair<Quality, List<Info>>>; fun needsDownloadTip(v: List<Info>, language: String?): Boolean
    const val DOWNLOAD_TIP: String }
class VoiceSampler(context: Context) { fun speak(text: String, voiceId: String); fun stop(); val speakingId: StateFlow<String?> }  // amostra S1 sem gravar
object SpeechProviders { fun make(context: Context, selection: VoiceSelection, keys: KeyStore): SpeechProvider } // lança ChaveRecusada se pago sem chave
object ProviderAvailability { fun listed(): List<Provedor>; fun isUsable(p: Provedor, keys: KeyStore): Boolean }
object UsageStats { fun compute(sessions: List<SessaoEscuta>, spends: List<RegistroGasto>, now: Long): Usage }  // T17
```

**Onde ficou cada nome (implementado):** `domain/` → `Estimates`, `CostEstimate`, `ChunkCost`, `UsageStats`, `Usage`,
`ProviderSpend`, `AudioExportPolicy`. `generation/` → `Chunker`, `val Provedor.chunkLimit` (R5), `GenerationMessages`
(+ `GenerationMessages.Outcome`), `GenerationErrorCode`. Todo o resto em `providers/` (inclusive `TabelaPrecos`,
`DeviceVoices`, `VoiceSampler`, `SpeechProviders`, `ProviderAvailability`, `KeyAvailability`, `AudioCodec`,
`AudioCodecException`, `AudioWriteException`, `ElevenLabsCredits`, `CatalogResult`). Diferenças: as funções do
`AudioCodec` que gravam devolvem `Double` (duração lida do arquivo); `ProviderAvailability.isUsable` recebe
`KeyAvailability` (o `KeyStore` implementa); `UsageStats.compute` aceita `providers`/`timeZone` opcionais;
ajustes T15 (estilo, estabilidade, similaridade) vão no `SynthesisContext`, não no `make`;
`ProviderCatalog.resolve(p, forceRefresh, fetch)` faz cache+offline como o iOS; `ProviderDirectory.transport` troca o HTTP nos testes;
`DeviceVoices.defaultSelection(context, language)` = `VoiceSelection.iphoneDefault`; `ProviderAvailability.initialVoice(...)`;
`GenerationMessages.messageOutsideGeneration` cobre E7/E13/E1/E10. Voz do aparelho sem texto útil lança `AudioWriteException`
(não é `ProviderError`: tabela 6.2, sem repetir).

## generation/ + player/ + export/ (Motor, player, exportação — agente C)
```kotlin
class GenerationStore(db, audio: AudioStorage, library: LibraryRepository, registry: ReplacementRegistry, now) // seção 3.2 da doc técnica, todas as rotinas
class GenerationQueue(context, store, library, prefs, keys) { fun enqueue(generationId); fun pause(id); fun resume(id)
    fun cancel(id); suspend fun skipChunk(id); fun resumeOnLaunch(); fun resumeIfIdle()
    val events: SharedFlow<GenerationEvent> }  // trecho pronto, status mudou
object RetryPolicy  // R8
class GenerationService : Service  // foreground (dataSync) enquanto a fila roda: "Gerando áudio — parte n de total"
object AudioJanitor { suspend fun sweep(db, audio) }
class PlayerController(context, store, library, prefs, listenToday, queue)  // ExoPlayer + MediaSession (PlaybackService)
    val state: StateFlow<PlayerState>; fun open(itemId, autoplay: Boolean); togglePlayPause(); skip(±15); seek(s)
    setRate(r); playListenToday(startAt: String? = null); next(); previous(); close()
object PlaybackTimeline; object TranscriptTimeline; class PlaybackTracker  // R13, R20, R21
object AudioExporter { suspend fun export(context, snapshot): File? }  // R15 → compartilhar via FileProvider (authority "${applicationId}.files")
```
