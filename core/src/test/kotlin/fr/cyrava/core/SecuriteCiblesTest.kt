package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit approfondi du 04/12 (M2) : tests directs des chemins de sécurité jusque-là couverts seulement par ricochet. */
class SecuriteCiblesTest {
    private val rules = TestRules.rules

    // --- « Autoriser la sélection » : seulement la formule exacte ------------------------------------

    @Test
    fun `Autoriser la selection - formule exacte seulement`() {
        for (ok in listOf(
            "Autoriser la sélection", "Allow selection", "Auswahl erlauben",
            "Accepter les choix", "Accepter la sélection", "Accepter ma sélection", "Accept selection", "Accept my choices",
        )) {
            Tree.reset()
            val b = button(ok)
            assertNotNull(ok, SelectionConfirm.find(window(text("Cookies"), b)))
        }
        for (ko in listOf(
            "Autoriser tous", "Autoriser la sélection et tout accepter", "Tout autoriser", "Allow all", "Autoriser",
            "Tout accepter", "Accepter tout", "Accepter", "Accept all", "Accepter les choix et tout accepter", "Accepter tous les choix",
        )) {
            Tree.reset()
            assertNull(ko, SelectionConfirm.find(window(text("Cookies"), button(ko))))
        }
        // Un bouton dont UN des textes n'est pas la formule (« Autoriser la sélection » + « Tout accepter ») : refusé.
        Tree.reset()
        val mixed = node("android.widget.Button", clickable = true, children = listOf(text("Autoriser la sélection"), text("Tout accepter")))
        assertNull(SelectionConfirm.find(window(text("Cookies"), mixed)))
        // Grisé, invisible ou dans un champ de saisie : refusé.
        Tree.reset()
        assertNull(SelectionConfirm.find(window(button("Autoriser la sélection", enabled = false))))
        Tree.reset()
        assertNull(SelectionConfirm.find(window(button("Autoriser la sélection", visible = false))))
    }

    @Test
    fun `garde-fou - Autoriser la selection n'est permis que dans le cas valide`() {
        val guard = SafetyGuard(rules)
        assertTrue(!guard.checkText("Autoriser la sélection").isAllowed)
        assertTrue(guard.checkText("Autoriser la sélection", selectionConfirm = true).isAllowed)
        // 09/12 : « Accepter les choix » suit exactement la même règle ; « Tout accepter » jamais.
        assertTrue(!guard.checkText("Accepter les choix").isAllowed)
        assertTrue(guard.checkText("Accepter les choix", selectionConfirm = true).isAllowed)
        assertTrue(!guard.checkText("Tout accepter", selectionConfirm = true).isAllowed)
        assertTrue(!guard.checkText("Tout autoriser", selectionConfirm = true).isAllowed)
    }

    // --- Liste noire de navigation : exceptions ------------------------------------------------------

    private fun candidate(kind: ButtonKind, raw: String, expandable: Boolean = false): ButtonCandidate {
        Tree.reset()
        val n = node("android.widget.Button", text = raw, clickable = true, expandable = expandable)
        window(n)
        return ButtonCandidate(kind, TextNormalizer.canonical(raw), TextNormalizer.canonical(raw), n, ClickTarget.Node(n), null, raw)
    }

    @Test
    fun `liste noire - Retour, Valider et Refuser jamais pris pour des accordeons`() {
        assertNull(NavigationFilter.blockReason(candidate(ButtonKind.BACK, "‹ Retour"), settingsOpened = true))
        assertNull(NavigationFilter.blockReason(candidate(ButtonKind.CONFIRM, "› Enregistrer", expandable = true), settingsOpened = true))
        assertNull(NavigationFilter.blockReason(candidate(ButtonKind.REFUSE, "- Tout refuser"), settingsOpened = true))
    }

    @Test
    fun `liste noire - Parametrer depliable permis au premier ecran seulement`() {
        assertNull(NavigationFilter.blockReason(candidate(ButtonKind.OPTIONS, "Paramétrer", expandable = true), settingsOpened = false))
        assertNotNull(NavigationFilter.blockReason(candidate(ButtonKind.OPTIONS, "Paramétrer", expandable = true), settingsOpened = true))
    }

    @Test
    fun `liste noire - onglet partenaires depliable ou en accordeon bloque`() {
        assertNotNull(NavigationFilter.blockReason(candidate(ButtonKind.VENDOR_TAB, "Partenaires", expandable = true), settingsOpened = true))
        assertNotNull(NavigationFilter.blockReason(candidate(ButtonKind.VENDOR_TAB, "+ Partenaires"), settingsOpened = true))
        assertNull(NavigationFilter.blockReason(candidate(ButtonKind.VENDOR_TAB, "Voir nos partenaires"), settingsOpened = true))
    }

    // --- Garde-fou : nœuds protégés et textes de diagnostic ------------------------------------------

    @Test
    fun `garde-fou - champ protege ou sensible dans la cible, toujours bloque`() {
        val guard = SafetyGuard(rules)
        Tree.reset()
        val withPassword = node("android.view.View", clickable = true, children = listOf(text("Tout refuser"), node("android.widget.EditText", password = true)))
        window(withPassword)
        assertTrue(!guard.checkNode(withPassword).isAllowed)
        Tree.reset()
        val withEditable = node("android.view.View", clickable = true, children = listOf(text("Tout refuser"), node("android.widget.EditText", editable = true)))
        window(withEditable)
        assertTrue(!guard.checkNode(withEditable).isAllowed)
    }

    @Test
    fun `garde-fou - motifs de blocage sans texte d'ecran, details pour le diagnostic`() {
        val guard = SafetyGuard(rules)
        val accept = guard.checkText("Tout accepter") as SafetyGuard.Verdict.Blocked
        assertTrue(accept.reason.contains("accept"))
        assertTrue(!accept.reason.contains("Tout accepter"))
        assertTrue(accept.detail.contains("Tout accepter"))
        val foreign = guard.checkText("Принять все") as SafetyGuard.Verdict.Blocked
        assertTrue(foreign.reason.contains("alphabet"))
        assertTrue(!foreign.reason.contains("Принять"))
        assertTrue(foreign.detail.contains("Принять"))
        assertEquals(true, guard.checkText("Tout refuser").isAllowed)
    }
}
