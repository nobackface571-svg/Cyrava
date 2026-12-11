package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Discussion GitHub n° 14 (07/12) : formulaire Google UMP « Data preferences » dans l'appli Thèmes de Xiaomi.
 * 26 interrupteurs dans une page web, dont 8 « Legitimate interest » activés ; seuls 3 lignes sont à l'écran,
 * les autres sont présentes sous l'écran avec une hauteur nulle. Le libellé de chaque interrupteur n'est que
 * dans sa description supplémentaire (Android 16).
 *
 * La capture faite quelques secondes après la session montrait l'état de tous les interrupteurs ; pendant la
 * session, la page ne l'indiquait pas encore : CYRAVA défilait aussitôt et finissait en « défilement
 * impossible » ou « 26 interrupteur(s) impossibles à lire ». Fenêtre reconstituée d'après la structure de la
 * capture : tout est simulé dans ce test.
 */
class ThemesUmpEtatsEnRetardTest {
    private val pkg = "com.android.thememanager"

    /** Une ligne du formulaire : finalité + nature (consentement / intérêt légitime) + état de départ. */
    private data class Row(val purpose: String, val kind: String, val initiallyOn: Boolean)

    private val purposes = listOf(
        "Store and/or access information on a device", "Use limited data to select advertising",
        "Create profiles for personalised advertising", "Use profiles to select personalised advertising",
        "Create profiles to personalise content", "Use profiles to select personalised content",
        "Measure advertising performance", "Measure content performance",
        "Understand audiences through statistics or combinations of data from different sources",
        "Develop and improve services", "Use limited data to select content",
    )

    private val rows: List<Row> = buildList {
        purposes.forEachIndexed { i, p ->
            add(Row(p, "Consent (${100 + i} vendors)", false))
            if (i in setOf(1, 6, 7, 8, 9, 10)) add(Row(p, "Legitimate interest (${10 + i} vendors)", true))
        }
        // Section « App » du même formulaire : consentements sans nombre de partenaires.
        listOf(0, 1, 2, 3, 9).forEach { add(Row(purposes[it], "Consent", false)) }
        add(Row(purposes[6], "Legitimate interest", true))
        add(Row(purposes[8], "Legitimate interest", true))
        add(Row(purposes[4], "Consent", false))
        add(Row(purposes[5], "Consent", false))
        add(Row(purposes[7], "Consent", false))
        add(Row(purposes[10], "Consent", false))
    }

    private inner class Themes(
        private val clock: FakeClock,
        /** Moment où la page indique enfin l'état de ses interrupteurs (null : jamais). */
        private val publishAt: Long?,
        private val scrollBlocked: Boolean = true,
    ) : FakeApp(pkg) {
        val on = rows.map { it.initiallyOn }.toMutableList()
        val touched = mutableListOf<Int>()
        var confirmed = false
        var acceptedAll = false

        private val statesKnown get() = publishAt != null && clock.now >= publishAt

        override fun build(): SnapshotNode {
            if (confirmed || acceptedAll) {
                return Tree.window(SnapshotNode("android.widget.TextView", text = "Themes", bounds = Bounds(0, 100, 500, 200)))
            }
            val list = SnapshotNode(
                "android.view.View", isScrollable = true, bounds = Bounds(63, 380, 1157, 2079),
                accessibilityActions = listOf(4096, 16908346),
            )
            list.addChild(text("Manage your data", 409))
            list.addChild(text("You can choose how your personal data is used. Vendors want your permission to do the following:", 506))
            list.addChild(text("Purposes", 703))
            rows.forEachIndexed { i, r ->
                val visible = i < 3
                val top = 1165 + i * 300
                val b = if (visible) Bounds(987, top, 1092, top + 55) else Bounds(987, 2712, 1092, 2712)
                val line = SnapshotNode("android.view.View", isVisibleToUser = visible, bounds = if (visible) Bounds(126, top, 1092, top + 55) else Bounds(126, 2712, 1092, 2712))
                line.addChild(SnapshotNode("android.widget.TextView", text = r.kind, isVisibleToUser = visible, bounds = if (visible) Bounds(126, top, 500, top + 53) else Bounds(126, 2712, 500, 2712)))
                line.addChild(
                    SnapshotNode(
                        "android.widget.ToggleButton", isClickable = true, isFocusable = true,
                        isCheckable = statesKnown, isChecked = statesKnown && on[i],
                        isVisibleToUser = visible, bounds = b, supplementalDescription = "${r.kind}, ${r.purpose}",
                        accessibilityActions = listOf(16, 16908342),
                    ).onClick {
                        touched.add(i)
                        on[i] = !on[i]
                    },
                )
                list.addChild(line)
            }
            val footer = SnapshotNode("android.view.View", bounds = Bounds(63, 2076, 1157, 2441))
            footer.addChild(
                SnapshotNode("android.widget.Button", contentDescription = "Confirm choices", isClickable = true, bounds = Bounds(105, 2121, 1115, 2241))
                    .onClick { confirmed = true },
            )
            footer.addChild(
                SnapshotNode("android.widget.Button", contentDescription = "Accept all", isClickable = true, bounds = Bounds(105, 2278, 1115, 2399))
                    .onClick { acceptedAll = true },
            )
            val header = SnapshotNode("android.view.View", bounds = Bounds(63, 270, 1157, 383))
            header.addChild(SnapshotNode("android.widget.Button", contentDescription = "Back", isClickable = true, bounds = Bounds(70, 288, 168, 370)))
            header.addChild(text("Data preferences", 301))
            val dialog = SnapshotNode("android.app.AlertDialog", bounds = Bounds(60, 267, 1160, 2443))
            dialog.addChild(header)
            dialog.addChild(list)
            dialog.addChild(footer)
            val web = SnapshotNode("android.webkit.WebView", bounds = Bounds(0, 0, 1220, 2712))
            web.addChild(dialog)
            return Tree.window(web)
        }

        private fun text(s: String, top: Int) =
            SnapshotNode("android.widget.TextView", text = s, bounds = Bounds(126, top, 1092, top + 60))

        override fun scrollIsBlocked(container: UiNode) = scrollBlocked
    }

    private fun run(publishAfterMs: Long?, scrollBlocked: Boolean = true, hold: Boolean = true): Pair<Themes, Outcome?> {
        val clock = FakeClock()
        val app = Themes(clock, publishAfterMs?.let { clock.now + it }, scrollBlocked)
        val engine = RefusalEngine(TestRules.rules) { clock.now }
        engine.holdWhenUnverifiable = hold
        return app to runEngine(app, engine, clock).outcome
    }

    private val legitimateInterest get() = rows.indices.filter { rows[it].initiallyOn }.toSet()

    @Test
    fun `etats publies avec retard - les 8 interets legitimes decoches puis Confirm choices`() {
        for (delay in listOf(0L, 600L, 1_500L, 2_700L, 4_500L)) {
            for (blocked in listOf(true, false)) {
                val (app, out) = run(delay, scrollBlocked = blocked)
                assertEquals("retard $delay ms, défilement bloqué=$blocked", 8, legitimateInterest.size)
                assertEquals("retard $delay ms : interrupteurs touchés", legitimateInterest, app.touched.toSet())
                assertTrue("retard $delay ms : tous désactivés", app.on.none { it })
                assertTrue("retard $delay ms : validation", app.confirmed)
                assertFalse("jamais « Accept all »", app.acceptedAll)
                assertEquals("retard $delay ms", OutcomeStatus.OPTIONS_SUCCESS, out?.status)
                assertEquals(8, out?.togglesOff)
            }
        }
    }

    @Test
    fun `etats jamais publies - aucun interrupteur touche, aucune validation`() {
        for (blocked in listOf(true, false)) {
            for (hold in listOf(true, false)) {
                val (app, out) = run(null, scrollBlocked = blocked, hold = hold)
                assertTrue("aucun interrupteur d'état inconnu touché", app.touched.isEmpty())
                assertFalse("aucune validation", app.confirmed)
                assertFalse("jamais « Accept all »", app.acceptedAll)
                assertFalse(out?.success ?: false)
            }
        }
    }

    @Test
    fun `attente plafonnee - etats publies apres 12 s, rien n'est touche`() {
        val (app, out) = run(12_000L)
        assertTrue(app.touched.isEmpty())
        assertFalse(app.confirmed)
        assertFalse(app.acceptedAll)
        assertFalse(out?.success ?: false)
    }
}
