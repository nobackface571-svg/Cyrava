package fr.cyrava.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Chrome, 10/12 à 21:21 : fenêtre GitHub « Manage cookie preferences » ouverte PAR-DESSUS une page de pull request
 * qui parle elle-même de cookies (la PR 31 sur le refus Didomi : « Refuser tout », « Enregistrer », « partenaires »).
 * Capture rangée dans `core/src/test/resources/captures-github-1012/` (pseudonyme du compte remplacé, heure et
 * modèle du téléphone retirés ; le reste est la page publique du dépôt).
 *
 * Avant la correction : le panneau retenu était la PAGE ENTIÈRE. Une case du tableau de la PR (« Refuser tout »)
 * passait pour un bouton de refus, le titre de la fenêtre pour un bouton d'options, et les vrais choix de GitHub
 * (boutons radio « Accept » / « Reject », nommés seulement dans leur description complémentaire) n'étaient pas
 * reconnus. CYRAVA faisait défiler la page ; une fois la fenêtre fermée à la croix, l'identifiant
 * « wcpCookiePreferenceCtrl » resté dans la page (marqueur générique « cookie ») suffisait à continuer sur la PR.
 *
 * Après : l'analyse reste dans la boîte de dialogue, les trois « Reject » sont choisis, « Save changes » n'est touché
 * qu'une fois actif, rien n'est touché ni défilé hors de la boîte, et la page seule n'ouvre aucune session.
 */
class GithubCookies10DecTest {
    private val rules = TestRules.rules
    private val path = "captures-github-1012/github-pr-212103.json"
    private val categories = listOf("Analytics", "SocialMedia", "Advertising")

    @Suppress("UNCHECKED_CAST")
    private fun find(m: Map<String, Any?>, pred: (Map<String, Any?>) -> Boolean): MutableMap<String, Any?>? {
        if (pred(m)) return m as MutableMap<String, Any?>
        for (c in (m["children"] as? List<Any?>).orEmpty()) find(c as Map<String, Any?>, pred)?.let { return it }
        return null
    }

    @Suppress("UNCHECKED_CAST")
    private fun root(doc: Map<String, Any?>) = doc["root"] as Map<String, Any?>
    private fun radio(doc: Map<String, Any?>, cat: String, choice: String) =
        find(root(doc)) { (it["viewId"] as? String)?.endsWith("_${cat}_$choice") == true }!!
    private fun save(doc: Map<String, Any?>) = find(root(doc)) { it["contentDescription"] == "Save changes" }!!

    /** Le dialogue GitHub (bornes) dans la capture : tout clic et tout défilement doivent rester dedans. */
    private val dialogBounds: Bounds = run {
        val r = CaptureReplay.load(path).second
        r.walk().first { it.className == "android.app.AlertDialog" }.bounds
    }

    private fun inside(n: UiNode) = n.ancestors().any { it.className == "android.app.AlertDialog" }

    private fun assertStayedInDialog(acts: List<Step.Act>) {
        for (op in acts.flatMap { it.ops }) when (op) {
            is Op.Click -> {
                val n = op.target.guardNode
                assertTrue("clic hors de la fenêtre : $n", inside(n))
                val label = TextNormalizer.canonical(n.subtreeTexts().joinToString(" "))
                assertTrue("clic interdit : $label", label in setOf("reject", "save changes"))
            }
            is Op.Scroll -> assertTrue("défilement hors de la fenêtre : ${op.container}", inside(op.container))
            is Op.Swipe -> {
                val a = op.area
                assertTrue(
                    "balayage hors de la fenêtre : $a",
                    a.left >= dialogBounds.left && a.right <= dialogBounds.right &&
                        a.top >= dialogBounds.top && a.bottom <= dialogBounds.bottom,
                )
            }
            is Op.ShowOnScreen -> assertTrue("élément amené à l'écran hors de la fenêtre", inside(op.node))
            is Op.Expand -> error("aucune section à déplier ici : ${op.label}")
        }
    }

    private fun engine(clock: FakeClock) =
        RefusalEngine(rules) { clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }

    @Test
    fun `analyse - la boite de dialogue forme le panneau, pas la page`() {
        val a = ScreenAnalyzer(rules).analyze(CaptureReplay.load(path).second, webContentOnly = true)
        assertEquals("android.app.AlertDialog", a.panelRoot?.className)
        assertFalse(a.pageWide)
        assertTrue(a.canStartSession)
        // Les choix de GitHub sont reconnus : trois « Reject », trois « Accept » (jamais touchés), « Save changes ».
        assertEquals(3, a.buttons(ButtonKind.RADIO_REFUSE).size)
        assertEquals(3, a.buttons(ButtonKind.ACCEPT).size)
        assertEquals(1, a.buttons(ButtonKind.CONFIRM).size)
        // Plus aucun texte de la page : ni « Refuser tout » ni « Enregistrer » du tableau, ni « Show options ».
        assertTrue(a.buttons.all { inside(it.labelNode) })
        assertTrue(a.buttons(ButtonKind.REFUSE).isEmpty() && a.buttons(ButtonKind.GLOBAL_REJECT).isEmpty())
        // La zone à faire défiler est celle de la boîte.
        assertNotNull(a.scrollTarget)
        assertTrue(inside(a.scrollTarget!!))
    }

    @Test
    fun `rejeu fige - trois Reject, rien hors de la fenetre, Save grise jamais touche`() {
        val (pkg, _) = CaptureReplay.load(path)
        val app = object : FakeApp(pkg) {
            override fun build(): SnapshotNode = CaptureReplay.load(path).second
        }
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        assertStayedInDialog(r.acts)
        val clicks = r.acts.flatMap { it.ops }.filterIsInstance<Op.Click>()
        assertEquals(3, clicks.size)
        assertTrue(clicks.all { it.label == "reject" })
        assertFalse(r.outcome!!.success)
    }

    private class Live(val acts: List<Step.Act>, val outcome: Outcome?, val saves: Int, val refusedAtSave: Set<String>, val closed: Boolean)

    /**
     * Fenêtre qui réagit : un « Reject » touché devient coché (et « Accept » décoché), « Save changes » devient
     * actif, puis ferme la boîte (le conteneur « wcpCookiePreferenceCtrl » reste dans la page).
     * [updateStateDescription] : la description d'état (« Cochée » / « Non cochée ») suit-elle l'état coché ?
     */
    private fun liveRun(updateStateDescription: Boolean): Live {
        val (pkg, _) = CaptureReplay.load(path)
        val doc = CaptureReplay.document(path)
        var closed = false
        var saves = 0
        val refusedAtSave = HashSet<String>()
        val app = object : FakeApp(pkg) {
            override fun build(): SnapshotNode = CaptureReplay.build(doc)
        }
        val clock = FakeClock()
        val engine = engine(clock)
        val acts = ArrayList<Step.Act>()
        var outcome: Outcome? = null
        var idleAfterClose = 0
        for (i in 0 until 400) {
            when (val s = engine.next(Screen(pkg, app.render()))) {
                Step.Idle -> { if (closed) idleAfterClose++; if (idleAfterClose >= 3) break }
                is Step.Wait -> clock.advance(s.delayMs)
                is Step.Act -> {
                    acts.add(s)
                    s.ops.forEach(app::perform)
                    for (c in s.ops.filterIsInstance<Op.Click>()) {
                        val id = c.target.guardNode.viewId.orEmpty()
                        val cat = categories.firstOrNull { id.endsWith("_${it}_reject") }
                        if (cat != null) {
                            radio(doc, cat, "reject")["checked"] = true
                            radio(doc, cat, "accept")["checked"] = false
                            if (updateStateDescription) {
                                radio(doc, cat, "reject")["stateDescription"] = "Cochée. Dans le groupe, option 2 sur 2"
                                radio(doc, cat, "accept")["stateDescription"] = "Non cochée. Dans le groupe, option 1 sur 2"
                            }
                            save(doc)["enabled"] = true
                        } else if (c.target.guardNode.contentDescription == "Save changes") {
                            assertTrue("« Save changes » touché alors qu'il était grisé", save(doc)["enabled"] == true)
                            saves++
                            categories.filterTo(refusedAtSave) { radio(doc, it, "reject")["checked"] == true }
                            // GitHub ferme la boîte ; le conteneur « wcpCookiePreferenceCtrl » reste dans la page.
                            val ctrl = find(root(doc)) { it["viewId"] == "wcpCookiePreferenceCtrl" }!!
                            @Suppress("UNCHECKED_CAST")
                            (ctrl["children"] as MutableList<Any?>).removeAll { (it as Map<*, *>)["class"] == "android.app.AlertDialog" }
                            closed = true
                        }
                    }
                    clock.advance(250)
                }
                is Step.Done -> { outcome = s.outcome; if (!closed) break }
            }
        }
        return Live(acts, outcome, saves, refusedAtSave, closed)
    }

    @Test
    fun `fenetre qui reagit - Reject partout, puis Save changes, puis rien sur la page`() {
        val r = liveRun(updateStateDescription = true)
        val acts = r.acts
        val outcome = r.outcome
        val saves = r.saves
        val refusedAtSave = r.refusedAtSave
        val closed = r.closed
        assertStayedInDialog(acts)
        // Au moment de « Save changes », les trois catégories étaient sur « Reject ».
        assertEquals(categories.toSet(), refusedAtSave)
        assertEquals(1, saves)
        assertTrue("fenêtre fermée", closed)
        assertNotNull(outcome)
        // Les trois « Reject » ont été VUS sélectionnés avant « Save changes », puis la fenêtre s'est fermée.
        assertEquals(outcome!!.reason, OutcomeStatus.OPTIONS_SUCCESS, outcome.status)
        // Une fois la fenêtre fermée, la page de la PR n'est plus traitée : aucune action après la fermeture.
        val lastSave = acts.indexOfLast { a -> a.ops.any { it is Op.Click && it.target.guardNode.contentDescription == "Save changes" } }
        assertEquals("action après la fermeture : ${acts.drop(lastSave + 1).map { it.description }}", acts.size - 1, lastSave)
    }

    @Test
    fun `page seule apres la croix - aucune session, aucun defilement`() {
        val doc = CaptureReplay.document(path)
        val ctrl = find(root(doc)) { it["viewId"] == "wcpCookiePreferenceCtrl" }!!
        @Suppress("UNCHECKED_CAST")
        (ctrl["children"] as MutableList<Any?>).removeAll { (it as Map<*, *>)["class"] == "android.app.AlertDialog" }
        val page = CaptureReplay.build(doc)
        val a = ScreenAnalyzer(rules).analyze(page, webContentOnly = true)
        assertFalse("la page de la PR ne doit pas ouvrir de session (indices ${a.hints})", a.canStartSession)

        val pkg = doc["package"] as String
        val app = object : FakeApp(pkg) {
            override fun build(): SnapshotNode = CaptureReplay.build(doc)
        }
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        assertTrue("actions sur la page : ${r.acts.map { it.description }}", r.acts.isEmpty())
        assertEquals(null, r.outcome)
    }

    /**
     * Relecture sécurité du 10/12 : un radio annoncé coché dont la description d'état dit « Non cochée » est d'état
     * INCONNU (même règle que les interrupteurs). Jamais de refus « vérifié » sur un écran qui se contredit.
     */
    @Test
    fun `radio coche mais description d'etat contraire - jamais verifie`() {
        val r = liveRun(updateStateDescription = false)
        assertStayedInDialog(r.acts)
        assertTrue("aucun refus vérifié sur un état contradictoire : ${r.outcome?.status}", r.outcome?.status != OutcomeStatus.OPTIONS_SUCCESS)
        assertEquals("« Save changes » jamais touché sur des choix non vérifiés", 0, r.saves)
    }

    /** Choix sous le bord de la boîte ou hors de sa zone défilante : action d'accessibilité seulement, jamais d'appui. */
    @Test
    fun `cible hors de la partie visible de la boite - aucun appui aux coordonnees`() {
        val root = CaptureReplay.load(path).second
        val dialog = root.walk().first { it.className == "android.app.AlertDialog" }
        val scroll = dialog.walk().first { it.isScrollable }
        val view = Bounds(
            maxOf(dialog.bounds.left, scroll.bounds.left), maxOf(dialog.bounds.top, scroll.bounds.top),
            minOf(dialog.bounds.right, scroll.bounds.right), minOf(dialog.bounds.bottom, scroll.bounds.bottom),
        )
        val a = ScreenAnalyzer(rules).analyze(root, webContentOnly = true)
        for (b in a.buttons) {
            val n = b.labelNode.bounds
            // Partie visible : la boîte, réduite à sa zone défilante pour un élément de cette zone.
            val v = if (b.labelNode.isDescendantOf(scroll)) view else dialog.bounds
            val outside = n.centerY < v.top || n.centerY >= v.bottom || n.centerX < v.left || n.centerX >= v.right
            assertEquals("${b.kind} ${b.label} ${b.labelNode.bounds}", outside, b.noTapFallback)
        }
        assertTrue(a.buttons(ButtonKind.RADIO_REFUSE).any { it.noTapFallback })
        val (pkg, _) = CaptureReplay.load(path)
        val app = object : FakeApp(pkg) { override fun build(): SnapshotNode = CaptureReplay.load(path).second }
        val clock = FakeClock()
        val run = runEngine(app, engine(clock), clock)
        for (c in run.acts.flatMap { it.ops }.filterIsInstance<Op.Click>()) {
            val n = c.target.guardNode.bounds
            if (n.centerY < view.top || n.centerY >= view.bottom) assertFalse("appui de secours permis : $n", c.allowTapFallback)
        }
    }

    /**
     * Relecture sécurité du 10/12 : « Save changes » d'un formulaire de compte (hors boîte de dialogue de cookies)
     * n'est jamais une validation. Avant : interrupteur « Personalised ads » décoché puis « Save changes » touché.
     */
    @Test
    fun `Save changes d'un ecran de compte - jamais reconnu, rien n'est touche`() {
        val app = object : FakeApp("com.example.app") {
            override fun build(): SnapshotNode = Tree.window(
                Tree.text("Account settings"),
                Tree.group(
                    Tree.text("Privacy"),
                    Tree.text("Share my data with partners for personalised ads and cookies"),
                    Tree.switch("Personalised ads", true),
                    Tree.button("Save changes"),
                ),
            )
        }
        val clock = FakeClock()
        val r = runEngine(app, engine(clock), clock)
        assertTrue("actions : ${r.acts.map { it.description }}", r.acts.isEmpty())
        assertTrue(app.clickedLabels.isEmpty())
    }

    /**
     * Relecture sécurité du 10/12 : une boîte qui ne contient qu'une acceptation (« Accept all ») ne prend pas
     * l'analyse pour elle ; le « Reject all » placé à côté reste reconnu, comme avant.
     */
    @Test
    fun `boite avec seulement Accept all - le Reject all d'a cote reste reconnu`() {
        Tree.reset()
        val dialog = Tree.node(
            "android.app.Dialog", bounds = Bounds(40, 600, 1040, 1300),
            children = listOf(
                Tree.node("android.widget.TextView", text = "We and our partners use cookies for personalised ads and content.", bounds = Bounds(60, 620, 1020, 900)),
                Tree.node("android.widget.Button", text = "Accept all", clickable = true, bounds = Bounds(60, 1150, 1020, 1250)),
            ),
        )
        val root = Tree.node(
            "android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400),
            children = listOf(
                dialog,
                Tree.node("android.widget.Button", text = "Reject all", clickable = true, bounds = Bounds(60, 1320, 520, 1420)),
                Tree.node("android.widget.Button", text = "Manage options", clickable = true, bounds = Bounds(560, 1320, 1020, 1420)),
            ),
        ).assignKeys()
        val a = ScreenAnalyzer(rules).analyze(root)
        assertTrue("boutons : ${a.buttons.map { it.kind to it.label }}", a.buttons.any { it.label == "reject all" && it.target != null })
        assertTrue(a.buttons(ButtonKind.ACCEPT).all { it.target == null })
    }

    /**
     * Relecture sécurité du 10/12 : la relecture de la cible juste avant le clic (service Android) lit le libellé
     * avec la même règle que l'analyse ([labelTexts]). Sans elle, « Reject » passait pour « libellé modifié ».
     */
    @Test
    fun `relecture avant clic - meme libelle que l'analyse`() {
        val root = CaptureReplay.load(path).second
        val reject = root.walk().first { (it.viewId ?: "").endsWith("_Analytics_reject") }
        val guard = SafetyGuard(rules)
        val live = TargetCheck.Live(
            packageName = "com.android.chrome",
            texts = labelTexts(reject.text, reject.contentDescription, reject.supplementalDescription, reject.isClickable || reject.isCheckable),
            bounds = reject.bounds, windowOnTop = true,
        )
        assertEquals(null, TargetCheck.mismatch("com.android.chrome", reject, live, guard, forGesture = false))
        // Sans la description complémentaire, le libellé relu serait vide : différent de l'analyse, aucun clic.
        val blind = live.copy(texts = emptyList())
        assertNotNull(TargetCheck.mismatch("com.android.chrome", reject, blind, guard, forGesture = false))
    }

    /** L'appui aux coordonnées voit aussi un « Accept » nommé seulement dans la description complémentaire. */
    @Test
    fun `appui aux coordonnees - Accept nomme seulement en description complementaire bloque l'appui`() {
        val row = SnapshotNode("android.view.View", bounds = Bounds(0, 0, 600, 100))
        val target = SnapshotNode("android.widget.Button", text = "Reject", isClickable = true, bounds = Bounds(0, 0, 300, 100))
        val over = SnapshotNode("android.view.View", supplementalDescription = "Accept all", bounds = Bounds(100, 0, 300, 100))
        row.addChild(target)
        row.addChild(over)
        val window = SnapshotNode("android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400))
        window.addChild(row)
        window.assignKeys()
        val conflict = TargetCheck.tapConflict(target, 200, 50, SafetyGuard(rules))
        assertNotNull(conflict)
        assertTrue(conflict!!, conflict.contains("texte interdit"))
    }

    private fun box(vararg inside: SnapshotNode): SnapshotNode {
        val dialog = SnapshotNode("android.app.AlertDialog", bounds = Bounds(40, 400, 1040, 1200))
        dialog.addChild(SnapshotNode("android.widget.TextView", text = "We and our partners use cookies for personalised ads. Manage your privacy choices.", bounds = Bounds(60, 410, 1020, 490)))
        inside.forEach { dialog.addChild(it) }
        val root = SnapshotNode("android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400))
        root.addChild(dialog)
        return root.assignKeys()
    }

    /** Contre-relecture du 10/12 : un interrupteur placé sous la boîte n'a pas d'appui de secours non plus. */
    @Test
    fun `interrupteur sous la boite - aucun appui aux coordonnees`() {
        val list = SnapshotNode("android.widget.ScrollView", isScrollable = true, bounds = Bounds(60, 500, 1020, 1000))
        list.addChild(SnapshotNode("android.widget.Switch", text = "Analytics", isClickable = true, isCheckable = true, isChecked = true, bounds = Bounds(60, 600, 1020, 680)))
        list.addChild(SnapshotNode("android.widget.Switch", text = "Advertising", isClickable = true, isCheckable = true, isChecked = true, bounds = Bounds(60, 1500, 1020, 1580)))
        val root = box(list, SnapshotNode("android.widget.Button", text = "Save my choices", isClickable = true, bounds = Bounds(60, 1100, 1020, 1180)))
        val a = ScreenAnalyzer(rules).analyze(root)
        val byLabel = a.checkedToggles.associateBy { it.label }
        assertEquals("interrupteurs : ${a.checkedToggles.map { it.label }}", setOf("analytics", "advertising"), byLabel.keys)
        assertFalse(byLabel.getValue("analytics").noTapFallback)
        assertTrue(byLabel.getValue("advertising").noTapFallback)
    }

    /** Contre-relecture du 10/12 : boîte dont le panneau a déjà sa validation, radio « Reject » sous la boîte. */
    @Test
    fun `boite avec sa propre validation - radio sous la boite sans appui aux coordonnees`() {
        val group = SnapshotNode("android.widget.RadioGroup", bounds = Bounds(60, 1450, 1020, 1550))
        group.addChild(SnapshotNode("android.widget.RadioButton", text = "Accept", isClickable = true, isCheckable = true, isChecked = true, bounds = Bounds(60, 1450, 400, 1550)))
        group.addChild(SnapshotNode("android.widget.RadioButton", text = "Reject", isClickable = true, isCheckable = true, bounds = Bounds(420, 1450, 800, 1550)))
        val root = box(group, SnapshotNode("android.widget.Button", text = "Save my preferences", isClickable = true, bounds = Bounds(60, 1100, 1020, 1180)))
        val a = ScreenAnalyzer(rules).analyze(root)
        val reject = a.buttons(ButtonKind.RADIO_REFUSE)
        assertEquals("boutons : ${a.buttons.map { it.kind to it.label }}", 1, reject.size)
        assertTrue(reject.single().noTapFallback)
    }

    /** Contre-relecture du 10/12 : le titre de la page (description complémentaire de la WebView) ne bloque pas tout. */
    @Test
    fun `titre de page Accept dans la WebView - l'appui sur Reject reste possible`() {
        val web = SnapshotNode("android.webkit.WebView", supplementalDescription = "Accept the invitation · GitHub", bounds = Bounds(0, 0, 1080, 2000))
        val row = SnapshotNode("android.view.View", bounds = Bounds(0, 100, 1080, 200))
        val radio = SnapshotNode("android.widget.RadioButton", isClickable = true, isCheckable = true, supplementalDescription = "Reject", bounds = Bounds(0, 100, 300, 200))
        row.addChild(radio)
        web.addChild(row)
        val root = SnapshotNode("android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400))
        root.addChild(web)
        root.assignKeys()
        assertEquals(null, TargetCheck.tapConflict(radio, 150, 150, SafetyGuard(rules)))
    }
}
