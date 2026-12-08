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
        // relecture du 04/12
        "Me opongo", "Mi oppongo", "Oponho-me", "Ich widerspreche", "I object", "Ik maak bezwaar",
        "Personalisierung blockieren", "Keine personalisierte Werbung", "Publicité : ne pas personnaliser",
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
            "Réseaux sociaux", "Vente de données",
            // relecture du 04/12 : « nicht notwendig » = cookies NON nécessaires, un vrai consentement
            "Nicht notwendige Cookies", "Nicht-essenzielle Cookies", "Nicht erforderliche Cookies",
            "Cookies non nécessaires", "Cookies qui ne sont pas nécessaires", "Non-essential cookies")) {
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
        // Panneau de préférences d'une plateforme connue (08/12 : un écran entier qui parle de cookies, avec
        // seulement des interrupteurs et « Enregistrer », n'ouvre plus de session à lui seul).
        override fun build(): SnapshotNode = if (saved) Tree.window(Tree.text("Accueil")) else Tree.window(
            Tree.node(viewId = "onetrust-pc-sdk", bounds = Bounds(0, 0, 1080, 2400), children = listOf(
                Tree.text("Vos choix : cookies, partenaires et intérêt légitime de nos fournisseurs"),
                Tree.group(Tree.text("Intérêt légitime : mesure d'audience"), Tree.switch(label, on).onClick { on = !on }),
                Tree.button("Enregistrer").onClick { saved = true },
            )),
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

    /**
     * Relecture du 04/12 : case SANS libellé sous un titre de fenêtre « Do Not Sell or Share My Personal
     * Information ». Le titre ne doit jamais faire croire à une opposition constatée.
     */
    @Test
    fun `case sans libelle sous un titre Do Not Sell - decochee, jamais prise pour une opposition`() {
        val app = object : FakeApp("com.android.chrome") {
            var on = true
            var saved = false
            override fun build(): SnapshotNode = if (saved) Tree.window(Tree.text("Home")) else Tree.window(
                Tree.node(viewId = "onetrust-pc-sdk", children = listOf(
                    Tree.text("Do Not Sell or Share My Personal Information"),
                    Tree.text("We and our partners use cookies and your personal data for personalised ads."),
                    Tree.group(Tree.group(Tree.text("Sale of Personal Data")), Tree.group(Tree.switch(null, on).onClick { on = !on })),
                    Tree.button("Confirm My Choices").onClick { saved = true },
                )),
            )
        }
        val clock = FakeClock()
        val r = runEngine(app, RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }, clock)
        // La case « vente autorisée » est un vrai consentement : décochée, puis relue désactivée.
        assertFalse("case « vente autorisée » laissée activée", app.on)
        if (r.outcome?.status == OutcomeStatus.OPTIONS_SUCCESS) assertFalse(app.on)
        Tree.reset()
        val a = ScreenAnalyzer(rules).analyze(Tree.window(
            Tree.text("Do Not Sell or Share My Personal Information"),
            Tree.text("We and our partners use cookies and your personal data."),
            Tree.group(Tree.text("Sale of Personal Data"), Tree.switch(null, true)),
            Tree.button("Confirm My Choices"),
        ))
        assertTrue("titre pris pour une opposition constatée", a.keptOnToggles.isEmpty())
    }

    /** Sens deviné d'après un texte voisin seulement : jamais touché, jamais compté refusé. */
    @Test
    fun `case sans libelle avec texte voisin Ne pas vendre - douteuse, jamais refus constate`() {
        Tree.reset()
        val a = ScreenAnalyzer(rules).analyze(Tree.window(
            Tree.text("Vos choix : cookies, partenaires et intérêt légitime"),
            Tree.group(Tree.text("Ne pas vendre mes données"), Tree.switch(null, true)),
            Tree.button("Enregistrer"),
        ))
        assertTrue(a.keptOnToggles.isEmpty())
        assertTrue(a.checkedToggles.isEmpty())
        assertEquals(1, a.unknownToggleSignatures.size)
    }
}
