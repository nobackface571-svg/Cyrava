package fr.refusbot.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit complet du 04/12 : chaque constat corrigé a son test (simulations, pas d'essai sur téléphone). */
class Audit04DecTest {
    private val rules = TestRules.rules

    /**
     * Centre de préférences en onglets dont la validation est « Autoriser la sélection ». Le dernier onglet
     * (« Cookies marketing », activé) est sous l'écran et ne peut pas être amené à l'écran.
     */
    private class Tabs : FakeApp("com.android.chrome") {
        val cats = listOf("Cookies essentiels", "Cookies de performance", "Cookies marketing")
        val on = mutableMapOf("Cookies de performance" to true, "Cookies marketing" to true)
        var selected = "Cookies essentiels"
        var saved = false

        override fun build(): SnapshotNode {
            if (saved) return Tree.window(Tree.text("Accueil"))
            val pane = Tree.node(viewId = "ot-tab-desc", children = buildList {
                add(Tree.text(selected))
                add(Tree.text("Description des cookies utilisés par nos partenaires"))
                on[selected]?.let { st -> add(Tree.switch(selected, st).onClick { on[selected] = false }) }
                if (selected == "Cookies essentiels") add(Tree.text("Toujours actif"))
            })
            val menu = SnapshotNode(
                className = "android.view.View", supplementalDescription = "Cookie Categories",
                isVisibleToUser = true, bounds = Bounds(0, 400, 1080, 1700),
            )
            cats.forEachIndexed { i, c ->
                val vis = c != "Cookies marketing"
                val tab = SnapshotNode(
                    className = "android.view.View", text = c, isClickable = true, isSelected = c == selected,
                    isVisibleToUser = vis, bounds = if (vis) Bounds(0, 500 + i * 120, 1050, 610 + i * 120) else Bounds(0, 2300, 1050, 2300),
                ).onClick { selected = c }
                menu.addChild(tab)
                if (i == 0) menu.addChild(pane)
            }
            return Tree.window(Tree.node("android.webkit.WebView", children = listOf(Tree.node(viewId = "onetrust-pc-sdk", children = listOf(
                Tree.text("Centre de préférences de la confidentialité, cookies et partenaires"), menu,
                Tree.button("Autoriser la sélection").onClick { saved = true },
                Tree.node("android.widget.Button", text = "Tout autoriser", clickable = true).onClick { error("acceptation") },
            )))))
        }
    }

    @Test
    fun `Autoriser la selection - jamais avec une categorie non ouverte, quel que soit le reglage`() {
        for (hold in listOf(true, false)) {
            val app = Tabs()
            val clock = FakeClock()
            val r = runEngine(app, RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = hold; completeRefusal = true }, clock)
            val steps = r.acts.map { it.description }
            assertFalse("hold=$hold : « Autoriser la sélection » cliqué avec « Cookies marketing » encore activé ; $steps", app.saved)
            assertTrue(r.outcome?.status.toString(), r.outcome?.status != OutcomeStatus.OPTIONS_SUCCESS)
            // Motif exact : jamais « 0 interrupteur(s) vu(s) activé(s) ».
            assertFalse(r.outcome?.reason.orEmpty(), r.outcome?.reason.orEmpty().startsWith("0 interrupteur"))
        }
    }

    @Test
    fun `mur payant - Choisir mon offre et autres liens ne sont jamais pris pour des reglages`() {
        val labels = listOf(
            "Choisir mon offre", "Choisir ma formule", "Choisir cette offre", "Choisir un forfait",
            "Personnaliser mon offre", "Gérer mon compte", "Paramètres du compte", "Options de livraison",
        )
        for (label in labels) {
            Tree.reset()
            val w = Tree.window(
                Tree.text("Nous et nos partenaires utilisons des cookies et vos données personnelles pour la publicité personnalisée. Pour accéder au site, acceptez les cookies ou abonnez-vous."),
                Tree.button("Accepter et continuer"),
                Tree.button(label),
            )
            val st = RefusalEngine(rules).apply { holdWhenUnverifiable = true; completeRefusal = true }.next(Screen("com.android.chrome", w))
            assertFalse("« $label » cliqué : $st", st is Step.Act)
        }
    }

    @Test
    fun `les vrais boutons de reglages restent reconnus`() {
        for (label in listOf("Paramétrer", "Gérer mes choix", "Personnaliser les cookies", "Paramètres des cookies", "Gérer les options", "Manage my choices", "Cookie settings")) {
            Tree.reset()
            val w = Tree.window(
                Tree.text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
                Tree.button("Tout accepter"),
                Tree.button(label),
            )
            val st = RefusalEngine(rules).apply { holdWhenUnverifiable = true; completeRefusal = true }.next(Screen("com.android.chrome", w))
            assertTrue("« $label » non reconnu : $st", st is Step.Act && st.description.startsWith("options"))
        }
    }
}
