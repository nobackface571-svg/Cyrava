package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.switch
import fr.cyrava.core.Tree.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Check-up du 07/12 : CYRAVA prenait trop souvent « Tout refuser » au lieu de décocher aussi l'intérêt légitime.
 * 1. Préférences jugées inutilisables : avant, une seule fenêtre ratée faisait passer TOUTES les fenêtres de la
 *    même plateforme en refus direct, jusqu'au redémarrage du service. Désormais : seulement cette fenêtre
 *    (appli + plateforme + forme), et pendant 10 minutes.
 * 2. Chaque refus direct pris au premier écran dit pourquoi dans l'historique.
 * Fenêtres simulées.
 */
class RefusDirectMoinsSouventTest {
    private val firefox = "org.mozilla.firefox"

    private fun page(vararg children: SnapshotNode) =
        Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = children.toList()))

    private fun engine(clock: FakeClock, complete: Boolean = true) =
        RefusalEngine(TestRules.rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = complete }

    /** Consentmanager, réglages en sous-pages : aucun interrupteur lisible dans les préférences. */
    private class SousPages(pkg: String) : FakeApp(pkg) {
        var settings = false
        var settingsOpened = false
        var refusedAll = false
        var accepted = false
        var saved = false
        override fun build(): SnapshotNode = when {
            refusedAll || saved -> Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(text("Article du jour"))))
            !settings -> Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(
                node(viewId = "cmpbox", children = listOf(
                    text("Nous et nos partenaires utilisons des cookies et traitons vos données personnelles"),
                    button("Tout accepter").onClick { accepted = true },
                    button("Tout refuser").onClick { refusedAll = true },
                    button("Personnaliser").onClick { settings = true; settingsOpened = true },
                )),
            )))
            else -> Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(
                node(viewId = "cmpbox", children = listOf(
                    text("Paramètres de confidentialité : finalités et partenaires"),
                    button("Mesure d'audience"),
                    button("Publicités personnalisées"),
                    button("Enregistrer").onClick { saved = true },
                    button("Retour").onClick { settings = false },
                )),
            )))
        }
    }

    /** Autre site Consentmanager, de forme différente, dont les préférences ont de vrais interrupteurs. */
    private class AvecInterrupteurs(pkg: String) : FakeApp(pkg) {
        var settings = false
        var refusedAll = false
        var accepted = false
        var saved = false
        var audience = true
        var interetLegitime = true
        override fun build(): SnapshotNode = when {
            refusedAll || saved -> Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(text("Article du jour"))))
            !settings -> Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(
                node(viewId = "cmpbox", children = listOf(
                    text("Vos choix en matière de cookies"),
                    text("Nous et nos partenaires utilisons des cookies et traitons vos données personnelles"),
                    text("Vous pouvez modifier vos choix à tout moment."),
                    button("Tout accepter").onClick { accepted = true },
                    button("Tout refuser").onClick { refusedAll = true },
                    button("Personnaliser").onClick { settings = true },
                )),
            )))
            else -> Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = listOf(
                node(viewId = "cmpbox", children = listOf(
                    text("Paramètres de confidentialité : finalités et partenaires"),
                    switch("Mesure d'audience", audience).onClick { audience = !audience },
                    switch("Intérêt légitime : mesure d'audience", interetLegitime).onClick { interetLegitime = !interetLegitime },
                    button("Enregistrer").onClick { saved = true },
                )),
            )))
        }
    }

    @Test
    fun `une fenetre ratee ne grille plus les autres fenetres de la meme plateforme`() {
        val clock = FakeClock()
        val e = engine(clock)
        val rate = SousPages(firefox)
        runEngine(rate, e, clock)
        assertTrue("repli « Tout refuser » sur la fenêtre sans réglage lisible", rate.refusedAll)

        clock.advance(60_000)
        val autre = AvecInterrupteurs(firefox)
        val r = runEngine(autre, e, clock)
        val o = r.outcome!!
        assertTrue("préférences ouvertes : ${o.reason} ${r.acts.map { it.description }}", autre.settings)
        assertFalse("intérêt légitime décoché", autre.interetLegitime)
        assertFalse(autre.audience)
        assertTrue("choix enregistrés", autre.saved)
        assertFalse(autre.refusedAll)
        assertFalse(autre.accepted)
        assertEquals(OutcomeStatus.OPTIONS_SUCCESS, o.status)
    }

    @Test
    fun `meme fenetre ratee - refus direct avec son motif, puis nouvel essai apres 10 minutes`() {
        val clock = FakeClock()
        val e = engine(clock)
        runEngine(SousPages(firefox), e, clock)

        clock.advance(60_000)
        val encore = SousPages(firefox)
        val o = runEngine(encore, e, clock).outcome!!
        assertTrue(encore.refusedAll)
        assertFalse("préférences rouvertes inutilement", encore.settingsOpened)
        assertEquals(DIRECT_PREFS_UNUSABLE + DIRECT_UNVERIFIED_SUFFIX, o.reason)
        assertEquals("direct_prefs_unusable", ReasonCatalog.parse(o.reason)?.id)

        clock.advance(11 * 60_000L)
        val plusTard = SousPages(firefox)
        val r3 = runEngine(plusTard, e, clock)
        assertTrue("préférences réessayées après 10 minutes : ${r3.outcome?.reason} ${r3.acts.map { it.description }}", plusTard.settingsOpened)
        assertTrue(plusTard.refusedAll)
        assertFalse(plusTard.accepted)
        assertFalse(plusTard.saved)
    }

    @Test
    fun `refus complet desactive - motif dans l'historique`() {
        val clock = FakeClock()
        val app = AvecInterrupteurs(firefox)
        val o = runEngine(app, engine(clock, complete = false), clock).outcome!!
        assertTrue(app.refusedAll)
        assertEquals(DIRECT_SETTING_OFF + DIRECT_UNVERIFIED_SUFFIX, o.reason)
        assertEquals("direct_setting_off", ReasonCatalog.parse(o.reason)?.id)
    }

    @Test
    fun `navigateur et fenetre de type inconnu - motif dans l'historique`() {
        val clock = FakeClock()
        val app = object : FakeApp(firefox) {
            var refused = false
            var accepted = false
            override fun build(): SnapshotNode = if (refused) {
                page(text("Article du jour"))
            } else {
                page(
                    text("Nous utilisons des cookies et des traceurs pour mesurer l'audience et personnaliser les publicités."),
                    button("Tout accepter").onClick { accepted = true },
                    button("Tout refuser").onClick { refused = true },
                    button("Personnaliser"),
                )
            }
        }
        val o = runEngine(app, engine(clock), clock).outcome!!
        assertTrue(app.refused)
        assertFalse(app.accepted)
        assertEquals(DIRECT_BROWSER_UNKNOWN + DIRECT_UNVERIFIED_SUFFIX, o.reason)
    }

    @Test
    fun `les cinq motifs sont reconnus pour la traduction`() {
        val ids = listOf(DIRECT_SETTING_OFF, DIRECT_BROWSER_UNKNOWN, DIRECT_PREFS_UNUSABLE, DIRECT_APP_UNUSABLE, DIRECT_NOTHING_TO_UNTICK)
            .map { ReasonCatalog.parse(it + DIRECT_UNVERIFIED_SUFFIX)?.id }
        assertEquals(
            listOf("direct_setting_off", "direct_browser_unknown", "direct_prefs_unusable", "direct_app_unusable", "direct_nothing_to_untick"),
            ids,
        )
    }
}
