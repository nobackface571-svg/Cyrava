package fr.cyrava.core

import fr.cyrava.core.Tree.button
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
 * Historique et diagnostics du 12/12/2026 (Chrome, Firefox, jeux) rejoués sous forme simplifiée : aucune donnée
 * des fichiers d'origine n'est reprise, seulement la forme des fenêtres.
 */
class Essais12DecTest {
    private val rules = TestRules.rules
    private val analyzer = ScreenAnalyzer(rules)
    private val guard = SafetyGuard(rules)

    private fun canon(b: ButtonCandidate) = TextNormalizer.canonical(b.label)

    // --- Commanders Act (TrustCommander) : « Refuser les Cookies non nécessaires » et « Mes choix » ---------

    private fun trustCommander(): SnapshotNode = window(
        text("Nous, nos affiliées et nos partenaires souhaitons utiliser des cookies et accéder à vos données."),
        text("Vous pouvez accepter ou refuser ce qui précède. Cookies nécessaires toujours actifs."),
        button("Refuser les Cookies non nécessaires"),
        button("Mes choix"),
        button("Accepter tous les Cookies"),
    )

    @Test fun `TrustCommander - le refus et Mes choix sont reconnus, l'acceptation jamais cliquable`() {
        val a = analyzer.analyze(trustCommander())
        val refuse = a.buttons(ButtonKind.REFUSE).single { canon(it) == "refuser les cookies non necessaires" }
        assertNotNull("le refus doit être cliquable", refuse.target)
        val options = a.buttons(ButtonKind.OPTIONS).single { canon(it) == "mes choix" }
        assertNotNull(options.target)
        assertTrue(a.buttons(ButtonKind.ACCEPT).all { it.target == null })
    }

    @Test fun `TrustCommander - plus jamais « aucune option de refus », jamais d'acceptation`() {
        val app = object : FakeApp("com.android.chrome") {
            var closed = false
            override fun build(): SnapshotNode = if (closed) {
                window(text("Recette"))
            } else {
                window(
                    text("Nous, nos affiliées et nos partenaires souhaitons utiliser des cookies et accéder à vos données."),
                    text("Vous pouvez accepter ou refuser ce qui précède. Cookies nécessaires toujours actifs."),
                    button("Refuser les Cookies non nécessaires").onClick { closed = true },
                    button("Mes choix"),
                    button("Accepter tous les Cookies"),
                )
            }
        }
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertNotNull(r.outcome)
        assertTrue("refus attendu : ${r.outcome!!.status} ${r.outcome.reason}", r.outcome.success)
        assertTrue(app.clickedLabels.none { it.startsWith("accepter") })
    }

    @Test fun `les formules ajoutees ne debordent pas - Accepter ou Enregistrer mes choix ne sont pas des options`() {
        val a = analyzer.analyze(window(
            text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
            button("Enregistrer mes choix"),
            button("Accepter mes choix"),
            button("Refuser tout"),
        ))
        assertTrue(a.buttons(ButtonKind.OPTIONS).none { canon(it).endsWith("mes choix") })
        // « Accepter les cookies non nécessaires » n'est jamais un refus.
        assertNull(analyzer.match("accepter les cookies non necessaires", rules.refuse))
        assertTrue(guard.checkNode(button("Refuser les Cookies non nécessaires")).isAllowed)
    }

    // --- Didomi : premier écran resté dans l'arbre derrière les préférences (France TV, Firefox) --------------

    private fun radio(label: String, checked: Boolean) =
        node("android.widget.RadioButton", text = label, checkable = true, checked = checked, clickable = true)

    /** Préférences Didomi : « Vous autorisez : Non | Oui », « Refuser tout », « Enregistrer » grisé tant que rien n'est choisi. */
    private inner class FranceTv : FakeApp("org.mozilla.firefox") {
        var no = false
        var saved = false
        var disagreed = false
        var noticeTouched = false
        override fun build(): SnapshotNode {
            if (saved || disagreed) return window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(text("Article"))))
            val prefs = node(viewId = "didomi-consent-popup", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
                node("android.app.Dialog", text = "Gestion du consentement", bounds = Bounds(40, 250, 1040, 2250), children = listOf(
                    node(viewId = "didomi-popup-preferences-title", text = "Paramétrez vos consentements"),
                    text("Vous pouvez contrôler le dépôt de traceurs et l'utilisation de vos données personnelles par nos partenaires."),
                    node(text = "Vous autorisez", children = listOf(
                        radio("Non", no).onClick { no = true },
                        radio("Oui", false),
                    )),
                    node("android.widget.Button", text = "Refuser tout nos traitements de données et fermer", viewId = "btn-toggle-disagree",
                        clickable = true).onClick { disagreed = true },
                    node("android.widget.Button", text = "Accepter Tout", viewId = "btn-toggle-agree", clickable = true),
                    node("android.widget.Button", text = "Enregistrer vos préférences et fermer", viewId = "btn-toggle-save",
                        clickable = true, enabled = no).onClick { if (no) saved = true },
                )),
            ))
            val notice = node(viewId = "didomi-popup", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
                node("android.app.Dialog", text = "Gestion du consentement", bounds = Bounds(40, 400, 1040, 2200), children = listOf(
                    button("Continuer sans accepter").onClick { noticeTouched = true },
                    text("Nos partenaires utilisent des traceurs pour stocker et accéder à vos données personnelles."),
                    node("android.widget.Button", text = "Accepter: Accepter notre traitement des données et fermer",
                        viewId = "didomi-notice-agree-button", clickable = true),
                    node("android.widget.Button", text = "Paramétrer: Configurer vos consentements",
                        viewId = "didomi-notice-learn-more-button", clickable = true).onClick { noticeTouched = true },
                )),
            ))
            return window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
                node(viewId = "didomi-host", children = listOf(prefs, notice)),
            )))
        }
    }

    @Test fun `Didomi - premier ecran reste derriere les preferences - ignore, preferences analysees`() {
        val root = FranceTv().render()
        val a = analyzer.analyze(root, webContentOnly = true)
        val labels = a.buttons.map(::canon)
        assertTrue("« Paramétrer » du premier écran ne doit plus être vu : $labels", a.buttons(ButtonKind.OPTIONS).isEmpty())
        assertTrue(labels.none { it.startsWith("continuer sans accepter") })
        val master = a.buttons(ButtonKind.RADIO_REFUSE).single()
        assertEquals("non", canon(master))
        assertNotNull(master.target)
        assertTrue("la case « Non » est un choix, pas un bouton « Non » qui ferme",
            a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" })
    }

    @Test fun `Didomi - France TV - Non choisi puis Enregistrer, jamais Refuser tout ni le premier ecran`() {
        val app = FranceTv()
        val clock = FakeClock()
        val engine = RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }
        val r = runEngine(app, engine, clock)
        assertNotNull(r.outcome)
        assertFalse("premier écran touché : ${r.acts.map { it.description }}", app.noticeTouched)
        assertFalse("« Refuser tout » de Didomi utilisé", app.disagreed)
        assertTrue("« Non » puis « Enregistrer » attendus : ${r.acts.map { it.description }} / ${r.outcome!!.reason}", app.no && app.saved)
        assertTrue(app.clickedLabels.none { it.startsWith("accepter") || it == "oui" })
    }

    @Test fun `Didomi - premier ecran seul - toujours analyse normalement`() {
        val root = window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(
            node(viewId = "didomi-popup", children = listOf(
                text("Nos partenaires utilisent des traceurs pour stocker et accéder à vos données personnelles."),
                node("android.widget.Button", text = "Paramétrer: Configurer vos consentements",
                    viewId = "didomi-notice-learn-more-button", clickable = true),
                node("android.widget.Button", text = "Accepter: Accepter notre traitement des données et fermer",
                    viewId = "didomi-notice-agree-button", clickable = true),
            )),
        )))
        val a = analyzer.analyze(root, webContentOnly = true)
        assertTrue(a.buttons(ButtonKind.OPTIONS).isNotEmpty())
    }

    @Test fun `paire radio Non - Oui sous une question de refus - jamais un refus`() {
        val root = window(
            text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
            node(text = "Refuser la mesure d'audience ?", children = listOf(radio("Non", false), radio("Oui", false))),
            node(text = "", children = listOf(radio("Non", false), radio("Oui", false))),
            button("Enregistrer"),
        )
        val a = analyzer.analyze(root)
        assertTrue("« Non » d'une question de refus ou sans question : ${a.buttons.map(::canon)}",
            a.buttons(ButtonKind.RADIO_REFUSE).isEmpty() && a.buttons(ButtonKind.REFUSE).none { canon(it) == "non" })
    }

    // --- Consentmanager : le titre « Gérer les paramètres » n'est pas un bouton ------------------------------

    @Test fun `titre de fenetre - jamais touche aux coordonnees`() {
        val root = window(
            node("android.widget.TextView", text = "Gérer les paramètres", viewId = "cmpboxheadline1"),
            text("Nous et nos partenaires (fournisseurs) pouvons accéder à vos données, y compris par intérêt légitime."),
            button("Refuser tout"),
            button("Enregistrer et fermer"),
            button("Tout accepter"),
        )
        val a = analyzer.analyze(root)
        a.buttons(ButtonKind.OPTIONS).forEach { assertNull("titre pris pour un bouton : ${it.label}", it.target) }
        assertNotNull(a.buttons(ButtonKind.REFUSE).first { canon(it) == "refuser tout" }.target)
    }

    // --- Jeu Z Route : « Désactivez cette option pour refuser » --------------------------------------------

    @Test fun `option a desactiver sans etat lisible - motif honnete, aucun clic`() {
        val app = object : FakeApp("com.example.jeu") {
            override fun build(): SnapshotNode = window(
                text("Conditions d'utilisation et politique de confidentialité"),
                node("android.widget.TextView", text = "", clickable = true),
                text("Publicités personnalisées (facultatif) *Désactivez cette option pour refuser le partage de vos données"),
                node(desc = "D'accord", clickable = true),
                node(desc = "Accepter tout", clickable = true),
            )
        }
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }, clock)
        assertNotNull(r.outcome)
        assertEquals(OPT_OUT_BY_HAND, r.outcome!!.reason)
        assertFalse(r.outcome.success)
        assertTrue("aucun clic : ${app.clickedLabels}", app.clickedLabels.isEmpty())
    }

    // --- Motifs : jamais « 0 interrupteur(s)… » ------------------------------------------------------------

    @Test fun `nouveaux motifs reconnus par le catalogue`() {
        assertEquals("partial_unspecified", ReasonCatalog.parse(PARTIAL_UNSPECIFIED)?.id)
        assertEquals("opt_out_by_hand", ReasonCatalog.parse(OPT_OUT_BY_HAND)?.id)
    }
}
