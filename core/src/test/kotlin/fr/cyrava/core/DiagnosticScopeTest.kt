package fr.cyrava.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit approfondi du 04/12 (M3) : un diagnostic n'emporte plus l'article caché derrière la fenêtre de cookies. */
class DiagnosticScopeTest {
    private val rules = TestRules.rules
    private val meta = DiagnosticExport.Meta(
        packageName = "org.mozilla.firefox", appLabel = "Firefox", capturedAt = "2026-12-04T10:00:00", trigger = "test",
        reason = null, appVersion = "test", rulesVersion = 2, androidVersion = "16", device = "test",
    )

    private fun screen(): SnapshotNode {
        Tree.reset()
        return Tree.window(Tree.node("android.webkit.WebView", children = listOf(
            Tree.group(Tree.text("Article secret : adresse et téléphone de Jean Dupont", visible = false), Tree.text("Titre visible de la page")),
            Tree.node(viewId = "didomi-popup", children = listOf(
                Tree.text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
                Tree.group(Tree.text("Partenaire tout en bas de la liste", visible = false), Tree.switch("Intérêt légitime", true, visible = false)),
                Tree.button("Tout refuser"), Tree.button("Tout accepter"),
            )),
        )))
    }

    @Test
    fun `fenetre de cookies complete, article cache exclu`() {
        val root = screen()
        val a = ScreenAnalyzer(rules).analyze(root, webContentOnly = true)
        val json = DiagnosticExport.toJsonFitting(root, meta, a)
        assertFalse("texte caché de la page exporté", json.contains("Jean Dupont"))
        assertTrue("partie cachée de la fenêtre de cookies perdue", json.contains("Partenaire tout en bas de la liste"))
        assertTrue("partie visible de la page perdue", json.contains("Titre visible de la page"))
    }
}
