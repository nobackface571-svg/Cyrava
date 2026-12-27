package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.group
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Relecture CodeRabbit de la pull request 47 (15/12). Tout est simulé dans ce test.
 */
class Relecture47Test {
    private val rules = TestRules.rules

    // --- 1. Bouton à cheval sur le bas de la page : « faire apparaître », PUIS le clic -----------------------------

    /**
     * Centre de préférences OneTrust « en onglets » (structure de OneTrustOnglets22NovSoirTest) dans une page web : le
     * dernier onglet est à cheval sur le bas de la page. Avant la correction, la catégorie était notée « vue » avant le
     * « faire apparaître » : elle n'était jamais ouverte, son interrupteur restait activé.
     */
    private class OngletsEnBas : FakeApp("com.opera.browser") {
        val categories = listOf("Votre confidentialité", "Cookies de performance", "Cookies de réseaux sociaux")
        val on = mutableMapOf<String, Boolean?>("Cookies de performance" to true, "Cookies de réseaux sociaux" to true)
        var selected = "Votre confidentialité"
        var confirmed = false
        var accepted = false
        var shown = false

        override fun onShowOnScreen(node: UiNode) { shown = true }

        override fun build(): SnapshotNode {
            if (confirmed) return Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 244, 1080, 2067), children = listOf(text("Accueil du site"))))
            val pane = node(viewId = "ot-tab-desc", children = buildList {
                add(text(selected))
                add(text("Description de la catégorie et des cookies utilisés par nos partenaires"))
                val state = on[selected]
                if (state != null) add(Tree.switch(selected, checked = state).onClick { on[selected] = false })
            })
            val tabs = categories.mapIndexed { i, c ->
                val last = i == categories.lastIndex
                val bounds = if (last && !shown) Bounds(0, 2000, 1050, 2110) else Bounds(0, 1000 + i * 120, 1050, 1110 + i * 120)
                SnapshotNode(
                    className = "android.view.View", text = c, isClickable = true, isSelected = c == selected,
                    isVisibleToUser = true, bounds = bounds,
                ).onClick { selected = c }
            }
            val menu = SnapshotNode(
                className = "android.view.View", supplementalDescription = "Cookie Categories",
                isScrollable = false, isVisibleToUser = true, bounds = Bounds(0, 400, 1080, 2110),
            )
            menu.addChild(tabs[0])
            menu.addChild(pane)
            tabs.drop(1).forEach(menu::addChild)
            return Tree.window(node("android.webkit.WebView", scrollable = true, bounds = Bounds(0, 244, 1080, 2067), children = listOf(
                node(viewId = "onetrust-pc-sdk", bounds = Bounds(0, 244, 1080, 2110), children = listOf(
                    node("android.widget.TextView", text = "Centre de préférences de la confidentialité", viewId = "ot-pc-title", bounds = Bounds(0, 300, 1080, 380)),
                    node(viewId = "ot-pc-content", bounds = Bounds(0, 400, 1080, 2110), children = listOf(menu)),
                    node("android.widget.Button", text = "Confirmer la sélection", clickable = true, bounds = Bounds(0, 250, 500, 290)).onClick { confirmed = true },
                    node("android.widget.Button", text = "Tout autoriser", viewId = "accept-recommended-btn-handler", clickable = true, bounds = Bounds(500, 250, 1000, 290))
                        .onClick { accepted = true },
                )),
            )))
        }
    }

    @Test fun `onglet de categorie a cheval sur le bas - amene a l'ecran, puis vraiment ouvert`() {
        val app = OngletsEnBas()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }
        val r = runEngine(app, engine, clock)
        val steps = r.acts.map { it.description }
        assertTrue("« faire apparaître » attendu : $steps", app.shown)
        assertEquals("la dernière catégorie doit être ouverte et décochée : $steps / ${r.outcome?.reason}", false, app.on["Cookies de réseaux sociaux"])
        assertFalse("jamais « Tout autoriser »", app.accepted)
    }

    /** Capture incomplète (longue liste) : « Tout refuser » à cheval sur le bas de la page. */
    private class RefusEnBasCaptureIncomplete : FakeApp("com.opera.browser") {
        var shown = false
        var refused = false
        var accepted = false

        override fun build(): SnapshotNode {
            if (refused || accepted) return window(node("android.webkit.WebView", bounds = Bounds(0, 244, 1080, 2067)))
            val b = if (shown) Bounds(63, 1650, 1018, 1760) else Bounds(63, 2040, 1018, 2150)
            return window(node("android.webkit.WebView", scrollable = true, bounds = Bounds(0, 244, 1080, 2067), children = listOf(
                node("android.view.View", bounds = Bounds(0, 244, 1080, 2067), children = listOf(
                    node("android.widget.TextView", text = "Nous utilisons des cookies", bounds = Bounds(63, 482, 1018, 559)),
                    node("android.widget.TextView", text = "Nos partenaires et nous utilisons vos données pour personnaliser les publicités.", bounds = Bounds(63, 570, 1018, 615)),
                    node("android.widget.Button", desc = "Tout accepter", clickable = true, bounds = Bounds(63, 1500, 1018, 1610)).onClick { accepted = true },
                    node("android.widget.Button", desc = "Tout refuser", clickable = true, bounds = b).onClick { if (shown) refused = true },
                )),
            )))
        }

        override fun onShowOnScreen(node: UiNode) {
            shown = true
        }
    }

    @Test fun `capture incomplete - refus a cheval sur le bas amene a l'ecran, puis vraiment clique`() {
        val app = RefusEnBasCaptureIncomplete()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        val descriptions = mutableListOf<String>()
        var outcome: Outcome? = null
        for (i in 0 until 100) {
            when (val step = engine.next(Screen(app.packageName, app.render(), isTruncated = true))) {
                is Step.Act -> { descriptions += step.description; step.ops.forEach(app::perform); clock.advance(250) }
                is Step.Wait -> clock.advance(step.delayMs)
                is Step.Done -> { outcome = step.outcome; break }
                Step.Idle -> break
            }
        }
        assertTrue("« faire apparaître » attendu : $descriptions", app.shown)
        assertTrue("« Tout refuser » doit être cliqué après l'avoir amené à l'écran : $descriptions / ${outcome?.reason}", app.refused)
        assertFalse(app.accepted)
        // Capture incomplète : jamais « vérifié ».
        assertTrue("statut ${outcome?.status}", outcome == null || outcome.status != OutcomeStatus.OPTIONS_SUCCESS)
    }

    // --- 2. Fenêtre perdue (écran illisible) : même preuve de disparition que d'habitude -----------------------------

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

    /** Fait tourner le moteur jusqu'à [goneSeen] relectures sans la fenêtre après le refus, puis s'arrête (écran perdu). */
    private fun untilGone(app: Bandeau, engine: RefusalEngine, clock: FakeClock, goneSeen: Int, truncated: Boolean = false) {
        var gone = 0
        for (i in 0 until 100) {
            if (gone >= goneSeen) return
            when (val step = engine.next(Screen(app.packageName, app.render(), isTruncated = truncated))) {
                is Step.Act -> step.ops.forEach(app::perform)
                is Step.Wait -> { clock.advance(step.delayMs); if (!app.open) gone++ }
                is Step.Done -> throw AssertionError("fin inattendue avant la perte de l'écran : ${step.outcome}")
                Step.Idle -> throw AssertionError("aucune session")
            }
        }
    }

    @Test fun `une seule disparition vue puis ecran illisible - interrompue, jamais un refus`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        untilGone(app, engine, clock, goneSeen = 1)
        val o = engine.windowLost()
        assertNotNull(o)
        assertFalse("un écran illisible ne prouve pas la fermeture : ${o!!.status}", o.status.isRefusal)
        assertEquals(OutcomeStatus.INTERRUPTED, o.status)
    }

    @Test fun `capture incomplete - refus clique, disparition vue 3 fois, puis ecran illisible - interruption, jamais un refus`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        untilGone(app, engine, clock, goneSeen = 3, truncated = true) // 3 = GONE_CHECKS du moteur
        assertFalse(app.open)
        val o = engine.windowLost()
        assertNotNull(o)
        // 2e passe CodeRabbit : le parcours normal exige une 4e relecture LISIBLE sans la fenêtre ; ici il n'y en a pas.
        assertEquals("${o!!.status} / ${o.reason}", OutcomeStatus.INTERRUPTED, o.status)
        assertFalse(app.accepted)
    }

    @Test fun `capture incomplete - fenetre revenue apres des disparitions - les anciennes ne comptent plus`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        untilGone(app, engine, clock, goneSeen = 2, truncated = true)
        // La fenêtre revient (même empreinte qu'au clic) : simple attente.
        app.open = true
        val back = engine.next(Screen(app.packageName, app.render(), isTruncated = true))
        assertTrue("attente attendue : $back", back is Step.Wait)
        clock.advance((back as Step.Wait).delayMs)
        // Puis elle disparaît encore : il faut de nouveau 3 relectures sans elle, puis une 4e, avant de conclure.
        app.open = false
        repeat(3) { i ->
            val st = engine.next(Screen(app.packageName, app.render(), isTruncated = true))
            assertTrue("relecture ${i + 1} après le retour : attente attendue, obtenu $st", st is Step.Wait)
            clock.advance((st as Step.Wait).delayMs)
        }
        val done = engine.next(Screen(app.packageName, app.render(), isTruncated = true))
        assertTrue("$done", done is Step.Done)
    }

    @Test fun `capture incomplete - une seule disparition vue - interrompue`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        untilGone(app, engine, clock, goneSeen = 1, truncated = true)
        val o = engine.windowLost()
        assertNotNull(o)
        assertEquals(OutcomeStatus.INTERRUPTED, o!!.status)
    }

    // --- 3. Préférences qui font disparaître la fenêtre, puis écran illisible : mémorisé comme d'habitude ------------

    private class NoticeApp : FakeApp("com.example.jeu") {
        var open = true
        var accepted = false
        override fun build(): SnapshotNode = if (open) {
            window(
                text("Nos partenaires et nous utilisons des cookies pour la publicité personnalisée"),
                button("Tout refuser").onClick { open = false },
                button("Paramétrer").onClick { open = false },
                button("Tout accepter").onClick { accepted = true },
            )
        } else {
            window(text("Accueil"), button("Jouer"))
        }
    }

    @Test fun `preferences qui font disparaitre la fenetre puis ecran illisible - refus direct a la fenetre suivante`() {
        val app = NoticeApp()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }.apply { completeRefusal = true }
        var gone = 0
        for (i in 0 until 50) {
            if (gone >= 1) break
            when (val step = engine.next(Screen(app.packageName, app.render()))) {
                is Step.Act -> step.ops.forEach(app::perform)
                is Step.Wait -> { clock.advance(step.delayMs); if (!app.open) gone++ }
                else -> throw AssertionError("étape inattendue : $step")
            }
        }
        assertEquals(listOf(TextNormalizer.canonical("Paramétrer")), app.clickedLabels)
        val lost = engine.windowLost()
        assertEquals(OutcomeStatus.INTERRUPTED, lost!!.status)

        app.open = true
        val r = runEngine(app, engine, clock)
        assertNotNull("la fenêtre suivante doit être traitée tout de suite", r.outcome)
        assertEquals(RefusalMethod.DIRECT, r.outcome!!.method)
        assertEquals(TextNormalizer.canonical("Tout refuser"), app.clickedLabels.last())
        assertFalse(app.accepted)
    }

    @Test fun `clic sur Parametrer NON execute par Android - appli jamais memorisee comme inutilisable`() {
        val app = NoticeApp()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }.apply { completeRefusal = true }
        val first = engine.next(Screen(app.packageName, app.render()))
        assertTrue("$first", first is Step.Act && first.description.startsWith("options"))
        // Android n'exécute pas le clic ; la fenêtre disparaît pour une autre raison.
        engine.recordExecution(ActionExecutionStats(requested = 1, executed = 0))
        app.open = false
        var gone = 0
        for (i in 0 until 20) {
            if (gone >= 1) break
            when (val step = engine.next(Screen(app.packageName, app.render()))) {
                is Step.Wait -> { clock.advance(step.delayMs); gone++ }
                else -> throw AssertionError("étape inattendue : $step")
            }
        }
        assertEquals(OutcomeStatus.INTERRUPTED, engine.windowLost()!!.status)
        // Aucune mémoire « préférences inutilisables » (gardée 30 min) : à la fenêtre suivante, après la pause d'échec
        // (10 min), les préférences sont de nouveau tentées, pas le refus direct.
        clock.advance(11 * 60_000L)
        app.open = true
        val next = engine.next(Screen(app.packageName, app.render()))
        assertTrue("options attendues, obtenu : $next", next is Step.Act && next.description.startsWith("options"))
    }

    // --- 3 bis. « Oublier les fenêtres » ne lève pas la pause d'un arrêt d'urgence ---------------------------------

    @Test fun `oublier les fenetres - la pause d'un arret d'urgence est gardee`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        val first = engine.next(Screen(app.packageName, app.render()))
        assertTrue("$first", first is Step.Act)
        assertNotNull(engine.abort("arrêt d'urgence demandé"))
        engine.forgetHandledWindows()
        assertEquals("pause d'arrêt gardée", Step.Idle, engine.next(Screen(app.packageName, app.render())))
        // Une fois la pause écoulée, la fenêtre est de nouveau traitée.
        clock.advance(11 * 60_000L)
        assertTrue(engine.next(Screen(app.packageName, app.render())) is Step.Act)
    }

    /**
     * Travail du 12/12 récupéré le 23/12 : la reprise en main (défilement fait à la main) n'est PAS un arrêt. Sa courte
     * pause ne touche que la fenêtre déjà vue, et « Oublier les fenêtres » l'efface. Régression trouvée en remettant le
     * commit d'accord avec le 15/12 : la ligne qui garde la pause d'un arrêt d'urgence avait été perdue.
     */
    @Test fun `reprise en main - courte pause, effacee par oublier les fenetres`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        assertTrue(engine.next(Screen(app.packageName, app.render())) is Step.Act)
        assertNotNull(engine.abort("défilement fait à la main : CYRAVA rend la main", withDiagnostic = true, userTakeover = true))
        assertEquals("fenêtre déjà vue laissée de côté", Step.Idle, engine.next(Screen(app.packageName, app.render())))
        engine.forgetHandledWindows()
        assertTrue("pause effacée", engine.next(Screen(app.packageName, app.render())) is Step.Act)
    }

    @Test fun `reprise en main - la fenetre vue reste de cote 10 minutes`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        assertTrue(engine.next(Screen(app.packageName, app.render())) is Step.Act)
        assertNotNull(engine.abort("défilement fait à la main : CYRAVA rend la main", userTakeover = true))
        // Relecture sécurité du 23/12 : avec 20 s seulement, CYRAVA revenait sur la même fenêtre aussitôt.
        clock.advance(rules.limits.cooldownMs + 1_000L)
        assertEquals("toujours de côté après 21 s", Step.Idle, engine.next(Screen(app.packageName, app.render())))
        clock.advance(rules.limits.failureCooldownMs)
        assertTrue("pause écoulée", engine.next(Screen(app.packageName, app.render())) is Step.Act)
    }

    @Test fun `reprise en main - une autre fenetre de la meme appli reste traitee`() {
        val app = Bandeau()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        assertTrue(engine.next(Screen(app.packageName, app.render())) is Step.Act)
        assertNotNull(engine.abort("défilement fait à la main : CYRAVA rend la main", userTakeover = true))
        clock.advance(rules.limits.cooldownMs + 1_000L)
        val other = Tree.window(
            group(
                text("Ce site utilise des traceurs"),
                text("Nous mesurons l'audience et affichons des publicités ciblées avec nos partenaires."),
                button("Accepter"),
                button("Continuer sans accepter"),
            ),
        )
        assertTrue("autre fenêtre : pas d'arrêt de toute l'appli", engine.next(Screen(app.packageName, other)) is Step.Act)
    }

    // --- 4. Notification « rien cliqué » seulement si rien n'a été fait ---------------------------------------------

    @Test fun `notification rien clique - seulement sans aucun geste ni interrupteur desactive`() {
        val reason = "aucune option de refus (seulement « tout accepter »)"
        assertEquals("accept_only", ReasonCatalog.parse(reason)?.id)
        assertTrue(ReasonCatalog.nothingDoneNoRefusal(reason, actionExecutions = 0, togglesOff = 0))
        assertFalse("un interrupteur désactivé : ce n'est pas « rien cliqué »", ReasonCatalog.nothingDoneNoRefusal(reason, 0, 1))
        assertFalse("un geste exécuté : ce n'est pas « rien cliqué »", ReasonCatalog.nothingDoneNoRefusal(reason, 2, 0))
        assertFalse(ReasonCatalog.nothingDoneNoRefusal("aucun bouton de refus reconnu", 0, 0))
        assertFalse(ReasonCatalog.nothingDoneNoRefusal(null, 0, 0))
    }

    // --- 5. Journal Android : le nom de classe fourni par l'appli n'est jamais recopié -------------------------------

    @Test fun `journal des gestes - nom de classe choisi par l'appli jamais recopie`() {
        val n = node("com.exemple.MotDePasse1234", desc = "x", clickable = true, bounds = Bounds(10, 20, 30, 40))
        val line = OpLog.describe(Op.Click(ClickTarget.Node(n), "x", isToggle = false))
        assertFalse(line, line.contains("MotDePasse", ignoreCase = true))
        assertFalse(line, line.contains("1234"))
        assertTrue(line, line.contains("autre [10,20][30,40]"))
        assertEquals("bouton", OpLog.kind("android.widget.Button"))
        assertEquals("page web", OpLog.kind("android.webkit.WebView"))
        assertEquals("interrupteur", OpLog.kind("android.widget.Switch"))
        assertEquals("interrupteur", OpLog.kind("android.widget.ToggleButton"))
        assertEquals("case", OpLog.kind("android.widget.CheckBox"))
        assertEquals("case", OpLog.kind("android.widget.CheckedTextView"))
        assertEquals("choix radio", OpLog.kind("android.widget.RadioButton"))
        assertEquals("bouton image", OpLog.kind("android.widget.ImageButton"))
        assertEquals("texte", OpLog.kind("android.widget.TextView"))
        assertEquals("texte", OpLog.kind("android.widget.EditText"))
        assertEquals("image", OpLog.kind("android.widget.ImageView"))
        assertEquals("zone", OpLog.kind("android.view.View"))
        assertEquals("zone", OpLog.kind("android.view.ViewGroup"))
        assertEquals("zone", OpLog.kind("android.widget.LinearLayout"))
        assertEquals("autre", OpLog.kind("android.widget.Spinner"))
        assertEquals("autre", OpLog.kind(""))
    }
}
