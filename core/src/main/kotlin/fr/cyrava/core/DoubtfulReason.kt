package fr.cyrava.core

/**
 * Motif « à terminer à la main » quand des interrupteurs restent douteux (discussion GitHub n° 14,
 * 07/12/2026 : formulaire Google UMP dans l'appli Thèmes de Xiaomi). Avant, un seul nombre
 * (« 26 interrupteur(s) impossibles à lire ou à désactiver ») ne disait pas POURQUOI : état non publié
 * par la page, interrupteur resté activé, hors d'atteinte ou non relu.
 *
 * Chaque interrupteur douteux est compté une seule fois, dans le premier groupe qui le concerne :
 * état illisible, puis resté activé, puis hors d'atteinte, puis « autre » (cliqué sans relecture,
 * vu activé sans avoir pu être traité). La somme des groupes vaut toujours le total.
 *
 * Rien ne change dans la décision : ce motif est écrit seulement quand l'enregistrement est déjà
 * laissé à l'utilisateur.
 */
internal fun doubtfulHoldReason(
    doubtful: Set<String>,
    unknown: Set<String>,
    stillOn: Set<String>,
    blocked: Set<String>,
    attempted: Set<String> = emptySet(),
): String {
    // Un interrupteur déjà cliqué dont la page ne publie plus l'état est compté « non relu »,
    // jamais « d'état illisible » : la phrase « CYRAVA n'y touche pas » serait alors fausse.
    val unreadable = doubtful.intersect(unknown) - attempted
    val stayedOn = doubtful.intersect(stillOn) - unreadable
    val unreachable = doubtful.intersect(blocked) - unreadable - stayedOn
    val other = doubtful.size - unreadable.size - stayedOn.size - unreachable.size
    if (unreadable.size == doubtful.size) {
        // Cas de la discussion n° 14 : la page ne dit pas si ses interrupteurs sont activés.
        // CYRAVA n'y touche pas (un clic pourrait les activer au lieu de les désactiver).
        return "${doubtful.size} interrupteur(s) n'indiquent pas s'ils sont activés ; CYRAVA n'y touche pas : validation laissée à l'utilisateur"
    }
    return "${doubtful.size} interrupteur(s) impossibles à lire ou à désactiver " +
        "(${unreadable.size} d'état illisible, ${stayedOn.size} restés activés, ${unreachable.size} hors d'atteinte, $other non relus) " +
        ": validation laissée à l'utilisateur"
}
