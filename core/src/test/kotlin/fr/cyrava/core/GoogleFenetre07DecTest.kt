package fr.cyrava.core

import fr.cyrava.core.Tree.node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fenêtre Google « Avant d'accéder à Google » dans Firefox (capture manuelle du 07/12, CYRAVA 1.1.0 bêta 4) :
 * au départ, AUCUN bouton n'est à l'écran. « Tout accepter », « Tout refuser » et « Plus d'options » sont plus
 * bas, dans la zone défilante interne de la fenêtre. L'analyse disait « pas une fenêtre de consentement » et
 * CYRAVA ne faisait rien. Fenêtre reconstituée d'après la structure de la capture (identifiants, positions) :
 * tout est simulé ici, aucun essai sur téléphone.
 */
class GoogleFenetre07DecTest {
    private val rules = TestRules.rules
    private val firefox = "org.mozilla.firefox"

    /** Zone défilante interne de la fenêtre (positions de la capture). */
    private val zone = Bounds(55, 493, 1025, 2129)

    private class Google(private val zone: Bounds, private val withLanguage: Boolean = true) : FakeApp("org.mozilla.firefox") {
        var offset = 0
        var refused = false
        var accepted = false

        private fun line(text: String, top: Int, height: Int = 80): SnapshotNode {
            val b = Bounds(92, top - offset, 988, top - offset + height)
            val shown = b.top >= zone.top && b.bottom <= zone.bottom
            return node("android.view.View", text = text, visible = shown, bounds = b)
        }

        private fun googleButton(text: String, id: String, top: Int): SnapshotNode {
            val b = Bounds(92, top - offset, 988, top - offset + 111)
            val shown = b.top >= zone.top && b.bottom <= zone.bottom
            return node("android.widget.Button", text = text, clickable = true, viewId = id, visible = shown, bounds = b)
        }

        override fun build(): SnapshotNode {
            if (refused || accepted) {
                return Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 265, 1080, 2214), children = listOf(
                    node("android.view.View", text = "Google", bounds = Bounds(400, 800, 680, 900)),
                )))
            }
            return Tree.window(node("android.webkit.WebView", scrollable = true, bounds = Bounds(0, 265, 1080, 2214), children = listOf(
                node("android.app.Dialog", viewId = "xe7COe", bounds = Bounds(55, 327, 1025, 2152), children = listOf(
                    node("android.view.View", bounds = Bounds(55, 327, 1025, 493), children = if (withLanguage) listOf(
                        node("android.widget.Button", text = "Langue : Français (France)", clickable = true, expandable = true,
                            viewId = "vc3jof", bounds = Bounds(500, 355, 702, 466)),
                    ) else emptyList()),
                    node("android.view.View", viewId = "jYfXMb", scrollable = true, clickable = true, bounds = zone, children = listOf(
                        line("Avant d'accéder à Google", 494, 55),
                        line("Nous utilisons des cookies et des données, y compris des adresses IP, pour :", 599),
                        line("Proposer les services Google et s'assurer qu'ils fonctionnent correctement", 715),
                        line("Si vous sélectionnez \"Tout accepter\", nous utiliserons aussi des cookies et des données pour :", 1153),
                        line("Afficher des annonces personnalisées en fonction de vos paramètres", 1587),
                        line("Si vous sélectionnez \"Tout refuser\", nous n'utiliserons pas de cookies ni d'adresses IP à ces fins supplémentaires.", 1707),
                        line("Les annonces non personnalisées dépendent du contenu du site. Les annonces et les contenus personnalisés dépendent de votre activité, à l'aide de cookies et de données.", 1854, 200),
                        googleButton("Tout accepter", "L2AGLb", 2667).onClick { accepted = true },
                        googleButton("Tout refuser", "W0wltc", 2778).onClick { refused = true },
                        googleButton("Plus d'options", "VnjCcb", 2889),
                    )),
                )),
            )))
        }

        override fun onScroll(container: UiNode) { offset = minOf(offset + 600, 1200) }
        override fun onSwipe() { offset = minOf(offset + 600, 1200) }
        override fun onShowOnScreen(node: UiNode) { offset = 1200 }
    }

    @Test
    fun `fenetre Google sans bouton a l'ecran - reconnue, jamais de clic avant d'avoir defile`() {
        val app = Google(zone)
        val a = ScreenAnalyzer(rules).analyze(app.render(), webContentOnly = true)
        assertTrue("fenêtre reconnue : ${a.hints} ${a.buttons}", a.isConsent)
        assertTrue("une session peut démarrer", a.canStartSession)
        assertTrue(a.reachableRefusal)
        assertTrue("aucun bouton cliquable tant qu'il est sous l'écran", a.buttons.none { it.target != null })
    }

    /** Même fenêtre sans le sélecteur de langue en haut : la zone défilante suffit à la repérer. */
    @Test
    fun `fenetre Google sans selecteur de langue - toujours reconnue`() {
        val a = ScreenAnalyzer(rules).analyze(Google(zone, withLanguage = false).render(), webContentOnly = true)
        assertTrue("fenêtre reconnue : ${a.hints} ${a.buttons}", a.isConsent && a.canStartSession)
        assertTrue(a.buttons.none { it.target != null })
    }

    @Test
    fun `fenetre Google - defile puis clique Tout refuser, jamais Tout accepter`() {
        val app = Google(zone)
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertFalse("jamais d'acceptation", app.accepted)
        assertTrue("refus non cliqué : ${r.acts.map { it.description }} / ${r.outcome?.reason}", app.refused)
        assertEquals(listOf("tout refuser"), app.clickedLabels)
        val firstScroll = r.acts.indexOfFirst { act -> act.ops.any { it is Op.Scroll || it is Op.Swipe || it is Op.ShowOnScreen } }
        val refusal = r.acts.indexOfFirst { act -> act.ops.any { it is Op.Click } }
        assertTrue("défilement avant le clic", firstScroll in 0 until refusal)
        assertNotNull(r.outcome)
    }

    /** Un article qui parle de cookies, avec un bouton « Tout refuser » plus bas dans la PAGE (pas une zone interne). */
    @Test
    fun `bouton Tout refuser plus bas dans une page ordinaire - aucune session`() {
        Tree.reset()
        val page = Tree.window(node("android.webkit.WebView", scrollable = true, bounds = Bounds(0, 265, 1080, 2214), children = listOf(
            node("android.view.View", text = "Article : comment refuser les cookies et protéger vos données personnelles", bounds = Bounds(40, 300, 1040, 400)),
            node("android.view.View", text = "Les annonces personnalisées utilisent des cookies.", bounds = Bounds(40, 420, 1040, 500)),
            node("android.widget.Button", text = "Tout refuser", clickable = true, visible = false, bounds = Bounds(40, 3000, 1040, 3100)),
        )))
        val a = ScreenAnalyzer(rules).analyze(page, webContentOnly = true)
        assertFalse(a.reachableRefusal)
        assertFalse(a.canStartSession)
    }
}
