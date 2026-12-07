package fr.cyrava.core

/**
 * Attente de fin de défilement, mesurée plutôt que fixe (07/12, discussion n° 14 : dans l'appli Thèmes
 * de Xiaomi, 7,4 s de défilement sur 13,4 s, environ 1,85 s par défilement).
 *
 * Avant, chaque défilement attendait toujours 180 ms avant une première mesure, puis encore 250 ms
 * avant une seconde si rien n'avait bougé, même quand la liste s'était posée bien plus tôt. Désormais
 * la position de la liste est relevée à intervalles courts. Les instants comparés sont ceux du DÉBUT
 * de chaque relevé (l'écran qu'il reflète), comme l'étaient les deux anciennes mesures :
 *
 * - **posée** ([earlySettle] seulement) : deux relevés de suite identiques entre eux et différents du
 *   départ, le second commencé à 120 ms ou plus → la liste a bougé puis s'est arrêtée : on continue
 *   aussitôt. Réservé au balayage terminé doigt immobile (pas d'élan). Après un défilement natif (pages web animées, arbre mis à
 *   jour par paquets), deux relevés identiques ne prouvent pas l'arrêt : jamais avant 180 ms ;
 * - **bougée** : un relevé commencé à 180 ms ou plus diffère du départ (comme l'ancienne 1re mesure) ;
 * - **immobile** : un relevé commencé à 430 ms ou plus est identique au départ (comme l'ancienne
 *   seconde mesure) ;
 * - **illisible** : le dernier relevé n'a pas pu être lu ; [sawMovement] dit si un déplacement avait
 *   déjà été vu avant (on ne relance alors pas un second défilement, voir l'exécuteur).
 *
 * Rien ne change dans ce qui est décidé : « bougée » exige toujours un déplacement mesuré, jamais
 * supposé, et le moteur relit l'écran avant tout décochage. Aucun texte d'écran : seulement des positions.
 */
class ScrollSettle(private val initial: List<String>, private val earlySettle: Boolean) {

    enum class Verdict { SETTLED, MOVED, UNCHANGED, UNREADABLE }

    private var previous: List<String>? = null
    private var polls = 0

    /** Vrai si un relevé lisible a déjà montré la liste ailleurs qu'au départ. */
    var sawMovement = false
        private set

    /**
     * Relevé commencé [polledAtMs] après le défilement ([measure] null = illisible). Renvoie le verdict,
     * ou null s'il faut relever encore après [nextDelayMs].
     */
    fun observe(measure: List<String>?, polledAtMs: Long): Verdict? {
        polls++
        val last = previous
        previous = measure
        val moved = measure != null && measure != initial
        if (moved) sawMovement = true
        if (moved && earlySettle && measure == last && polledAtMs >= MIN_SETTLED_MS) return Verdict.SETTLED
        if (moved && polledAtMs >= MIN_MOVED_MS) return Verdict.MOVED
        if (polledAtMs >= BUDGET_MS || polls >= MAX_POLLS) {
            return when {
                measure == null -> Verdict.UNREADABLE
                moved -> Verdict.MOVED
                else -> Verdict.UNCHANGED
            }
        }
        return null
    }

    /** Attente avant le prochain relevé ; le dernier relevé commence au plus tôt à [BUDGET_MS]. */
    fun nextDelayMs(elapsedMs: Long): Long =
        (if (polls == 0) FIRST_POLL_MS else POLL_MS).coerceAtMost((BUDGET_MS - elapsedMs).coerceAtLeast(0))

    companion object {
        /** Premier relevé : la plupart des listes ont commencé à bouger. */
        const val FIRST_POLL_MS = 70L
        /** Intervalle entre deux relevés (chaque relevé interroge aussi l'appli, ce qui prend du temps). */
        const val POLL_MS = 60L
        /** « Liste posée » jamais reconnue sur un relevé commencé avant (arbre parfois mis à jour en retard). */
        const val MIN_SETTLED_MS = 120L
        /** Ancienne première mesure : un déplacement non posé n'est jamais accepté sur un relevé plus tôt. */
        const val MIN_MOVED_MS = 180L
        /** Ancienne seconde mesure (180 + 250 ms) : un relevé commencé à partir de là conclut. */
        const val BUDGET_MS = 430L
        /** Garde-fou : jamais plus de relevés que ça, quelle que soit l'horloge. */
        const val MAX_POLLS = 8

        /**
         * Boucle complète, utilisée par l'appli : [sleep] attend, [clock] donne l'heure en ms, [measure]
         * relève la position (null = illisible). Fonction « inline » : [sleep] et [measure] peuvent
         * suspendre (attente de coroutine) dans l'appli, et sont simulés dans les tests.
         */
        inline fun watch(
            initial: List<String>,
            earlySettle: Boolean,
            clock: () -> Long,
            sleep: (Long) -> Unit,
            measure: () -> List<String>?,
        ): ScrollSettle {
            val w = ScrollSettle(initial, earlySettle)
            val start = clock()
            while (w.result == null) {
                sleep(w.nextDelayMs(clock() - start))
                val polledAt = clock() - start
                w.result = w.observe(measure(), polledAt)
            }
            return w
        }
    }

    /** Verdict final de [watch]. */
    var result: Verdict? = null
}
