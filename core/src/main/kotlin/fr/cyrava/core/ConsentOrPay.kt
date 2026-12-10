package fr.cyrava.core

/**
 * Mur « accepter ou payer » (ex. Le Point avec Sourcepoint, diagnostic du 18/11) : les seules sorties
 * sont « Tout accepter » ou « Refuser et s'abonner » (payer). Il n'existe pas de refus gratuit :
 * ce n'est pas un échec de CYRAVA, et rien ne doit être cliqué. Sert uniquement à expliquer le
 * résultat ; ne déclenche jamais d'action.
 */
object ConsentOrPay {
    private val DIRECT = listOf(
        "refuser et s abonner", "refuser et vous abonner", "refuser et m abonner",
        "reject and subscribe", "decline and subscribe", "ablehnen und abonnieren",
        // Journal des Femmes (AppConsent, 20/11) : « Refuser et payer 1 € ».
        "refuser et payer", "payer pour refuser", "reject and pay", "decline and pay",
    )
    // « Je m'abonne » / « J'accepte tous les cookies » (site Didomi + abonnement, Chrome, 20/11).
    private val SUBSCRIBE = listOf(
        "s abonner", "abonnez vous", "abonnement", "je m abonne", "m abonner",
        "subscribe", "subscription", "abonnieren", "abo",
    )
    private val ACCEPT = listOf("accepter", "tout accepter", "j accepte", "accept", "accept all", "akzeptieren")

    /** Vrai si les textes (forme canonique) de la fenêtre décrivent un choix « accepter ou payer ». */
    fun detect(canonTexts: List<String>): Boolean {
        val all = canonTexts.joinToString("  ")
        if (DIRECT.any { TextNormalizer.containsPhrase(all, it) }) return true
        return SUBSCRIBE.any { TextNormalizer.containsPhrase(all, it) } && ACCEPT.any { TextNormalizer.containsPhrase(all, it) }
    }

    fun detect(root: UiNode): Boolean = detect(root.subtreeTexts().map(TextNormalizer::canonical))

    /**
     * Seulement les formules sans ambiguïté (« Refuser et s'abonner », « Refuser et payer ») : sert dans une
     * page de préférences, où « abonnement » et « Accepter » peuvent apparaître sans former un mur payant.
     * Essais du 10/12 (Géo, Prisma Media, Sourcepoint) : « Enregistrer mes choix » grisé tant que les finalités
     * « Consentement requis » ne sont pas acceptées, et « Refuser et s'abonner (1,99 €) » en haut de la page.
     */
    fun detectDirect(root: UiNode): Boolean {
        val texts = root.subtreeTexts().toList()
        val all = texts.map(TextNormalizer::canonical).joinToString("  ")
        if (DIRECT.any { TextNormalizer.containsPhrase(all, it) }) return true
        // Même idée que la règle Didomi de DuckDuckGo Autoconsent (rules/autoconsent/didomi.json, MPL-2.0) :
        // un bouton de REFUS dont le texte parle d'argent ou d'abonnement (« € », « £ », « $ », « abonn »,
        // « abbon », « subscri ») n'est pas un refus gratuit. Seulement sur un texte court (un bouton), jamais
        // sur un paragraphe : « Refuser (1,99 €/mois) », « Rifiuta e abbonati ».
        return texts.any { raw ->
            val canon = TextNormalizer.canonical(raw)
            TextNormalizer.wordCount(canon) in 1..PAID_REFUSAL_MAX_WORDS &&
                PAID_REFUSAL_STARTS.any { canon == it || canon.startsWith("$it ") } &&
                (PAID_SYMBOLS.any { raw.contains(it) } || PAID_STEMS.any { canon.contains(it) })
        }
    }

    private const val PAID_REFUSAL_MAX_WORDS = 12
    private val PAID_REFUSAL_STARTS = listOf(
        "refuser", "je refuse", "tout refuser", "continuer sans accepter", "reject", "reject all", "decline",
        "continue without accepting", "ablehnen", "rechazar", "rifiuta", "rifiutare", "recusar", "weigeren",
    )
    private val PAID_SYMBOLS = listOf("€", "£", "$")
    private val PAID_STEMS = listOf("abonn", "abbon", "subscri", "suscri", "payer", "pay ", "bezahl", "pagar", "pagare")

    /**
     * Comme [detect], mais seulement dans le voisinage des boutons d'acceptation (3 niveaux au-dessus) :
     * un lien « S'abonner » ailleurs sur une page d'actualité (Paddock GP, 20/11/2026) ne fait pas un
     * mur payant.
     */
    fun detectNearAccept(acceptNodes: List<UiNode>): Boolean = acceptNodes.any { node ->
        var scope = node
        repeat(3) { scope = scope.parent ?: return@repeat }
        detect(scope.subtreeTexts().map(TextNormalizer::canonical))
    }

    const val REASON = "mur payant : pas de refus gratuit sur ce site (accepter ou s'abonner)"

    /** Vrai si ce motif d'historique est celui d'un mur payant. */
    fun isPaywall(reason: String?): Boolean = reason == REASON
}
