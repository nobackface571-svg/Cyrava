package fr.cyrava.core

/**
 * « Autoriser la sélection » (Cookiebot et d'autres) et « Accepter les choix » / « Accepter la sélection » :
 * boutons qui ENREGISTRENT les choix affichés. Ils contiennent « autoriser » ou « accepter », donc le
 * garde-fou les bloque toujours… sauf dans un cas précis, validé par le propriétaire le 18/11/2026
 * (« Autoriser la sélection ») et le 09/12/2026 (« Accepter les choix », « Accepter la sélection ») :
 *
 * - le libellé est EXACTEMENT une des formules ci-dessous (jamais « Autoriser tous ») ;
 * - le bouton est DANS le panneau de consentement analysé, pas ailleurs dans la page ;
 * - l'exploration est terminée (rien de replié, bas de liste atteint, onglets visités) ;
 * - CYRAVA est dans les préférences et a VU tous les interrupteurs, tous d'état connu, et plus
 *   aucun n'est activé (sauf les catégories obligatoires que le site interdit de décocher) ;
 * - jamais « Tout accepter », « Accepter tout », « Accept all » : ce ne sont pas des formules ;
 * - aucun choix radio douteux, aucune capture incomplète.
 *
 * Valider une sélection où tout est refusé revient alors à refuser. Ces formules sont fixées dans
 * le code : un fichier de règles importé ne peut pas en ajouter.
 */
object SelectionConfirm {
    // Formules exactes (forme canonique : minuscules, sans accents). Aucune ne contient « tout » / « all ».
    val FORMULAS: Set<String> = setOf(
        // Cookiebot (18/11/2026).
        "autoriser la selection", "autoriser ma selection",
        "allow selection", "allow my selection",
        "auswahl erlauben",
        // « Accepter les choix » / « Accepter la sélection » (09/12/2026), mêmes conditions strictes.
        "accepter la selection", "accepter ma selection",
        "accepter les choix", "accepter mes choix",
        "accept selection", "accept my selection",
        "accept choices", "accept my choices",
        "auswahl akzeptieren",
        "aceptar seleccion", "aceptar mi seleccion",
    )

    fun isFormula(canon: String): Boolean = canon in FORMULAS

    /** Premier élément cliquable, visible et actif dont tous les textes sont une de ces formules. */
    fun find(root: UiNode): UiNode? = root.walk().firstOrNull { n ->
        n.isClickable && n.isEnabled && n.isVisibleToUser && !n.bounds.isEmpty &&
            !n.isEditable && !n.isPassword && !n.isAccessibilityDataSensitive && !n.insideProtectedSubtree &&
            n.subtreeTexts().map(TextNormalizer::canonical).filter { it.isNotEmpty() }
                .let { texts -> texts.isNotEmpty() && texts.all(::isFormula) }
    }
}
