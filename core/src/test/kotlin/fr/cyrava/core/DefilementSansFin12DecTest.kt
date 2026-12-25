package fr.cyrava.core

import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 12/12, Chrome : sur la page GitHub de la PR 40 (qui parle de Didomi, de « Non | Oui », de « Tout refuser »),
 * CYRAVA a fait défiler la page sans arrêt ; il a fallu le mettre en pause. Aucun diagnostic n'existe (la pause
 * effaçait la session en silence, corrigé dans le service). Scénario simulé, pire cas : une PAGE ENTIÈRE, sans
 * identifiant de plateforme, avec un bouton « Tout accepter » et de nouveaux interrupteurs à chaque défilement, sans fin.
 * La cause exacte sur la PR 40 reste une hypothèse (aucun diagnostic).
 * Avant : jusqu'à 250 défilements (ou 2 minutes). Après : quelques défilements, puis arrêt.
 */
class DefilementSansFin12DecTest {
    private val viewport = Bounds(0, 200, 1080, 2300)

    /** Page sans fin : chaque défilement amène 6 nouvelles lignes, déjà désactivées. */
    private class EndlessPage(private val viewport: Bounds) : FakeApp("com.android.chrome") {
        var page = 0
        var scrolls = 0
        override fun build(): SnapshotNode {
            val rows = (0 until 6).map { i ->
                Tree.switch("Partenaire ${page * 6 + i} : publicité personnalisée et mesure d'audience", false)
            }
            val body = SnapshotNode(
                "android.view.View", isScrollable = true,
                accessibilityActions = listOf(4096, 16908346), bounds = Bounds(20, 200, 1060, 2300),
            )
            body.addChild(text("Vos choix pour les cookies : nos partenaires utilisent des traceurs et vos données personnelles."))
            body.addChild(text("Consentement, intérêt légitime, finalités, partenaires."))
            body.addChild(Tree.button("Tout accepter"))
            rows.forEach { body.addChild(it) }
            return Tree.window(node("android.webkit.WebView", bounds = viewport, children = listOf(body)))
        }
        override fun onScroll(container: UiNode) { scrolls++; page++ }
        override fun onSwipe() { scrolls++; page++ }
    }

    @Test
    fun `page entiere sans fin - le defilement s'arrete vite`() {
        val clock = FakeClock()
        val app = EndlessPage(viewport)
        val engine = RefusalEngine(TestRules.rules) { clock.now }.apply { completeRefusal = true; holdWhenUnverifiable = true }
        val a = ScreenAnalyzer(TestRules.rules).analyze(app.render(), webContentOnly = true)
        // Le scénario doit bien reproduire le cas : page entière, session ouverte (sans le plafond : des centaines de défilements).
        assertTrue(a.pageWide)
        assertFalse(a.hasPlatformIdHint)
        assertTrue(a.canStartSession)
        val r = runEngine(app, engine, clock)
        val outcome = r.outcome
        assertNotNull("la session doit se terminer", outcome)
        assertTrue("défilements : ${app.scrolls}", app.scrolls in 1..10)
        assertTrue(outcome!!.reason.orEmpty(), outcome.reason.orEmpty().contains("page entière"))
        assertTrue("rien d'autre que des défilements", r.acts.flatMap { it.ops }.all { it is Op.Scroll || it is Op.Swipe })
        assertFalse("aucun succès annoncé sur une page", outcome?.success == true)
    }

    /**
     * Bloc à part (pas la page entière) qui ne montre jamais aucun choix et défile sans fin. Relecture CodeRabbit (PR 51) :
     * l'ancienne version de cet écran (« Tout accepter » + « Enregistrer ») arrêtait le moteur AVANT tout défilement ; le
     * test restait vert même sans plafond. Ici, « Paramétrer » ouvre la suite et le moteur défile vraiment.
     * Les défilements sans nouveau choix s'arrêtent d'abord (MAX_SCROLLS_WITHOUT_NEWS, 15) ; le plafond « à
     * l'aveugle » (MAX_BLIND_SCROLLS, 20) n'est qu'un second filet.
     */
    private class EndlessText : FakeApp("com.android.chrome") {
        var page = 0
        var scrolls = 0
        override fun build(): SnapshotNode {
            val box = SnapshotNode(
                "android.view.View", viewId = "didomi-popup", isScrollable = true,
                accessibilityActions = listOf(4096, 16908346), bounds = Bounds(40, 1300, 1040, 2250),
            )
            box.addChild(text("Vos choix pour les cookies : nos partenaires utilisent des traceurs et vos données personnelles."))
            box.addChild(Tree.button("Tout accepter"))
            box.addChild(Tree.button("Paramétrer"))
            (0 until 4).forEach { box.addChild(text("Paragraphe ${page * 4 + it} sur la mesure d'audience des partenaires.")) }
            val page = node("android.view.View", bounds = Bounds(0, 200, 1080, 2300), children = listOf(text("Article du site")))
            return Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(page, box)))
        }
        override fun onScroll(container: UiNode) { scrolls++; page++ }
        override fun onSwipe() { scrolls++; page++ }
    }

    @Test
    fun `fenetre sans aucun choix qui defile sans fin - plafond a l'aveugle`() {
        val clock = FakeClock()
        val app = EndlessText()
        val engine = RefusalEngine(TestRules.rules) { clock.now }.apply { completeRefusal = true; holdWhenUnverifiable = true }
        val r = runEngine(app, engine, clock)
        // Le moteur a vraiment défilé, puis s'est arrêté sous les deux plafonds.
        // 15 : MAX_SCROLLS_WITHOUT_NEWS, en dessous du plafond « à l'aveugle » de 20 (constantes privées du moteur).
        assertTrue("défilements : ${app.scrolls}", app.scrolls in 1..15)
        assertNotNull("la session doit se terminer", r.outcome)
        assertFalse(r.outcome?.success == true)
        // Jamais « Tout accepter ».
        assertFalse(app.clickedLabels.any { it.contains("accepter", ignoreCase = true) })
    }

    /** Préférences Didomi en plein écran (identifiant de plateforme) : 60 partenaires, ~15 défilements, tous traités. */
    private class DidomiPleinEcran : FakeApp("com.android.chrome") {
        var page = 0
        val on = (0 until 60).associateWith { true }.toMutableMap()
        override fun build(): SnapshotNode {
            val box = SnapshotNode(
                "android.view.View", viewId = "didomi-consent-popup", isScrollable = true,
                accessibilityActions = listOf(4096, 16908346), bounds = Bounds(0, 200, 1080, 2300),
            )
            box.addChild(text("Vos choix pour les cookies : nos partenaires utilisent des traceurs et vos données personnelles."))
            (page * 4 until minOf(60, page * 4 + 4)).forEach { i ->
                box.addChild(Tree.switch("Partenaire $i : publicité personnalisée", on[i]!!).onClick { on[i] = false })
            }
            box.addChild(Tree.button("Tout accepter"))
            if (page >= 14) box.addChild(Tree.button("Enregistrer"))
            return Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(box)))
        }
        override fun onScroll(container: UiNode) { if (page < 14) page++ }
        override fun onSwipe() { if (page < 14) page++ }
    }

    @Test
    fun `preferences Didomi plein ecran - la longue liste n'est pas coupee par le plafond de page`() {
        val clock = FakeClock()
        val app = DidomiPleinEcran()
        val engine = RefusalEngine(TestRules.rules) { clock.now }.apply { completeRefusal = true; holdWhenUnverifiable = true }
        val r = runEngine(app, engine, clock)
        assertNotNull(r.outcome)
        assertFalse(r.outcome!!.reason.orEmpty(), r.outcome.reason.orEmpty().contains("page entière"))
        assertTrue("interrupteurs encore activés : ${app.on.filterValues { it }.keys}", app.on.values.none { it })
        assertFalse(app.clickedLabels.any { it.contains("accepter", ignoreCase = true) })
    }
}
