package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Historique et diagnostics du 10/12/2026 (Firefox) rejoués sous forme simplifiée : aucune donnée des
 * fichiers d'origine n'est reprise, seulement la forme des fenêtres.
 */
class Essais10DecTest {
    private val rules = TestRules.rules
    private val analyzer = ScreenAnalyzer(rules)

    /** Radio Firefox : libellé complet sur le radio, petit texte répété à l'intérieur. */
    private fun radio(label: String, inner: String, checked: Boolean = false) = node(
        "android.widget.RadioButton", desc = label, checkable = true, checked = checked, clickable = true,
        children = listOf(text(inner)),
    )

    private fun pair(refuseWord: String, purpose: String, accepted: Boolean = false) = node(
        desc = purpose,
        children = listOf(radio("$refuseWord $purpose", refuseWord, checked = false), radio("Accepter $purpose", "Accepter", checked = accepted)),
    )

    private val intro = arrayOf(
        text("Paramétrez vos préférences"),
        text("Nos sites utilisent des cookies. Vous pouvez accepter ou refuser leur utilisation, avec nos partenaires."),
    )

    @Test fun `le petit texte Refuser dans un radio n'est plus un bouton Refuser a part`() {
        val root = window(
            *intro,
            pair("Refuser", "Publicité personnalisée"),
            pair("Refuser", "Contenu personnalisé"),
            button("Refuser tout nos traitements de données et fermer"),
            button("Enregistrer vos préférences et fermer"),
        )
        val a = analyzer.analyze(root)
        assertEquals(2, a.buttons(ButtonKind.RADIO_REFUSE).size)
        val refusals = (a.buttons(ButtonKind.REFUSE) + a.buttons(ButtonKind.GLOBAL_REJECT)).map { TextNormalizer.canonical(it.label) }
        assertFalse("« Refuser » seul ne doit plus être un bouton : $refusals", "refuser" in refusals)
        assertTrue("le vrai « Refuser tout … et fermer » reste reconnu",
            refusals.any { it.startsWith("refuser tout") })
    }

    @Test fun `Interdire X - Accepter X est un choix de refus (Sosh)`() {
        val root = window(
            *intro,
            pair("Interdire", "Mesure d'audience"),
            pair("Interdire", "Publicité personnalisée"),
            button("Enregistrer"),
        )
        val a = analyzer.analyze(root)
        val radios = a.buttons(ButtonKind.RADIO_REFUSE).map { TextNormalizer.canonical(it.label) }
        assertEquals(listOf("interdire mesure d audience", "interdire publicite personnalisee"), radios)
        assertTrue(a.buttons(ButtonKind.REFUSE).none { TextNormalizer.canonical(it.label) == "interdire" })
    }

    @Test fun `Vous autorisez - Interdire est le choix maitre`() {
        val root = window(
            *intro,
            node(desc = "Vous autorisez", children = listOf(
                radio("Interdire", "Interdire"), radio("Accepter", "Accepter"),
            )),
            pair("Interdire", "Mesure d'audience"),
            button("Enregistrer"),
        )
        val a = analyzer.analyze(root)
        val master = a.buttons(ButtonKind.RADIO_REFUSE).filter { it.isMaster }
        assertEquals(1, master.size)
        assertEquals("interdire", TextNormalizer.canonical(master.single().label))
    }

    @Test fun `les regles fournies passent toujours le controle avec Interdire`() {
        assertTrue("interdire" in rules.radioRefuse.map(TextNormalizer::canonical))
        assertTrue(RulesValidator.validate(rules).errors.none { "interdire" in it.lowercase() })
    }

    @Test fun `Refuser et s'abonner dans les preferences est un mur payant`() {
        val prisma = window(
            text("Gestion de la confidentialité"),
            button("Refuser et s'abonner (1,99€) pour une expérience sans pub →"),
            button("Accepter"),
            button("Enregistrer mes choix", enabled = false),
        )
        assertTrue(ConsentOrPay.detectDirect(prisma))
        val ordinaire = window(
            text("Gérer mon abonnement à la newsletter"),
            button("Accepter"),
            button("Enregistrer mes choix"),
        )
        assertFalse(ConsentOrPay.detectDirect(ordinaire))
        // Comme la règle Didomi d'Autoconsent : un refus qui parle d'argent ou d'abonnement.
        assertTrue(ConsentOrPay.detectDirect(window(button("Refuser (1,99 €/mois)"), button("Accepter"))))
        assertTrue(ConsentOrPay.detectDirect(window(button("Rifiuta e abbonati"), button("Accetta"))))
        // Un refus ordinaire, ou un long paragraphe qui parle d'abonnés, n'en est pas un.
        assertFalse(ConsentOrPay.detectDirect(window(button("Refuser"), button("Accepter"))))
        assertFalse(ConsentOrPay.detectDirect(window(
            text("Refuser les cookies n'empêche pas nos abonnés de lire tous les articles du site, comme avant."),
            button("Refuser"),
        )))
    }

    @Test fun `sous Interdire general, une ligne restee sur Accepter est passee a Interdire`() {
        val root = window(
            *intro,
            node(desc = "Vous autorisez", children = listOf(
                radio("Interdire", "Interdire", checked = true), radio("Accepter", "Accepter"),
            )),
            pair("Interdire", "Mesure d'audience", accepted = true),
            pair("Interdire", "Publicité personnalisée", accepted = false),
            button("Enregistrer"),
        )
        val engine = RefusalEngine(rules) { 1_000_000L }
        val step = engine.next(Screen("com.exemple.jeu", root))
        val click = (step as? Step.Act)?.ops?.filterIsInstance<Op.Click>()?.firstOrNull()
        assertEquals("interdire mesure d audience", click?.label?.let(TextNormalizer::canonical))
    }
}
