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
        // Polonais. Les lettres « ę », « ą », « ó »… perdent leur signe à la normalisation (« Akceptuję »
        // devient « akceptuje ») : elles ne bloquent rien par elles-mêmes. Seul « ł » est bloqué d'office.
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

    // --- Relecture du 19/12 (après la PR 49) : trous restants en polonais, tchèque et turc ---------------

    /**
     * Morceaux de mots ajoutés. Chacun est UN SEUL mot (sans espace) : la lecture « refus avec négation »
     * de [SafetyGuard.isNegatedConsent] cherche les formes interdites mot par mot ; un morceau avec une
     * espace y serait ignoré, et « Ne pas accepter, <acceptation> » pourrait passer.
     */
    private val relectureSubstrings = listOf("zezw", "zgadz", "prijim")

    /** Mot entier turc ajouté (« İzin veriyorum » = « j'autorise »). */
    private val relectureWords = listOf("izin veriyorum")

    @Test
    fun `relecture - les nouveaux mots sont dans les regles livrees, sans espace pour les morceaux`() {
        relectureSubstrings.forEach {
            assertTrue("forme « $it » absente", it in TestRules.rules.forbiddenSubstrings)
            assertFalse("la forme « $it » ne doit pas contenir d'espace", it.contains(' '))
        }
        relectureWords.forEach { assertTrue("mot « $it » absent", it in TestRules.rules.forbiddenWords) }
        // Aucun morceau de mot des règles livrées ne contient d'espace (même raison que ci-dessus).
        assertEquals(emptyList<String>(), TestRules.rules.forbiddenSubstrings.filter { it.contains(' ') })
    }

    @Test
    fun `relecture - les acceptations polonaises restantes sont bloquees`() {
        // « Zezwól » = « autorise » (Cookiebot et d'autres : « Zezwól na wszystkie » = autoriser tout).
        assertFalse(allowed("Zezwól"))
        assertFalse(allowed("Zezwól na wszystkie"))
        assertFalse(allowed("Zezwól na wybór"))
        assertFalse(allowed("Zezwalaj na wszystkie"))
        // « Zgadzam się » = « je suis d'accord ».
        assertFalse(allowed("Zgadzam się"))
        assertFalse(allowed("Zgadzam się na wszystkie"))
        // Polonais accentué : la lettre « ę » ne bloque rien seule, c'est bien le mot qui bloque.
        assertFalse(allowed("Akceptuję"))
    }

    @Test
    fun `relecture - les acceptations tcheques et turques restantes sont bloquees`() {
        // Tchèque : « Přijímám » = « j'accepte » (forme conjuguée, que « prijm » ne couvrait pas).
        assertFalse(allowed("Přijímám"))
        assertFalse(allowed("Přijímám vše"))
        // Turc : « İzin veriyorum » = « j'autorise » (« izin ver » est un mot entier, il ne la couvrait pas).
        assertFalse(allowed("İzin veriyorum"))
        assertFalse(allowed("Tümüne izin veriyorum"))
    }

    @Test
    fun `relecture - une negation ne debloque pas ces acceptations`() {
        assertFalse(allowed("Ne pas accepter, zezwól na wszystkie"))
        assertFalse(allowed("Don't accept, zgadzam się"))
        assertFalse(allowed("Sans accepter, přijímám"))
        assertFalse(allowed("Ne pas accepter izin veriyorum"))
    }

    @Test
    fun `relecture - refus et reglages restent lisibles`() {
        val r = TestRules.rules
        val lists = mapOf(
            "refuse" to r.refuse, "globalReject" to r.globalReject, "options" to r.options,
            "confirm" to r.confirm, "vendorTabs" to r.vendorTabs, "back" to r.back,
            "radioRefuse" to r.radioRefuse, "hints" to r.hints,
        )
        val hits = lists.flatMap { (name, phrases) ->
            phrases.flatMap { p ->
                relectureSubstrings.filter { p.contains(it) }.map { "$name : « $p » contient « $it »" } +
                    relectureWords.filter { TextNormalizer.containsPhrase(p, it) }.map { "$name : « $p » contient « $it »" }
            }
        }
        assertEquals(emptyList<String>(), hits)
        // Refus et réglages polonais, tchèques et turcs : pas bloqués par les nouveaux mots (ils ne sont pas
        // cliqués pour autant : aucune formule dans ces langues n'est dans les règles).
        assertTrue(allowed("Odrzuć wszystkie"))
        assertTrue(allowed("Ustawienia"))
        assertTrue(allowed("Odmítnout vše"))
        assertTrue(allowed("İzinleri yönet"))
        assertTrue(allowed("Tümünü reddet"))
        // Formules de refus exactes d'autres langues : toujours autorisées.
        assertTrue(allowed("Nicht einwilligen"))
    }
}
