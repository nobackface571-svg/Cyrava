package fr.cyrava.core

import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Préférences Didomi affichées par une appli Android (26/12) : identifiants sans « didomi », interrupteurs annoncés
 * « Non spécifié », « Enregistrer » grisé. Fenêtre refaite à la main : aucune donnée du diagnostic n'est reprise.
 */
class DidomiAppli26DecTest {
    private val rules = TestRules.rules
    private val analyzer = ScreenAnalyzer(rules)

    private fun engine(clock: FakeClock) =
        RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }

    private val purposes = listOf("Mesure d'audience", "Publicités personnalisées")

    /** [readable] : l'appli publie l'état (activé au départ) ; sinon, interrupteurs neutres « Non spécifié ». */
    private inner class Annonces(val readable: Boolean, val prefix: String = "fr.exemple.annonces:id/") :
        FakeApp("fr.exemple.annonces") {
        val on = BooleanArray(2) { true }
        var toggled = 0
        var saved = false
        var refusedAll = false
        var accepted = false

        private fun toggle(i: Int) = SnapshotNode(
            className = "android.widget.Switch", contentDescription = purposes[i],
            viewId = "${prefix}switch_holder_purpose_item", isClickable = true, isFocusable = true,
            isCheckable = readable, isChecked = readable && on[i],
            bounds = Bounds(760, 720 + 200 * i, 910, 840 + 200 * i),
            stateDescription = if (readable) null else "Non spécifié",
        ).onClick { toggled++; on[i] = !on[i] }

        private fun row(i: Int) = node(
            "android.view.ViewGroup", bounds = Bounds(0, 700 + 200 * i, 1080, 860 + 200 * i),
            children = listOf(
                node("android.widget.TextView", text = purposes[i], bounds = Bounds(60, 740 + 200 * i, 750, 800 + 200 * i)),
                toggle(i),
            ),
        )

        private fun footer(label: String, id: String, top: Int, enabled: Boolean = true) = node(
            "android.widget.Button", text = label, desc = label, viewId = "$prefix$id", clickable = true,
            enabled = enabled, bounds = Bounds(60, top, 1020, top + 100),
        )

        override fun build(): SnapshotNode {
            if (saved || refusedAll || accepted) return window(text("Annonces près de chez vous"))
            return window(
                node(
                    "android.widget.FrameLayout", viewId = "${prefix}design_bottom_sheet", bounds = Bounds(0, 500, 1080, 2300),
                    children = listOf(
                        node("android.widget.TextView", text = "Vos choix concernant les traceurs", bounds = Bounds(60, 520, 900, 600)),
                        node(
                            "androidx.recyclerview.widget.RecyclerView", viewId = "${prefix}list_purposes",
                            bounds = Bounds(0, 690, 1080, 1600),
                            children = listOf(
                                row(0), row(1),
                                node(
                                    "android.widget.TextView", bounds = Bounds(60, 1150, 1020, 1300),
                                    text = "En donnant votre consentement aux finalités ci-dessus, vous autorisez aussi nos partenaires.",
                                ),
                            ),
                        ),
                        footer("Enregistrer", "button_purposes_footer_save", 1700, enabled = readable).onClick { saved = true },
                        footer("Refuser tout", "button_purposes_footer_disagree", 1850).onClick { refusedAll = true },
                        footer("Accepter tout", "button_purposes_footer_agree", 2000).onClick { accepted = true },
                    ),
                ),
            )
        }
    }

    @Test
    fun `Didomi dans une appli - reconnu, etats neutres inconnus`() {
        val a = analyzer.analyze(Annonces(readable = false).render())
        assertEquals("Didomi", a.platform)
        assertTrue(a.didomiNative)
        assertEquals(2, a.unknownStateToggles)
        assertTrue(a.checkedToggles.isEmpty())
    }

    @Test
    fun `identifiants sans prefixe Android - pas pris pour Didomi dans une appli`() {
        val a = analyzer.analyze(Annonces(readable = false, prefix = "").render())
        assertFalse(a.didomiNative)
        assertNotEquals("Didomi", a.platform)
    }

    @Test
    fun `etats neutres - Refuser tout en dernier recours, aucun interrupteur touche, non verifiable`() {
        val app = Annonces(readable = false)
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        val o = r.outcome!!
        assertTrue("${o.reason} / ${r.acts.map { it.description }}", app.refusedAll)
        assertEquals(0, app.toggled)
        assertFalse(app.saved)
        assertFalse(app.accepted)
        assertEquals(o.reason, OutcomeStatus.UNVERIFIED, o.status)
        assertFalse(o.status.isVerified)
        assertEquals(2, o.togglesUnknown)
        assertEquals("bouton de refus cliqué et fenêtre fermée ; l'appli ne permet pas de vérifier l'enregistrement", o.reason)
    }

    @Test
    fun `etats lisibles - decocher puis Enregistrer, jamais Refuser tout`() {
        val app = Annonces(readable = true)
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        val o = r.outcome!!
        assertFalse("« Refuser tout » cliqué : ${r.acts.map { it.description }}", app.refusedAll)
        assertTrue("${o.reason} / ${r.acts.map { it.description }}", app.saved)
        assertTrue(app.on.none { it })
        assertFalse(app.accepted)
        assertEquals(o.reason, OutcomeStatus.OPTIONS_SUCCESS, o.status)
    }

    /** La règle du 10/12 reste entière dans une page web, même avec des états illisibles. */
    @Test
    fun `Didomi dans une page web, etats neutres - jamais Refuser tout`() {
        val app = object : FakeApp("com.android.chrome") {
            var refusedAll = false
            override fun build(): SnapshotNode = window(node("android.webkit.WebView", children = listOf(node(viewId = "didomi-popup", children = listOf(
                text("Vos préférences : cookies, partenaires et intérêt légitime"),
                SnapshotNode(
                    className = "android.widget.CheckBox", text = "Mesure d'audience", isClickable = true,
                    bounds = Bounds(0, 100, 1000, 180), stateDescription = "Non spécifié",
                ),
                node("android.widget.Button", desc = "Refuser tout nos traitements de données et fermer", viewId = "btn-toggle-disagree",
                    clickable = true).onClick { refusedAll = true },
                node("android.widget.Button", desc = "Enregistrer vos préférences et fermer", viewId = "btn-toggle-save",
                    clickable = true, enabled = false),
            )))))
        }
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        assertFalse("${r.acts.map { it.description }}", app.refusedAll)
        assertTrue(r.outcome?.success != true)
    }

    @Test
    fun `Non specifie n'est jamais lu comme desactive`() {
        for (d in listOf("Non spécifié", "Non spécifiée", "Unspecified", "Not specified")) {
            assertNull(d, rules.checkedFromDescription(d))
            assertTrue(d, rules.isIndeterminateDescription(d))
        }
        assertEquals(false, rules.checkedFromDescription("Non coché"))
        assertEquals(false, rules.checkedFromDescription("Désactivé"))
        assertEquals(true, rules.checkedFromDescription("Activé"))
    }
}
