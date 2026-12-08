package fr.cyrava.core

/**
 * Rythme de lecture de l'écran quand aucune fenêtre de cookies n'est trouvée (économie d'énergie, 08/12).
 *
 * Un jeu redessine son écran en continu : avant, CYRAVA le relisait une fois par seconde pendant toute la
 * partie. Désormais, le rythme ralentit par paliers tant que rien n'est trouvé :
 * - rythme normal ([normalMs]) pour les [FAST_READS] premières lectures ;
 * - une lecture par seconde pendant les [STEP1_AFTER_MS] premières secondes sans rien ;
 * - toutes les 3 s jusqu'à [STEP2_AFTER_MS] ;
 * - toutes les 10 s ensuite.
 * Une nouvelle fenêtre de l'appli (nouvel écran, menu, fenêtre par-dessus) remet tout au rythme normal :
 * c'est au service de remettre les compteurs à zéro.
 */
object IdlePacing {
    const val FAST_READS = 5
    const val SLOW_MS = 1_000L
    const val STEP1_AFTER_MS = 30_000L
    const val STEP1_MS = 3_000L
    const val STEP2_AFTER_MS = 120_000L
    const val STEP2_MS = 10_000L

    /**
     * Attente avant la prochaine lecture.
     * @param idleReads lectures consécutives sans fenêtre de cookies.
     * @param idleForMs temps écoulé depuis la première de ces lectures (0 si aucune).
     */
    fun waitMs(idleReads: Int, idleForMs: Long, normalMs: Long): Long = when {
        idleReads < FAST_READS -> normalMs
        idleForMs >= STEP2_AFTER_MS -> STEP2_MS
        idleForMs >= STEP1_AFTER_MS -> STEP1_MS
        else -> SLOW_MS
    }.coerceAtLeast(normalMs)
}
