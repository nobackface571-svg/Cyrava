package fr.cyrava.core

import fr.cyrava.core.Tree.button
import fr.cyrava.core.Tree.group
import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.switch
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit du 27/12/2026 : choix encore acceptés mais enregistrés, ou « vérifié » annoncé sans preuve.
 * Écrans inventés, écrits à la main : aucune donnée d'un diagnostic ou de l'historique n'est reprise.
 */
class Audit27DecTest {
    private val rules = TestRules.rules

    private fun engine(clock: FakeClock, hold: Boolean = true) =
        RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = hold; completeRefusal = true }

    private fun run(app: FakeApp, hold: Boolean = true): Outcome {
        val clock = FakeClock()
        return runEngine(app, engine(clock, hold), clock).outcome!!
    }

    // --- A1. « Toujours actif » / « Nécessaires » d'une AUTRE ligne ne protège pas un interrupteur ------------------

    /** Lignes de texte « Nécessaires », puis un seul interrupteur facultatif activé. [flat] : tout au même niveau. */
    private class NeighbourBadge(
        val heading: String,
        val badge: String?,
        val flat: Boolean,
        val category: String = "Cookies publicitaires",
        val ownLabel: String? = null,
    ) : FakeApp() {
        var on = true
        var saved = false
        override fun build(): SnapshotNode {
            if (saved) return window(text("Accueil"), button("Jouer"))
            val necessary = listOfNotNull(text(heading), badge?.let { text(it) })
            val optional = listOf(text(category), switch(ownLabel, on).onClick { on = !on })
            val list = if (flat) group(*(necessary + optional).toTypedArray())
            else group(group(*necessary.toTypedArray()), group(*optional.toTypedArray()))
            return window(
                text("Centre de préférences de confidentialité. Nous et nos partenaires utilisons des cookies."),
                list,
                button("Confirmer mes choix").onClick { saved = true },
                button("Tout autoriser"),
            )
        }
    }

    private fun assertUntickedBeforeSaving(app: NeighbourBadge, case: String) {
        val o = run(app)
        assertFalse("$case : choix publicitaire enregistré activé (${o.status})", app.saved && app.on)
        assertTrue("$case : l'interrupteur devait être désactivé (${o.status}, ${o.reason})", app.saved && !app.on)
        assertEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o.status)
    }

    @Test fun `badge toujours actif de la ligne voisine - le seul interrupteur est decoche`() {
        for (badge in listOf("Toujours actif", "Requis", "Obligatoire", null)) {
            assertUntickedBeforeSaving(NeighbourBadge("Cookies strictement nécessaires", badge, flat = false), "badge=$badge")
        }
    }

    @Test fun `badge toujours actif, liste sans lignes - le seul interrupteur est decoche`() {
        for (category in listOf("Cookies publicitaires", "Marketing", "Mesure d'audience", "Statistiques", "Performance Cookies")) {
            for (own in listOf(null, category)) {
                assertUntickedBeforeSaving(
                    NeighbourBadge("Cookies strictement nécessaires", "Toujours actif", flat = true, category = category, ownLabel = own),
                    "à plat, catégorie=$category, libellé propre=$own",
                )
            }
        }
    }

    @Test fun `categorie necessaire - badge ou titre dans la meme ligne, jamais decochee`() {
        val rows = listOf(
            group(text("Cookies strictement nécessaires"), text("Toujours actif"), switch(null, true)),
            group(group(text("Cookies strictement nécessaires"), text("Toujours actif")), switch(null, true)),
            group(text("Nécessaires"), text("Ces cookies permettent au site de fonctionner."), switch(null, true)),
            group(text("Fonctionnement du site"), text("Obligatoire"), switch("Fonctionnement du site", true)),
        )
        for ((i, row) in rows.withIndex()) {
            val a = ScreenAnalyzer(rules).analyze(
                window(text("Préférences : nous et nos partenaires utilisons des cookies."), row, button("Enregistrer")),
            )
            assertTrue("ligne $i : ${a.checkedToggles.map { it.label }}", a.checkedToggles.isEmpty())
            assertEquals("ligne $i", 1, a.keptOnToggles.size)
        }
    }

    /**
     * Une ligne avec un interrupteur activé. [card] : la liste a une seconde carte « Marketing », avec le sien.
     * [stuck] : le site refuse de le désactiver, avec une alerte si [alert].
     */
    private class OneSwitch(
        val ownLabel: String? = null,
        val enabled: Boolean = true,
        val card: Boolean = false,
        val stuck: Boolean = false,
        val alert: Boolean = false,
        val row: (SnapshotNode) -> SnapshotNode,
    ) : FakeApp() {
        var on = true
        var marketing = true
        var saved = false
        var clicks = 0
        private var alertShown = false
        override fun build(): SnapshotNode {
            if (saved) return window(text("Accueil"), button("Jouer"))
            if (alertShown) return window(text("Ces cookies sont obligatoires et ne peuvent pas être désactivés."), button("Compris"))
            val line = row(switch(ownLabel, on, enabled = enabled).onClick { clicks++; if (!stuck) on = !on; alertShown = alert })
            return window(
                text("Centre de préférences de confidentialité. Nous et nos partenaires utilisons des cookies."),
                if (card) group(line, group(text("Marketing"), switch(null, marketing).onClick { marketing = false })) else line,
                button("Confirmer mes choix").onClick { saved = true },
                button("Tout autoriser"),
            )
        }
    }

    private class Line(val name: String, val ownLabel: String? = null, val row: (SnapshotNode) -> SnapshotNode)

    private val necessary = "Cookies strictement nécessaires"
    private val badge = "Toujours actif"

    /** Textes au même niveau, puis l'interrupteur. */
    private fun flat(vararg texts: String, ownLabel: String? = null) =
        Line(texts.joinToString(" / ") + (ownLabel?.let { " / [$it]" } ?: ""), ownLabel) { group(*(texts.map { t -> text(t) } + it).toTypedArray()) }

    @Test fun `finalite facultative clairement nommee pres d'une ligne necessaire - decochee`() {
        val measure = "Cookies de mesure d'audience et de publicité ciblée"
        val lines = listOf(
            flat(necessary, badge, measure),
            flat(necessary, badge, ownLabel = measure),
            flat("$necessary au fonctionnement du site", badge, "Publicité"),
            flat("$necessary au fonctionnement du site", badge, ownLabel = "Publicité"),
            flat(badge, necessary, "Publicité"),
            flat(necessary, "Publicité"),
            flat(necessary, badge, "Cookies non essentiels"),
            flat(necessary, badge, "Publicité", "Des annonces choisies selon votre navigation."),
            flat("Cookies nécessaires à la publicité"),
            Line("onglets sans titre de panneau", "Publicité") { group(text("Strictement nécessaires"), group(it), text("Mesure")) },
        )
        for (l in lines) {
            val app = OneSwitch(l.ownLabel, row = l.row)
            val o = run(app)
            assertTrue("${l.name} : ${o.status}, ${o.reason}", app.saved && !app.on)
        }
        // Dans une carte, un nom facultatif sur l'interrupteur ou dans son bloc suffit encore ; sinon voir le test suivant.
        for (l in lines) {
            val app = OneSwitch(l.ownLabel, card = true, row = l.row)
            val o = run(app)
            assertFalse("${l.name}, carte : enregistré activé (${o.status})", app.saved && app.on)
            if (l.ownLabel != null) assertTrue("${l.name}, carte : ${o.status}", app.saved && !app.on)
        }
    }

    /** Une carte par catégorie : la mention et un autre titre dans la même carte, sans savoir lequel est le bon. */
    @Test fun `carte qui melange une mention et un autre titre - ni touche ni enregistre`() {
        val lines = listOf(
            flat(necessary, badge, "Mesure d'audience"), flat("Nécessaires", badge, "Performance"),
            Line("liste des finalités") { group(text("Nécessaires"), group(text("Sécurité"), text("Panier"), text("Statistiques")), it) },
            flat("Vos cookies", "Nécessaires", "Cookies fonctionnels"), flat("Vos cookies", necessary, "Vidéos YouTube"),
            flat("Vidéos YouTube", "Essentiel", "Lecture de vidéos dans la page"), flat("Your choices", "Necessary", "Embedded videos"),
            flat("YouTube", "Cookies nécessaires"), flat("Publicité", "Nécessaire"),
            Line("interrupteur avant son titre") { group(text("Publicité"), text("Désactivé"), it, text(necessary), text(badge)) },
        )
        for (l in lines) {
            val app = OneSwitch(l.ownLabel, card = true, row = l.row)
            val o = run(app)
            assertEquals("${l.name} : touché (${o.status})", 0, app.clicks)
            assertFalse("${l.name} : enregistré (${o.status})", app.saved)
            assertNotEquals(l.name, OutcomeStatus.OPTIONS_SUCCESS, o.status)
        }
    }

    @Test fun `deux interrupteurs Publicite, l'un pres d'une ligne necessaire - tous deux decoches`() {
        val a = ScreenAnalyzer(rules).analyze(window(
            text("Préférences : nous et nos partenaires utilisons des cookies."),
            group(group(text(necessary), text(badge), switch("Publicité", true)), group(text("Intérêt légitime"), switch("Publicité", true))),
            button("Enregistrer"),
        ))
        assertEquals(2, a.checkedToggles.count { it.target != null })
    }

    /** Un seul interrupteur dans la fenêtre : rien ne dit s'il va avec la ligne « Nécessaires » ou avec le texte voisin. */
    @Test fun `obligatoire ou facultatif, impossible a dire - ni touche ni enregistre`() {
        val unclear = listOf(
            "Vidéos", "750 partenaires", "Liste des partenaires", "Connexion avec Facebook", "Cookies nécessaires aux vidéos intégrées",
            "Partager vos données avec des tiers.", "Ces cookies permettent la publicité ciblée.",
            "Stocker et/ou accéder à des informations stockées sur un terminal (cookies et identifiants)",
            "Comprendre les publics par le biais de statistiques ou de combinaisons de données provenant de différentes sources",
        )
        val lines = unclear.map { flat(necessary, badge, it) } + unclear.map { t ->
            Line("bloc à part : $t") { group(group(text(necessary), text(badge)), group(text(t), it)) }
        } + listOf(
            flat(necessary, badge, ownLabel = "750 partenaires"),
            flat("Les cookies indispensables sont déposés automatiquement.", badge, "Vidéos YouTube"),
            Line("élément d'une catégorie nécessaire") { group(text("Nécessaires"), group(text("Cookies de session"), it)) },
            Line("interrupteur avant son titre") { group(text(necessary), text(badge), it, text("Publicité")) },
            Line("ligne au-dessus sans interrupteur") { group(text("Publicité"), text("Désactivé"), it, text(necessary), text(badge)) },
            flat("YouTube", "Cookies nécessaires"), flat("Publicité", "Nécessaire"),
            Line("interrupteur en premier") { group(it, text("Publicité"), text(necessary), text(badge)) },
            Line("onglet voisin cliquable") { group(button("Strictement nécessaires"), button("Publicité"), group(text("Ces cookies permettent au site de fonctionner."), it)) },
        )
        for (l in lines) for (hold in listOf(true, false)) {
            val app = OneSwitch(l.ownLabel, row = l.row)
            val o = run(app, hold)
            val case = "${l.name}, hold=$hold : ${o.status}"
            assertEquals("$case, touché", 0, app.clicks)
            assertFalse("$case, enregistré", app.saved)
            assertNotEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o.status)
        }
    }

    @Test fun `interrupteur facultatif grise et active - jamais verifie, et rien n'est enregistre par defaut`() {
        val lines = listOf(flat(necessary, badge, "Publicité"), flat(necessary, badge, ownLabel = "Publicité"), flat("Publicité", "Consentement requis"))
        for (l in lines) for (card in listOf(false, true)) for (hold in listOf(true, false)) {
            val app = OneSwitch(l.ownLabel, enabled = false, card = card, row = l.row)
            val o = run(app, hold)
            assertNotEquals("${l.name}, carte=$card, hold=$hold", OutcomeStatus.OPTIONS_SUCCESS, o.status)
            if (hold) assertFalse("${l.name}, carte=$card : enregistré (${o.status})", app.saved)
        }
    }

    @Test fun `vrai cookie obligatoire - jamais touche, et le reste du refus aboutit`() {
        val works = "Ces cookies permettent au site de fonctionner."
        // Se lisent sans doute, même quand c'est le seul interrupteur de la fenêtre.
        val clear = listOf(
            flat(necessary), flat("Nécessaires", badge), flat("Nécessaires", "17"), flat("Nécessaires", badge, "17 cookies"),
            flat("Nécessaires", badge, works), flat(badge, "Fonctionnement"), flat("Panier et compte", badge),
            flat("Cookies fonctionnels", "Langue, panier, session", badge),
            flat("Nécessaires", badge, ownLabel = "Activé"), flat(ownLabel = necessary),
            flat("Nécessaires", badge, ownLabel = "Activer les cookies nécessaires"),
            Line("mention plus loin que le titre") { group(group(text("Cookies fonctionnels"), it), text(badge)) },
            Line("mention cliquable") { group(text("Langue du site"), button(badge), it) },
            Line("titre cliquable") { group(button("Nécessaires"), it) },
            Line("description dans un bloc à part") { group(text("Nécessaires"), group(text(works), it)) },
            Line("titre et mention dans l'autre bloc") { group(group(text("Nécessaires"), text(badge)), group(text(works), it)) },
        )
        val named = Line("titre repris sur l'interrupteur", "Cookies techniques") { group(text("Cookies techniques"), text(badge), it, text("Permettent la navigation et le panier")) }
        // Demandent la structure de la liste : une carte par catégorie, chacune avec son interrupteur.
        val inCard = listOf(
            named,
            flat("Nécessaires", badge, "Voir les 17 cookies"), flat("Nécessaires", badge, "Google Tag Manager"),
            flat("Nécessaires", "Indispensables au site."), flat("Nécessaires", badge, "Sécurité et connexion"),
            flat("Nécessaires", badge, "Mesure d'audience exemptée de consentement"),
            flat(necessary, badge, "Mesures de sécurité et anti-fraude"), flat(necessary, badge, "Permettent de garder votre panier en mémoire"),
            flat(necessary, badge, "Le site utilise ces cookies pour garder votre panier et votre session, à l'exclusion de toute publicité."),
            flat(necessary, badge, "Nous les utilisons pour garder votre panier, votre session et mesurer la charge de nos serveurs."),
            flat("Strictly necessary cookies", "Always active", "We use them to remember your basket, and to measure server load."),
        )
        for (l in clear + inCard) for (card in listOf(false, true)) for (enabled in listOf(true, false)) {
            val app = OneSwitch(l.ownLabel, enabled = enabled, card = card, row = l.row)
            val o = run(app)
            val case = "${l.name}, carte=$card, modifiable=$enabled : ${o.status}, ${o.reason}"
            assertEquals("$case, touché", 0, app.clicks)
            if (card || l in clear) assertTrue(case, app.on && app.saved && o.status == OutcomeStatus.OPTIONS_SUCCESS)
            if (card) assertFalse(case, app.marketing)
        }
    }

    @Test fun `cookie obligatoire mal reconnu et alerte du site - rien n'est enregistre ni verifie`() {
        for (alert in listOf(true, false)) {
            val app = OneSwitch(stuck = true, alert = alert, row = { group(text("Fonctions de base"), it) })
            val o = run(app)
            assertFalse("alerte=$alert : enregistré (${o.status})", app.saved)
            assertNotEquals("alerte=$alert", OutcomeStatus.OPTIONS_SUCCESS, o.status)
        }
    }

    // --- Centre de préférences en onglets ---------------------------------------------------------------------------

    /** Onglet annoncé comme sélectionné par le site. */
    private enum class Selection { SHOWN, TOUCHED, NONE, ALWAYS_FIRST }

    /** Panneau d'un onglet lent : vide, « Chargement… », ou titre affiché avant l'interrupteur. */
    private enum class Waiting { EMPTY, LOADING, TITLE_ONLY }

    /**
     * [dead] : onglet dont la catégorie ne s'affiche jamais ; [slowMs] : délai avant l'affichage ; [renamed] : l'onglet
     * ouvert change de nom ; [title] : le panneau porte le nom de la catégorie ; [names] : les noms des onglets sont
     * aussi écrits en texte dans la fenêtre ; [waiting] : ce que montre le panneau pendant [slowMs] ;
     * [notice] : texte ajouté sous le panneau dès qu'un onglet attend ou ne répond pas ; [counters] : « 1 actif » dans l'onglet ;
     * [necessarySwitch] : la catégorie nécessaire a un interrupteur au lieu de « Toujours actif ».
     */
    private class Tabs(
        val clock: FakeClock,
        necessary: String = "Cookies essentiels",
        val dead: String? = null,
        val slowMs: Long = 0,
        val selection: Selection = Selection.SHOWN,
        val renamed: Boolean = false,
        val title: Boolean = true,
        val names: Boolean = false,
        val waiting: Waiting? = null,
        val notice: String? = null,
        val counters: Boolean = false,
        val necessarySwitch: Boolean = false,
        val necessaryLabel: String? = null,
    ) : FakeApp("com.opera.browser") {
        private val necessaryTab = necessary
        val tabs = listOf("Votre confidentialité", necessary, "Cookies de performance", "Cookies publicitaires")
        val on = mutableMapOf("Cookies de performance" to true, "Cookies publicitaires" to true)
        var saved = false
        var necessaryClicks = 0
        private var selected = tabs[0]
        private var touched = tabs[0]
        private var pending: Pair<String, Long>? = null

        override fun build(): SnapshotNode {
            pending?.let { (tab, at) -> if (clock.now >= at) { selected = tab; pending = null } }
            if (saved) return window(node("android.webkit.WebView", children = listOf(text("Accueil du site"))))
            val pane = node(viewId = "ot-tab-desc", children = buildList {
                if (pending != null && waiting != null) {
                    if (waiting == Waiting.LOADING) add(text("Chargement…"))
                    if (waiting == Waiting.TITLE_ONLY) add(text(touched))
                    return@buildList
                }
                if (title) add(text(selected))
                add(text("Description de la catégorie et des cookies utilisés par nos partenaires"))
                if (selected == necessaryTab) add(if (necessarySwitch) switch(necessaryLabel, true).onClick { necessaryClicks++ } else text("Toujours actif"))
                on[selected]?.let { state -> val c = selected; add(switch(c, state).onClick { on[c] = false }) }
                if (notice != null && touched != selected) add(text(notice))
            })
            val items = tabs.mapIndexed { i, label ->
                val announced = when (selection) {
                    Selection.SHOWN -> label == selected
                    Selection.TOUCHED -> label == touched
                    Selection.NONE -> false
                    Selection.ALWAYS_FIRST -> i == 0
                }
                SnapshotNode(
                    className = "android.view.View", text = when {
                        renamed && label == touched -> "$label ouvert"
                        counters && label in on -> "$label ${if (on[label] == true) 1 else 0} actif"
                        else -> label
                    },
                    isClickable = true, isSelected = announced,
                    isVisibleToUser = true, bounds = Bounds(0, 1000 + i * 120, 1050, 1110 + i * 120),
                ).onClick { touched = label; if (label != dead) pending = label to clock.now + slowMs }
            }
            val menu = SnapshotNode(
                className = "android.view.View", supplementalDescription = "Cookie Categories",
                isVisibleToUser = true, bounds = Bounds(0, 400, 1080, 1700),
            )
            menu.addChild(items[0]); menu.addChild(pane); items.drop(1).forEach(menu::addChild)
            return window(node("android.webkit.WebView", children = listOf(node(viewId = "onetrust-pc-sdk", children = listOf(
                node("android.widget.TextView", text = "Centre de préférences de la confidentialité", viewId = "ot-pc-title"),
                node(viewId = "ot-pc-content", children = listOf(menu)),
                group(*(if (names) tabs.map { text(it) } else emptyList()).toTypedArray()),
                button("Confirmer la sélection").onClick { saved = true },
                node("android.widget.Button", text = "Tout autoriser", viewId = "accept-recommended-btn-handler", clickable = true),
            )))))
        }
    }

    private fun runTabs(app: Tabs, hold: Boolean = true) = runEngine(app, engine(app.clock, hold), app.clock).outcome!!

    @Test fun `onglet Strictement necessaires dans le menu - les autres categories sont decochees`() {
        for (name in listOf("Strictement nécessaires", "Strictly necessary", "Obligatoires", "Requis", "Cookies strictement nécessaires")) {
            val app = Tabs(FakeClock(), necessary = name)
            val o = runTabs(app)
            assertTrue("$name : encore activés ${app.on}, ${o.status}", app.saved && app.on.values.none { it })
            assertEquals(name, OutcomeStatus.OPTIONS_SUCCESS, o.status)
        }
    }

    // --- A2. Un onglet touché qui ne s'affiche pas n'est pas « vu » --------------------------------------------------

    @Test fun `categorie jamais affichee - jamais d'enregistrement, quoi que le site annonce`() {
        for (dead in listOf("Cookies de performance", "Cookies publicitaires")) for (hold in listOf(true, false))
            for (selection in Selection.entries) for (renamed in listOf(false, true)) for (title in listOf(true, false)) for (names in listOf(false, true)) {
                val case = "$dead, hold=$hold, $selection, renommé=$renamed, titre=$title, noms=$names"
                val app = Tabs(FakeClock(), dead = dead, selection = selection, renamed = renamed, title = title, names = names)
                val o = runTabs(app, hold)
                assertFalse("$case : enregistré sans avoir vu la catégorie (${o.status})", app.saved)
                assertNotEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o.status)
            }
        val o = runTabs(Tabs(FakeClock(), dead = "Cookies publicitaires"))
        assertTrue("${o.reason}", o.reason.orEmpty().startsWith("catégorie(s) de cookies non ouverte(s)"))
    }

    @Test fun `onglet lent, sans etat ou renomme - attendu, puis traite`() {
        for (selection in Selection.entries) for (slow in listOf(0L, 600L, 1_000L)) for (renamed in listOf(false, true)) for (names in listOf(false, true)) {
            val case = "$selection, $slow ms, renommé=$renamed, noms=$names"
            val app = Tabs(FakeClock(), slowMs = slow, selection = selection, renamed = renamed, names = names)
            val o = runTabs(app)
            assertTrue("$case : encore activés ${app.on}, ${o.status}, ${o.reason}", app.saved && app.on.values.none { it })
            assertEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o.status)
        }
    }

    @Test fun `ancien panneau encore affiche avec un texte sans rapport - jamais pris pour la nouvelle categorie`() {
        for (notice in listOf("Vos choix ont été mis à jour", "Chargement des cookies")) for (selection in Selection.entries)
            for (tab in listOf("Cookies de performance", "Cookies publicitaires")) for (slow in listOf(0L, 1_500L, 2_500L)) {
                val case = "$notice, $selection, $tab, $slow ms"
                val app = Tabs(FakeClock(), dead = if (slow == 0L) tab else null, slowMs = slow, selection = selection, notice = notice)
                val o = runTabs(app)
                assertFalse("$case : enregistré avec ${app.on} (${o.status})", app.saved && app.on.values.any { it })
                if (!app.saved) assertNotEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o.status)
            }
    }

    @Test fun `onglet Necessaires avec un interrupteur modifiable - laisse active, le reste aboutit`() {
        for (selection in Selection.entries) for (label in listOf(null, "Cookies essentiels")) {
            val app = Tabs(FakeClock(), selection = selection, necessarySwitch = true, necessaryLabel = label)
            val o = runTabs(app)
            assertTrue("$selection, libellé=$label : ${app.on}, ${o.status}, ${o.reason}", app.saved && app.on.values.none { it })
            assertEquals("$selection, libellé=$label : décoché", 0, app.necessaryClicks)
        }
    }

    @Test fun `compteur dans le nom des onglets - traite comme avant`() {
        for (selection in Selection.entries) {
            val app = Tabs(FakeClock(), selection = selection, counters = true)
            val o = runTabs(app)
            assertTrue("$selection : ${app.on}, ${o.status}, ${o.reason}", app.saved && app.on.values.none { it })
            assertEquals("$selection", OutcomeStatus.OPTIONS_SUCCESS, o.status)
        }
    }

    @Test fun `aucun onglet annonce et panneau sans titre - traite comme avant`() {
        val app = Tabs(FakeClock(), selection = Selection.NONE, title = false)
        val o = runTabs(app)
        assertTrue("${app.on}, ${o.status}, ${o.reason}", app.saved && app.on.values.none { it })
    }

    @Test fun `panneau vide, chargement ou titre seul - jamais pris pour une categorie sans choix`() {
        for (waiting in Waiting.entries) for (slow in listOf(400L, 800L, 1_500L, 3_000L)) for (selection in listOf(Selection.TOUCHED, Selection.NONE)) {
            val case = "$waiting, $slow ms, $selection"
            val app = Tabs(FakeClock(), slowMs = slow, selection = selection, waiting = waiting)
            val o = runTabs(app)
            assertFalse("$case : enregistré avec ${app.on} (${o.status})", app.saved && app.on.values.any { it })
            if (slow <= 800L) assertEquals("$case : ${o.reason}", OutcomeStatus.OPTIONS_SUCCESS, o.status)
            if (!app.saved) assertNotEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o.status)
        }
    }

    // --- A3. Liste trop longue : un choix activé ou illisible, même hors de l'écran, bloque l'enregistrement ----------

    /** [follows] : ligne hors de l'écran que « Bloquer » éteint après ce délai (null : jamais). */
    private class LongList(val row: SnapshotNode?, val clock: FakeClock = FakeClock(), val master: Boolean = true, val follows: Long? = null, val vendor: Boolean = false) : FakeApp() {
        var saved = false
        private var blockedAt: Long? = if (master) 0L else null
        override fun build(): SnapshotNode {
            if (saved) return window(text("Accueil"))
            fun radio(label: String, checked: Boolean) =
                node("android.widget.RadioButton", text = label, checkable = true, checked = checked, clickable = true)
            return window(group(*listOfNotNull(
                text("Nos partenaires utilisent des cookies et traitent vos données personnelles."),
                group(text("Tous les partenaires"), radio("Bloquer", blockedAt != null).onClick { blockedAt = clock.now }, radio("Autoriser", blockedAt == null)),
                row,
                if (!vendor) null else {
                    val at = blockedAt
                    val on = follows == null || at == null || clock.now < at + follows
                    group(text("Pub SA", visible = false), switch("Pub SA", on, visible = false))
                },
                button("Enregistrer").onClick { saved = true },
            ).toTypedArray()))
        }
    }

    private fun runTruncated(app: LongList): Outcome {
        val clock = app.clock
        val e = engine(clock)
        repeat(80) {
            when (val step = e.next(Screen(app.packageName, app.render(), isTruncated = !app.saved))) {
                Step.Idle -> error("session perdue")
                is Step.Wait -> clock.advance(step.delayMs)
                is Step.Act -> { step.ops.forEach(app::perform); clock.advance(300) }
                is Step.Done -> return step.outcome
            }
        }
        error("pas de résultat")
    }

    @Test fun `liste trop longue - choix active hors ecran ou etat inconnu - pas d'enregistrement`() {
        val offscreenOn = group(text("Intérêt légitime Pub"), switch("Intérêt légitime Pub", true, visible = false))
        val unknown = group(text("Intérêt légitime Pub"), node("android.widget.ToggleButton", text = "Intérêt légitime Pub", clickable = true))
        fun radio(label: String, checked: Boolean) =
            node("android.widget.RadioButton", text = label, checkable = true, checked = checked, clickable = true, visible = false)
        val allowed = group(text("Pub SA", visible = false), radio("Bloquer", false), radio("Autoriser", true))
        val named = group(text("Pub SA", visible = false), radio("Bloquer Pub SA", false), radio("Autoriser Pub SA", true))
        val underLongTitle = group(
            text("Cookies strictement nécessaires au fonctionnement du site"), text("Toujours actif"), text("Publicité"), switch(null, true, visible = false),
        )
        val unnamed = group(text("Pub SA", visible = false), radio("Partager mes données avec Pub SA", true))
        val rows = listOf(
            "choix sélectionné inconnu hors écran" to unnamed,
            "hors écran" to offscreenOn, "état inconnu" to unknown, "« Autoriser » hors écran" to allowed,
            "« Autoriser Pub SA » hors écran" to named, "près d'une ligne nécessaire" to underLongTitle,
        )
        for ((case, row) in rows) {
            val app = LongList(row)
            val o = runTruncated(app)
            assertFalse("$case : enregistré (${o.status})", app.saved)
            assertEquals(case, OutcomeStatus.HANDED_OVER, o.status)
            assertEquals(case, "long_list_doubt", ReasonCatalog.parse(o.reason)?.id)
        }
    }

    @Test fun `liste trop longue - rien d'active ni d'inconnu - enregistree, jamais verifiee`() {
        val necessary = group(text("Cookies strictement nécessaires"), text("Toujours actif"), switch(null, true))
        val off = group(text("Intérêt légitime Pub"), switch("Intérêt légitime Pub", false, visible = false))
        for (row in listOf(null, necessary, off)) {
            val app = LongList(row)
            assertEquals(OutcomeStatus.PARTIAL, runTruncated(app).status)
            assertTrue(app.saved)
        }
    }

    @Test fun `liste trop longue entierement couverte par Bloquer - enregistree, jamais verifiee`() {
        for (delay in listOf(0L, 600L, 1_200L)) {
            val app = LongList(null, master = false, follows = delay, vendor = true)
            val o = runTruncated(app)
            assertTrue("$delay ms : ${o.status}, ${o.reason}", app.saved)
            assertEquals("$delay ms", OutcomeStatus.PARTIAL, o.status)
        }
        // Le site n'éteint jamais la ligne : on ne sait pas ce qu'il garderait, donc rien n'est enregistré.
        val app = LongList(null, master = false, follows = null, vendor = true)
        assertEquals(OutcomeStatus.HANDED_OVER, runTruncated(app).status)
        assertFalse(app.saved)
    }

    // --- B1. « Tout désactiver » puis fermeture sans enregistrement : jamais « vérifié » ------------------------------

    private class DisableAll(val save: Boolean, val screensAfter: Int) : FakeApp() {
        var saved = false
        private var off = false
        private var shown = 0
        override fun build(): SnapshotNode {
            if (off) shown++
            if (saved || (!save && shown > screensAfter)) return window(text("Accueil"), button("Jouer"))
            return window(group(*listOfNotNull(
                text("Préférences de confidentialité. Nous et nos partenaires utilisons des cookies et vos données personnelles."),
                group(text("Publicité"), switch("Publicité", !off)),
                group(text("Mesure"), switch("Mesure", !off)),
                button("Tout désactiver").onClick { off = true },
                button("Tout accepter"),
                if (save) button("Enregistrer").onClick { saved = true } else null,
            ).toTypedArray()))
        }
    }

    @Test fun `tout desactiver puis fermeture sans enregistrer - non verifiable`() {
        for (n in 1..3) {
            val o = run(DisableAll(save = false, screensAfter = n))
            assertEquals("fermée après $n lecture(s)", OutcomeStatus.UNVERIFIED, o.status)
            assertNotEquals(true, o.stateVerified)
        }
    }

    @Test fun `tout desactiver puis enregistrer - toujours verifie`() {
        val app = DisableAll(save = true, screensAfter = 0)
        val o = run(app)
        assertTrue(app.saved)
        assertEquals(OutcomeStatus.OPTIONS_SUCCESS, o.status)
    }

    /** Choix un par un, puis bouton de refus du site ; [works] : « Enregistrer » ferme vraiment la fenêtre. */
    private class Mixed(val refusal: String?, val works: Boolean = true) : FakeApp() {
        var closed = false
        val on = booleanArrayOf(true, true)
        private var opened = false
        override fun build(): SnapshotNode {
            if (!opened) return window(
                text("Nous et nos partenaires utilisons des cookies et vos données personnelles."),
                button("Paramétrer").onClick { opened = true }, button("Tout accepter"),
            )
            if (closed) return window(text("Accueil"), button("Jouer"))
            return window(group(
                text("Préférences de confidentialité. Nous et nos partenaires utilisons des cookies et vos données personnelles."),
                group(text("Publicité"), switch("Publicité", on[0]).onClick { on[0] = false }),
                group(text("Mesure"), switch("Mesure", on[1]).onClick { on[1] = false }),
                if (refusal != null) button(refusal).onClick { on.fill(false); closed = true } else button("Enregistrer").onClick { closed = works },
                button("Tout accepter"),
            ))
        }
    }

    @Test fun `choix decoches puis bouton de refus du site - non verifiable`() {
        for (label in listOf("Tout désactiver", "Tout refuser", "Refuser tout", "Refuser", "Continuer sans accepter", "S'opposer à tout")) {
            val app = Mixed(label)
            val o = run(app)
            assertTrue("$label : ${o.status}", app.closed)
            assertEquals(label, OutcomeStatus.UNVERIFIED, o.status)
            assertNotEquals(label, true, o.stateVerified)
        }
    }

    @Test fun `choix decoches puis Enregistrer - verifie seulement si la fenetre se ferme`() {
        assertEquals(OutcomeStatus.OPTIONS_SUCCESS, run(Mixed(null)).status)
        assertNotEquals(OutcomeStatus.OPTIONS_SUCCESS, run(Mixed(null, works = false)).status)
    }
}
