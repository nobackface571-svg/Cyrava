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
 * Relecture CodeRabbit de la PR 40 (13/12/2026). Écrans inventés, écrits à la main : aucune donnée d'un diagnostic
 * ou de l'historique n'est reprise.
 */
class Relecture40Test {
    private val rules = TestRules.rules
    private val analyzer = ScreenAnalyzer(rules)

    private fun canon(b: ButtonCandidate) = TextNormalizer.canonical(b.label)

    private fun radio(label: String?, checked: Boolean, visible: Boolean = true, children: List<SnapshotNode> = emptyList()) =
        node("android.widget.RadioButton", text = label, checkable = true, checked = checked, clickable = true,
            visible = visible, children = children)

    private fun yesNoRadios(question: String) = window(
        text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
        node(text = question, children = listOf(radio("Non", false), radio("Oui", false))),
        button("Enregistrer"),
    )

    // --- 1. Paire radio « Non | Oui » : la question doit demander une autorisation ----------------------------

    @Test fun `radio - Decline cookies No Yes - No n'est jamais un refus`() {
        val a = analyzer.analyze(yesNoRadios("Decline cookies?"))
        assertTrue("« No » d'une question de refus : ${a.buttons.map(::canon)}",
            a.buttons(ButtonKind.RADIO_REFUSE).isEmpty() && a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" })
    }

    @Test fun `radio - question sans demande d'autorisation - rien`() {
        val a = analyzer.analyze(yesNoRadios("Mesure d'audience"))
        assertTrue(a.buttons(ButtonKind.RADIO_REFUSE).isEmpty())
    }

    @Test fun `radio - question qui demande une autorisation - Non retenu`() {
        for (q in listOf("Vous autorisez", "Acceptez-vous la mesure d'audience ?", "Do you allow analytics cookies?")) {
            val a = analyzer.analyze(yesNoRadios(q))
            assertEquals(q, "non", a.buttons(ButtonKind.RADIO_REFUSE).singleOrNull()?.let(::canon))
        }
    }

    // --- 2. Radios dont le « Non » / « Oui » est porté par un enfant -------------------------------------------

    @Test fun `radio - libelle porte par un enfant - Non reconnu, la cible est le radio`() {
        val root = window(
            text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
            node(text = "Vous autorisez", children = listOf(
                radio(null, false, children = listOf(text("Non"))),
                radio(null, false, children = listOf(text("Oui"))),
            )),
            button("Enregistrer"),
        )
        val a = analyzer.analyze(root)
        val no = a.buttons(ButtonKind.RADIO_REFUSE).single()
        assertTrue("le refus doit viser le radio : ${no.labelNode.className}", no.labelNode.className.endsWith("RadioButton"))
        assertTrue("le texte « Non » n'est pas un bouton « Non » à part", a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" })
    }

    // --- 3. Lignes de boutons « Non | Oui » : même règle que les radios ----------------------------------------

    private fun buttonRow(q: String, y: Int) = node(bounds = Bounds(0, y, 1080, y + 90), children = listOf(
        node("android.widget.TextView", text = q, bounds = Bounds(0, y, 600, y + 90)),
        node("android.widget.Button", text = "Non", clickable = true, bounds = Bounds(620, y, 820, y + 90)),
        node("android.widget.Button", text = "Oui", clickable = true, bounds = Bounds(840, y, 1060, y + 90)),
    ))

    private fun rowsScreen(vararg rows: SnapshotNode) = window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(
        node(bounds = Bounds(0, 0, 1080, 2000), children = listOf(
            node("android.widget.TextView", text = "Gestion des cookies et de vos données personnelles", bounds = Bounds(0, 100, 1080, 200)),
            *rows,
            node("android.widget.Button", text = "Enregistrer", clickable = true, bounds = Bounds(0, 1700, 1080, 1800)),
        )),
    )))

    @Test fun `boutons - question de refus ou inversee - aucune paire Non Oui`() {
        val a = analyzer.analyze(
            rowsScreen(buttonRow("Decline cookies?", 300), buttonRow("Ne pas vendre mes données", 420)),
            webContentOnly = true,
        )
        assertTrue(a.buttons.map(::canon).toString(), a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" })
    }

    private fun splitQuestionRadios(vararg parts: String) = window(
        text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
        node(children = parts.map { text(it) } + listOf(radio("No", false), radio("Yes", false))),
        button("Enregistrer"),
    )

    @Test fun `radio - question coupee contenant no - No n'est jamais un refus`() {
        val a = analyzer.analyze(splitQuestionRadios("Do you agree to", "no", "tracking?"))
        assertTrue("« no » de la question est une négation : ${a.buttons.map(::canon)}", a.buttons(ButtonKind.RADIO_REFUSE).isEmpty())
    }

    @Test fun `radio - question coupee affirmative - No retenu`() {
        val a = analyzer.analyze(splitQuestionRadios("Do you agree to", "tracking?"))
        assertEquals("no", a.buttons(ButtonKind.RADIO_REFUSE).singleOrNull()?.let(::canon))
    }

    @Test fun `radio - Autorisez-vous l'arret du suivi - aucun refus`() {
        val a = analyzer.analyze(yesNoRadios("Autorisez-vous l'arrêt du suivi ?"))
        assertTrue(a.buttons(ButtonKind.RADIO_REFUSE).isEmpty())
    }

    @Test fun `boutons - Non Oui dans leur propre bloc, nom de la finalite a cote - Non reconnu`() {
        val y = 300
        val row = node(bounds = Bounds(0, y, 1080, y + 90), children = listOf(
            node("android.widget.TextView", text = "Mesure d'audience", bounds = Bounds(0, y, 600, y + 90)),
            node(bounds = Bounds(620, y, 1060, y + 90), children = listOf(
                node("android.widget.Button", text = "Non", clickable = true, bounds = Bounds(620, y, 820, y + 90)),
                node("android.widget.Button", text = "Oui", clickable = true, bounds = Bounds(840, y, 1060, y + 90)),
            )),
        ))
        val a = analyzer.analyze(rowsScreen(row), webContentOnly = true)
        assertTrue(a.buttons.map(::canon).toString(), a.buttons(ButtonKind.REFUSE).any { canon(it) == "non" && it.target != null })
        assertTrue(a.buttons(ButtonKind.ACCEPT).filter { canon(it) == "oui" }.all { it.target == null })
    }

    @Test fun `boutons - lien En savoir plus dans la ligne - Non toujours reconnu`() {
        val y = 300
        val row = node(bounds = Bounds(0, y, 1080, y + 90), children = listOf(
            node("android.widget.TextView", text = "Mesure d'audience", bounds = Bounds(0, y, 400, y + 90)),
            node("android.widget.TextView", text = "En savoir plus", bounds = Bounds(400, y, 600, y + 90)),
            node("android.widget.Button", text = "Non", clickable = true, bounds = Bounds(620, y, 820, y + 90)),
            node("android.widget.Button", text = "Oui", clickable = true, bounds = Bounds(840, y, 1060, y + 90)),
        ))
        val a = analyzer.analyze(rowsScreen(row), webContentOnly = true)
        assertTrue(a.buttons.map(::canon).toString(), a.buttons(ButtonKind.REFUSE).any { canon(it) == "non" && it.target != null })
    }

    @Test fun `boutons - nom de finalite - Non toujours reconnu`() {
        val a = analyzer.analyze(rowsScreen(buttonRow("Mesure d'audience", 300)), webContentOnly = true)
        assertTrue(a.buttons.map(::canon).toString(), a.buttons(ButtonKind.REFUSE).any { canon(it) == "non" && it.target != null })
    }

    // --- 4. Didomi : préférences fermées (invisibles) - le premier écran reste utilisable -----------------------

    @Test fun `Didomi - preferences invisibles - le premier ecran n'est pas ignore`() {
        val root = window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
            node(viewId = "didomi-host", children = listOf(
                node(viewId = "didomi-consent-popup", visible = false, children = listOf(
                    node(viewId = "didomi-popup-preferences-title", text = "Paramétrez vos consentements", visible = false),
                    node("android.widget.Button", text = "Enregistrer vos préférences et fermer", viewId = "btn-toggle-save",
                        clickable = true, visible = false),
                )),
                node(viewId = "didomi-popup", children = listOf(
                    text("Nos partenaires utilisent des traceurs pour stocker et accéder à vos données personnelles."),
                    node("android.widget.Button", text = "Paramétrer: Configurer vos consentements",
                        viewId = "didomi-notice-learn-more-button", clickable = true),
                    node("android.widget.Button", text = "Accepter: Accepter notre traitement des données et fermer",
                        viewId = "didomi-notice-agree-button", clickable = true),
                )),
            )),
        )))
        val a = analyzer.analyze(root, webContentOnly = true)
        assertTrue("« Paramétrer » du premier écran doit rester visible : ${a.buttons.map(::canon)}", a.buttons(ButtonKind.OPTIONS).isNotEmpty())
    }

    @Test fun `Didomi - preferences defilees, titre et boutons hors ecran - le premier ecran reste ignore`() {
        val root = window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
            node(viewId = "didomi-host", children = listOf(
                node(viewId = "didomi-consent-popup", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
                    node(viewId = "didomi-popup-preferences-title", text = "Paramétrez vos consentements", visible = false),
                    text("Vous pouvez contrôler le dépôt de traceurs et l'utilisation de vos données personnelles par nos partenaires."),
                    node("android.widget.Button", text = "Enregistrer vos préférences et fermer", viewId = "btn-toggle-save",
                        clickable = true, visible = false),
                )),
                node(viewId = "didomi-popup", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
                    button("Continuer sans accepter"),
                    text("Nos partenaires utilisent des traceurs pour stocker et accéder à vos données personnelles."),
                    node("android.widget.Button", text = "Paramétrer: Configurer vos consentements",
                        viewId = "didomi-notice-learn-more-button", clickable = true),
                )),
            )),
        )))
        val a = analyzer.analyze(root, webContentOnly = true)
        val labels = a.buttons.map(::canon)
        assertTrue("« Paramétrer » du premier écran ne doit pas être vu : $labels", a.buttons(ButtonKind.OPTIONS).isEmpty())
        assertTrue(labels.none { it.startsWith("continuer sans accepter") })
    }

    // --- 5. Consigne « désactivez cette option pour refuser » coupée en deux textes ----------------------------

    @Test fun `consigne coupee en deux textes - motif honnete, aucun clic`() {
        val app = object : FakeApp("com.example.jeu") {
            override fun build(): SnapshotNode = window(
                text("Conditions d'utilisation et politique de confidentialité"),
                node("android.widget.TextView", text = "", clickable = true),
                text("Publicités personnalisées (facultatif) *Désactivez cette option"),
                text("pour refuser le partage de vos données"),
                node(desc = "D'accord", clickable = true),
                node(desc = "Accepter tout", clickable = true),
            )
        }
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertNotNull(r.outcome)
        assertEquals(OPT_OUT_BY_HAND, r.outcome!!.reason)
        assertTrue("aucun clic : ${app.clickedLabels}", app.clickedLabels.isEmpty())
    }

    // --- 6. Radio de refus hors de l'écran : jamais « Enregistrer » sans action de CYRAVA ----------------------

    @Test fun `radios de refus coches mais invisibles - Enregistrer jamais clique`() {
        val app = object : FakeApp("com.android.chrome") {
            var opened = false
            var saved = false
            fun pair(purpose: String) = node("android.widget.RadioGroup", children = listOf(
                node("android.widget.RadioButton", desc = "Refuser $purpose", checkable = true, checked = true, clickable = true, visible = false),
                node("android.widget.RadioButton", desc = "Accepter $purpose", checkable = true, checked = false, clickable = true, visible = false),
            ))
            override fun build(): SnapshotNode = when {
                saved -> window(node("android.webkit.WebView", children = listOf(text("Article"))))
                opened -> window(node("android.webkit.WebView", children = listOf(node(viewId = "didomi-popup", children = listOf(
                    text("Vos préférences : cookies, partenaires et intérêt légitime"),
                    pair("Mesurer la performance des publicités"),
                    pair("Comprendre les publics"),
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
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertFalse("« Enregistrer » cliqué sur la foi de radios hors de l'écran : ${r.acts.map { it.description }}", app.saved)
        assertFalse(r.outcome?.success == true)
        assertTrue(app.clickedLabels.none { it.startsWith("accepter") || it.startsWith("tout accepter") })
    }

    // --- 7. Refus ou validation non exécuté par Android : jamais compté ------------------------------------------

    private inner class Banner : FakeApp("com.example.jeu") {
        var gone = false
        override fun build(): SnapshotNode = if (gone) {
            window(text("Jouer"))
        } else {
            window(
                text("Nous utilisons des cookies pour traiter vos données personnelles."),
                button("Tout refuser"),
                button("Tout accepter"),
            )
        }
    }

    private fun runWithFirstClosingClick(executed: Int, truncated: Boolean = false): Outcome {
        val app = Banner()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        var outcome: Outcome? = null
        var firstClickHandled = false
        repeat(300) {
            if (outcome != null) return@repeat
            when (val step = engine.next(Screen(app.packageName, app.render(), isTruncated = truncated))) {
                Step.Idle -> error("inactif avant la fin")
                is Step.Wait -> clock.advance(step.delayMs)
                is Step.Act -> {
                    if (!firstClickHandled) {
                        firstClickHandled = true
                        assertTrue(step.description, step.description.startsWith("refus") || step.description.startsWith("global"))
                        assertTrue(step.description, step.ops.single() is Op.Click)
                        // Android n'exécute pas le clic (executed = 0) ou l'exécute (executed = 1) ; la fenêtre
                        // disparaît ensuite dans les deux cas.
                        engine.recordExecution(ActionExecutionStats(requested = 1, executed = executed, blocked = 1 - executed))
                        app.gone = true
                    } else {
                        error("aucune autre action attendue : ${step.description}")
                    }
                    clock.advance(250)
                }
                is Step.Done -> outcome = step.outcome
            }
        }
        assertTrue("le refus doit avoir été demandé", firstClickHandled)
        return outcome!!
    }

    @Test fun `refus non execute par Android puis fenetre disparue - jamais un succes`() {
        val o = runWithFirstClosingClick(executed = 0)
        assertFalse("${o.status} ${o.reason}", o.success)
    }

    @Test fun `capture tronquee - refus non execute par Android puis fenetre disparue - jamais un succes`() {
        val o = runWithFirstClosingClick(executed = 0, truncated = true)
        assertFalse("${o.status} ${o.reason}", o.success)
    }

    @Test fun `capture tronquee - refus execute par Android puis fenetre disparue - succes non verifie comme avant`() {
        val o = runWithFirstClosingClick(executed = 1, truncated = true)
        assertTrue("${o.status} ${o.reason}", o.success)
        assertFalse(o.status.isVerified)
    }

    @Test fun `refus execute par Android puis fenetre disparue - succes comme avant`() {
        val o = runWithFirstClosingClick(executed = 1)
        assertTrue("${o.status} ${o.reason}", o.success)
    }

    /**
     * Relecture CodeRabbit (PR 41) : « Tout refuser » demandé mais NON exécuté par Android, puis la boîte disparaît et
     * laisse une page de navigateur qui parle de cookies (interrupteur, « Enregistrer »). Aucune lecture suivante ne
     * doit agir sur cette page, et le résultat n'est jamais un succès.
     */
    @Test fun `fermeture non executee - la page derriere n'est jamais touchee aux lectures suivantes`() {
        val app = object : FakeApp("com.android.chrome") {
            var gone = false
            var pageTouched = false
            override fun build(): SnapshotNode = window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(
                if (!gone) {
                    node("android.app.Dialog", bounds = Bounds(40, 1500, 1040, 2200), children = listOf(
                        text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
                        button("Tout refuser"),
                        button("Tout accepter"),
                    ))
                } else {
                    node(bounds = Bounds(0, 0, 1080, 2300), children = listOf(
                        text("Article : comment les sites utilisent les cookies et vos données personnelles avec leurs partenaires."),
                        Tree.switch("Notifications", true).onClick { pageTouched = true },
                        button("Enregistrer").onClick { pageTouched = true },
                        button("Options").onClick { pageTouched = true },
                    ))
                },
            )))
        }
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        var outcome: Outcome? = null
        var acts = 0
        repeat(300) {
            if (outcome != null) return@repeat
            when (val step = engine.next(Screen(app.packageName, app.render()))) {
                Step.Idle -> clock.advance(250)
                is Step.Wait -> clock.advance(step.delayMs)
                is Step.Act -> {
                    acts++
                    if (acts == 1) {
                        assertTrue(step.description, step.description.startsWith("refus") || step.description.startsWith("global"))
                        // Android n'exécute pas le refus ; la boîte disparaît pour une autre raison.
                        engine.recordExecution(ActionExecutionStats(requested = 1, executed = 0, blocked = 1))
                        app.gone = true
                    } else {
                        step.ops.forEach(app::perform)
                        engine.recordExecution(ActionExecutionStats(requested = step.ops.size, executed = step.ops.size))
                    }
                    clock.advance(250)
                }
                is Step.Done -> outcome = step.outcome
            }
        }
        assertEquals("une seule action (le refus non exécuté)", 1, acts)
        assertFalse("la page derrière a été touchée", app.pageTouched)
        assertFalse(outcome?.success == true)
    }

    /** Lignes « Non | Oui » dont aucun « Non » n'est jamais exécuté par Android ; l'écran change quand même. */
    @Test fun `Non jamais execute par Android - Enregistrer jamais touche`() {
        val app = object : FakeApp("com.opera.browser") {
            var prefs = false
            var saved = false
            var tick = 0
            override fun build(): SnapshotNode = window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(
                when {
                    saved -> text("france.tv")
                    !prefs -> node(children = listOf(
                        text("Nous et nos partenaires utilisons des cookies pour traiter vos données personnelles."),
                        button("Tout accepter"),
                        button("Paramétrer").onClick { prefs = true },
                    ))
                    else -> node(bounds = Bounds(0, 0, 1080, 2000), children = listOf(
                        node("android.widget.TextView", text = "Gestion des cookies et de vos données personnelles", bounds = Bounds(0, 100, 1080, 200)),
                        buttonRow("Mesure d'audience", 300),
                        node("android.widget.TextView", text = "Mise à jour $tick", bounds = Bounds(0, 1500, 1080, 1590)),
                        node("android.widget.Button", text = "Enregistrer", clickable = true, bounds = Bounds(0, 1700, 1080, 1800))
                            .onClick { saved = true },
                    ))
                },
            )))
        }
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }
        var outcome: Outcome? = null
        var noRefused = 0
        repeat(500) {
            if (outcome != null) return@repeat
            when (val step = engine.next(Screen(app.packageName, app.render()))) {
                Step.Idle -> clock.advance(250)
                is Step.Wait -> clock.advance(step.delayMs)
                is Step.Act -> {
                    val noClick = step.ops.any { it is Op.Click && TextNormalizer.canonical(it.label) == "non" }
                    if (noClick) {
                        // Android refuse le clic ; la page change pour une autre raison.
                        noRefused++
                        engine.recordExecution(ActionExecutionStats(requested = 1, executed = 0, blocked = 1))
                        app.tick++
                    } else {
                        step.ops.forEach(app::perform)
                        engine.recordExecution(ActionExecutionStats(requested = step.ops.size, executed = step.ops.size))
                    }
                    clock.advance(250)
                }
                is Step.Done -> outcome = step.outcome
            }
        }
        assertTrue("un « Non » doit avoir été demandé", noRefused > 0)
        assertFalse("« Enregistrer » touché sans aucun refus exécuté", app.saved)
        assertTrue(app.clickedLabels.none { it == "oui" || it.startsWith("tout accepter") })
    }
}
