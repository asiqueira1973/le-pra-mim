package com.dablab.lepramim.player

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Testes da navegação da fila "Ouvir hoje" (R25, OH7). */
class ListenTodayCursorTest {
    /** Itens sem áudio são pulados nos dois sentidos; sem nenhum, nulo. */
    @Test fun playableIndexSkipsItemsWithoutAudio() = runTest {
        val ids = listOf("a", "b", "c", "d")
        val playable = setOf("a", "d")
        assertEquals(3, ListenTodayCursor.playableIndex(ids, 1, 1) { it in playable })
        assertEquals(0, ListenTodayCursor.playableIndex(ids, 2, -1) { it in playable })
        assertNull(ListenTodayCursor.playableIndex(ids, 0, 1) { false })
        assertNull(ListenTodayCursor.playableIndex(ids, -1, -1) { true })
    }

    /** OH7: rótulo só com item da fila tocando. */
    @Test fun labelFollowsCurrentItem() {
        val c = ListenTodayCursor()
        assertNull(c.label)
        c.set(listOf("a", "b", "c"))
        assertTrue(c.isActive)
        assertNull(c.label)
        c.started(1)
        assertEquals("Ouvir hoje · 2 de 3", c.label)
        assertEquals(2, c.nextIndex)
        c.set(null)
        assertFalse(c.isActive)
        assertNull(c.label)
    }

    /** Reordenar mantém o item atual; tirar o atual e depois o seguinte mantém o próximo certo. */
    @Test fun changedKeepsCurrentAndRightNext() {
        val c = ListenTodayCursor()
        c.set(listOf("a", "b", "c", "d"))
        c.started(1)
        c.changed(listOf("b", "a", "c", "d"), "b")
        assertEquals("Ouvir hoje · 1 de 4", c.label)
        assertEquals(1, c.nextIndex)
        c.changed(listOf("a", "b", "c", "d"), "b")
        assertEquals(2, c.nextIndex)
        // O atual ("b") sai: o próximo é o que vinha depois dele ("c").
        c.changed(listOf("a", "c", "d"), "b")
        assertNull(c.label)
        assertEquals(1, c.nextIndex)
        // O seguinte ("c") também sai: o próximo passa a ser "d".
        c.changed(listOf("a", "d"), "b")
        assertEquals(1, c.nextIndex)
        // Fila vazia sai do modo fila.
        c.changed(emptyList(), "b")
        assertFalse(c.isActive)
    }
}
