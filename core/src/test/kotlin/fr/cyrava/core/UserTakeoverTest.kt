package fr.cyrava.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reprise en main par l'utilisateur (12/12, page GitHub de la PR 40 défilée sans fin). */
class UserTakeoverTest {
    private val list = "12/WebView/5000"

    @Test
    fun `remontee de la liste hors action de CYRAVA - l'utilisateur reprend la main`() {
        val t = UserTakeover()
        assertFalse(t.onScrolled(list, 900, 10_000))
        assertTrue(t.onScrolled(list, 400, 10_200))
    }

    @Test
    fun `defilement vers le bas - jamais une reprise en main`() {
        val t = UserTakeover()
        t.onScrolled(list, 100, 10_000)
        assertFalse(t.onScrolled(list, 900, 10_200))
        assertFalse(t.onScrolled(list, 1_800, 20_000))
    }

    @Test
    fun `remontee juste apres une action de CYRAVA - attribuee a CYRAVA`() {
        val t = UserTakeover()
        t.onScrolled(list, 900, 10_000)
        t.ownAction(10_100)
        assertFalse(t.onScrolled(list, 0, 11_000))
    }

    @Test
    fun `petit rebond, position inconnue ou autre liste - rien n'est conclu`() {
        val t = UserTakeover()
        t.onScrolled(list, 900, 10_000)
        assertFalse(t.onScrolled(list, 880, 12_000))
        assertFalse(t.onScrolled(list, -1, 12_100))
        assertFalse(t.onScrolled("12/WebView/7000", 0, 12_200))
    }

    @Test
    fun `nouvelle session - les positions precedentes sont oubliees`() {
        val t = UserTakeover()
        t.onScrolled(list, 900, 10_000)
        t.reset()
        assertFalse(t.onScrolled(list, 0, 12_000))
    }

    /** Relecture CodeRabbit (PR 51) : petits pas de 20, aucun n'atteint le seuil ; la remontée totale, si. */
    @Test
    fun `remontee lente par petits pas - vue`() {
        val t = UserTakeover()
        assertFalse(t.onScrolled(list, 900, 10_000))
        assertFalse(t.onScrolled(list, 880, 10_100))
        assertFalse(t.onScrolled(list, 860, 10_200))
        assertTrue(t.onScrolled(list, 840, 10_300))
    }

    @Test
    fun `descente, petite remontee, nouvelle descente - jamais une reprise en main`() {
        val t = UserTakeover()
        t.onScrolled(list, 100, 10_000)
        assertFalse(t.onScrolled(list, 900, 10_100))
        assertFalse(t.onScrolled(list, 870, 10_200))
        assertFalse(t.onScrolled(list, 1_500, 10_300))
        assertFalse(t.onScrolled(list, 1_470, 10_400))
    }

    @Test
    fun `remontee pendant le delai de grace - la reference repart de la`() {
        val t = UserTakeover()
        t.onScrolled(list, 900, 10_000)
        t.ownAction(10_100)
        assertFalse(t.onScrolled(list, 200, 11_000))
        // Après le délai : un petit pas depuis la nouvelle référence n'est pas une reprise en main.
        assertFalse(t.onScrolled(list, 180, 13_000))
    }
}
