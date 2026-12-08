package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 08/12 : une page ordinaire d'appli qui parle de cookies (article, aide, politique de cookies) n'est pas
 * une fenêtre de cookies. Avant : avec un bouton « Paramètres » et un interrupteur sur l'écran, CYRAVA
 * touchait « Paramètres », décochait « Mode sombre » et faisait défiler la page. Pages simulées.
 */
class PagesQuiParlentDeCookiesTest {
    private val pages = mapOf(
        "recette" to listOf("Recette des cookies aux pépites de chocolat", "Préchauffez le four. Ces cookies sont parfaits pour le goûter."),
        "article" to listOf("Pourquoi les cookies tiers vont disparaître", "Google a annoncé la fin des cookies tiers dans Chrome. Les annonceurs et leurs partenaires cherchent d'autres traceurs.", "Les données personnelles et la publicité ciblée sont concernées."),
        "aide" to listOf("Comment effacer les cookies de votre navigateur", "Ouvrez les paramètres, puis Confidentialité. Vous pouvez refuser les cookies tiers.", "Gérez vos préférences de confidentialité à tout moment."),
        "politique" to listOf("Politique de cookies", "Nous utilisons des cookies et des traceurs pour mesurer l'audience. Vous pouvez modifier vos choix à tout moment via le lien en bas de page.", "Nos partenaires traitent vos données personnelles."),
    )

    private class Page(pkg: String, val texts: List<String>, val web: Boolean) : FakeApp(pkg) {
        val touched = mutableListOf<String>()
        var scrolled = false
        override fun build(): SnapshotNode {
            val content = SnapshotNode(
                if (web) "android.webkit.WebView" else "android.widget.ScrollView",
                isScrollable = true, accessibilityActions = listOf(4096, 16908346), bounds = Bounds(0, 0, 1080, 2300),
            )
            texts.forEach { content.addChild(Tree.text(it)) }
            for (x in listOf("Paramètres", "Partager", "Lire la suite", "Enregistrer", "Retour")) {
                content.addChild(Tree.button(x).onClick { touched.add(x) })
            }
            content.addChild(Tree.switch("Mode sombre", true).onClick { touched.add("Mode sombre") })
            content.addChild(Tree.switch("Notifications", true).onClick { touched.add("Notifications") })
            return Tree.window(content)
        }
        override fun scrollIsBlocked(container: UiNode): Boolean {
            scrolled = true
            return false
        }
    }

    @Test
    fun `page d'appli qui parle de cookies - rien n'est touche ni defile`() {
        for (pkg in listOf("com.example.game", "org.mozilla.firefox")) for (web in listOf(true, false)) for ((name, texts) in pages) {
            val clock = FakeClock()
            val app = Page(pkg, texts, web)
            val engine = RefusalEngine(TestRules.rules) { clock.now }.apply { completeRefusal = true; holdWhenUnverifiable = true }
            val r = runEngine(app, engine, clock)
            val where = "$pkg $name (page web=$web)"
            assertEquals(where, emptyList<String>(), app.touched)
            assertTrue("$where : ${r.acts.map { it.description }}", r.acts.isEmpty())
        }
    }

    /** Vraie fenêtre de consentement plein écran dans un jeu : toujours traitée, jamais acceptée. */
    @Test
    fun `vraie fenetre plein ecran d'un jeu - toujours refusee`() {
        for (withRefusal in listOf(true, false)) {
            val clock = FakeClock()
            val app = object : FakeApp("com.example.game") {
                var refused = false
                var accepted = false
                var options = false
                var lt = true
                var saved = false
                override fun build(): SnapshotNode {
                    val c = SnapshotNode("android.widget.ScrollView", isScrollable = true, bounds = Bounds(0, 0, 1080, 2300))
                    when {
                        refused || saved -> c.addChild(Tree.text("Niveau 1"))
                        options -> {
                            c.addChild(Tree.text("Manage your data. Vendors want your permission to use cookies and personal data."))
                            c.addChild(Tree.switch("Legitimate interest, Measure advertising performance", lt).onClick { lt = !lt })
                            c.addChild(Tree.button("Confirm choices").onClick { saved = true })
                            c.addChild(Tree.button("Accept all").onClick { accepted = true })
                        }
                        else -> {
                            c.addChild(Tree.text("This app asks for your consent to use your personal data for personalised ads and cookies with our partners."))
                            c.addChild(Tree.button("Consent").onClick { accepted = true })
                            if (withRefusal) c.addChild(Tree.button("Do not consent").onClick { refused = true })
                            c.addChild(Tree.button("Manage options").onClick { options = true })
                        }
                    }
                    return Tree.window(c)
                }
            }
            val engine = RefusalEngine(TestRules.rules) { clock.now }.apply { completeRefusal = true; holdWhenUnverifiable = true }
            val r = runEngine(app, engine, clock)
            assertTrue("refus « Do not consent »=$withRefusal : jamais d'acceptation", !app.accepted)
            assertTrue("refus=$withRefusal : session ouverte ${r.acts.map { it.description }}", r.acts.isNotEmpty())
            assertTrue("refus=$withRefusal : refusé ou intérêt légitime décoché puis validé", app.refused || (app.saved && !app.lt))
        }
    }

    /** Petit dialogue à part (pas plein écran) avec interrupteurs et « Enregistrer » : toujours traité. */
    @Test
    fun `dialogue a part avec interrupteurs - toujours traite`() {
        val clock = FakeClock()
        val app = object : FakeApp("com.example.game") {
            var on = true
            var saved = false
            var accepted = false
            override fun build(): SnapshotNode = if (saved) Tree.window(Tree.text("Niveau 1")) else
                Tree.node("android.widget.FrameLayout", bounds = Bounds(100, 600, 980, 1800), children = listOf(
                    Tree.node(bounds = Bounds(100, 600, 980, 1800), children = listOf(
                        Tree.text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
                        Tree.switch("Publicités personnalisées", on).onClick { on = !on },
                        Tree.button("Enregistrer").onClick { saved = true },
                    )),
                )).assignKeys()
        }
        val engine = RefusalEngine(TestRules.rules) { clock.now }.apply { completeRefusal = true; holdWhenUnverifiable = true }
        runEngine(app, engine, clock)
        assertTrue("interrupteur décoché", !app.on)
        assertTrue("choix enregistrés", app.saved)
        assertTrue(!app.accepted)
    }
}
