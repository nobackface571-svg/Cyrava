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

/** Relecture CodeRabbit de la PR 40 (12/12). Écrans simulés. */
class RelectureCodeRabbitPr40Test {
    private val rules = TestRules.rules
    private val analyzer = ScreenAnalyzer(rules)
    private fun canon(b: ButtonCandidate) = TextNormalizer.canonical(b.label)

    private fun radio(label: String?, checked: Boolean = false, children: List<SnapshotNode> = emptyList()) =
        node("android.widget.RadioButton", text = label, checkable = true, checked = checked, clickable = true, children = children)

    private fun screen(question: String, no: SnapshotNode, yes: SnapshotNode) = window(
        text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
        node(text = question, children = listOf(no, yes)),
        button("Enregistrer"),
    )

    // --- Point majeur : « Non » seulement sous une question qui DEMANDE une autorisation ----------------------

    @Test fun `Non sous une question ambigue ou tournee vers le refus - jamais un refus`() {
        for (q in listOf(
            "Mesure d'audience", "Cookies ?", "Refuser les cookies ?", "Voulez-vous bloquer la publicité ?",
            // Relecture sécurité : questions pièges où « Non » garderait les cookies.
            "Souhaitez-vous révoquer votre consentement ?", "Acceptez-vous de limiter l'usage de vos données ?",
            "Do you want to decline tracking? We need your consent", "Möchten Sie die Einwilligung widerrufen?",
        )) {
            val a = analyzer.analyze(screen(q, radio("Non"), radio("Oui")))
            assertTrue("« $q » : ${a.buttons.map(::canon)}",
                a.buttons(ButtonKind.RADIO_REFUSE).isEmpty() && a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" })
        }
    }

    @Test fun `Non sous une question d'autorisation - reconnu comme refus`() {
        for (q in listOf("Vous autorisez", "Acceptez-vous la publicité personnalisée ?", "Do you allow personalised ads?")) {
            val a = analyzer.analyze(screen(q, radio("Non"), radio("Oui")).let { it })
            val en = q.startsWith("Do")
            val a2 = if (en) analyzer.analyze(screen(q, radio("No"), radio("Yes"))) else a
            assertEquals("« $q » : ${a2.buttons.map(::canon)}", 1, a2.buttons(ButtonKind.RADIO_REFUSE).size)
        }
    }

    // --- Relecture CodeRabbit (PR 51) : « limited » (adjectif) n'est pas « limiter » (verbe) ----------------------

    @Test fun `limited personalised ads - une vraie demande, No est un refus`() {
        for (q in listOf("Do you allow limited personalised ads?", "Acceptez-vous la publicité limitée ?")) {
            val en = q.startsWith("Do")
            val a = analyzer.analyze(screen(q, radio(if (en) "No" else "Non"), radio(if (en) "Yes" else "Oui", checked = true)))
            assertEquals("« $q » : ${a.buttons.map(::canon)}", 1, a.buttons(ButtonKind.RADIO_REFUSE).size)
        }
    }

    @Test fun `limiter le suivi - No garderait le suivi, aucun choix`() {
        for (q in listOf(
            "Do you agree to limit tracking?", "Do you allow limiting the use of your data?",
            "Acceptez-vous la limitation du suivi ?", "Vous autorisez : limitez le partage ?",
            "Stimmen Sie zu, die Nutzung einzuschränken?",
        )) {
            val en = q.startsWith("Do")
            val a = analyzer.analyze(screen(q, radio(if (en) "No" else "Non"), radio(if (en) "Yes" else "Oui")))
            assertTrue("« $q » : ${a.buttons.map(::canon)}",
                a.buttons(ButtonKind.RADIO_REFUSE).isEmpty() && a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" || canon(it) == "no" })
        }
    }

    @Test fun `limite, limitent, limitiez, limitions - Non garderait le suivi, aucun choix`() {
        for (q in listOf(
            "Acceptez-vous que le site limite le suivi publicitaire ?", "Acceptez-vous que nos partenaires limitent le suivi ?",
            "Accepteriez-vous que vous limitiez le suivi ?", "Accepteriez-vous que nous limitions le suivi ?",
        )) {
            val a = analyzer.analyze(screen(q, radio("Non"), radio("Oui", checked = true)))
            assertTrue("« $q » : ${a.buttons.map(::canon)}",
                a.buttons(ButtonKind.RADIO_REFUSE).isEmpty() && a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" })
        }
    }

    @Test fun `reduire et restreindre conjugues - Non garderait le suivi, aucun choix`() {
        val verbs = listOf(
            "réduise", "réduisent", "réduisions", "réduisiez", "réduit", "réduira", "réduirait",
            "restreigne", "restreignent", "restreignions", "restreigniez", "restreint", "restreindra", "restreindrait",
        )
        val questions = verbs.map { "Acceptez-vous que le site $it le suivi publicitaire ?" } + listOf(
            "Acceptez-vous de réduire le suivi ?", "Acceptez-vous de restreindre le suivi ?",
            "Acceptez-vous la réduction du suivi ?", "Vous autorisez : réduisez le suivi", "Vous autorisez : restreignez le suivi",
            "Acceptez-vous que le site réduise le suivi sans limite ?",
            // Rapport du 27/12 : la même question dans une autre langue de l'appli.
            "Do you agree to reduce tracking?", "Do you allow reducing the use of your data?",
            "Stimmen Sie zu, die Nutzung zu reduzieren?", "¿Acepta reducir el seguimiento?",
        )
        for (q in questions) {
            val en = q.startsWith("Do") || q.startsWith("¿")
            val a = analyzer.analyze(screen(q, radio(if (en) "No" else "Non"), radio(if (en) "Yes" else "Oui", checked = true)))
            assertTrue("« $q » : ${a.buttons.map(::canon)}",
                a.buttons(ButtonKind.RADIO_REFUSE).isEmpty() && a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" || canon(it) == "no" })
        }
    }

    @Test fun `sans limite et publicite reduite - de vraies demandes, Non est un refus`() {
        for (q in listOf(
            "Acceptez-vous le suivi publicitaire sans limite ?", "Acceptez-vous le partage de vos données sans limites ?",
            "Acceptez-vous la publicité réduite ?", "Do you allow reduced personalised ads?",
        )) {
            val en = q.startsWith("Do")
            val a = analyzer.analyze(screen(q, radio(if (en) "No" else "Non"), radio(if (en) "Yes" else "Oui", checked = true)))
            assertEquals("« $q » : ${a.buttons.map(::canon)}", 1, a.buttons(ButtonKind.RADIO_REFUSE).size)
        }
        // Une autre tournure négative reste une question ambiguë, même avec « sans limite ».
        for (q in listOf("Acceptez-vous de naviguer sans suivi, sans limite ?", "Acceptez-vous de ne pas être suivi, sans limite ?")) {
            assertTrue("« $q »", analyzer.analyze(screen(q, radio("Non"), radio("Oui", checked = true))).buttons(ButtonKind.RADIO_REFUSE).isEmpty())
        }
    }

    // --- « Non » / « Oui » posés dans un enfant du radio --------------------------------------------------------

    @Test fun `etiquette Non dans un enfant du radio - toujours reconnue`() {
        val a = analyzer.analyze(screen("Vous autorisez", radio(null, children = listOf(text("Non"))), radio(null, children = listOf(text("Oui")))))
        val refusal = a.buttons(ButtonKind.RADIO_REFUSE)
        assertEquals("${a.buttons.map(::canon)}", 1, refusal.size)
        // Jamais le « Oui ».
        assertTrue(refusal.none { canon(it) == "oui" })
    }

    // --- Consigne coupée en deux éléments -------------------------------------------------------------------------

    @Test fun `consigne de refus coupee en deux elements - motif honnete`() {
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

    // --- Didomi : préférences fermées mais restées dans l'arbre ------------------------------------------------

    @Test fun `preferences Didomi invisibles - le premier ecran reste lu`() {
        val root = window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
            node(viewId = "didomi-host", children = listOf(
                node(viewId = "didomi-consent-popup", visible = false, children = listOf(
                    node("android.widget.Button", text = "Enregistrer", viewId = "btn-toggle-save", clickable = true, visible = false),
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
        assertTrue("le premier écran doit rester lu : ${a.buttons.map(::canon)}", a.buttons(ButtonKind.OPTIONS).isNotEmpty())
        assertFalse(a.buttons.any { canon(it).startsWith("accepter") && it.target != null && it.kind != ButtonKind.ACCEPT })
    }

    @Test fun `preferences Didomi ouvertes au milieu d'une longue liste - le premier ecran reste ignore`() {
        val root = window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
            node(viewId = "didomi-host", children = listOf(
                node(viewId = "didomi-consent-popup", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
                    // Titre et bouton hors de l'écran (non visibles, mais de taille non nulle).
                    node(viewId = "didomi-popup-preferences-title", text = "Paramétrez vos consentements", visible = false),
                    text("Vous pouvez contrôler le dépôt de traceurs et l'utilisation de vos données personnelles par nos partenaires."),
                    Tree.switch("Partenaire 12 : publicité personnalisée", true),
                    node("android.widget.Button", text = "Enregistrer", viewId = "btn-toggle-save", clickable = true, visible = false),
                )),
                node(viewId = "didomi-popup", children = listOf(
                    node("android.widget.Button", text = "Paramétrer: Configurer vos consentements",
                        viewId = "didomi-notice-learn-more-button", clickable = true),
                )),
            )),
        )))
        val a = analyzer.analyze(root, webContentOnly = true)
        assertTrue("« Paramétrer » du premier écran ne doit plus être vu : ${a.buttons.map(::canon)}", a.buttons(ButtonKind.OPTIONS).isEmpty())
    }

    @Test fun `nouveaux motifs traduits par le catalogue`() {
        assertEquals("page_wide_scrolls", ReasonCatalog.parse("page entière défilée 10 fois sans fenêtre de cookies à part : arrêt")?.id)
        assertEquals("blind_scrolls", ReasonCatalog.parse("20 défilements sans aucun choix trouvé : arrêt")?.id)
        assertEquals("user_takeover", ReasonCatalog.parse("défilement fait à la main : CYRAVA rend la main")?.id)
        assertEquals("user_pause", ReasonCatalog.parse("mise en pause par l'utilisateur")?.id)
    }

    @Test fun `reprise en main dans Chrome - les autres sites restent traites`() {
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }.apply { completeRefusal = true }
        val site = { title: String, refuse: String -> window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
            text(title),
            node(viewId = "didomi-popup", bounds = Bounds(40, 1500, 1040, 2250), children = listOf(
                text("$title : nos partenaires utilisent des cookies et traceurs pour accéder à vos données personnelles."),
                button(refuse), button("Accepter"),
            )),
        ))) }
        val first = engine.next(Screen("com.android.chrome", site("Site un", "Refuser")))
        assertTrue("une session doit démarrer : $first", first is Step.Act || first is Step.Wait)
        assertNotNull(engine.abort("défilement fait à la main : CYRAVA rend la main", withDiagnostic = true, userTakeover = true))
        clock.advance(1_000)
        val other = engine.next(Screen("com.android.chrome", site("Un tout autre site", "Continuer sans accepter")))
        assertTrue("un autre site doit rester traité : $other", other is Step.Act || other is Step.Wait)
    }
}
