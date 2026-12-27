package fr.cyrava.core

import fr.cyrava.core.Tree.node
import fr.cyrava.core.Tree.text
import fr.cyrava.core.Tree.window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Relecture sécurité du 27/12 (PR 52). Règle du propriétaire : sur Didomi, dans une appli comme sur le web, tout décocher,
 * relire, puis « Enregistrer » ; jamais le « Refuser tout » du site, quels que soient son libellé, l'écran de départ ou
 * la page affichée. Fenêtres entièrement simulées.
 */
class DidomiAppli27DecTest {
    private val rules = TestRules.rules
    private val purposes = listOf("Mesure d'audience", "Publicités personnalisées")

    /**
     * Premier écran sans repère Didomi ([notice]), préférences, puis page des partenaires sans identifiant Didomi
     * ([partners]). [neutral] : lignes « Non spécifié ». [lateMs] : liste vide pendant ce temps après l'ouverture.
     */
    private inner class Appli(
        val clock: FakeClock,
        val notice: Boolean = false,
        val refuse: String = "Refuser tout",
        val save: String = "Enregistrer",
        val neutral: Set<Int> = emptySet(),
        val neutralText: String = "Non spécifié",
        val neutralCheckable: Boolean = false,
        val lateMs: Long = 0L,
        val partners: Boolean = false,
        val partnerNeutral: Boolean = false,
        val blockedScroll: Boolean = false,
        val truncated: Boolean = false,
    ) : FakeApp("fr.exemple.annonces") {
        private var page = if (notice) "premier" else "preferences"
        private var openedAt = clock.now
        val on = BooleanArray(2) { true }
        val partnerOn = BooleanArray(3) { true }
        val events = mutableListOf<String>()

        private fun id(name: String) = "fr.exemple.annonces:id/$name"
        override fun scrollIsBlocked(container: UiNode) = blockedScroll

        private fun button(label: String, viewId: String?, top: Int) = node(
            "android.widget.Button", text = label, viewId = viewId, clickable = true, bounds = Bounds(60, top, 1020, top + 100),
        )

        private fun row(i: Int, label: String, state: BooleanArray, viewId: String?, isNeutral: Boolean) = node(
            "android.view.ViewGroup", bounds = Bounds(0, 700 + 200 * i, 1080, 860 + 200 * i),
            children = listOf(
                node("android.widget.TextView", text = label, bounds = Bounds(60, 740 + 200 * i, 750, 800 + 200 * i)),
                SnapshotNode(
                    className = "android.widget.Switch", contentDescription = label, viewId = viewId, isClickable = true,
                    isCheckable = !isNeutral || neutralCheckable, isChecked = !isNeutral && state[i],
                    bounds = Bounds(760, 720 + 200 * i, 910, 840 + 200 * i), stateDescription = if (isNeutral) neutralText else null,
                ).onClick { if (isNeutral) events.add("neutre touché"); state[i] = !state[i] },
            ),
        )

        private fun sheet(vararg children: SnapshotNode?) =
            window(node("android.widget.FrameLayout", bounds = Bounds(0, 500, 1080, 2300), children = children.filterNotNull()).also { it.childrenOmitted = truncated })

        override fun build(): SnapshotNode = when (page) {
            "premier" -> sheet(
                node("android.widget.TextView", bounds = Bounds(60, 520, 1020, 900),
                    text = "Avec votre accord, nos partenaires et nous utilisons des cookies pour la publicité. Votre consentement est libre."),
                button("Paramétrer", null, 1700).onClick { page = "preferences"; openedAt = clock.now },
                button("Accepter tout", null, 2000).onClick { events.add("accepté"); page = "fin" },
            )
            "preferences" -> sheet(
                node("android.widget.TextView", text = "Vos choix concernant les traceurs, cookies et partenaires", bounds = Bounds(60, 520, 900, 600)),
                node("androidx.recyclerview.widget.RecyclerView", viewId = id("list_purposes"), bounds = Bounds(0, 690, 1080, 1600),
                    children = if (clock.now - openedAt < lateMs) emptyList() else List(2) { row(it, purposes[it], on, id("switch_holder_purpose_item"), it in neutral) }),
                if (partners) button("Voir nos partenaires", id("button_partners"), 1610).onClick { page = "partenaires" } else null,
                button(save, id("button_purposes_footer_save"), 1750).onClick { events.add("enregistré"); page = "fin" },
                button(refuse, id("button_purposes_footer_disagree"), 1900).onClick { events.add("refuser tout"); page = "fin" },
                button("Accepter tout", id("button_purposes_footer_agree"), 2050).onClick { events.add("accepté"); page = "fin" },
            )
            "partenaires" -> sheet(
                node("android.widget.TextView", text = "Nos partenaires : votre consentement, cookies", bounds = Bounds(60, 520, 900, 600)),
                node("android.widget.Button", desc = "Retour", clickable = true, bounds = Bounds(920, 520, 1020, 600)).onClick { page = "preferences" },
                node("androidx.recyclerview.widget.RecyclerView", bounds = Bounds(0, 690, 1080, 1600), scrollable = blockedScroll,
                    children = List(3) { row(it, "Partenaire ${"ABC"[it]}", partnerOn, null, partnerNeutral && it == 1) }),
                button(refuse, null, 1900).onClick { events.add("refuser tout, partenaires"); page = "preferences" },
                button("Accepter tout", null, 2050).onClick { events.add("accepté"); page = "fin" },
            )
            else -> window(text("Annonces près de chez vous"))
        }
    }

    /** Lance CYRAVA et vérifie ce qui ne doit JAMAIS arriver ; renvoie le résultat et un résumé. */
    private fun check(name: String, app: Appli): Pair<Outcome?, String> {
        val engine = RefusalEngine(rules) { app.clock.now }.apply { holdWhenUnverifiable = true; completeRefusal = true }
        val acts = mutableListOf<String>()
        var outcome: Outcome? = null
        for (i in 0 until 1_500) {
            when (val step = engine.next(Screen(app.packageName, app.render(), isTruncated = app.truncated))) {
                Step.Idle -> break
                is Step.Wait -> app.clock.advance(step.delayMs)
                is Step.Act -> {
                    acts.add(step.description)
                    step.ops.forEach(app::perform)
                    if (step.ops.any { it is Op.Scroll && app.scrollIsBlocked(it.container) }) engine.markNavigationBlocked()
                    app.clock.advance(250)
                }
                is Step.Done -> { outcome = step.outcome; break }
            }
        }
        val case = "$name : ${outcome?.status}, ${outcome?.reason}, $acts, ${app.events}"
        assertTrue(case, app.events.none { it.startsWith("refuser tout") || it == "accepté" || it == "neutre touché" })
        if ("enregistré" in app.events) assertTrue("enregistré sans tout décocher : $case", app.on.none { it } && app.neutral.isEmpty())
        else assertFalse("vérifié sans enregistrer : $case", outcome?.status?.isVerified == true)
        return outcome to case
    }

    private val labels = listOf(
        "Refuser tout", "Tout refuser", "Refuser", "Disagree", "Decline", "Reject all", "Rechazar", "Ablehnen", "Tout désactiver",
    )

    @Test
    fun `bouton Refuser tout, tous libelles - jamais touche`() {
        for (label in labels) for (notice in listOf(false, true)) {
            val (o, case) = check("$label, premier=$notice", FakeClock().let { Appli(it, notice = notice, refuse = label) })
            assertEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o?.status)
            check("$label, neutres, premier=$notice", FakeClock().let { Appli(it, notice = notice, refuse = label, neutral = setOf(0, 1)) })
            check("$label, un neutre, premier=$notice", FakeClock().let { Appli(it, notice = notice, refuse = label, neutral = setOf(1)) })
            check("$label, incomplet, premier=$notice", FakeClock().let { Appli(it, notice = notice, refuse = label, truncated = true) })
            check("$label, incomplet, neutre, premier=$notice", FakeClock().let { Appli(it, notice = notice, refuse = label, truncated = true, neutral = setOf(0)) })
        }
    }

    @Test
    fun `page des partenaires sans identifiant Didomi - jamais son Refuser tout`() {
        for (label in labels - "Tout désactiver") for (notice in listOf(false, true)) for (neutral in listOf(false, true)) for (blocked in listOf(false, true))
            check("$label, premier=$notice, neutre=$neutral, bloqué=$blocked", FakeClock().let {
                Appli(it, notice = notice, refuse = label, partners = true, partnerNeutral = neutral, blockedScroll = blocked)
            })
    }

    @Test
    fun `liste vide et bouton de validation inconnu - jamais Refuser tout`() {
        for (notice in listOf(false, true)) for (late in listOf(600L, 1_000_000L)) for (truncated in listOf(false, true))
            check("premier=$notice, vide $late ms, incomplet=$truncated", FakeClock().let {
                Appli(it, notice = notice, save = "Garder ainsi", lateMs = late, truncated = truncated)
            })
    }

    /** La liste se remplit après l'ouverture des préférences par « Paramétrer » : attendre, puis tout décocher. */
    @Test
    fun `liste en retard apres Parametrer - attendue, puis tout est decoche`() {
        for (notice in listOf(false, true)) for (late in listOf(300L, 600L, 1_200L)) {
            val (o, case) = check("premier=$notice, $late ms", FakeClock().let { Appli(it, notice = notice, lateMs = late) })
            assertEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o?.status)
        }
    }

    /** État neutre dans une autre langue, sur un interrupteur annoncé cochable et non coché : jamais lu « désactivé ». */
    @Test
    fun `etat neutre dans d'autres langues - rien n'est enregistre`() {
        for (t in listOf("Non spécifié", "Not specified", "No especificado", "Sin especificar", "Nicht angegeben", "Nicht festgelegt", "Non specificato", "Não especificado", "Niet opgegeven", "Non défini", "Neutre")) {
            assertTrue(t, rules.isIndeterminateDescription(t))
            val (o, case) = check(t, FakeClock().let { Appli(it, neutral = setOf(1), neutralText = t, neutralCheckable = true) })
            assertNotEquals(case, OutcomeStatus.OPTIONS_SUCCESS, o?.status)
        }
    }
}
