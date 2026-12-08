package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Test

class IdlePacingTest {
    private val normal = 200L

    @Test
    fun `premieres lectures au rythme normal`() {
        for (n in 0 until IdlePacing.FAST_READS) assertEquals(normal, IdlePacing.waitMs(n, 0, normal))
    }

    @Test
    fun `ralentissement par paliers`() {
        assertEquals(1_000L, IdlePacing.waitMs(5, 2_000, normal))
        assertEquals(1_000L, IdlePacing.waitMs(20, 29_999, normal))
        assertEquals(3_000L, IdlePacing.waitMs(30, 30_000, normal))
        assertEquals(3_000L, IdlePacing.waitMs(60, 119_999, normal))
        assertEquals(10_000L, IdlePacing.waitMs(70, 120_000, normal))
        assertEquals(10_000L, IdlePacing.waitMs(500, 3_600_000, normal))
    }

    @Test
    fun `nouvelle fenetre - compteurs a zero - rythme normal`() {
        assertEquals(normal, IdlePacing.waitMs(0, 0, normal))
    }

    @Test
    fun `une heure de jeu - beaucoup moins de lectures qu'avant`() {
        var t = 0L
        var reads = 0
        var idleSince = -1L
        while (t < 3_600_000L) {
            val idleFor = if (idleSince < 0) 0 else t - idleSince
            t += IdlePacing.waitMs(reads, idleFor, normal)
            if (idleSince < 0) idleSince = t
            reads++
        }
        // Avant : environ 3 600 lectures (une par seconde). Maintenant : environ 410.
        assertEquals("lectures : $reads", true, reads in 380..450)
    }

    @Test
    fun `jamais plus rapide que le rythme normal`() {
        assertEquals(5_000L, IdlePacing.waitMs(10, 1_000, 5_000L))
    }
}
