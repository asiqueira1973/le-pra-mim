package com.dablab.lepramim.generation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dablab.lepramim.data.AppDatabase
import com.dablab.lepramim.data.AudioStorage
import com.dablab.lepramim.data.FormatoAudio
import com.dablab.lepramim.data.GeracaoAudio
import com.dablab.lepramim.data.LibraryRepository
import com.dablab.lepramim.data.OrigemItem
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.ReplacementRegistry
import com.dablab.lepramim.domain.Preferences
import com.dablab.lepramim.providers.ProviderError
import com.dablab.lepramim.providers.SpeechProvider
import com.dablab.lepramim.providers.SynthesisContext
import com.dablab.lepramim.providers.SynthesizedAudio
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Ambiente de teste: banco em memória, pasta de áudio própria, preferências isoladas e relógio fixo. */
class GenerationTestEnv {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = AppDatabase.open(context, inMemory = true)
    val audio = AudioStorage(File(context.cacheDir, "teste-${UUID.randomUUID()}/Audio"))
    val now = 1_795_000_000_000L
    val library = LibraryRepository(db, audio) { now }
    val prefs = Preferences(context.getSharedPreferences("teste-${UUID.randomUUID()}", Context.MODE_PRIVATE))
    val registry = ReplacementRegistry(prefs)
    val store = GenerationStore(db, audio, library, registry) { now }

    /** Cria um item com `chunks` parágrafos e a geração pendente, um trecho por parágrafo. */
    suspend fun makeGeneration(chunks: Int, provedor: Provedor = Provedor.GEMINI, title: String = "Dom Casmurro"): String {
        val paragraphs = (0 until chunks).map { "Parágrafo $it de teste com algumas palavras." }
        val item = library.save(library.newItem(title, paragraphs.joinToString("\n\n"), OrigemItem.DOCUMENTO))
        var cursor = 0
        val drafts = paragraphs.map { p -> Chunker.Draft(p, cursor, cursor + p.length).also { cursor += p.length + 2 } }
        val request = GenerationRequest(provedor, if (provedor == Provedor.VOZ_APARELHO) null else "modelo-teste", "Kore", "Kore")
        return store.createGeneration(item.id, request, drafts)
    }

    suspend fun generation(id: String): GeracaoAudio? = db.generations().get(id)
}

/** Registra as esperas da R8 sem esperar. */
class RecordingSleeper : RetrySleeper {
    val delays = mutableListOf<Double>()
    override suspend fun sleep(seconds: Double) { synchronized(delays) { delays += seconds } }
}

/**
 * Provedor falso: grava um arquivo pequeno por trecho e deixa o teste decidir, por ordem e tentativa, se
 * responde, falha, trava ou demora ignorando o cancelamento.
 */
class FakeSpeechProvider(
    override val id: Provedor = Provedor.GEMINI,
    private val behavior: (order: Int, attempt: Int) -> Behavior = { _, _ -> Behavior.Audio },
) : SpeechProvider {
    sealed class Behavior {
        object Audio : Behavior()
        data class Fail(val error: ProviderError) : Behavior()
        object Hang : Behavior()
        /** Requisição já paga que chega depois do pedido de parar. */
        object SlowAudio : Behavior()
    }

    override val chunkLimit = 1_500
    private val inFlight = AtomicInteger(0)
    val maxInFlight = AtomicInteger(0)
    val callsByOrder = ConcurrentHashMap<Int, Int>()
    val contexts = ConcurrentHashMap<Int, SynthesisContext>()

    override suspend fun synthesize(text: String, context: SynthesisContext): SynthesizedAudio {
        val order = context.outputWithoutExtension.name.toInt()
        val attempt = callsByOrder.merge(order, 1, Int::plus)!!
        contexts[order] = context
        maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), ::maxOf)
        try {
            delay(20)
            return when (val b = behavior(order, attempt)) {
                Behavior.Audio -> write(context)
                is Behavior.Fail -> throw b.error
                Behavior.Hang -> awaitCancellation()
                Behavior.SlowAudio -> { withContext(NonCancellable) { delay(300) }; write(context) }
            }
        } finally {
            inFlight.decrementAndGet()
        }
    }

    private fun write(context: SynthesisContext): SynthesizedAudio {
        val file = File(context.outputWithoutExtension.path + ".m4a")
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(0, 1))
        return SynthesizedAudio(file, FormatoAudio.M4A, 0.1)
    }
}
