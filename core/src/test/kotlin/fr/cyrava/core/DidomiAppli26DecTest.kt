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
 * Règle du propriétaire (10/12, confirmée le 27/12, dans les applis aussi) : tout décocher puis « Enregistrer », jamais
 * le « Refuser tout » du site. Si tout n'est pas vu décoché, rien n'est enregistré.
 */
class DidomiAppli26DecTest {
    private val rules = TestRules.rules
    private val analyzer = ScreenAnalyzer(rules)

    private fun engine(clock: FakeClock) =
        RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }

    private val purposes = listOf(
        "Mesure d'audience", "Publicités personnalisées", "Contenu personnalisé", "Mesure de performance",
        "Études de marché", "Développement de produits",
    )

    /**
     * [readable] : l'appli publie l'état (activé au départ) ; sinon, interrupteurs neutres « Non spécifié ». Pendant
     * [lateMs], liste vide ([emptyWhileLate]) ou états neutres. [neutralRow] : cette ligne reste neutre.
     * [saveGreyed] : « Enregistrer » grisé tant qu'un état est neutre. [count] : lignes, deux affichées à la fois.
     */
    private inner class Annonces(
        val readable: Boolean,
        val prefix: String = "fr.exemple.annonces:id/",
        val clock: FakeClock? = null,
        val lateMs: Long = 0L,
        val emptyWhileLate: Boolean = false,
        val neutralRow: Int = -1,
        val saveGreyed: Boolean = true,
        val truncated: Boolean = false,
        val count: Int = 2,
    ) : FakeApp("fr.exemple.annonces") {
        private val start = clock?.now ?: 0L
        private val late get() = clock != null && clock.now - start < lateMs
        private fun published(i: Int) = readable && i != neutralRow && !late
        private var top = 0
        val touched = mutableListOf<Int>()
        val on = BooleanArray(count) { true }
        var toggled = 0
        var saved = false
        var refusedAll = false
        var accepted = false

        override fun onScroll(container: UiNode) { top = minOf(top + 2, count - 2) }

        /** [i] : finalité ; [at] : place à l'écran (0 ou 1). */
        private fun toggle(i: Int, at: Int) = SnapshotNode(
            className = "android.widget.Switch", contentDescription = purposes[i],
            viewId = "${prefix}switch_holder_purpose_item", isClickable = true, isFocusable = true,
            isCheckable = published(i), isChecked = published(i) && on[i],
            bounds = Bounds(760, 720 + 200 * at, 910, 840 + 200 * at),
            stateDescription = if (published(i)) null else "Non spécifié",
        ).onClick { toggled++; touched.add(i); on[i] = !on[i] }

        private fun row(i: Int, at: Int) = node(
            "android.view.ViewGroup", bounds = Bounds(0, 700 + 200 * at, 1080, 860 + 200 * at),
            children = listOf(
                node("android.widget.TextView", text = purposes[i], bounds = Bounds(60, 740 + 200 * at, 750, 800 + 200 * at)),
                toggle(i, at),
            ),
        )

        private fun rows() = if (late && emptyWhileLate) emptyList() else List(2) { row(top + it, it) }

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
                            bounds = Bounds(0, 690, 1080, 1600), scrollable = count > 2 && top < count - 2,
                            children = rows() + listOf(
                                node(
                                    "android.widget.TextView", bounds = Bounds(60, 1150, 1020, 1300),
                                    text = "En donnant votre consentement aux finalités ci-dessus, vous autorisez aussi nos partenaires.",
                                ),
                            ),
                        ).also { it.childrenOmitted = truncated },
                        footer("Enregistrer", "button_purposes_footer_save", 1700, enabled = !saveGreyed || (0 until count).all(::published)).onClick { saved = true },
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
        assertEquals(2, a.unknownStateToggles)
        assertTrue(a.checkedToggles.isEmpty())
    }

    @Test
    fun `identifiants sans prefixe Android - pas pris pour Didomi dans une appli`() {
        val a = analyzer.analyze(Annonces(readable = false, prefix = "").render())
        assertNotEquals("Didomi", a.platform)
    }

    /** Résultat, motif et gestes, pour les messages d'échec. */
    private fun RunResult.summary() = "${outcome?.status}, ${outcome?.reason}, ${acts.map { it.description }}"

    @Test
    fun `etats neutres, Enregistrer grise - rien touche ni enregistre, jamais Refuser tout`() {
        val app = Annonces(readable = false)
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        val o = r.outcome!!
        assertFalse("« Refuser tout » cliqué : ${r.summary()}", app.refusedAll)
        assertEquals(0, app.toggled)
        assertFalse(app.saved)
        assertFalse(app.accepted)
        assertEquals(r.summary(), OutcomeStatus.HANDED_OVER, o.status)
        assertEquals(r.summary(), "save_greyed_didomi", ReasonCatalog.parse(o.reason.orEmpty())?.id)
        assertEquals(2, o.togglesUnknown)
    }

    /** Un choix lisible, un neutre : le premier est décoché, le second jamais touché, et rien n'est enregistré. */
    @Test
    fun `un seul etat neutre - le reste est decoche, rien n'est enregistre`() {
        for (greyed in listOf(true, false)) for (count in listOf(2, 6)) for (neutral in listOf(1, count - 1)) {
            val clock = FakeClock()
            val app = Annonces(readable = true, neutralRow = neutral, saveGreyed = greyed, count = count)
            val r = runEngine(app, engine(clock), clock)
            val case = "grisé=$greyed, lignes=$count, neutre=$neutral : ${r.summary()}"
            assertFalse(case, app.refusedAll || app.accepted)
            assertFalse(case, app.saved)
            assertFalse(case, neutral in app.touched)
            assertTrue(case, r.outcome?.status in setOf(OutcomeStatus.HANDED_OVER, OutcomeStatus.IMPOSSIBLE))
        }
    }

    /** Longue liste : toutes les finalités, y compris sous l'écran, sont décochées AVANT « Enregistrer ». */
    @Test
    fun `liste a faire defiler - tout est decoche avant Enregistrer`() {
        val clock = FakeClock()
        val app = Annonces(readable = true, count = 6)
        val r = runEngine(app, engine(clock), clock)
        assertFalse(r.summary(), app.refusedAll || app.accepted)
        assertTrue(r.summary(), app.saved)
        assertEquals("${r.summary()} ${app.on.toList()}", listOf(0, 1, 2, 3, 4, 5), app.touched.sorted())
        assertTrue(r.summary(), app.on.none { it })
        assertEquals(r.summary(), OutcomeStatus.OPTIONS_SUCCESS, r.outcome?.status)
    }

    /** Liste d'abord vide, ou états neutres, puis de vrais états : attendre, tout décocher, enregistrer. */
    @Test
    fun `interrupteurs ou etats publies en retard - tout est decoche avant Enregistrer`() {
        for (late in listOf(300L, 1_000L)) for (empty in listOf(true, false)) for (greyed in listOf(true, false)) {
            val clock = FakeClock()
            val app = Annonces(readable = true, clock = clock, lateMs = late, emptyWhileLate = empty, saveGreyed = greyed)
            val r = runEngine(app, engine(clock), clock)
            val case = "$late ms, vide=$empty, grisé=$greyed : ${r.summary()}"
            assertFalse(case, app.refusedAll || app.accepted)
            assertTrue(case, app.saved && app.on.none { it })
            assertEquals(case, OutcomeStatus.OPTIONS_SUCCESS, r.outcome?.status)
        }
    }

    @Test
    fun `aucun interrupteur affiche - ni Refuser tout ni Enregistrer`() {
        for (greyed in listOf(true, false)) {
            val clock = FakeClock()
            val app = Annonces(readable = true, clock = clock, lateMs = 1_000_000L, emptyWhileLate = true, saveGreyed = greyed)
            val r = runEngine(app, engine(clock), clock)
            val case = "grisé=$greyed : ${r.summary()}"
            assertFalse(case, app.refusedAll || app.accepted)
            assertFalse(case, app.saved)
            assertFalse(case, r.outcome?.status?.isVerified == true)
        }
    }

    @Test
    fun `liste trop longue pour etre lue en entier - ni Refuser tout ni Enregistrer`() {
        for (readable in listOf(true, false)) {
            val clock = FakeClock()
            val app = Annonces(readable = readable, truncated = true)
            val engine = engine(clock)
            val acts = mutableListOf<String>()
            var outcome: Outcome? = null
            for (i in 0 until 200) {
                when (val step = engine.next(Screen(app.packageName, app.render(), isTruncated = true))) {
                    Step.Idle -> break
                    is Step.Wait -> clock.advance(step.delayMs)
                    is Step.Act -> { acts.add(step.description); step.ops.forEach(app::perform); clock.advance(250) }
                    is Step.Done -> { outcome = step.outcome; break }
                }
            }
            val case = "lisible=$readable : ${outcome?.status}, ${outcome?.reason}, $acts"
            assertFalse(case, app.refusedAll || app.accepted)
            assertFalse(case, app.saved)
            assertFalse(case, outcome?.status?.isVerified == true)
        }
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
