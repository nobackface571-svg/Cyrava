package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Relecture CodeRabbit de la PR n° 32 (11/12) et examen des tests du 12/12 : aucun geste ne doit sortir de la
 * fenêtre de cookies.
 * - Un interrupteur non cliquable, hors de la partie visible d'une boîte de dialogue, ne reçoit jamais de cible
 *   « appui aux coordonnées » (l'appui toucherait la page derrière).
 * - Le simulateur ne transforme plus un appui aux coordonnées en clic sur sa cible : l'appui touche ce qui est
 *   vraiment sous le doigt.
 * - Délai de 10 minutes après un échec : la même fenêtre est ignorée pendant ce délai, puis traitée de nouveau.
 */
class GestesHorsFenetre11DecTest {
    private val rules = TestRules.rules

    /** Boîte de dialogue de cookies entièrement à l'écran, avec une zone défilante plus petite qu'elle. */
    private fun dialogTree(): SnapshotNode = node(
        "android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400), children = listOf(
            text("Article du jour"),
            node(
                "android.app.AlertDialog", bounds = Bounds(100, 400, 980, 2000), children = listOf(
                    node("android.widget.TextView", text = "Nous et nos partenaires utilisons des cookies.", bounds = Bounds(120, 420, 960, 500)),
                    node("android.widget.TextView", text = "Vos données personnelles", bounds = Bounds(120, 500, 960, 560)),
                    node(
                        "android.widget.ScrollView", scrollable = true, bounds = Bounds(120, 600, 960, 1200), children = listOf(
                            // Dans la partie visible de la zone défilante.
                            node("android.widget.Switch", text = "Publicité", checkable = true, checked = true, bounds = Bounds(120, 700, 960, 780)),
                            // Sous le bas de la zone défilante (1200) : hors de la partie visible de la boîte.
                            node("android.widget.Switch", text = "Mesure d'audience", checkable = true, checked = true, bounds = Bounds(120, 1300, 960, 1380)),
                        ),
                    ),
                    node("android.widget.Button", text = "Tout refuser", clickable = true, bounds = Bounds(120, 1900, 500, 1980)),
                ),
            ),
        ),
    ).assignKeys()

    @Test
    fun `interrupteur hors de la partie visible de la boite - aucun appui aux coordonnees`() {
        val a = ScreenAnalyzer(rules).analyze(dialogTree())
        assertNotEquals("la boîte de dialogue doit être retenue", null, a.dialogBounds)
        val outside = a.checkedToggles.firstOrNull { it.node.text == "Mesure d'audience" }
        if (outside != null) {
            assertTrue("pas d'appui aux coordonnées hors de la boîte : ${outside.target}", outside.target !is ClickTarget.Point)
            assertTrue(outside.noTapFallback)
        }
        // Celui qui est dans la partie visible garde son appui aux coordonnées (il n'a pas de parent cliquable).
        val inside = a.checkedToggles.firstOrNull { it.node.text == "Publicité" }
        if (inside != null) assertTrue("${inside.target}", inside.target is ClickTarget.Point)
        assertTrue("aucun des deux interrupteurs n'a été reconnu", outside != null || inside != null)
    }

    @Test
    fun `boite retenue - un parent cliquable hors de la boite n'est jamais une cible`() {
        val analyzer = ScreenAnalyzer(rules)
        // La page derrière la boîte est cliquable (conteneur de la page), la boîte et l'interrupteur ne le sont pas.
        val tree = node(
            "android.widget.FrameLayout", clickable = true, bounds = Bounds(0, 0, 1080, 2400), children = listOf(
                node(
                    "android.app.AlertDialog", bounds = Bounds(100, 400, 980, 2000), children = listOf(
                        node("android.widget.Switch", text = "Publicité", checkable = true, checked = true, bounds = Bounds(120, 700, 960, 780)),
                    ),
                ),
            ),
        ).assignKeys()
        val dialog = tree.walk().first { it.className == "android.app.AlertDialog" }
        val toggle = tree.walk().first { it.text == "Publicité" }
        // Sans limite : le conteneur de la PAGE est retenu comme cible (c'est le défaut relevé par CodeRabbit).
        val (unbounded, _) = analyzer.resolveTarget(toggle, allowTap = false, forToggle = true)
        assertTrue("le cas de départ doit montrer le défaut : $unbounded", unbounded is ClickTarget.Node && (unbounded as ClickTarget.Node).node === tree)
        // Avec la boîte pour limite : jamais la page.
        val (bounded, _) = analyzer.resolveTarget(toggle, allowTap = false, forToggle = true, boundary = dialog)
        assertNull(bounded)
    }

    /** Écran où un « Tout accepter » invisible pour l'analyse est posé par-dessus la cible d'un appui. */
    private class Overlay : FakeApp("com.example.jeu") {
        var acceptTouched = false
        var targetTouched = false
        lateinit var target: UiNode
        override fun build(): SnapshotNode {
            val row = node("android.widget.Switch", text = "Publicité", checkable = true, checked = true, bounds = Bounds(0, 100, 1000, 180))
                .onClick { targetTouched = true }
            val cover = node("android.widget.Button", text = "Tout accepter", clickable = true, bounds = Bounds(0, 0, 1080, 400))
                .onClick { acceptTouched = true }
            return node("android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400), children = listOf(row, cover))
                .assignKeys().also { root -> target = root.walk().first { it.text == "Publicité" } }
        }
    }

    @Test
    fun `simulateur - un appui aux coordonnees touche ce qui est vraiment sous le doigt`() {
        val app = Overlay()
        app.render()
        val t = app.target
        val op = Op.Click(ClickTarget.Point(t, t.bounds.centerX, t.bounds.centerY), "publicite", isToggle = true)
        try {
            app.perform(op)
            fail("l'appui est tombé sur « Tout accepter » posé par-dessus : le test aurait dû échouer")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("appui aux coordonnées"))
        }
        assertTrue(!app.targetTouched)
    }

    @Test
    fun `simulateur - appui aux coordonnees interdit pour la cible - rien n'est touche`() {
        val app = Overlay()
        app.render()
        val t = app.target
        app.perform(Op.Click(ClickTarget.Point(t, t.bounds.centerX, t.bounds.centerY), "publicite", isToggle = true, allowTapFallback = false))
        assertEquals(listOf("publicite"), app.refusedTaps)
        assertTrue(!app.acceptTouched && !app.targetTouched)
    }

    /** Bandeau sans aucun refus : échec, puis délai d'échec. */
    private class AcceptOnly : FakeApp("com.example.jeu") {
        override fun build(): SnapshotNode = window(
            node(
                "android.widget.LinearLayout", children = listOf(
                    text("Nous et nos partenaires utilisons des cookies."),
                    text("Vos données personnelles"),
                    button("Tout accepter").onClick { error("acceptation") },
                ),
            ),
        )
    }

    @Test
    fun `delai d'echec - la meme fenetre est ignoree 10 minutes puis traitee de nouveau`() {
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        val app = AcceptOnly()
        val first = runEngine(app, engine, clock)
        assertTrue("le premier passage doit se terminer par un échec : ${first.outcome}", first.outcome != null && !first.outcome!!.success)

        clock.advance(5 * 60_000L)
        assertEquals("ignorée pendant le délai d'échec", Step.Idle, engine.next(Screen(app.packageName, app.render())))

        clock.advance(rules.limits.failureCooldownMs)
        val after = engine.next(Screen(app.packageName, app.render()))
        assertNotEquals("traitée de nouveau après le délai d'échec", Step.Idle, after)
    }
}
