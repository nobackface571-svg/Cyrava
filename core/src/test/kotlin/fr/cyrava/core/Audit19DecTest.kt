package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit du 19/12 : mots d'acceptation qui manquaient au garde-fou (allemand, italien, polonais ;
 * puis turc et tchèque, audit Kilo du 19/12, partie 1).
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

    /** Morceaux de mots turcs et tchèques ajoutés (bloqués où qu'ils soient dans le libellé). */
    private val newSubstrings = listOf("kabul", "onayla", "prijm", "souhlas", "povol")

    /** Mots entiers turcs ajoutés (« izin » seul reste permis : « İzinleri yönet » = gérer les autorisations). */
    private val newWords = listOf("izin ver", "izin verin")

    @Test
    fun `les nouveaux mots turcs et tcheques sont bien dans les regles livrees`() {
        newSubstrings.forEach { assertTrue("forme « $it » absente", it in TestRules.rules.forbiddenSubstrings) }
        newWords.forEach { assertTrue("mot « $it » absent", it in TestRules.rules.forbiddenWords) }
    }

    @Test
    fun `les acceptations turques sont bloquees`() {
        assertFalse(allowed("Kabul et"))
        assertFalse(allowed("Tümünü kabul et"))
        assertFalse(allowed("Kabul ediyorum"))
        assertFalse(allowed("Onayla"))
        assertFalse(allowed("Tümünü onayla"))
        // « İ » (i majuscule pointé) : la normalisation le ramène à « i ».
        assertFalse(allowed("İzin ver"))
        assertFalse(allowed("Tümüne izin ver"))
        assertFalse(allowed("İzin verin"))
        // Aucun refus turc n'est reconnu : « Kabul etme » (ne pas accepter) reste bloqué par prudence.
        assertFalse(allowed("Kabul etme"))
    }

    @Test
    fun `les acceptations tcheques sont bloquees`() {
        assertFalse(allowed("Přijmout"))
        assertFalse(allowed("Přijmout vše"))
        assertFalse(allowed("Přijmout všechny cookies"))
        assertFalse(allowed("Souhlasím"))
        assertFalse(allowed("Souhlasím se vším"))
        assertFalse(allowed("Povolit"))
        assertFalse(allowed("Povolit vše"))
        assertFalse(allowed("Povolit výběr"))
    }

    @Test
    fun `une negation francaise ou anglaise ne debloque pas une acceptation turque`() {
        // « izin ver » est un mot entier : il interdit la lecture « refus avec négation ».
        // En morceau de mot (avec une espace), il aurait été ignoré par cette lecture mot à mot.
        assertFalse(allowed("Ne pas accepter izin ver"))
        assertFalse(allowed("Don't accept, izin ver"))
        // Morceaux de mots : jamais considérés comme un verbe que l'on peut nier.
        assertFalse(allowed("Ne pas accepter kabul et"))
        assertFalse(allowed("Sans accepter, povolit vše"))
    }

    @Test
    fun `aucune formule ni indice des regles ne contient un nouveau mot`() {
        val r = TestRules.rules
        val lists = mapOf(
            "refuse" to r.refuse, "globalReject" to r.globalReject, "options" to r.options,
            "confirm" to r.confirm, "vendorTabs" to r.vendorTabs, "back" to r.back,
            "radioRefuse" to r.radioRefuse, "hints" to r.hints,
        )
        val hits = lists.flatMap { (name, phrases) ->
            phrases.flatMap { p ->
                newSubstrings.filter { p.contains(it) }.map { "$name : « $p » contient « $it »" } +
                    newWords.filter { TextNormalizer.containsPhrase(p, it) }.map { "$name : « $p » contient « $it »" }
            }
        }
        assertEquals(emptyList<String>(), hits)
    }

    @Test
    fun `refus et reglages existants restent autorises`() {
        val r = TestRules.rules
        (r.refuse + r.globalReject + r.options + r.confirm + r.vendorTabs + r.back + r.radioRefuse).forEach {
            assertTrue("« $it » ne doit pas être bloqué", allowed(it))
        }
        // Libellés turcs et tchèques de refus ou de réglages : pas bloqués par les nouveaux mots
        // (ils ne sont pas cliqués pour autant : aucune formule turque ou tchèque n'est dans les règles).
        assertTrue(allowed("Reddet"))
        assertTrue(allowed("Tümünü reddet"))
        assertTrue(allowed("Tercihleri yönet"))
        assertTrue(allowed("İzinleri yönet"))
        assertTrue(allowed("Ayarlar"))
        assertTrue(allowed("Odmítnout vše"))
        assertTrue(allowed("Nastavení"))
        assertTrue(allowed("Upravit předvolby"))
    }

    @Test
    fun `les regles livrees restent valides avec les nouveaux mots`() {
        val report = RulesValidator.validate(TestRules.rules)
        assertTrue(report.errors.joinToString(), report.isValid)
    }
}
