package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Essais sur téléphone du 01/12 (Chrome) : neuf « Refus impossible — aucun bouton de refus reconnu » sur
 * des pages d'un site de formation SANS bandeau de cookies. Le pied de page contenait un lien « Données
 * personnelles et cookies » et un bouton « Gestion des cookies » dont l'identifiant technique était
 * « buttonCookies ». Le marqueur générique « cookie » en faisait un indice de plateforme (« id:cookie »),
 * et cet indice suffisait à ouvrir une session. Page reconstituée (aucun contenu réel) : tout est simulé.
 */
class Essais01DecTest {
    private val rules = TestRules.rules
    private val chrome = "com.android.chrome"

    private fun page(vararg children: SnapshotNode) =
        Tree.window(node("android.webkit.WebView", bounds = Bounds(0, 0, 1080, 2300), children = children.toList()))

    /** Page ordinaire : contenu, bouton de retour, pied de page avec ses liens « cookies ». */
    private fun pageSansBandeau(): SnapshotNode {
        Tree.reset()
        return page(
            text("Formation : permis de conduire"),
            text("Description de la formation, objectifs et contenu."),
            button("Revenir aux résultats"),
            node(viewId = "footer", children = listOf(
                node(text = "Données personnelles et cookies", clickable = true),
                node("android.widget.Button", text = "Gestion des cookies", clickable = true, viewId = "buttonCookies"),
                node(text = "Mentions légales", clickable = true),
            )),
        )
    }

    @Test
    fun `bouton de pied de page buttonCookies - pas un indice de plateforme`() {
        val a = ScreenAnalyzer(rules).analyze(pageSansBandeau(), webContentOnly = true)
        assertFalse(a.hints.toString(), a.hints.any { it.startsWith("id:") })
        assertFalse("aucune session sur une page sans bandeau", a.canStartSession)
    }

    @Test
    fun `page sans bandeau - aucune action, aucun Refus impossible`() {
        val e = RefusalEngine(rules)
        assertEquals(Step.Idle, e.next(Screen(chrome, pageSansBandeau())))
    }

    /** Un vrai CONTENEUR « cookie-banner » reste un indice : seul le simple bouton ou lien ne l'est plus. */
    @Test
    fun `conteneur cookie-banner - toujours un indice de plateforme`() {
        Tree.reset()
        val w = page(
            text("Article du jour"),
            node(viewId = "cookie-banner", children = listOf(
                text("Nous utilisons des cookies pour traiter vos données personnelles avec nos partenaires."),
                button("Paramétrer"),
            )),
        )
        val a = ScreenAnalyzer(rules).analyze(w, webContentOnly = true)
        assertTrue(a.hints.toString(), "id:cookie" in a.hints)
    }

    /** Un marqueur propre à une plateforme (« didomi ») compte toujours, même sur un simple bouton. */
    @Test
    fun `marqueur de plateforme sur un bouton - toujours un indice`() {
        Tree.reset()
        val w = page(
            node(children = listOf(
                text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
                node("android.widget.Button", text = "Paramétrer", clickable = true, viewId = "didomi-notice-learn-more-button"),
            )),
        )
        val a = ScreenAnalyzer(rules).analyze(w, webContentOnly = true)
        assertTrue(a.hints.toString(), "id:didomi" in a.hints)
    }
}
