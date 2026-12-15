package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.group
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Essais du 15/12 (journal Android et radiographies de l'écran faits par le propriétaire). Fenêtres reconstituées
 * d'après la STRUCTURE des radiographies (classes, positions, hauteur nulle) : aucun texte de site n'est repris au-delà
 * des formules standard des fenêtres de cookies. Tout est simulé dans ce test.
 */
class Essais15DecTest {
    private val rules = TestRules.rules

    // --- 1. Bouton de refus annoncé visible mais en partie SOUS le bas de la page (Opera, fenêtre Google) -----------

    /**
     * Page entière défilante (pas de zone intérieure) : « Tout accepter » et « Tout refuser » sont au bas de la page,
     * en partie sous la barre du navigateur (la radiographie du 15/12 les montre collés au bas de la page). Opera les
     * annonce visibles et cliquables, et IGNORE l'action d'accessibilité tant qu'ils ne sont pas entièrement à l'écran
     * (constaté le 15/12 : clic accepté par Android, fenêtre inchangée). « Faire apparaître » les amène à l'écran.
     */
    private class PageAvecBoutonsEcrases(pkg: String = "com.opera.browser", private val pageClass: String = "android.webkit.WebView") : FakeApp(pkg) {
        var shown = false
        var refused = false
        var accepted = false
        var ignoredClicks = 0

        private fun bottomButton(desc: String, top: Int): SnapshotNode {
            // Avant « faire apparaître » : à cheval sur le bas de la page (sous la barre du navigateur).
            val b = if (shown) Bounds(63, top, 1018, top + 110) else Bounds(63, 2040, 1018, 2150)
            return node("android.widget.Button", desc = desc, clickable = true, bounds = b)
        }

        override fun build(): SnapshotNode {
            if (refused || accepted) {
                return window(node("android.webkit.WebView", bounds = Bounds(0, 244, 1080, 2067), children = listOf(
                    node("android.view.View", text = "Résultats", bounds = Bounds(40, 400, 1040, 480)),
                )))
            }
            return window(node(pageClass, scrollable = true, bounds = Bounds(0, 244, 1080, 2067), children = listOf(
                node("android.view.View", clickable = true, bounds = Bounds(0, 244, 1080, 2067), children = listOf(
                    node("android.widget.TextView", text = "Avant d'accéder à Google", bounds = Bounds(63, 482, 1018, 559)),
                    node("android.widget.TextView", text = "Nos partenaires et nous utilisons vos données pour personnaliser les publicités.", bounds = Bounds(63, 570, 1018, 615)),
                    node("android.widget.TextView", text = "Nous utilisons des cookies et des données, y compris des adresses IP, pour :", bounds = Bounds(63, 622, 1018, 727)),
                    node("android.view.View", text = "Proposer les services et s'assurer qu'ils fonctionnent correctement", bounds = Bounds(63, 761, 1018, 871)),
                    node("android.widget.TextView", text = "Si vous sélectionnez \"Tout accepter\", nous utiliserons aussi des cookies et des données pour :", bounds = Bounds(63, 1296, 1018, 1459)),
                    node("android.view.View", text = "Afficher des annonces personnalisées en fonction de vos paramètres", bounds = Bounds(63, 1779, 1018, 1889)),
                    node("android.widget.TextView", text = "Si vous sélectionnez \"Tout refuser\", nous n'utiliserons pas de cookies ni d'adresses IP à ces fins supplémentaires.", bounds = Bounds(63, 1924, 1018, 2067)),
                    bottomButton("Tout accepter", 1500).onClick { accepted = true },
                    bottomButton("Tout refuser", 1650).onClick { if (shown) refused = true else ignoredClicks++ },
                )),
            )))
        }

        override fun onShowOnScreen(node: UiNode) {
            shown = true
        }
    }

    @Test fun `bouton de refus a cheval sur le bas de la page - amene a l'ecran avant le clic, puis refuse`() {
        val app = PageAvecBoutonsEcrases()
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertFalse("jamais d'acceptation", app.accepted)
        assertTrue("refus non obtenu : ${r.acts.map { it.description }} / ${r.outcome?.reason}", app.refused)
        assertEquals("aucun clic dans le vide sur un bouton hors écran", 0, app.ignoredClicks)
        val reveal = r.acts.indexOfFirst { act -> act.ops.any { it is Op.ShowOnScreen } }
        val click = r.acts.indexOfFirst { act -> act.ops.any { it is Op.Click } }
        assertTrue("« faire apparaître » avant le clic : ${r.acts.map { it.description }}", reveal in 0 until click)
        assertNotNull(r.outcome)
        assertTrue(r.outcome!!.status.isRefusal)
    }

    /** Même règle hors navigateur : elle n'est liée ni à Opera ni à Google. */
    @Test fun `bouton a cheval sur le bas dans une autre appli - meme comportement`() {
        val app = PageAvecBoutonsEcrases("com.example.jeu")
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertFalse(app.accepted)
        assertEquals(0, app.ignoredClicks)
        assertTrue("refus non obtenu : ${r.acts.map { it.description }} / ${r.outcome?.reason}", app.refused)
        val reveal = r.acts.indexOfFirst { act -> act.ops.any { it is Op.ShowOnScreen } }
        val click = r.acts.indexOfFirst { act -> act.ops.any { it is Op.Click } }
        assertTrue(reveal in 0 until click)
    }

    /** Navigateur qui ne nomme pas sa page « WebView » (Firefox/GeckoView par exemple) : même règle. */
    @Test fun `page web sans WebView dans un navigateur - meme comportement`() {
        val app = PageAvecBoutonsEcrases("org.mozilla.firefox", pageClass = "android.view.View")
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertFalse(app.accepted)
        assertEquals("aucun clic dans le vide : ${r.acts.map { it.description }}", 0, app.ignoredClicks)
        assertTrue("refus non obtenu : ${r.acts.map { it.description }} / ${r.outcome?.reason}", app.refused)
        val reveal = r.acts.indexOfFirst { act -> act.ops.any { it is Op.ShowOnScreen } }
        val click = r.acts.indexOfFirst { act -> act.ops.any { it is Op.Click } }
        assertTrue(reveal in 0 until click)
    }

    /** Pied de fenêtre FIXE : le bouton reste à cheval après « faire apparaître » ; un seul essai, puis clic comme avant. */
    @Test fun `bouton qui reste a cheval - un seul faire apparaitre, puis clic comme avant`() {
        val app = object : FakeApp("com.opera.browser") {
            var refused = false
            var reveals = 0
            override fun build(): SnapshotNode {
                if (refused) return window(node("android.webkit.WebView", bounds = Bounds(0, 244, 1080, 2067)))
                return window(node("android.webkit.WebView", scrollable = true, bounds = Bounds(0, 244, 1080, 2067), children = listOf(
                    node("android.view.View", bounds = Bounds(0, 1200, 1080, 2067), children = listOf(
                        node("android.widget.TextView", text = "Nous utilisons des cookies", bounds = Bounds(40, 1250, 1040, 1300)),
                        node("android.widget.TextView", text = "Nos partenaires et nous utilisons vos données pour personnaliser les publicités.", bounds = Bounds(40, 1310, 1040, 1400)),
                        node("android.widget.Button", text = "Tout accepter", clickable = true, bounds = Bounds(40, 1850, 1040, 1950)),
                        node("android.widget.Button", text = "Tout refuser", clickable = true, bounds = Bounds(40, 2000, 1040, 2110)).onClick { refused = true },
                    )),
                )))
            }
            override fun onShowOnScreen(node: UiNode) { reveals++ }
        }
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertTrue("au plus un « faire apparaître » avant le clic : ${app.reveals}", app.reveals <= 1)
        assertTrue("refus non obtenu : ${r.acts.map { it.description }} / ${r.outcome?.reason}", app.refused)
    }

    // --- 2. Session terminée par une fenêtre devenue illisible (jeu Military Overturn) ------------------------------

    private class Bandeau : FakeApp("com.example.jeu") {
        var open = true
        var accepted = false
        override fun build(): SnapshotNode = if (!open) {
            window(text("Niveau 1"), button("Jouer"))
        } else {
            window(
                group(
                    text("Nous utilisons des cookies"),
                    text("Nos partenaires et nous utilisons vos données pour personnaliser les publicités."),
                    button("Tout accepter").onClick { accepted = true; open = false },
                    button("Tout refuser").onClick { open = false },
                ),
            )
        }
    }

    @Test fun `fenetre fermee apres le refus puis ecran illisible - interruption ecrite dans l'historique`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        // Relecture CodeRabbit (PR 47) : la disparition doit être vue autant de fois qu'en temps normal (GONE_CHECKS = 3)
        // avant que l'écran devienne illisible ; une seule ne suffit plus (voir Relecture47Test).
        var gone = 0
        repeat(50) {
            if (gone >= 3) return@repeat
            when (val step = engine.next(Screen(app.packageName, app.render()))) {
                is Step.Act -> step.ops.forEach(app::perform)
                is Step.Wait -> {
                    clock.advance(step.delayMs)
                    // Relectures après le refus : fenêtre disparue. Ensuite, plus aucun écran lisible.
                    if (!app.open) gone++
                }
                is Step.Done -> throw AssertionError("fin inattendue avant la perte de l'écran : ${step.outcome}")
                Step.Idle -> throw AssertionError("aucune session")
            }
        }
        assertFalse("la fenêtre doit être fermée", app.open)
        assertFalse(app.accepted)
        assertTrue(engine.isActive)
        val outcome = engine.windowLost()
        assertNotNull("un résultat doit être produit", outcome)
        // Relecture CodeRabbit (PR 47, 2e passe) : écrit dans l'historique, mais comme interruption, jamais comme refus
        // (le parcours normal exige une relecture LISIBLE de plus ; un écran illisible ne prouve rien).
        assertEquals("interruption attendue : ${outcome!!.status} / ${outcome.reason}", OutcomeStatus.INTERRUPTED, outcome.status)
        assertFalse("la session est terminée", engine.isActive)
    }

    @Test fun `ecran illisible avant toute fermeture - fenetre quittee, jamais un succes`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        val first = engine.next(Screen(app.packageName, app.render()))
        assertTrue("une session doit démarrer : $first", engine.isActive)
        // Le refus est demandé, mais l'écran devient illisible avant toute relecture : rien n'est prouvé.
        val outcome = engine.windowLost()
        assertNotNull(outcome)
        assertFalse(outcome!!.success)
        assertEquals(OutcomeStatus.INTERRUPTED, outcome.status)
        assertEquals("window_left", ReasonCatalog.parse(outcome.reason)?.id)
    }

    @Test fun `sans session - rien`() {
        assertNull(RefusalEngine(rules).windowLost())
    }

    // --- 3. Oublier les fenêtres déjà traitées ---------------------------------------------------------------------

    @Test fun `oublier les fenetres traitees - la meme fenetre est de nouveau traitee tout de suite`() {
        class Simple : FakeApp("com.example.jeu") {
            var refused = 0
            var visible = true
            override fun build(): SnapshotNode = if (!visible) window(text("Jeu")) else window(
                group(
                    text("Nous utilisons des cookies"),
                    text("Nos partenaires et nous utilisons vos données pour personnaliser les publicités."),
                    button("Tout accepter"),
                    button("Tout refuser").onClick { refused++; visible = false },
                ),
            )
        }
        val app = Simple()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        assertNotNull(runEngine(app, engine, clock).outcome)
        assertEquals(1, app.refused)
        // La fenêtre réapparaît aussitôt : pause après refus, elle est ignorée.
        app.visible = true
        assertEquals(Step.Idle, engine.next(Screen(app.packageName, app.render())))
        engine.forgetHandledWindows()
        assertNotNull(runEngine(app, engine, clock).outcome)
        assertEquals("traitée de nouveau après « oublier »", 2, app.refused)
    }

    // --- 4. Journal : jamais de texte de l'écran ------------------------------------------------------------------

    @Test fun `journal des gestes - position et taille nulle, sans texte de l'ecran`() {
        val n = node("android.widget.Button", desc = "Tout refuser", clickable = true, bounds = Bounds(63, 2067, 1018, 2067))
        val line = OpLog.describe(Op.Click(ClickTarget.Node(n), "tout refuser", isToggle = false))
        assertTrue(line, line.contains("[63,2067][1018,2067]"))
        assertTrue(line, line.contains("taille nulle"))
        assertFalse("aucun libellé dans le journal : $line", line.contains("refuser", ignoreCase = true))
        val reveal = OpLog.describe(Op.ShowOnScreen(n, "tout refuser"))
        assertFalse(reveal, reveal.contains("refuser", ignoreCase = true))
    }
}
