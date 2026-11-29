package com.dablab.lepramim.domain

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.RegistroGasto
import com.dablab.lepramim.data.SessaoEscuta
import com.dablab.lepramim.providers.ProviderAvailability
import java.util.Calendar
import java.util.TimeZone

/** Gasto estimado de um provedor (T17, R10). */
data class ProviderSpend(
    val provedor: Provedor,
    val monthUSD: Double = 0.0,
    val totalUSD: Double = 0.0,
    val monthCredits: Int = 0,
    val totalCredits: Int = 0,
) {
    /** Texto da linha: "Grátis" (voz do aparelho), créditos (ElevenLabs) ou US$ — mês e total. */
    val displayText: String
        get() = when (provedor) {
            Provedor.VOZ_APARELHO -> "Grátis"
            Provedor.ELEVENLABS ->
                "${Estimates.inteiro(monthCredits)} créditos no mês · ${Estimates.inteiro(totalCredits)} no total"
            Provedor.OPENAI, Provedor.GEMINI ->
                "US$ ${Estimates.centavos(monthUSD)} no mês · US$ ${Estimates.centavos(totalUSD)} no total"
        }
}

/** Números da tela Uso (T17, critério 8.9): tempo ouvido e gasto estimado. */
data class Usage(
    val totalSeconds: Double = 0.0,
    val todaySeconds: Double = 0.0,
    val weekSeconds: Double = 0.0,
    val daysWithListening: Int = 0,
    val spend: List<ProviderSpend> = emptyList(),
)

/** Cálculo da tela Uso (T17). Port do `Domain/UsageStats.swift`. */
object UsageStats {
    /**
     * Calcula a partir das sessões e dos registros de gasto (T17).
     * - Semana começa no domingo, no fuso local (critério 8.9).
     * - Mês = mês civil local (R10).
     * - Provedores na ordem dos Ajustes, mesmo sem gasto; gasto de provedor fora da lista é ignorado.
     */
    fun compute(
        sessions: List<SessaoEscuta>, spends: List<RegistroGasto>, now: Long,
        providers: List<Provedor> = ProviderAvailability.listed(), timeZone: TimeZone = TimeZone.getDefault(),
    ): Usage {
        val today = startOfDay(now, timeZone)
        val weekStart = weekStart(now, timeZone)
        var total = 0.0
        var todaySeconds = 0.0
        var week = 0.0
        val days = HashSet<Long>()
        for (session in sessions) {
            if (session.segundosOuvidos <= 0) continue
            total += session.segundosOuvidos
            val day = startOfDay(session.dia, timeZone)
            days += day
            if (day == today) todaySeconds += session.segundosOuvidos
            if (day >= weekStart) week += session.segundosOuvidos
        }
        val byProvider = LinkedHashMap<Provedor, ProviderSpend>()
        providers.forEach { byProvider[it] = ProviderSpend(it) }
        val nowCal = calendar(now, timeZone)
        for (spend in spends) {
            val entry = byProvider[spend.provedor] ?: ProviderSpend(spend.provedor)
            val c = calendar(spend.criadoEm, timeZone)
            val thisMonth = c.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR) && c.get(Calendar.MONTH) == nowCal.get(Calendar.MONTH)
            val usd = spend.custoEstimadoUsd ?: 0.0
            val credits = spend.creditosEstimados ?: 0
            byProvider[spend.provedor] = entry.copy(
                totalUSD = entry.totalUSD + usd,
                totalCredits = entry.totalCredits + credits,
                monthUSD = entry.monthUSD + if (thisMonth) usd else 0.0,
                monthCredits = entry.monthCredits + if (thisMonth) credits else 0,
            )
        }
        return Usage(total, todaySeconds, week, days.size, providers.mapNotNull { byProvider[it] })
    }

    /** Tempo legível: "2 h 15 min", "15 min", "0 min" (T17). */
    fun duration(seconds: Double): String {
        val minutes = (seconds / 60).toInt()
        return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
    }

    /** Meia-noite local do dia do instante. */
    fun startOfDay(millis: Long, timeZone: TimeZone = TimeZone.getDefault()): Long =
        calendar(millis, timeZone).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    /** Meia-noite local do domingo que abre a semana do instante (critério 8.9). */
    fun weekStart(millis: Long, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val c = calendar(startOfDay(millis, timeZone), timeZone)
        c.add(Calendar.DAY_OF_MONTH, -(c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY))
        return c.timeInMillis
    }

    private fun calendar(millis: Long, timeZone: TimeZone): Calendar =
        Calendar.getInstance(timeZone).apply { timeInMillis = millis }
}
