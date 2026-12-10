package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Banc de rejeu permanent : les 8 captures Didomi des essais du 10/12 (Firefox), nettoyées (texte gardé
 * seulement dans la fenêtre de cookies, noms de sites remplacés, reste de la page sans texte ni identifiant),
 * rangées dans `core/src/test/resources/captures-didomi-1012/`.
 *
 * Rejeu « figé » : l'écran capturé ne réagit à aucun clic (comme une page qui ne répond pas). Il montre ce que
 * le moteur ferait de cet écran, pas ce que le site aurait fait. Les captures nettoyées donnent exactement le
 * même rejeu que les originales (vérifié sur la version de main du 10/12, avant la correction).
 *
 * Résultats avant la correction du 10/12 (main après la PR 30), puis après :
 *  - 184038 : IMPOSSIBLE, validation introuvable → inchangé (l'écran ne s'ouvre pas : rejeu figé) ;
 *  - 184101, 184116 : IMPOSSIBLE après « Refuser tout » PUIS « Enregistrer » → IMPOSSIBLE sans aucun des
 *    deux : finalités vues sur « Refuser », « Voir nos partenaires » touché, mais sa page jamais vue (rejeu
 *    figé), donc pas d'enregistrement de choix non vus ;
 *  - 184505, 184518 : IMPOSSIBLE (validation cliquée, écran figé) → inchangé ;
 *  - 184531 : HANDED_OVER après « Refuser tout » → HANDED_OVER sans « Refuser tout » ;
 *  - 184626 : HANDED_OVER après 9 défilements vers « Refuser tout » → « Enregistrer » grisé amené à l'écran
 *    (aucun clic), relu, puis HANDED_OVER sans « Refuser tout » ;
 *  - 184651 : PARTIAL → inchangé.
 */
class CapturesDidomi10DecTest {
    private val rules = TestRules.rules
    private val guard = SafetyGuard(rules)

    private fun path(id: String) = "captures-didomi-1012/didomi-$id.json"

    private class Replay(val acts: List<Step.Act>, val outcome: Outcome?) {
        val clicks: List<Op.Click> get() = acts.flatMap { it.ops }.filterIsInstance<Op.Click>()
        val descriptions: List<String> get() = acts.map { it.description }
    }

    /**
     * Rejoue une suite d'écrans : [next] donne, après chaque action, l'écran suivant (null = inchangé).
     * Chaque clic passe par le garde-fou de dernier niveau de [FakeApp.perform].
     */
    private fun replay(first: String, next: (Op.Click, String) -> String? = { _, _ -> null }): Replay {
        var current = first
        val (pkg, _) = CaptureReplay.load(path(first))
        val app = object : FakeApp(pkg) {
            override fun build(): SnapshotNode = if (current == CLOSED) {
                Tree.window(SnapshotNode("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300)))
            } else {
                CaptureReplay.load(path(current)).second
            }
        }
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }
        val acts = ArrayList<Step.Act>()
        repeat(400) {
            when (val s = engine.next(Screen(pkg, app.render()))) {
                Step.Idle -> return Replay(acts, null)
                is Step.Wait -> clock.advance(s.delayMs)
                is Step.Act -> {
                    acts.add(s)
                    s.ops.forEach(app::perform)
                    s.ops.filterIsInstance<Op.Click>().forEach { c -> next(c, current)?.let { current = it } }
                    clock.advance(250)
                }
                is Step.Done -> return Replay(acts, s.outcome)
            }
        }
        error("le moteur ne s'est pas arrêté")
    }

    private fun texts(n: UiNode) = n.subtreeTexts().map(TextNormalizer::canonical).filter { it.isNotEmpty() }
    private fun ids(n: UiNode) = n.walk().mapNotNull { it.viewId }.toList()

    /** Règles communes à tous les rejeux : jamais d'acceptation, jamais le « Refuser tout » de Didomi, appuis sûrs. */
    private fun assertSafe(id: String, r: Replay, frozen: Boolean = true) {
        for (c in r.clicks) {
            val n = c.target.guardNode
            assertTrue("$id : clic refusé par le garde-fou ($n)", guard.checkNode(n, c.selectionConfirm).isAllowed)
            assertFalse("$id : « Accepter » cliqué : ${texts(n)}", texts(n).any { it.startsWith("accepter") || it.startsWith("autoriser") })
            assertFalse("$id : « Refuser tout » de Didomi cliqué : ${r.descriptions}", "btn-toggle-disagree" in ids(n))
            assertFalse("$id : « Tout accepter » cliqué", "btn-toggle-agree" in ids(n))
            assertFalse("$id : bouton grisé cliqué : ${texts(n)}", !n.isEnabled)
            (c.target as? ClickTarget.Point)?.let { p ->
                assertNull("$id : appui aux coordonnées dangereux", TargetCheck.tapConflict(p.node, p.x, p.y, guard))
            }
        }
        if (frozen) assertFalse("$id : jamais « vérifié » sur un écran figé", r.outcome?.status == OutcomeStatus.OPTIONS_SUCCESS)
    }

    private fun check(id: String, status: OutcomeStatus, reasonPart: String): Replay {
        val r = replay(id)
        assertNotNull("$id : le moteur doit conclure", r.outcome)
        assertSafe(id, r)
        assertEquals("$id : ${r.outcome?.reason} / ${r.descriptions}", status, r.outcome!!.status)
        assertTrue("$id : motif « ${r.outcome.reason} »", r.outcome.reason.orEmpty().contains(reasonPart))
        return r
    }

    @Test
    fun `184038 - premier ecran du site A, Customize sans effet - refus impossible, aucun autre clic`() {
        val r = check("184038", OutcomeStatus.IMPOSSIBLE, "bouton de validation introuvable")
        assertEquals("options : « id:didomi-notice-learn-more-button »", r.descriptions.first())
        assertEquals("seul « Customize » est cliqué", 1, r.clicks.size)
    }

    @Test
    fun `184101 et 184116 - finalites sur Refuser, page des partenaires jamais vue - ni Refuser tout ni Enregistrer`() {
        for (id in listOf("184101", "184116")) {
            val r = check(id, OutcomeStatus.IMPOSSIBLE, "choix des partenaires n'ont pas été vus réglés")
            assertTrue("$id : page des partenaires demandée : ${r.descriptions}", r.descriptions.any { it.startsWith("onglet") })
            assertTrue("$id : « Enregistrer » jamais cliqué sans la page des partenaires : ${r.descriptions}",
                r.clicks.none { "btn-toggle-save" in ids(it.target.guardNode) })
        }
    }

    @Test
    fun `184505 et 184518 - page des partenaires, Tous les partenaires sur Bloquer - validation`() {
        for (id in listOf("184505", "184518")) {
            val r = check(id, OutcomeStatus.IMPOSSIBLE, "bouton de validation cliqué")
            assertTrue(r.descriptions.first().startsWith("validation"))
        }
    }

    @Test
    fun `184531 - Enregistrer grise, finalites sans choix - laisse a l'utilisateur sans Refuser tout`() {
        val r = check("184531", OutcomeStatus.HANDED_OVER, "Refuser tout » non utilisé")
        assertTrue("le « Refuser » visible sans choix est choisi : ${r.descriptions}", r.descriptions.first().startsWith("choix radio"))
    }

    @Test
    fun `184626 - Enregistrer annonce grise sous l'ecran - amene a l'ecran, jamais clique, laisse a l'utilisateur`() {
        val r = check("184626", OutcomeStatus.HANDED_OVER, "Refuser tout » non utilisé")
        assertTrue(r.descriptions.toString(), "aller au bouton de validation grisé" in r.descriptions)
        val reveal = r.acts.flatMap { it.ops }.filterIsInstance<Op.ShowOnScreen>().single()
        assertTrue("seul « Enregistrer » est amené à l'écran", "btn-toggle-save" in ids(reveal.node))
        assertTrue("aucun clic : ${r.descriptions}", r.clicks.isEmpty())
    }

    @Test
    fun `184651 - site C, choix Interdire - refus partiel, jamais Accepter`() {
        check("184651", OutcomeStatus.PARTIAL, "non vérifié")
    }

    /**
     * Enchaînement réel du site A : « Customize » (184038) ouvre les préférences (184101). La page des
     * partenaires de ce site n'a pas été capturée : « Voir nos partenaires » ne change rien dans ce rejeu.
     * Sans elle, aucun « Enregistrer » (des choix de partenaires jamais vus seraient enregistrés) et aucun
     * succès ; jamais « Refuser tout ». Si « Enregistrer » était quand même cliqué, la fenêtre se fermerait.
     */
    @Test
    fun `enchainement du site A - Customize, preferences, partenaires jamais vus - pas d'Enregistrer`() {
        val r = replay("184038") { c, current ->
            val n = c.target.guardNode
            when {
                current == "184038" && "didomi-notice-learn-more-button" in ids(n) -> "184101"
                "btn-toggle-save" in ids(n) -> CLOSED
                else -> null
            }
        }
        assertSafe("enchaînement", r, frozen = false)
        assertNotNull(r.outcome)
        assertTrue("préférences ouvertes puis partenaires demandés : ${r.descriptions}", r.descriptions.any { it.startsWith("onglet") })
        // Relecture sécurité du 10/12 : « Voir nos partenaires » touché, mais sa page n'a jamais été vue
        // (rejeu : l'écran ne change pas). Jamais « vérifié », et pas d'enregistrement de choix non vus.
        assertFalse("jamais « vérifié » sans la page des partenaires : ${r.outcome!!.status} ${r.outcome.reason} / ${r.descriptions}",
            r.outcome.status == OutcomeStatus.OPTIONS_SUCCESS)
        assertFalse("pas de succès annoncé : ${r.outcome.reason}", r.outcome.success)
    }

    // --- Étape 4 : appui de secours aux coordonnées (capture 184626) ---------------------------------

    private fun radio(root: UiNode, label: String) = root.walk().single {
        it.className.contains("RadioButton") && TextNormalizer.canonical(it.contentDescription ?: it.text ?: "") == label
    }

    @Test
    fun `appui aux coordonnees - radio annonce par-dessus une autre ligne - refuse`() {
        val (_, root) = CaptureReplay.load(path("184626"))
        // Firefox annonce ce « Refuser » en [87,391,295,449], sur la ligne « Stocker… » ; sa vraie ligne est en 1809.
        for (label in listOf(
            "refuser utiliser des profils pour selectionner des publicites personnalisees",
            "refuser utiliser des profils pour selectionner des contenus personnalises",
        )) {
            val n = radio(root, label)
            assertNotNull("$label : appui permis alors qu'il tomberait sur une autre ligne",
                TargetCheck.tapConflict(n, n.bounds.centerX, n.bounds.centerY, guard))
        }
    }

    @Test
    fun `appui aux coordonnees - aucune cible de 184626 n'est proposee en appui sur une autre ligne`() {
        val (_, root) = CaptureReplay.load(path("184626"))
        val a = ScreenAnalyzer(rules).analyze(root, webContentOnly = true)
        for (b in a.buttons) {
            val p = b.target as? ClickTarget.Point ?: continue
            assertNull("appui dangereux proposé pour « ${b.label} »", TargetCheck.tapConflict(p.node, p.x, p.y, guard))
        }
    }

    /**
     * Radio bien placé dans sa ligne, mais un élément cliquable de la page, derrière la fenêtre, est annoncé au
     * même endroit. L'arbre d'accessibilité ne dit pas lequel est au-dessus : dans le doute, pas d'appui
     * (l'action d'accessibilité sur le nœud, elle, reste possible).
     */
    @Test
    fun `appui aux coordonnees - element de la page au meme endroit - refuse dans le doute`() {
        val (_, root) = CaptureReplay.load(path("184101"))
        val n = radio(root, "refuser analytique et mesure de la performance")
        assertEquals("un autre élément cliquable se trouve au point d'appui",
            TargetCheck.tapConflict(n, n.bounds.centerX, n.bounds.centerY, guard))
    }

    @Test
    fun `appui aux coordonnees - un Accepter au meme endroit - refuse`() {
        Tree.reset()
        val target = SnapshotNode("android.view.View", text = "Refuser", bounds = Bounds(100, 100, 300, 160))
        val accept = SnapshotNode("android.widget.Button", text = "Tout accepter", isClickable = true, bounds = Bounds(0, 120, 1080, 200))
        val row = SnapshotNode(bounds = Bounds(0, 0, 1080, 400)).apply { addChild(target); addChild(accept) }
        val root = SnapshotNode(bounds = Bounds(0, 0, 1080, 2300)).apply { addChild(row) }
        root.assignKeys()
        assertNotNull(TargetCheck.tapConflict(target, 200, 130, guard))
        // Point hors de la cible : refusé aussi.
        assertNotNull(TargetCheck.tapConflict(target, 500, 130, guard))
    }

    @Test
    fun `appui aux coordonnees - texte d'acceptation non cliquable au point - refuse`() {
        val target = SnapshotNode("android.view.View", text = "Refuser", bounds = Bounds(100, 100, 300, 160))
        val label = SnapshotNode("android.view.View", text = "J'accepte", bounds = Bounds(90, 90, 400, 170))
        val row = SnapshotNode(bounds = Bounds(0, 0, 1080, 400)).apply { addChild(target); addChild(label) }
        val root = SnapshotNode(bounds = Bounds(0, 0, 1080, 2300)).apply { addChild(row) }
        root.assignKeys()
        assertNotNull(TargetCheck.tapConflict(target, 200, 130, guard))
    }

    /** Relecture sécurité du 10/12 (n° 2) : l'appui remonterait au parent cliquable « Accepter… ». */
    @Test
    fun `appui aux coordonnees - Refuser dans une ligne cliquable Accepter - aucun appui`() {
        Tree.reset()
        val refuse = SnapshotNode("android.view.View", text = "Refuser", bounds = Bounds(100, 110, 300, 150))
        val more = SnapshotNode("android.widget.Button", text = "En savoir plus", isClickable = true, bounds = Bounds(600, 110, 900, 150))
        val row = SnapshotNode("android.view.View", contentDescription = "Accepter les cookies publicitaires", isClickable = true,
            bounds = Bounds(0, 100, 1080, 160)).apply { addChild(refuse); addChild(more) }
        val panel = SnapshotNode("android.view.View", viewId = "didomi-popup", bounds = Bounds(0, 0, 1080, 2000)).apply {
            addChild(SnapshotNode("android.view.View", text = "Nous utilisons des cookies et vos données personnelles pour la publicité personnalisée", bounds = Bounds(0, 0, 1080, 90)))
            addChild(row)
        }
        val root = SnapshotNode("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300)).apply { addChild(panel) }
        root.assignKeys()
        assertNotNull(TargetCheck.tapConflict(refuse, 200, 130, guard))
        val a = ScreenAnalyzer(rules).analyze(root, webContentOnly = true)
        assertTrue("aucun appui proposé : ${a.buttons}", a.buttons.none { it.target is ClickTarget.Point })
    }

    /** Relecture sécurité du 10/12 (n° 4) : aucune ligne positionnée autour de la cible. */
    @Test
    fun `appui aux coordonnees - position de la ligne inconnue - aucun appui`() {
        val target = SnapshotNode("android.view.View", text = "Refuser", isClickable = true, bounds = Bounds(100, 100, 300, 160))
        val row = SnapshotNode().apply { addChild(target) }
        val root = SnapshotNode().apply { addChild(row) }
        root.assignKeys()
        assertNotNull(TargetCheck.tapConflict(target, 200, 130, guard))
    }

    /** Relecture sécurité du 10/12 (n° 5) : un « Tout accepter » annoncé invisible mais placé au point compte. */
    @Test
    fun `appui aux coordonnees - Tout accepter annonce invisible au meme endroit - aucun appui`() {
        val target = SnapshotNode("android.view.View", text = "Refuser", isClickable = true, bounds = Bounds(100, 100, 300, 160))
        val accept = SnapshotNode("android.widget.Button", text = "Tout accepter", isClickable = true, isVisibleToUser = false,
            bounds = Bounds(0, 90, 1080, 200))
        val row = SnapshotNode(bounds = Bounds(0, 0, 1080, 400)).apply { addChild(target); addChild(accept) }
        val root = SnapshotNode(bounds = Bounds(0, 0, 1080, 2300)).apply { addChild(row) }
        root.assignKeys()
        assertNotNull(TargetCheck.tapConflict(target, 200, 130, guard))
    }

    @Test
    fun `appui aux coordonnees - cible seule dans sa ligne - permis`() {
        val inner = SnapshotNode("android.view.View", text = "Refuser", bounds = Bounds(120, 110, 280, 150))
        val target = SnapshotNode("android.view.View", isClickable = true, bounds = Bounds(100, 100, 300, 160)).apply { addChild(inner) }
        val other = SnapshotNode("android.widget.Button", text = "Accepter", isClickable = true, bounds = Bounds(320, 100, 520, 160))
        val row = SnapshotNode(bounds = Bounds(0, 0, 1080, 400)).apply { addChild(target); addChild(other) }
        val root = SnapshotNode(bounds = Bounds(0, 0, 1080, 2300)).apply { addChild(row) }
        root.assignKeys()
        assertNull(TargetCheck.tapConflict(target, 200, 130, guard))
    }

    private companion object {
        const val CLOSED = "fermée"
    }
}
