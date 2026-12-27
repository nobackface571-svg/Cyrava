package fr.cyrava.core

/**
 * L'utilisateur reprend la main pendant une session (12/12, page GitHub de la PR 40 : CYRAVA faisait défiler la
 * page sans fin, il a fallu le mettre en pause).
 *
 * CYRAVA ne fait défiler que vers le bas (ACTION_SCROLL_FORWARD, balayage vers le haut de l'écran). Un retour vers
 * le HAUT d'une même liste, mesuré par Android (position « scrollY » de l'événement de défilement), ne vient donc pas
 * de lui, sauf juste après une de ses propres actions (« amener à l'écran », clic qui recharge la page) : ces
 * moments sont exclus par un délai de grâce.
 *
 * Prudence : une liste est reconnue par sa fenêtre, son type et sa longueur totale. Si la longueur change (liste
 * qui se charge), c'est une autre liste : rien n'est conclu. Position inconnue (négative) : rien n'est conclu.
 * Cette classe ne fait que décider ; le service arrête la session et la note « interrompue » dans l'historique.
 */
class UserTakeover(
    private val graceMs: Long = GRACE_MS,
    private val minBackwardPx: Int = MIN_BACKWARD_PX,
) {
    /** Point le plus bas atteint par chaque liste (plus grande position « scrollY ») depuis la dernière référence. */
    private val lowestPoint = HashMap<String, Int>()
    private var ownMoveUntil = Long.MIN_VALUE

    /** Nouvelle session : les positions d'avant ne comptent plus. */
    @Synchronized
    fun reset() {
        lowestPoint.clear()
        ownMoveUntil = Long.MIN_VALUE
    }

    /** CYRAVA agit (clic, défilement, « amener à l'écran ») : les mouvements qui suivent viennent de lui. */
    @Synchronized
    fun ownAction(now: Long) {
        ownMoveUntil = maxOf(ownMoveUntil, now + graceMs)
    }

    /**
     * Événement de défilement reçu pendant une session. [list] identifie la liste (fenêtre, type, longueur totale) ;
     * [position] est la position verticale lue par Android. Vrai : l'utilisateur fait remonter la liste lui-même.
     */
    @Synchronized
    fun onScrolled(list: String, position: Int, now: Long): Boolean {
        if (position < 0) return false
        val lowest = lowestPoint[list]
        // Première position connue, ou mouvement attribué à CYRAVA : nouvelle référence, rien n'est conclu.
        if (lowest == null || now <= ownMoveUntil) {
            lowestPoint[list] = position
            return false
        }
        // Relecture CodeRabbit (PR 51) : la remontée est mesurée depuis le point le plus bas atteint, et non depuis le
        // dernier petit pas. Une remontée lente (900, 880, 860, 840, 820) est donc vue.
        val newLowest = maxOf(lowest, position)
        lowestPoint[list] = newLowest
        return newLowest - position >= minBackwardPx
    }

    companion object {
        /** Délai après une action de CYRAVA pendant lequel un mouvement lui est attribué. */
        const val GRACE_MS = 1_500L
        /** Remontée minimale (pixels) pour conclure à un geste de l'utilisateur, pas à un petit rebond. */
        const val MIN_BACKWARD_PX = 48
    }
}
