package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Discussion GitHub n° 14 (07/12/2026) : formulaire Google UMP dans l'appli Thèmes de Xiaomi,
 * « 26 interrupteur(s) impossibles à lire ou à désactiver ». Le testeur demandait une raison claire.
 * Le motif dit maintenant pourquoi, sans rien changer à la décision (toujours aucun enregistrement).
 */
class Discussion14UmpTest {
    private fun sigs(prefix: String, n: Int) = (1..n).map { "$prefix$it" }.toSet()

    @Test fun tous_d_etat_illisible_motif_clair() {
        val unknown = sigs("u", 26)
        val r = doubtfulHoldReason(unknown, unknown, emptySet(), emptySet())
        assertEquals(
            "26 interrupteur(s) n'indiquent pas s'ils sont activés ; CYRAVA n'y touche pas : validation laissée à l'utilisateur",
            r,
        )
        val k = ReasonCatalog.parse(r)!!
        assertEquals("unknown_hold", k.id)
        assertEquals(listOf("26"), k.args)
    }

    @Test fun causes_melangees_detaillees_sans_double_compte() {
        val unknown = sigs("u", 10)
        val stillOn = sigs("s", 4) + "u1" // déjà compté comme illisible : pas compté deux fois
        val blocked = sigs("b", 3) + "s1" // déjà compté comme resté activé
        val doubtful = unknown + stillOn + blocked + setOf("x1", "x2")
        val r = doubtfulHoldReason(doubtful, unknown, stillOn, blocked)
        val k = ReasonCatalog.parse(r)!!
        assertEquals("doubtful_hold_detail", k.id)
        assertEquals(listOf("19", "10", "4", "3", "2"), k.args)
        val parts = k.args.drop(1).sumOf { it.toInt() }
        assertEquals(k.args[0].toInt(), parts)
    }

    @Test fun interrupteur_deja_clique_jamais_annonce_non_touche() {
        val unknown = sigs("u", 3)
        val r = doubtfulHoldReason(unknown, unknown, emptySet(), emptySet(), attempted = setOf("u1"))
        val k = ReasonCatalog.parse(r)!!
        assertEquals("doubtful_hold_detail", k.id)
        assertEquals(listOf("3", "2", "0", "0", "1"), k.args)
    }

    @Test fun ancien_motif_de_l_historique_toujours_reconnu() {
        assertEquals(
            "doubtful_hold",
            ReasonCatalog.parse("26 interrupteur(s) impossibles à lire ou à désactiver : validation laissée à l'utilisateur")?.id,
        )
    }
}
