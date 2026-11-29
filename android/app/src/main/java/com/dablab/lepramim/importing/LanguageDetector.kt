package com.dablab.lepramim.importing

import android.content.Context
import android.os.Build
import android.os.Looper
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Detecção de idioma do texto importado (regra R22). */
object LanguageDetector {
    /** Quantos caracteres do início são analisados (R22). */
    const val SAMPLE_LENGTH = 2_000

    /** Confiança mínima para aceitar o idioma (R22). */
    const val MINIMUM_CONFIDENCE = 0.6f

    /**
     * Detecta o idioma com o `TextClassifier` do sistema (API 29+) sobre os primeiros 2.000
     * caracteres (R22). Faz trabalho bloqueante: nunca chamar na thread principal (lá devolve nulo).
     * Abaixo da API 29, sem contexto ou com erro do classificador, devolve nulo.
     * @return o código BCP-47 (ex.: `pt`), ou nulo se a confiança for menor que 0,6 — nesse caso o
     *   app trata o texto como pt-BR.
     */
    fun detect(context: Context?, text: String): String? {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        if (Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()) return null
        val sample = sample(text)
        if (sample.isBlank()) return null
        return try {
            val manager = context.getSystemService(TextClassificationManager::class.java) ?: return null
            val result = manager.textClassifier.detectLanguage(TextLanguage.Request.Builder(sample).build())
            val hypotheses = (0 until result.localeHypothesisCount).map { i ->
                val locale = result.getLocale(i)
                locale.toLanguageTag() to result.getConfidenceScore(locale)
            }
            decide(hypotheses)
        } catch (_: Exception) {
            null
        }
    }

    /** Igual a [detect], mas fora da thread principal (R22). */
    suspend fun detectInBackground(context: Context?, text: String): String? =
        withContext(Dispatchers.Default) { detect(context, text) }

    /** Os primeiros 2.000 caracteres do texto (R22). */
    fun sample(text: String): String = text.take(SAMPLE_LENGTH)

    /**
     * Regra de decisão pura (R22): a hipótese de maior confiança vence se tiver confiança ≥ 0,6;
     * senão nulo. Etiqueta vazia ou "und" (indeterminado) também dá nulo.
     */
    fun decide(hypotheses: List<Pair<String, Float>>): String? {
        val (tag, confidence) = hypotheses.maxByOrNull { it.second } ?: return null
        if (confidence < MINIMUM_CONFIDENCE || tag.isBlank() || tag == "und") return null
        return tag
    }
}
