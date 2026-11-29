package com.dablab.lepramim.domain

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.RegistroGasto
import com.dablab.lepramim.data.SessaoEscuta
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

/** Critério 8.9 (T17): tempo ouvido e gasto por provedor. */
class UsageStatsTest {
    private val tz: TimeZone = TimeZone.getTimeZone("America/Sao_Paulo")

    /** Total, hoje, semana começando no domingo (fuso local), dias com escuta; gasto no mês civil e total. */
    @Test fun usageStats() {
        // Quarta-feira, 18/11/2026, 15h em São Paulo.
        val now = Calendar.getInstance(tz).apply { clear(); set(2026, Calendar.NOVEMBER, 18, 15, 0) }.timeInMillis
        val midnight = UsageStats.startOfDay(now, tz)
        fun day(offset: Int) = Calendar.getInstance(tz).apply { timeInMillis = midnight; add(Calendar.DAY_OF_MONTH, offset) }.timeInMillis
        val sessions = listOf(
            SessaoEscuta("s1", "i", day(0), 600.0, day(0)), // hoje (quarta)
            SessaoEscuta("s2", "i", day(-3), 300.0, day(-3)), // domingo, 15/11: mesma semana
            SessaoEscuta("s3", "i", day(-4), 1_200.0, day(-4)), // sábado, 14/11: semana anterior
            SessaoEscuta("s4", null, day(-40), 60.0, day(-40)), // outubro
            SessaoEscuta("s5", "i", day(0), 0.0, day(0)), // sem tempo: ignorada
        )
        val spends = listOf(
            RegistroGasto("r1", Provedor.GEMINI, "m", 100, 0.10, null, day(-1)),
            RegistroGasto("r2", Provedor.GEMINI, "m", 100, 0.05, null, day(-40)),
            RegistroGasto("r3", Provedor.ELEVENLABS, "m", 2_700, null, 2_700, day(0)),
        )
        val stats = UsageStats.compute(sessions, spends, now,
            providers = listOf(Provedor.VOZ_APARELHO, Provedor.GEMINI, Provedor.ELEVENLABS), timeZone = tz)
        assertEquals(2_160.0, stats.totalSeconds, 0.0)
        assertEquals(600.0, stats.todaySeconds, 0.0)
        assertEquals(900.0, stats.weekSeconds, 0.0)
        assertEquals(4, stats.daysWithListening)
        val gemini = stats.spend.first { it.provedor == Provedor.GEMINI }
        assertEquals(0.10, gemini.monthUSD, 0.0001)
        assertEquals(0.15, gemini.totalUSD, 0.0001)
        assertEquals("US$ 0,10 no mês · US$ 0,15 no total", gemini.displayText)
        assertEquals("2.700 créditos no mês · 2.700 no total", stats.spend.first { it.provedor == Provedor.ELEVENLABS }.displayText)
        assertEquals("Grátis", stats.spend.first { it.provedor == Provedor.VOZ_APARELHO }.displayText)
        assertEquals(listOf(Provedor.VOZ_APARELHO, Provedor.GEMINI, Provedor.ELEVENLABS), stats.spend.map { it.provedor })
        assertEquals(day(-3), UsageStats.weekStart(now, tz))
    }

    /** Tempo legível: "2 h 15 min", "15 min", "0 min". */
    @Test fun durationText() {
        assertEquals("2 h 15 min", UsageStats.duration(8_100.0))
        assertEquals("15 min", UsageStats.duration(900.0))
        assertEquals("0 min", UsageStats.duration(59.0))
        assertEquals("1 h 0 min", UsageStats.duration(3_600.0))
    }
}
