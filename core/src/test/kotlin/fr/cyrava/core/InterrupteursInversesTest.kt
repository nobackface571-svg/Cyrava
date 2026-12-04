package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit approfondi du 04/12 (C1) : interrupteurs « à l'envers », où ACTIVÉ veut dire REFUSÉ. Avant, CYRAVA
 * les décochait (retirant l'opposition), enregistrait et annonçait « vérifié ». Simulations uniquement.
 */
class InterrupteursInversesTest {
    private val rules = TestRules.rules

    private val inverted = listOf(
        "Ne pas vendre ni partager mes informations personnelles", "Do not sell or share my personal information",
        "Opt out of sale", "Opt-out", "Je m'oppose", "Objecter", "Opposition à l'intérêt légitime",
        "Object to legitimate interest", "Refuser les cookies publicitaires", "Je refuse la publicité ciblée",
        "Bloquer les traceurs", "Désactiver la personnalisation", "Limiter l'utilisation de mes données",
        "Widerspruch", "Ne pas me suivre", "Do Not Track", "No vender mis datos",
    )

    private fun screen(label: String, checked: Boolean) = Tree.window(
        Tree.text("Vos choix : cookies, partenaires et intérêt légitime de nos fournisseurs"),
        Tree.group(Tree.text("Publicité"), Tree.switch(label, checked)),
        Tree.button("Enregistrer"),
    )

    @Test
    fun `interrupteur a l'envers active - jamais decoche`() {
        for (l in inverted) {
            Tree.reset()
            val a = ScreenAnalyzer(rules).analyze(screen(l, checked = true))
            assertTrue("« $l » serait décoché", a.checkedToggles.isEmpty())
            assertEquals(l, 1, a.keptOnToggles.size)
        }
    }

    @Test
    fun `vrais consentements - toujours decoches`() {
        for (l in listOf("Publicité personnalisée", "Mesure d'audience", "Intérêt légitime", "Consentement", "Personalised ads",
            "Réseaux sociaux", "Vente de données")) {
            Tree.reset()
            val a = ScreenAnalyzer(rules).analyze(screen(l, checked = true))
            assertEquals("« $l » n'est plus décoché", 1, a.checkedToggles.size)
        }
    }

    /** Une description longue qui dit « vous pouvez vous opposer » n'inverse pas un vrai consentement. */
    @Test
    fun `description longue - pas d'inversion`() {
        Tree.reset()
        val w = Tree.window(
            Tree.text("Vos choix : cookies, partenaires et intérêt légitime"),
            Tree.group(Tree.text("Vous pouvez vous opposer à tout moment à ce traitement fondé sur notre intérêt légitime de mesure"), Tree.switch(null, true)),
            Tree.button("Enregistrer"),
        )
        val a = ScreenAnalyzer(rules).analyze(w)
        assertEquals(1, a.checkedToggles.size)
    }

    private inner class App(val label: String, startOn: Boolean) : FakeApp("com.android.chrome") {
        var on = startOn
        var saved = false
        override fun build(): SnapshotNode = if (saved) Tree.window(Tree.text("Accueil")) else Tree.window(
            Tree.text("Vos choix : cookies, partenaires et intérêt légitime de nos fournisseurs"),
            Tree.group(Tree.text("Intérêt légitime : mesure d'audience"), Tree.switch(label, on).onClick { on = !on }),
            Tree.button("Enregistrer").onClick { saved = true },
        )
    }

    @Test
    fun `opposition activee - laissee activee, refus constate`() {
        for (l in listOf("Je m'oppose", "Ne pas vendre mes informations personnelles")) {
            val app = App(l, startOn = true)
            val clock = FakeClock()
            val r = runEngine(app, RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }, clock)
            assertTrue("« $l » décoché : opposition retirée", app.on)
            assertTrue(r.acts.none { it.description.contains("interrupteur") })
        }
    }

    @Test
    fun `opposition desactivee - jamais verifie ni valide avec le reglage par defaut`() {
        for (l in listOf("Je m'oppose", "Ne pas vendre mes informations personnelles")) {
            val app = App(l, startOn = false)
            val clock = FakeClock()
            val r = runEngine(app, RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }, clock)
            assertFalse("« $l » : enregistré avec l'opposition désactivée", app.saved)
            assertTrue(r.outcome?.status.toString(), r.outcome?.status != OutcomeStatus.OPTIONS_SUCCESS)
            assertTrue(r.outcome?.reason.orEmpty(), r.outcome?.reason.orEmpty().contains("opposition"))
        }
    }
}
