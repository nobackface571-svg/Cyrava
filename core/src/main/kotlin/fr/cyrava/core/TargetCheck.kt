package fr.cyrava.core

/**
 * Dernière vérification avant d'agir : la cible à l'écran est-elle encore celle qui a été analysée ?
 *
 * L'analyse porte sur un instantané. Entre l'instantané et l'action, l'écran peut avoir changé
 * (un bouton « Refuser » remplacé par « Accepter », une autre fenêtre passée devant). Avant tout
 * clic ou geste, l'état RÉEL de la cible est relu et comparé ; au moindre écart, on s'abstient.
 */
object TargetCheck {

    fun toggleMayAct(isChecked: Boolean, isIndeterminate: Boolean = false): Boolean =
        isChecked && !isIndeterminate

    /**
     * La fenêtre de la cible peut-elle recevoir l'action ? Oui si elle est la fenêtre active, ou si la
     * fenêtre active est une autre fenêtre de LA MÊME appli (bulle d'aide de Firefox, par exemple)
     * qui ne recouvre pas le centre de la cible. Une autre appli au premier plan n'est jamais acceptée.
     */
    fun targetWindowUsable(
        targetWindowId: Int,
        targetPackage: String?,
        targetBounds: Bounds,
        activeWindowId: Int,
        activePackage: String?,
        activeBounds: Bounds,
    ): Boolean {
        if (activeWindowId == targetWindowId) return true
        if (targetPackage == null || activePackage != targetPackage) return false
        if (targetBounds.isEmpty) return false
        return !activeBounds.contains(targetBounds.centerX, targetBounds.centerY)
    }

    /**
     * Faut-il lire une autre fenêtre que la fenêtre active ? Seulement si la fenêtre active est
     * toute petite (moins de [SMALL_WINDOW_PERCENT] % de la plus grande fenêtre de la même appli) :
     * une bulle ou un menu. Une vraie fenêtre de consentement en dialogue reste prioritaire.
     */
    fun preferLargerWindow(activeArea: Long, largestSameAppArea: Long): Boolean =
        largestSameAppArea > 0 && activeArea * 100 < largestSameAppArea * SMALL_WINDOW_PERCENT

    const val SMALL_WINDOW_PERCENT = 20

    fun windowMismatch(
        expectedPackage: String,
        expectedBounds: Bounds,
        actualPackage: String?,
        actualBounds: Bounds,
        windowOnTop: Boolean,
    ): String? {
        if (actualPackage != expectedPackage) return "autre appli au premier plan"
        if (!windowOnTop) return "la fenêtre analysée n'est plus au premier plan"
        if (actualBounds != expectedBounds) return "cible déplacée depuis l'analyse"
        return null
    }

    /**
     * État réel de la cible, relu juste avant l'action.
     *
     * @param texts textes de la cible et de ses descendants (hors champs de saisie).
     * @param windowOnTop la fenêtre de la cible est toujours la fenêtre active.
     */
    data class Live(
        val packageName: String?,
        val texts: List<String>,
        val bounds: Bounds,
        val windowOnTop: Boolean,
        val isVisibleToUser: Boolean = true,
        val isEnabled: Boolean = true,
    )

    /**
     * Renvoie la raison de s'abstenir, ou null si la cible est inchangée.
     *
     * @param live null si la cible n'existe plus ou n'a pas pu être relue.
     * @param forGesture un appui par coordonnées exige en plus la même position ; toutes les actions
     *   exigent la même fenêtre au premier plan.
     */
    fun mismatch(
        expectedPackage: String,
        expected: UiNode,
        live: Live?,
        guard: SafetyGuard,
        forGesture: Boolean,
        selectionConfirm: Boolean = false,
        offscreenAllowed: Boolean = false,
    ): String? {
        if (live == null) return "cible disparue ou illisible"
        if (live.packageName != expectedPackage) return "autre appli au premier plan"
        if (!live.windowOnTop) return "la fenêtre analysée n'est plus au premier plan"
        // Interrupteur à décocher ou bouton à faire apparaître, hors de l'écran (21/11 au soir) : seule la
        // visibilité est dispensée, et jamais pour un geste. Même fenêtre au premier plan, même libellé,
        // garde-fou : tout le reste est exigé.
        val visibilityExempt = offscreenAllowed && !forGesture && !selectionConfirm
        if (!visibilityExempt && (!expected.isVisibleToUser || !live.isVisibleToUser)) return "cible non visible à l'écran"
        if (!expected.isEnabled || !live.isEnabled) return "cible désactivée"
        val before = expected.subtreeTexts().map(TextNormalizer::canonical).filter { it.isNotEmpty() }.sorted()
        val now = live.texts.map(TextNormalizer::canonical).filter { it.isNotEmpty() }.sorted()
        if (before != now) return "libellé de la cible modifié depuis l'analyse"
        for (t in live.texts) {
            val verdict = guard.checkText(t, selectionConfirm)
            if (verdict is SafetyGuard.Verdict.Blocked) return verdict.reason
        }
        if (forGesture) {
            if (expected.bounds.isEmpty || live.bounds.isEmpty || live.bounds != expected.bounds) {
                return "cible déplacée ou hors zone depuis l'analyse"
            }
        }
        return null
    }

    /**
     * Appui aux coordonnées ([x], [y]) sur [target] : renvoie la raison de NE PAS appuyer, ou null.
     *
     * Essais du 10/12 (Didomi de Free dans Firefox, 18 h 46) : Firefox annonçait certains boutons radio
     * « Refuser » par-dessus d'AUTRES lignes (« Refuser · profils publicitaires » placé sur la ligne
     * « Stocker des informations »), alors que leur ligne était bien plus bas. Un appui au centre aurait
     * touché un autre choix. Sont donc refusés :
     *  - un point hors de la cible ;
     *  - une cible placée hors de sa propre ligne (premier parent qui a une position) : la position
     *    annoncée n'est pas fiable ;
     *  - tout AUTRE élément visible cliquable ou cochable qui contient le point (une autre ligne, un
     *    « Accepter »…), et tout texte interdit par le garde-fou au point d'appui.
     * Seuls la cible, ses descendants et ses ancêtres (qui la contiennent forcément) sont tolérés, et
     * seulement si aucun ancêtre ne porte de texte interdit et, pour une cible qui n'agit pas elle-même,
     * si aucun ancêtre n'est cliquable. Les éléments annoncés invisibles comptent aussi.
     * Dans le doute (position de la ligne inconnue), aucun appui.
     */
    fun tapConflict(target: UiNode, x: Int, y: Int, guard: SafetyGuard): String? {
        if (target.bounds.isEmpty || !target.bounds.contains(x, y)) return "point d'appui hors de la cible"
        val targetActs = target.isClickable || target.isCheckable
        val ancestors = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<UiNode, Boolean>())
        var root: UiNode = target
        var p = target.parent
        var lineChecked = false
        while (p != null) {
            ancestors.add(p)
            if (!lineChecked && !p.bounds.isEmpty) {
                lineChecked = true
                if (!p.bounds.contains(x, y)) return "position de la cible incohérente avec sa ligne : appui aux coordonnées refusé"
            }
            // Relecture sécurité du 10/12 : un appui sur une cible qui n'agit pas elle-même remonte au premier
            // parent cliquable (« Accepter les cookies… » qui contient « Refuser » et un autre bouton) : refusé.
            if (!targetActs && (p.isClickable || p.isCheckable)) return "l'appui remonterait à un élément parent cliquable"
            // Libellés de la ligne, avec la même règle que l'analyse (labelTexts) : la description complémentaire
            // d'un parent non actionnable (titre de la page porté par la WebView, « Accept the invitation · GitHub »)
            // ne bloque pas tous les appuis de la page (contre-relecture du 10/12).
            for (t in labelTexts(p.text, p.contentDescription, p.supplementalDescription, p.isClickable || p.isCheckable)) {
                if (guard.checkText(t) is SafetyGuard.Verdict.Blocked) return "texte interdit sur une ligne qui contient le point d'appui"
            }
            root = p
            p = p.parent
        }
        // Position de la ligne inconnue : dans le doute, aucun appui.
        if (!lineChecked) return "position de la ligne inconnue : appui aux coordonnées refusé"
        val stack = ArrayDeque<UiNode>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val n = stack.removeLast()
            if (n === target) continue // la cible et tout son sous-arbre sont tolérés
            // Annoncé invisible ou non : les positions et la visibilité annoncées par une page web ne sont pas
            // fiables (Firefox, 10/12). Tout élément placé au point compte.
            if (n !in ancestors && n.bounds.contains(x, y)) {
                if (n.isClickable || n.isCheckable) return "un autre élément cliquable se trouve au point d'appui"
                // Élément AU point d'appui : description complémentaire toujours lue (GitHub, 10/12 : un « Accept »
                // n'est nommé que là) ; elle ne sert ici qu'à refuser un appui.
                for (t in listOfNotNull(n.text, n.contentDescription, n.supplementalDescription)) {
                    if (guard.checkText(t) is SafetyGuard.Verdict.Blocked) return "texte interdit au point d'appui"
                }
            }
            stack.addAll(n.children)
        }
        return null
    }
}

/** Noms des fichiers de diagnostic : uniques même pour deux captures dans la même seconde. */
object DiagnosticNames {
    /**
     * @param stamp horodatage (« 20261116-101500 »).
     * @param exists indique si un nom est déjà pris.
     */
    fun next(packageName: String, stamp: String, exists: (String) -> Boolean): String {
        val safePkg = packageName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val base = "diagnostic-$safePkg-$stamp"
        if (!exists("$base.json")) return "$base.json"
        var n = 2
        while (exists("$base-$n.json")) n++
        return "$base-$n.json"
    }
}
