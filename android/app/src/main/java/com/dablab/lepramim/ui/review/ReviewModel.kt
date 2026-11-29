package com.dablab.lepramim.ui.review

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dablab.lepramim.data.LibraryException
import com.dablab.lepramim.data.LibraryRepository
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.CostEstimate
import com.dablab.lepramim.domain.Estimates
import com.dablab.lepramim.domain.Preferences
import com.dablab.lepramim.domain.TextLimits
import com.dablab.lepramim.domain.VoiceSelection
import com.dablab.lepramim.generation.Chunker
import com.dablab.lepramim.generation.GenerationRequest
import com.dablab.lepramim.generation.GenerationStore
import com.dablab.lepramim.generation.GenerationStoreException
import com.dablab.lepramim.generation.chunkLimit
import com.dablab.lepramim.importing.ImportException
import com.dablab.lepramim.importing.ImportedText
import com.dablab.lepramim.importing.toItem
import com.dablab.lepramim.providers.KeyAvailability
import com.dablab.lepramim.providers.ProviderAvailability
import com.dablab.lepramim.providers.ProviderCatalog
import com.dablab.lepramim.providers.ProviderDirectory
import com.dablab.lepramim.providers.Voice
import com.dablab.lepramim.ui.ReviewRequest

/**
 * Estado da tela Revisar e salvar (T5, épico 8.3) — port do `ReviewModel.swift`: o documento importado, a
 * voz escolhida e as estimativas de duração (R6) e custo (R9), recalculadas sempre que o texto ou a voz mudam.
 * Estado observável pelo Compose; chamar na thread principal.
 */
class ReviewModel(
    /** De onde veio a revisão (nova, item salvo ou "Gerar de novo com outra voz", R14). */
    val request: ReviewRequest,
    /** Documento original (o texto atual fica em [text]). */
    private val original: ImportedText,
    voice: VoiceSelection,
    private val prefs: Preferences,
    private val keys: KeyAvailability,
    private val catalog: ProviderCatalog,
) {
    /** Texto em revisão; muda pela tela Editar texto (T7). */
    var text by mutableStateOf(original.texto)
        private set

    /** Voz escolhida na T6. */
    var voice by mutableStateOf(voice)
        private set

    /** "Criar áudio" em andamento: botões desativados e um segundo toque não cria outro item. */
    var isCreatingAudio by mutableStateOf(false)
        private set

    /** Documento com o texto atual (T8, salvar). */
    val document: ImportedText get() = original.copy(texto = text)

    /** Data de entrada do item (T8); a da importação, para importação nova. */
    val importedAt: Long get() = original.importadoEm

    /** "Editar texto" e "Salvar" não aparecem em "Gerar de novo com outra voz" (R14). */
    val canEditText: Boolean get() = request !is ReviewRequest.Regenerate

    /** Caracteres do texto atual. */
    val characterCount: Int get() = text.length

    /** Duração estimada ("3 min", R6). */
    val durationText: String get() = Estimates.duracaoTexto(characterCount)

    /** Linha abaixo do título: "3 min · dominio" ou o nome do arquivo. */
    val subtitle: String get() = listOfNotNull(durationText, original.dominio ?: original.nomeArquivo).joinToString(" · ")

    /** Custo estimado com a voz atual (R9). */
    val cost: CostEstimate get() = Estimates.custo(characterCount, voice.provider, voice.modelo)

    /** Saldo de créditos da ElevenLabs, do catálogo salvo nos Ajustes (R9). */
    val saldoCreditos: Int?
        get() = if (voice.provider == Provedor.ELEVENLABS) elevenLabsCredits else null
    private val elevenLabsCredits: Int? by lazy { runCatching { catalog.load(Provedor.ELEVENLABS)?.creditsRemaining }.getOrNull() }

    /** Texto da linha "Custo estimado": "Grátis" (CU1), "~US$ 0,03–0,05" ou créditos. */
    val costText: String get() = Estimates.custoTexto(cost, saldoCreditos)

    /** Há texto útil para salvar (R2: mínimo 1 caractere). */
    val canSave: Boolean get() = text.any { !it.isWhitespace() }

    /** A-CUSTO: provedor pago com mais de 30.000 caracteres (R2, critério 8.3). */
    val needsLongTextWarning: Boolean
        get() = voice.provider.isPaid && characterCount > TextLimits.LONG_TEXT_COST_WARNING

    /** Mensagem do A-CUSTO com a faixa de custo (seção 15), sem o "~": a frase já diz "cerca de". */
    val longTextWarningMessage: String
        get() {
            val faixa = Estimates.faixaTexto(cost)?.trimStart('~')
                ?: Estimates.custoTexto(cost).trimStart('≈', ' ')
            return "Este texto é longo e deve custar cerca de $faixa. Quer criar o áudio mesmo assim?"
        }

    /** Provedores da T6, na ordem de [ProviderAvailability.listed], e se cada um pode ser escolhido agora (8.3). */
    val providers: List<Pair<Provedor, Boolean>>
        get() = ProviderAvailability.listed().map { it to ProviderAvailability.isUsable(it, keys) }

    /** Vozes de um provedor pago conectado (catálogo salvo, R16) e o modelo escolhido para ele (T6). */
    fun paidVoices(p: Provedor): Pair<String?, List<Voice>> {
        val data = catalog.load(p)
        val model = prefs.config(p).modelID ?: data?.let { ProviderDirectory.defaultModel(p, it.models) }
        return model to (data?.voices ?: emptyList())
    }

    /** Troca o texto (T7): contagem, duração e custo se recalculam na hora. */
    fun updateText(newText: String) { text = newText }

    /** Troca a voz, se o provedor for utilizável (só muda a T5). */
    fun selectVoice(selection: VoiceSelection) {
        if (ProviderAvailability.isUsable(selection.provider, keys)) voice = selection
    }

    /**
     * "Salvar": item novo é criado só com texto, sem geração (critério 8.3); item já salvo tem o texto
     * atualizado se mudou. Devolve o id do item salvo.
     */
    suspend fun save(library: LibraryRepository): String = when (val r = request) {
        is ReviewRequest.New -> library.save(r.imported.copy(texto = text).toItem(library)).id
        is ReviewRequest.Existing -> {
            val item = library.item(r.itemId) ?: throw GenerationStoreException.ItemNaoEncontrado
            if (item.texto != text) library.save(item.copy(texto = text))
            item.id
        }
        is ReviewRequest.Regenerate -> (library.item(r.itemId) ?: throw GenerationStoreException.ItemNaoEncontrado).id
    }

    /**
     * "Criar áudio": salva o item, fatia o texto (R5) e cria a geração com a voz e o custo estimado
     * (critério 8.3); em "Gerar de novo" cria a geração substituta (R14). A voz usada vira a padrão (R26).
     * Se a geração não puder ser criada, desfaz o item recém-criado. Devolve (item, geração, total de
     * trechos), ou nulo se já havia uma criação em andamento. O A-CUSTO é mostrado antes, pela tela.
     */
    suspend fun createAudio(library: LibraryRepository, generations: GenerationStore): Triple<String, String, Int>? {
        if (isCreatingAudio) return null
        isCreatingAudio = true
        try {
            val itemId = save(library)
            val itemText = library.item(itemId)?.texto ?: text
            val estimate = cost
            val v = voice
            val req = GenerationRequest(
                provedor = v.provider, modelo = v.modelo, vozId = v.vozId, vozNome = v.vozNome,
                custoEstimadoMin = estimate.usdMin, custoEstimadoMax = estimate.usdMax, creditosEstimados = estimate.creditos,
            )
            val chunks = Chunker.chunk(itemText, v.provider.chunkLimit, original.idioma)
            try {
                val generationId = if (request is ReviewRequest.Regenerate) {
                    generations.createReplacementGeneration(itemId, req, chunks)
                } else {
                    generations.createGeneration(itemId, req, chunks)
                }
                prefs.defaultVoice = v
                return Triple(itemId, generationId, chunks.size)
            } catch (e: Exception) {
                // Só o item recém-criado é desfeito; item que já existia fica.
                if (request is ReviewRequest.New) runCatching { library.delete(itemId) }
                throw e
            }
        } finally {
            isCreatingAudio = false
        }
    }

    companion object {
        /**
         * Monta o modelo para o pedido: importação nova, ou item salvo lido do repositório. A voz inicial
         * é a padrão utilizável (R26), senão a melhor voz do aparelho. Nulo se o item não existe mais.
         */
        suspend fun load(
            request: ReviewRequest, context: Context, library: LibraryRepository, prefs: Preferences, keys: KeyAvailability,
        ): ReviewModel? {
            val doc = when (request) {
                is ReviewRequest.New -> request.imported
                is ReviewRequest.Existing -> library.item(request.itemId)?.let(::documentOf)
                is ReviewRequest.Regenerate -> library.item(request.itemId)?.let(::documentOf)
            } ?: return null
            val voice = ProviderAvailability.initialVoice(context, prefs, keys, doc.idioma)
            return ReviewModel(request, doc, voice, prefs, keys, ProviderCatalog(context))
        }

        private fun documentOf(item: com.dablab.lepramim.data.ItemBiblioteca) = ImportedText(
            titulo = item.titulo, texto = item.texto, origem = item.origem, autor = item.autor, urlOrigem = item.urlOrigem,
            dominio = item.dominio, nomeArquivo = item.nomeArquivo, tipoDocumento = item.tipoDocumento, idioma = item.idioma,
            imagemCapa = item.imagemCapa, importadoEm = item.criadoEm,
        )

        /**
         * Mensagem do erro ao salvar: E5 quando o texto passa do limite; nos demais casos a primeira frase
         * de SH2 ("Não foi possível salvar.").
         */
        fun message(error: Throwable): String =
            if (error is LibraryException.TextoGrandeDemais) ImportException.TextoGrandeDemais.userMessage
            else "Não foi possível salvar."
    }
}
