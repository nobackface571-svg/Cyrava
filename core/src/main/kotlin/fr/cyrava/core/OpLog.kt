package fr.cyrava.core

/**
 * Description d'une opération pour le journal Android (logcat), SANS aucun texte de l'écran (contre-audit N5 :
 * les libellés restent réservés aux fichiers de diagnostic). Essais du 15/12 : le journal disait seulement
 * « refus », sans dire QUEL élément était touché ni OÙ ; il a fallu une radiographie de l'écran pour voir que
 * « Tout refuser » avait une hauteur nulle, hors de l'écran. On écrit maintenant le type de geste, le type de
 * cible, la position à l'écran et la visibilité annoncée : de quoi voir ce genre de problème dans le journal seul.
 */
object OpLog {
    fun describe(op: Op): String = when (op) {
        is Op.Click -> {
            val what = if (op.isToggle) "interrupteur" else if (op.selectionConfirm) "validation de la sélection" else "bouton"
            val (how, node) = when (val t = op.target) {
                is ClickTarget.Node -> "action d'accessibilité" to t.node
                is ClickTarget.Point -> "appui en (${t.x}, ${t.y})" to t.node
            }
            "clic $what : $how, ${place(node)}, appui de secours=${yesNo(op.allowTapFallback && !op.offscreen)}"
        }
        is Op.ShowOnScreen -> "faire apparaître : ${place(op.node)}"
        is Op.Expand -> "déplier : ${place(op.node)}"
        is Op.Scroll -> "défilement : conteneur ${bounds(op.container.bounds)}, repli ${bounds(op.fallbackArea)}"
        is Op.Swipe -> "balayage : zone ${bounds(op.area)}"
    }

    private fun place(n: UiNode): String =
        "${kind(n.className)} ${bounds(n.bounds)}" +
            (if (n.bounds.isEmpty) " (taille nulle)" else "") +
            ", visible=${yesNo(n.isVisibleToUser)}, actif=${yesNo(n.isEnabled)}"

    /**
     * Type de cible parmi une liste FIXE, écrite par CYRAVA. Relecture CodeRabbit (PR 47) : le nom de classe est
     * fourni par l'appli surveillée (elle peut y mettre n'importe quel texte) ; il n'est jamais recopié dans le journal.
     */
    internal fun kind(className: String): String {
        val c = className.substringAfterLast('.').lowercase()
        return when {
            "webview" in c -> "page web"
            "switch" in c || "toggle" in c -> "interrupteur"
            "checkbox" in c || "checkedtextview" in c -> "case"
            "radiobutton" in c -> "choix radio"
            "imagebutton" in c -> "bouton image"
            "button" in c -> "bouton"
            "textview" in c || "edittext" in c -> "texte"
            "image" in c -> "image"
            c == "view" || c == "viewgroup" || "layout" in c -> "zone"
            else -> "autre"
        }
    }

    private fun bounds(b: Bounds): String = "[${b.left},${b.top}][${b.right},${b.bottom}]"

    private fun yesNo(v: Boolean) = if (v) "oui" else "non"
}
