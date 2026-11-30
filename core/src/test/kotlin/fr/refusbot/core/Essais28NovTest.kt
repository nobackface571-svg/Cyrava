package fr.refusbot.core

import fr.refusbot.core.Tree.node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Essais sur téléphone du 27 et du 28/11 (version 1.1.0 bêta 4, Chrome et Brave) : un bandeau avec
 * « Tout refuser » (ou « Rejeter les cookies ») à côté de « Tout accepter ». CYRAVA a cliqué le refus,
 * la fenêtre est restée affichée, et l'historique disait « aucune option de refus (seulement « tout
 * accepter ») » : faux, le refus existait et avait été cliqué. Le diagnostic confirmait que le bouton de
 * refus était bien reconnu et que « Tout accepter » n'était jamais visé.
 * Bandeaux reconstitués (aucun contenu des pages visitées) : tout est simulé ici.
 */
class Essais28NovTest {
    private val rules = TestRules.rules

    /** Bandeau qui ignore le clic sur le refus : la fenêtre reste affichée. */
    private class Stubborn(
        private val refuse: String,
        private val accept: String,
        pkg: String,
    ) : FakeApp(pkg) {
        var accepted = false
        override fun build(): SnapshotNode {
            val banner = node(
                "android.view.View", bounds = Bounds(0, 1600, 1080, 2300),
                children = listOf(
                    node(
                        "android.widget.TextView",
                        text = "Nous et nos partenaires utilisons des cookies pour mesurer l'audience.",
                        bounds = Bounds(40, 1620, 1040, 1740),
                    ),
                    node("android.widget.Button", text = accept, clickable = true, bounds = Bounds(40, 1750, 520, 1830))
                        .onClick { accepted = true },
                    node("android.widget.Button", text = refuse, clickable = true, bounds = Bounds(560, 1750, 1040, 1830)),
                ),
            )
            return Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 200, 1080, 2300), children = listOf(banner)))
        }
    }

    private fun run(app: Stubborn): Outcome {
        val clock = FakeClock()
        val o = runEngine(app, RefusalEngine(rules) { clock.now }, clock).outcome
        assertTrue("une session a eu lieu", o != null)
        return o!!
    }

    @Test
    fun `refus clique mais fenetre restee - le motif cite le refus, jamais seulement accepter`() {
        for ((pkg, refuse, accept) in listOf(
            Triple("com.android.chrome", "Tout refuser", "Tout accepter"),
            Triple("com.brave.browser", "Rejeter les cookies", "Accepter tous les cookies"),
        )) {
            val app = Stubborn(refuse, accept, pkg)
            val o = run(app)
            assertFalse("$pkg : jamais d'acceptation", app.accepted)
            assertTrue("$pkg : le refus a été cliqué : ${app.clickedLabels}", app.clickedLabels.any { it == refuse.lowercase() })
            assertNotEquals("$pkg : jamais annoncé réussi", OutcomeStatus.OPTIONS_SUCCESS, o.status)
            assertNotEquals(OutcomeStatus.UNVERIFIED, o.status)
            val reason = o.reason.orEmpty()
            assertFalse("$pkg : motif faux « aucune option de refus » : $reason", reason.startsWith("aucune option de refus"))
            assertEquals(
                "$pkg : motif",
                "bouton de refus « ${refuse.lowercase()} » cliqué, mais la fenêtre ne s'est pas fermée",
                reason,
            )
            assertEquals("refusal_no_close", ReasonCatalog.parse(reason)?.id)
        }
    }

    @Test
    fun `nouveaux motifs reconnus pour l'affichage traduit`() {
        val a = ReasonCatalog.parse("bouton de refus « tout refuser » cliqué, mais la fenêtre ne s'est pas fermée")!!
        assertEquals("refusal_no_close", a.id)
        assertEquals(listOf("tout refuser"), a.args)
        assertEquals(
            "refusal_unusable",
            ReasonCatalog.parse("bouton de refus « rejeter » reconnu, mais pas utilisable sans risque")?.id,
        )
        // L'ancien motif reste reconnu (historique des versions précédentes).
        assertEquals("accept_only", ReasonCatalog.parse("aucune option de refus (seulement « tout accepter »)")?.id)
    }
}
