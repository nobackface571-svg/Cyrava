package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Discussion GitHub n° 14 (07/12/2026) : 7,4 s de défilement sur 13,4 s dans l'appli Thèmes de Xiaomi.
 * L'attente après un défilement s'arrête dès que la liste est posée, sans jamais annoncer un
 * déplacement qui n'a pas été mesuré.
 */
class ScrollSettleTest {
    private val start = listOf("0:0,100,500,200", "1:0,200,500,300")
    private val moved = listOf("0:0,-300,500,-200", "1:0,-200,500,-100")
    private val moving = listOf("0:0,-100,500,0", "1:0,0,500,100")
    private val further = listOf("0:0,-400,500,-300")

    /** Rejoue des relevés aux instants donnés ; renvoie le verdict et l'instant où il tombe. */
    private fun run(early: Boolean, vararg polls: Pair<Long, List<String>?>): Pair<ScrollSettle.Verdict?, Long> {
        val w = ScrollSettle(start, early)
        for ((t, m) in polls) w.observe(m, t)?.let { return it to t }
        return null to -1
    }

    /**
     * Boucle complète avec une horloge simulée : chaque relevé dure [measureMs] ; [screen] donne la
     * position (ou null) selon l'instant où le relevé commence. Renvoie la boucle et les attentes faites.
     */
    private fun simulate(
        early: Boolean,
        measureMs: Long = 0,
        screen: (Long) -> List<String>?,
    ): Pair<ScrollSettle, List<Long>> {
        var now = 0L
        val sleeps = ArrayList<Long>()
        val w = ScrollSettle.watch(
            initial = start,
            earlySettle = early,
            clock = { now },
            sleep = { sleeps.add(it); now += it },
            measure = { screen(now).also { now += measureMs } },
        )
        return w to sleeps
    }

    @Test fun balayage_liste_posee_tot_reconnue_avant_l_ancienne_attente() {
        val (v, t) = run(true, 70L to moved, 130L to moved)
        assertEquals(ScrollSettle.Verdict.SETTLED, v)
        assertEquals(130L, t)
        assertTrue("plus tôt que les 180 ms d'avant", t < ScrollSettle.MIN_MOVED_MS)
    }

    @Test fun liste_posee_jamais_reconnue_avant_120_ms() {
        val w = ScrollSettle(start, earlySettle = true)
        assertNull(w.observe(moved, 50))
        assertNull(w.observe(moved, 100))
        assertEquals(ScrollSettle.Verdict.SETTLED, w.observe(moved, 120))
    }

    @Test fun reglages_coherents_le_budget_est_atteint_avant_la_limite_de_releves() {
        // Garde-fou si les constantes changent : le dernier relevé (430 ms) arrive avant la limite.
        assertTrue(ScrollSettle.FIRST_POLL_MS + (ScrollSettle.MAX_POLLS - 2) * ScrollSettle.POLL_MS >= ScrollSettle.BUDGET_MS)
        assertTrue(ScrollSettle.MIN_SETTLED_MS < ScrollSettle.MIN_MOVED_MS)
    }

    @Test fun natif_jamais_pose_avant_180_ms() {
        // Pages web animées : deux relevés identiques ne prouvent pas que la liste est arrêtée.
        val w = ScrollSettle(start, earlySettle = false)
        assertNull(w.observe(moved, 70))
        assertNull(w.observe(moved, 130))
        assertEquals(ScrollSettle.Verdict.MOVED, w.observe(moved, 190))
    }

    @Test fun deplacement_non_pose_jamais_accepte_sur_un_releve_commence_avant_180_ms() {
        val (v, t) = run(true, 70L to moving, 130L to moved, 190L to further)
        assertEquals(ScrollSettle.Verdict.MOVED, v)
        assertEquals(190L, t)
    }

    @Test fun liste_en_retard_reconnue_sans_attendre_430_ms() {
        // Ancien code : rien à 180 ms → nouvelle mesure à 430 ms. Désormais : dès que ça bouge.
        val (v, t) = run(false, 70L to start, 130L to start, 190L to start, 250L to moved)
        assertEquals(ScrollSettle.Verdict.MOVED, v)
        assertEquals(250L, t)
    }

    @Test fun rien_ne_bouge_dernier_releve_commence_a_430_ms_comme_avant() {
        val (w, sleeps) = simulate(early = false, measureMs = 25) { start }
        assertEquals(ScrollSettle.Verdict.UNCHANGED, w.result)
        assertEquals(70L, sleeps.first())
        // Le temps des relevés ne raccourcit pas l'attente : le dernier relevé commence à 430 ms ou après.
        val lastPollAt = sleeps.sum() + 25L * (sleeps.size - 1)
        assertTrue("dernier relevé à $lastPollAt ms", lastPollAt >= ScrollSettle.BUDGET_MS && lastPollAt < ScrollSettle.BUDGET_MS + 60)
        assertFalse(w.sawMovement)
    }

    @Test fun liste_tres_en_retard_vue_sur_le_releve_de_430_ms() {
        // Relevés lents (90 ms chacun) : la liste ne bouge qu'à partir de 420 ms et doit être vue.
        val (w, _) = simulate(early = false, measureMs = 90) { t -> if (t >= 420) moved else start }
        assertEquals(ScrollSettle.Verdict.MOVED, w.result)
    }

    @Test fun releve_illisible_jamais_pris_pour_un_deplacement() {
        val (w, _) = simulate(early = true) { null }
        assertEquals(ScrollSettle.Verdict.UNREADABLE, w.result)
        assertFalse(w.sawMovement)
        // Deux relevés illisibles de suite ne font jamais une liste « posée ».
        val w2 = ScrollSettle(start, true)
        assertNull(w2.observe(null, 70))
        assertNull(w2.observe(null, 130))
    }

    @Test fun bouge_puis_illisible_signale_le_deplacement_deja_vu() {
        val (w, _) = simulate(early = false) { t -> if (t < 100) moving else null }
        assertEquals(ScrollSettle.Verdict.UNREADABLE, w.result)
        assertTrue("l'exécuteur ne relance pas de second défilement", w.sawMovement)
    }

    @Test fun bouge_puis_revenu_au_depart_immobile_jamais_pose() {
        val (w, _) = simulate(early = true) { t -> if (t < 100) moving else start }
        assertEquals(ScrollSettle.Verdict.UNCHANGED, w.result)
        val w2 = ScrollSettle(start, true)
        assertNull(w2.observe(start, 70))
        assertNull(w2.observe(start, 130))
    }

    @Test fun nombre_de_releves_borne_meme_si_l_horloge_n_avance_pas() {
        var n = 0
        val w = ScrollSettle.watch(start, false, clock = { 0L }, sleep = {}, measure = { n++; moving })
        assertEquals(ScrollSettle.MAX_POLLS, n)
        assertEquals(ScrollSettle.Verdict.MOVED, w.result)
        var m = 0
        val w2 = ScrollSettle.watch(start, false, clock = { 0L }, sleep = {}, measure = { m++; start })
        assertEquals(ScrollSettle.MAX_POLLS, m)
        assertEquals(ScrollSettle.Verdict.UNCHANGED, w2.result)
    }

    @Test fun attentes_courtes_puis_jamais_au_dela_du_budget() {
        val (_, sleeps) = simulate(early = false) { start }
        assertEquals(listOf(70L, 60L, 60L, 60L, 60L, 60L, 60L), sleeps)
        val w = ScrollSettle(start, false)
        w.observe(start, 70)
        assertEquals(10L, w.nextDelayMs(420))
        assertEquals(0L, w.nextDelayMs(500))
    }
}
