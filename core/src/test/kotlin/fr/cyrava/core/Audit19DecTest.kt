package fr.cyrava.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit du 19/12 : mots d'acceptation qui manquaient au garde-fou (allemand, italien, polonais).
 * Libellés écrits à la main, aucune donnée de diagnostic ni d'historique.
 */
class Audit19DecTest {
    private val guard = SafetyGuard(TestRules.rules)

    private fun allowed(s: String) = guard.checkText(s).isAllowed

    @Test
    fun `les acceptations allemandes, italiennes et polonaises sont bloquees`() {
        // Allemand : « Einwilligen » = donner son consentement.
        assertFalse(allowed("Einwilligen"))
        assertFalse(allowed("Einwilligen und weiter"))
        assertFalse(allowed("Ich willige ein"))
        // Italien : « Consenti » = autoriser.
        assertFalse(allowed("Consenti"))
        assertFalse(allowed("Consenti tutti"))
        assertFalse(allowed("Consenti e salva"))
        // Polonais, sans lettres accentuées (les lettres « ę », « ą »… sont déjà bloquées par ailleurs).
        assertFalse(allowed("Akceptuj"))
        assertFalse(allowed("Akceptuj wszystkie"))
        assertFalse(allowed("Zgoda"))
    }

    @Test
    fun `les refus deja connus restent autorises`() {
        // Formules de refus exactes de rules.json : autorisées même si elles contiennent un mot interdit.
        assertTrue(allowed("Nicht einwilligen"))
        assertTrue(allowed("Ne pas consentir"))
        assertTrue(allowed("Weiter ohne Zustimmung"))
    }

    @Test
    fun `consentement en espagnol et portugais n'est pas bloque par « consenti »`() {
        // « consenti » est un mot entier (pas un morceau de mot) : « consentimiento » / « consentimento »
        // restent lisibles, sinon un bouton de réglages comme « Gestionar consentimiento » serait bloqué.
        assertTrue(allowed("Gestionar consentimiento"))
        assertTrue(allowed("Gerir consentimento"))
        // Et « Einwilligung » (le nom, « le consentement ») n'est pas un mot interdit entier.
        assertTrue(allowed("Einwilligungen verwalten"))
    }

    @Test
    fun `les regles livrees restent valides avec les nouveaux mots`() {
        val report = RulesValidator.validate(TestRules.rules)
        assertTrue(report.errors.joinToString(), report.isValid)
    }
}
