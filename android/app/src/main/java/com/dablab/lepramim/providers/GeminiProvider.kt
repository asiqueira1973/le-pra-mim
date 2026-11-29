package com.dablab.lepramim.providers

import com.dablab.lepramim.data.FormatoAudio
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.generation.chunkLimit
import java.io.File
import java.util.Base64
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * As 30 vozes pré-prontas do Gemini TTS (seção 13.2), conferidas na documentação oficial em
 * 27/11/2026. A API não lista vozes. Padrão `Kore` (R16).
 */
object GeminiVoices {
    /** Voz padrão (R16). */
    const val DEFAULT_VOICE = "Kore"

    /** Nomes na ordem da documentação. */
    val all = listOf(
        "Zephyr", "Puck", "Charon", "Kore", "Fenrir", "Leda", "Orus", "Aoede", "Callirrhoe", "Autonoe",
        "Enceladus", "Iapetus", "Umbriel", "Algieba", "Despina", "Erinome", "Algenib", "Rasalgethi",
        "Laomedeia", "Achernar", "Alnilam", "Schedar", "Gacrux", "Pulcherrima", "Achird", "Zubenelgenubi",
        "Vindemiatrix", "Sadachbia", "Sadaltager", "Sulafat",
    )

    /** As vozes como [Voice] (o id é o próprio nome). */
    val voices: List<Voice> get() = all.map { Voice(it, it) }
}

/**
 * Chamadas de configuração à Gemini API (seções 13.2 e 13.4): validação e lista de modelos. A
 * chave vai sempre no header `x-goog-api-key`, nunca na URL (seção 20.2).
 */
class GeminiClient(transport: HttpTransport = UrlConnectionTransport) {
    val http = ProviderHttp(Provedor.GEMINI, HOST, transport)

    /** Valida a chave com `GET /v1beta/models?pageSize=1` (tabela 13.4). */
    suspend fun validateKey(secret: String) {
        http.send(path = "/v1beta/models?pageSize=1", authHeader = AUTH_HEADER, secret = secret)
    }

    /** Modelos de TTS: todos os da conta (paginados) cujo nome contém `tts`, sem `models/` (PV2, R16). */
    suspend fun listModels(secret: String): List<VoiceModel> {
        val models = mutableListOf<VoiceModel>()
        var token: String? = null
        do {
            var path = "/v1beta/models?pageSize=1000"
            token?.let { path += "&pageToken=" + ProviderHttp.encodeQueryToken(it) }
            val page = parseModelsPage(http.send(path = path, authHeader = AUTH_HEADER, secret = secret).body)
            models += page.first
            token = page.second
        } while (token != null)
        return models
    }

    companion object {
        /** Host oficial (seção 4). */
        const val HOST = "generativelanguage.googleapis.com"
        /** Header da chave. */
        const val AUTH_HEADER = "x-goog-api-key"
        private val VERSION = Regex("""\d+(\.\d+)*""")

        /** Uma página de `GET /v1beta/models`: os modelos `tts` e o próximo token (nulo no fim). */
        fun parseModelsPage(body: ByteArray): Pair<List<VoiceModel>, String?> {
            val json = parseJsonObject(body)
            val array = json.optJSONArray("models") ?: JSONArray()
            val models = (0 until array.length()).mapNotNull { i ->
                val model = array.optJSONObject(i) ?: return@mapNotNull null
                val name = model.stringOrNull("name") ?: return@mapNotNull null
                val id = name.removePrefix("models/")
                if (!id.lowercase().contains("tts")) null else VoiceModel(id, model.stringOrNull("displayName") ?: id)
            }
            val next = json.stringOrNull("nextPageToken")?.takeIf { it.isNotEmpty() }
            return models to next
        }

        /**
         * Modelo padrão (R16, decisão de 27/11/2026): o "flash-lite" de versão mais alta; na
         * falta dele, o "flash" de versão mais alta; senão o primeiro de versão mais alta.
         */
        fun defaultModel(models: List<VoiceModel>): VoiceModel? {
            val lite = models.filter { it.id.contains("flash-lite") }
            val flash = models.filter { it.id.contains("flash") && !it.id.contains("flash-lite") }
            val pool = lite.ifEmpty { flash.ifEmpty { models } }
            return pool.maxWithOrNull { a, b -> compareVersions(version(a.id), version(b.id)) }
        }

        /** Versão numérica do id (`gemini-3.8-flash-tts` → [3, 8, 1]); estável (1) vence prévia (0). */
        fun version(id: String): List<Int> {
            val match = VERSION.find(id) ?: return listOf(0)
            val numbers = match.value.split('.').mapNotNull { it.toIntOrNull() }
            return numbers + (if (id.contains("preview")) 0 else 1)
        }

        /** Ordem lexicográfica de versões (como `lexicographicallyPrecedes` do Swift). */
        fun compareVersions(a: List<Int>, b: List<Int>): Int {
            for (i in 0 until minOf(a.size, b.size)) if (a[i] != b[i]) return a[i].compareTo(b[i])
            return a.size.compareTo(b.size)
        }
    }
}

/**
 * Provedor Google Gemini (seção 13.2): `generateContent` com saída de áudio, convertida em
 * `.m4a` (R17). Não repete por conta própria: quem chama aplica a `RetryPolicy` (R8).
 */
class GeminiProvider(
    private val client: GeminiClient,
    private val secret: String,
) : SpeechProvider {
    override val id = Provedor.GEMINI
    override val chunkLimit = Provedor.GEMINI.chunkLimit

    /**
     * Gera o trecho e grava `<saída>.m4a` (R17). Sem modelo → [ProviderError.ModeloIndisponivel]
     * (E11); resposta sem áudio → [ProviderError.Instavel] (RK3, conta como 5xx pela R8).
     */
    override suspend fun synthesize(text: String, context: SynthesisContext): SynthesizedAudio {
        val model = context.model ?: throw ProviderError.ModeloIndisponivel
        val body = requestBody(text, context.voiceId, context.language, context.styleInstructions, model)
        val response = client.http.send(
            "POST", "/v1beta/models/$model:generateContent", GeminiClient.AUTH_HEADER, secret,
            body = body.toString().toByteArray(Charsets.UTF_8),
        )
        val audio = audioData(response.body)
        val out = File(context.outputWithoutExtension.path + "." + FormatoAudio.M4A.raw)
        val duration = withContext(Dispatchers.IO) { PCMAudio.writeM4a(PCMAudio.parse(audio), out) }
        return SynthesizedAudio(out, FormatoAudio.M4A, duration)
    }

    companion object {
        private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

        /**
         * Texto com o preâmbulo da R18. O idioma do item troca "português do Brasil" pelo nome do
         * idioma; instruções de estilo entram antes da linha `TEXTO:` (T15).
         */
        fun prompt(text: String, language: String?, style: String): String {
            val styleLine = style.trim()
            val extra = if (styleLine.isEmpty()) "" else " Estilo: $styleLine."
            return "Leia em voz alta, em ${languageName(language)}, com ritmo natural de narração, " +
                "exatamente o texto após a linha TEXTO:. Não acrescente nada.$extra\nTEXTO:\n$text"
        }

        /** Nome do idioma para o preâmbulo: pt (ou nulo, R22) = "português do Brasil"; outros, em português ("inglês"). */
        fun languageName(language: String?): String {
            if (language == null || language.lowercase().startsWith("pt")) return "português do Brasil"
            val code = language.split('-').first()
            val name = Locale.forLanguageTag(code).getDisplayLanguage(PT_BR)
            return if (name.isBlank() || name.equals(code, ignoreCase = true)) "português do Brasil" else name.lowercase(PT_BR)
        }

        /** O modelo lê o campo de texto ao pé da letra (Gemini 3.8 em diante, R18 revisada em 28/11/2026). */
        fun readsTextVerbatim(model: String): Boolean = GeminiClient.compareVersions(GeminiClient.version(model), listOf(3, 8)) >= 0

        /** Corpo da requisição (seção 13.2): no 3.8 em diante só o trecho; antes, o preâmbulo da R18. */
        fun requestBody(text: String, voice: String, language: String?, style: String, model: String): JSONObject {
            val content = if (readsTextVerbatim(model)) text else prompt(text, language, style)
            return JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", content)))))
                .put(
                    "generationConfig", JSONObject()
                        .put("responseModalities", JSONArray().put("AUDIO"))
                        .put(
                            "speechConfig", JSONObject().put(
                                "voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)),
                            ),
                        ),
                )
        }

        /**
         * Tira o áudio de `candidates[0].content.parts[*].inlineData.data` (base64).
         * @throws ProviderError.Instavel se não houver áudio (R8, RK3).
         */
        fun audioData(response: ByteArray): ByteArray {
            val json = runCatching { JSONObject(String(response, Charsets.UTF_8)) }.getOrNull() ?: throw ProviderError.Instavel
            val parts = json.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: throw ProviderError.Instavel
            for (i in 0 until parts.length()) {
                val data = parts.optJSONObject(i)?.optJSONObject("inlineData")?.stringOrNull("data") ?: continue
                val audio = runCatching { Base64.getDecoder().decode(data) }.getOrNull()
                    ?: runCatching { Base64.getMimeDecoder().decode(data) }.getOrNull()
                if (audio != null && audio.isNotEmpty()) return audio
            }
            throw ProviderError.Instavel
        }
    }
}
