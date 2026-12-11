package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Demande du propriétaire du 10/12 : sur Didomi, tout bloquer puis « Enregistrer », jamais le « Refuser tout »
 * du site. Cas ajoutés après la contre-relecture sécurité du 10/12.
 */
class DidomiSansRefuserTout10DecTest {
    private val rules = TestRules.rules
    private val guard = SafetyGuard(rules)

    private fun engine(clock: FakeClock) =
        RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }

    private fun radio(label: String, checked: Boolean) =
        node("android.widget.RadioButton", desc = label, checkable = true, checked = checked, clickable = true)

    private fun pair(purpose: String) = node(
        "android.widget.RadioGroup",
        children = listOf(radio("Refuser $purpose", true), radio("Accepter $purpose", false)),
    )

    /** Premier écran Didomi, puis préférences : finalités déjà relues sur « Refuser », aucune page des partenaires. */
    private inner class SansPartenaires : FakeApp("com.android.chrome") {
        var opened = false
        var saved = false
        var refusedAll = false
        override fun build(): SnapshotNode = when {
            saved || refusedAll -> window(node("android.webkit.WebView", children = listOf(text("Article"))))
            opened -> window(node("android.webkit.WebView", children = listOf(node(viewId = "didomi-popup", children = listOf(
                text("Vos préférences : cookies, partenaires et intérêt légitime"),
                pair("Mesurer la performance des publicités"),
                pair("Comprendre les publics"),
                node("android.widget.Button", desc = "Refuser tout nos traitements de données et fermer", viewId = "btn-toggle-disagree",
                    clickable = true).onClick { refusedAll = true },
                node("android.widget.Button", desc = "Enregistrer vos préférences et fermer", viewId = "btn-toggle-save",
                    clickable = true).onClick { saved = true },
            )))))
            else -> window(node("android.webkit.WebView", children = listOf(node(viewId = "didomi-notice", children = listOf(
                text("Nous et nos partenaires utilisons des cookies et vos données personnelles, y compris sur la base de l'intérêt légitime"),
                button("Paramétrer").onClick { opened = true },
                button("Tout accepter"),
            )))))
        }
    }

    @Test
    fun `finalites relues sur Refuser sans page des partenaires - Enregistrer, verifie, motif exact`() {
        val app = SansPartenaires()
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        val o = r.outcome!!
        assertFalse("jamais « Refuser tout » : ${r.acts.map { it.description }}", app.refusedAll)
        assertTrue("« Enregistrer » cliqué : ${o.reason} / ${r.acts.map { it.description }}", app.saved)
        assertEquals(o.reason, OutcomeStatus.OPTIONS_SUCCESS, o.status)
        assertEquals("radios_all_refused", ReasonCatalog.parse(o.reason.orEmpty())?.id)
    }

    /** Lignes « Refuser | Accepter » : un « Refuser tout » écrit en clair sous « Vous autorisez » n'est jamais touché. */
    @Test
    fun `lignes Refuser Accepter - Refuser tout en clair sous Vous autorisez jamais clique`() {
        val app = object : FakeApp("com.android.chrome") {
            var refusedAll = false
            var accepted = false
            val refused = BooleanArray(2)
            override fun build(): SnapshotNode = window(node("android.webkit.WebView", children = listOf(node(viewId = "didomi-popup", children = listOf(
                text("Vos préférences : cookies, partenaires et intérêt légitime"),
                node(children = listOf(
                    text("Vous autorisez"),
                    button("Refuser tout").onClick { refusedAll = true },
                    button("Accepter tout").onClick { accepted = true },
                )),
                node(children = listOf(text("Mesure d'audience"), button("Refuser").onClick { refused[0] = true }, button("Accepter").onClick { accepted = true })),
                node(children = listOf(text("Publicité ciblée"), button("Refuser").onClick { refused[1] = true }, button("Accepter").onClick { accepted = true })),
                node("android.widget.Button", desc = "Enregistrer vos préférences et fermer", viewId = "btn-toggle-save", clickable = true),
            )))))
        }
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        assertFalse("« Refuser tout » cliqué : ${r.acts.map { it.description }}", app.refusedAll)
        assertFalse(app.accepted)
    }

    /** Capture incomplète sur les préférences Didomi : le « Refuser tout » du site n'est pas le premier geste. */
    @Test
    fun `capture incomplete sur les preferences Didomi - jamais Refuser tout`() {
        val app = object : FakeApp("com.android.chrome") {
            var refusedAll = false
            override fun build(): SnapshotNode {
                val list = node(scrollable = true, children = listOf(
                    node("android.widget.RadioGroup", children = listOf(
                        radio("Refuser Mesurer la performance des publicités", false),
                        radio("Accepter Mesurer la performance des publicités", false))),
                    node("android.widget.RadioGroup", children = listOf(
                        radio("Refuser Comprendre les publics", false),
                        radio("Accepter Comprendre les publics", false))),
                ))
                list.childrenOmitted = true
                return window(node("android.webkit.WebView", children = listOf(node(viewId = "didomi-popup", children = listOf(
                    text("Vos préférences : cookies, partenaires et intérêt légitime"),
                    list,
                    node("android.widget.Button", desc = "Refuser tout nos traitements de données et fermer", viewId = "btn-toggle-disagree",
                        clickable = true).onClick { refusedAll = true },
                    node("android.widget.Button", desc = "Enregistrer vos préférences et fermer", viewId = "btn-toggle-save",
                        clickable = true, enabled = false),
                )))))
            }
        }
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        assertFalse("« Refuser tout » cliqué : ${r.acts.map { it.description }}", app.refusedAll)
        assertFalse(r.outcome?.success ?: false)
    }

    /** Appui aux coordonnées : cible cliquable dans une ligne non cliquable décrite « Accepter les cookies… ». */
    @Test
    fun `appui aux coordonnees - ligne decrite Accepter - aucun appui`() {
        val target = SnapshotNode("android.view.View", text = "Refuser", isClickable = true, bounds = Bounds(100, 110, 300, 150))
        val row = SnapshotNode("android.view.View", contentDescription = "Accepter les cookies publicitaires",
            bounds = Bounds(0, 100, 1080, 160)).apply { addChild(target) }
        val root = SnapshotNode(bounds = Bounds(0, 0, 1080, 2300)).apply { addChild(row) }
        root.assignKeys()
        assertNotNull(TargetCheck.tapConflict(target, 200, 130, guard))
    }

    /** Les trois nouveaux motifs sont reconnus pour être traduits. */
    @Test
    fun `nouveaux motifs reconnus`() {
        assertEquals("save_greyed_didomi", ReasonCatalog.parse(
            "bouton « Enregistrer » grisé par le site : un choix reste à faire à la main (« Refuser tout » non utilisé : il peut laisser les intérêts légitimes)")?.id)
        assertEquals("radios_vendors_unseen", ReasonCatalog.parse(
            "finalités sur « Refuser », mais les choix des partenaires n'ont pas été vus réglés ; validation bloquée par prudence")?.id)
        assertEquals("radios_all_refused", ReasonCatalog.parse(
            "chaque finalité relue sur « Refuser » ; aucune page des partenaires dans la fenêtre")?.id)
    }
}
