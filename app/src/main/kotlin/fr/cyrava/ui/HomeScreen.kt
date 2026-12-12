package fr.cyrava.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.IconButton
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import fr.cyrava.core.Policy
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import fr.cyrava.R
import fr.cyrava.core.OutcomeStatus
import fr.cyrava.data.LogEntry
import fr.cyrava.refusBot
import fr.cyrava.service.CyravaAccessibilityService
import fr.cyrava.tile.CaptureTileService
import fr.cyrava.tile.PauseTileService
import fr.cyrava.util.SystemStatus
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Compteurs d'une période, calculés uniquement à partir de l'historique réel. */
data class PeriodStats(
    /** Interrupteurs observés désactivés avant la validation. */
    val verified: Int = 0,
    /** Bouton de refus cliqué, fenêtre fermée : enregistrement impossible à vérifier. */
    val unverified: Int = 0,
    val partial: Int = 0,
    val impossible: Int = 0,
    val observed: Int = 0,
    val interrupted: Int = 0,
) {
    val total: Int get() = verified + unverified + partial + impossible + observed + interrupted

    operator fun plus(status: OutcomeStatus): PeriodStats = when (status) {
        OutcomeStatus.OPTIONS_SUCCESS -> copy(verified = verified + 1)
        OutcomeStatus.UNVERIFIED, OutcomeStatus.DIRECT_SUCCESS -> copy(unverified = unverified + 1)
        OutcomeStatus.PARTIAL, OutcomeStatus.HANDED_OVER -> copy(partial = partial + 1)
        OutcomeStatus.IMPOSSIBLE, OutcomeStatus.INCOMPLETE_CAPTURE -> copy(impossible = impossible + 1)
        OutcomeStatus.OBSERVED -> copy(observed = observed + 1)
        OutcomeStatus.INTERRUPTED -> copy(interrupted = interrupted + 1)
    }
}

data class DayStats(val date: LocalDate, val stats: PeriodStats)

data class Dashboard(val today: PeriodStats, val week: PeriodStats, val all: PeriodStats, val days: List<DayStats>) {
    companion object {
        fun from(entries: List<LogEntry>, zone: ZoneId = ZoneId.systemDefault()): Dashboard {
            val todayDate = LocalDate.now(zone)
            val first = todayDate.minusDays(6)
            val perDay = HashMap<LocalDate, PeriodStats>()
            var all = PeriodStats()
            for (e in entries) {
                all += e.status
                val d = Instant.ofEpochMilli(e.time).atZone(zone).toLocalDate()
                if (!d.isBefore(first) && !d.isAfter(todayDate)) perDay[d] = (perDay[d] ?: PeriodStats()) + e.status
            }
            val days = (0L..6L).map { first.plusDays(it) }.map { DayStats(it, perDay[it] ?: PeriodStats()) }
            val week = days.fold(PeriodStats()) { acc, d ->
                PeriodStats(
                    acc.verified + d.stats.verified,
                    acc.unverified + d.stats.unverified,
                    acc.partial + d.stats.partial,
                    acc.impossible + d.stats.impossible,
                    acc.observed + d.stats.observed,
                    acc.interrupted + d.stats.interrupted,
                )
            }
            return Dashboard(perDay[todayDate] ?: PeriodStats(), week, all, days)
        }
    }
}

@Composable
fun HomeScreen(
    padding: PaddingValues,
    onOpenApps: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.refusBot
    val scope = rememberCoroutineScope()
    val settings by app.settings.settings.collectAsState(initial = null)
    // Écran d'information « J'accepte » avant d'ouvrir les réglages d'accessibilité (Google Play).
    val openAccessibility = rememberAccessibilityOpener()
    val running by CyravaAccessibilityService.running.collectAsState()
    val entries by app.journal.entries.collectAsState()
    val today = rememberToday()
    val dashboard = remember(entries, today) { Dashboard.from(entries) }
    val handedOver = remember(entries) { entries.count { it.status == OutcomeStatus.HANDED_OVER } }

    // Ces états système sont relus à chaque retour dans l'appli (après un passage dans les réglages).
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val a11yEnabled = remember(refresh, running) { SystemStatus.isAccessibilityEnabled(context) }
    val batteryOk = remember(refresh) { SystemStatus.isIgnoringBatteryOptimizations(context) }
    val notifOk = remember(refresh) { SystemStatus.hasNotificationPermission(context) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    val s = settings
    val count = s?.monitored?.size ?: 0
    val enabled = s?.enabled != false
    val state = when {
        s == null -> ProtectionState.LOADING
        !running && a11yEnabled -> ProtectionState.SERVICE_STOPPED
        !running -> ProtectionState.SERVICE_OFF
        !enabled -> ProtectionState.PAUSED
        count == 0 -> ProtectionState.NO_APPS
        else -> ProtectionState.ACTIVE
    }
    val (detail, actionLabel) = when (state) {
        ProtectionState.LOADING -> "" to stringResource(R.string.home_act_wait)
        ProtectionState.SERVICE_OFF -> stringResource(R.string.home_off_detail) to stringResource(R.string.home_off_action)
        ProtectionState.SERVICE_STOPPED -> stringResource(R.string.home_stopped_detail) to stringResource(R.string.home_stopped_action)
        ProtectionState.PAUSED -> stringResource(R.string.home_paused_detail) to stringResource(R.string.home_paused_action)
        ProtectionState.NO_APPS -> stringResource(R.string.home_no_apps_detail) to stringResource(R.string.home_no_apps_action)
        ProtectionState.ACTIVE -> stringResource(R.string.home_active_detail) to stringResource(R.string.home_active_action)
    }
    val primaryAction: () -> Unit = {
        when (state) {
            ProtectionState.LOADING -> Unit
            ProtectionState.SERVICE_OFF, ProtectionState.SERVICE_STOPPED -> openAccessibility()
            ProtectionState.PAUSED -> scope.launch { app.settings.setEnabled(true) }
            ProtectionState.NO_APPS -> onOpenApps()
            ProtectionState.ACTIVE -> scope.launch { app.settings.setEnabled(false) }
        }
    }
    val pending = buildList {
        if (!running) add("service")
        if (count == 0) add("applis")
        if (!batteryOk) add("batterie")
        if (!notifOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add("notifications")
    }
    val scheme = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = padding.calculateTopPadding() + 14.dp,
            bottom = padding.calculateBottomPadding() + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // --- En-tête : emblème, nom en or, bouton Réglages ------------------------------------
        item(key = "entete") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CyravaEmblem(size = 38.dp)
                Spacer(Modifier.width(10.dp))
                BrandTitle("CYRAVA", fontSize = 20.sp, letterSpacing = 4.sp, modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.surfaceContainerLow)
                        .border(1.dp, scheme.primary.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_settings),
                        contentDescription = stringResource(R.string.tab_settings),
                        tint = scheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // --- Emblème de protection, état et bouton principal ------------------------------------
        item(key = "protection") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                HudFrame(
                    running = running,
                    batteryOk = batteryOk,
                    profile = s?.policy?.text(),
                    appCount = if (s != null) count else null,
                ) {
                    EmblemOrb(state = state, actionLabel = actionLabel, onClick = primaryAction)
                }
                Spacer(Modifier.height(10.dp))
                BrandTitle(
                    stringResource(state.titleRes),
                    fontSize = 21.sp,
                    letterSpacing = 1.sp,
                    color = if (state == ProtectionState.ACTIVE) scheme.primary else state.accent,
                    textAlign = TextAlign.Center,
                    glow = state == ProtectionState.ACTIVE,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                val line = if (state == ProtectionState.ACTIVE && s != null) {
                    stringResource(R.string.home_status_profile, s.policy.text())
                } else {
                    detail
                }
                if (line.isNotEmpty()) {
                    Text(line, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                if (s != null) {
                    Text(
                        when (count) {
                            0 -> stringResource(R.string.home_count_0)
                            1 -> stringResource(R.string.home_count_1)
                            else -> stringResource(R.string.home_count_n, count)
                        } + if (s.observedApps.isNotEmpty()) stringResource(R.string.home_observed, s.observedApps.size) else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(14.dp))
                val gold = scheme.tertiary
                // Bouton principal et arrêt d'urgence côte à côte, coins « cockpit » (maquette HUD du 12/12/2026).
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                ) {
                    val showEmergency = enabled && s != null
                    OutlinedButton(
                        onClick = primaryAction,
                        enabled = state != ProtectionState.LOADING,
                        shape = HudShape,
                        border = BorderStroke(1.5.dp, gold),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = gold.copy(alpha = 0.12f), contentColor = gold),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(if (showEmergency) Modifier.weight(1f) else Modifier),
                    ) {
                        Text(actionLabel, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
                    }
                    if (showEmergency) {
                        val emergencyToast = stringResource(R.string.home_emergency_toast)
                        OutlinedButton(
                            onClick = {
                                val service = CyravaAccessibilityService.instance
                                if (service != null) service.emergencyStop() else scope.launch { app.settings.setEnabled(false) }
                                Toast.makeText(context, emergencyToast, Toast.LENGTH_LONG).show()
                            },
                            shape = HudShapeMirror,
                            border = BorderStroke(1.5.dp, CyravaColors.Red),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = CyravaColors.Red.copy(alpha = 0.10f),
                                contentColor = CyravaColors.Red,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .weight(1f),
                        ) {
                            Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.home_emergency),
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }

        // --- Trois chiffres clés (historique réel uniquement) ------------------------------------
        item(key = "chiffres") {
            // Jauges : part de chaque chiffre dans les fenêtres traitées, toujours calculée sur l'historique réel
            // (aucune fenêtre traitée : jauges vides).
            val windows = dashboard.all.total - dashboard.all.observed
            fun share(n: Int): Float = if (windows > 0) n.toFloat() / windows else 0f
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile(
                    value = "$windows",
                    label = stringResource(R.string.home_tile_windows),
                    accent = scheme.primary,
                    progress = if (windows > 0) 1f else 0f,
                    modifier = Modifier.weight(1f),
                )
                // Seulement les refus observés (interrupteurs vus désactivés) : jamais les refus non vérifiables.
                StatTile(
                    value = "${dashboard.all.verified}",
                    label = stringResource(R.string.home_tile_verified),
                    accent = scheme.tertiary,
                    progress = share(dashboard.all.verified),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    value = "$handedOver",
                    label = stringResource(R.string.home_tile_handover),
                    accent = cyravaRed(),
                    progress = share(handedOver),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // --- Profil (même réglage que Réglages › Profil de refus) ---------------------------------
        item(key = "profil") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(stringResource(R.string.home_profile_label))
                SegmentedChoice(
                    options = Policy.entries.map { it to it.text() },
                    selected = s?.policy,
                    onSelect = { p -> scope.launch { app.settings.setPolicy(p) } },
                    enabled = s != null,
                )
            }
        }

        // --- À régler (seulement s'il manque quelque chose) ---------------------------------------
        if (s != null && pending.isNotEmpty()) {
            item(key = "reglages-systeme") {
                SectionCard(
                    title = stringResource(R.string.home_todo, pending.size),
                    icon = R.drawable.ic_warning,
                ) {
                    if (!running) {
                        ChecklistRow(
                            title = stringResource(R.string.home_a11y_t),
                            detail = if (a11yEnabled) stringResource(R.string.home_a11y_stopped) else stringResource(R.string.home_a11y_off),
                            ok = false,
                            actionLabel = stringResource(R.string.home_a11y_action),
                            onAction = { openAccessibility() },
                        )
                    }
                    if (count == 0) {
                        ChecklistRow(
                            title = stringResource(R.string.home_apps_t),
                            detail = stringResource(R.string.home_apps_none),
                            ok = false,
                            actionLabel = stringResource(R.string.home_apps_choose),
                            onAction = onOpenApps,
                        )
                    }
                    if (!batteryOk) {
                        ChecklistRow(
                            title = stringResource(R.string.home_battery_t),
                            detail = stringResource(R.string.home_battery_ko),
                            ok = false,
                            actionLabel = stringResource(R.string.home_battery_action),
                            onAction = { SystemStatus.requestIgnoreBatteryOptimizations(context) },
                        )
                    }
                    if (!notifOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ChecklistRow(
                            title = stringResource(R.string.home_notif_t),
                            detail = stringResource(R.string.home_notif_ko),
                            ok = false,
                            actionLabel = stringResource(R.string.home_notif_action),
                            onAction = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        )
                    }
                }
            }
        }

        // --- Paramètres restreints (Android 13+) ------------------------------------------
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !running) {
            item(key = "parametres-restreints") { RestrictedSettingsGuide() }
        }

        // --- Dernières actions ----------------------------------------------------------------
        item(key = "derniers") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel(stringResource(R.string.home_recent), Modifier.weight(1f))
                    if (entries.isNotEmpty()) {
                        TextButton(onClick = onOpenHistory) { Text(stringResource(R.string.home_see_all_short)) }
                    }
                }
                if (entries.isEmpty()) {
                    BodyText(stringResource(R.string.home_activity_empty))
                } else {
                    entries.take(3).forEach { e -> RecentRow(e, onClick = onOpenHistory) }
                }
            }
        }

        // --- Conseils ------------------------------------------------------------------------
        item(key = "conseils") { TipsCard() }
    }
}

/**
 * Cadre « viseur » autour de l'emblème (maquette HUD du 12/12/2026) : quatre coins bleus et quatre
 * indicateurs tirés de l'état réel du téléphone et des réglages (service, batterie, profil, nombre d'applis).
 * Rien n'est inventé : tant que les réglages ne sont pas chargés, le profil et les applis affichent « — ».
 */
@Composable
private fun HudFrame(
    running: Boolean,
    batteryOk: Boolean,
    profile: String?,
    appCount: Int?,
    content: @Composable () -> Unit,
) {
    val corner = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val len = 18.dp.toPx()
            val w = 2.dp.toPx()
            val x1 = w / 2f
            val y1 = w / 2f
            val x2 = size.width - w / 2f
            val y2 = size.height - w / 2f
            listOf(
                Triple(Offset(x1, y1), Offset(x1 + len, y1), Offset(x1, y1 + len)),
                Triple(Offset(x2, y1), Offset(x2 - len, y1), Offset(x2, y1 + len)),
                Triple(Offset(x1, y2), Offset(x1 + len, y2), Offset(x1, y2 - len)),
                Triple(Offset(x2, y2), Offset(x2 - len, y2), Offset(x2, y2 - len)),
            ).forEach { (c, h, v) ->
                drawLine(corner, c, h, strokeWidth = w, cap = StrokeCap.Round)
                drawLine(corner, c, v, strokeWidth = w, cap = StrokeCap.Round)
            }
        }
        Box(Modifier.padding(vertical = 6.dp)) { content() }
        HudReadout(
            stringResource(R.string.hud_service),
            stringResource(if (running) R.string.hud_on else R.string.hud_off),
            if (running) cyravaGreen() else cyravaRed(),
            Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 24.dp),
        )
        HudReadout(
            stringResource(R.string.hud_battery),
            stringResource(if (batteryOk) R.string.hud_ok else R.string.hud_todo),
            if (batteryOk) cyravaGreen() else cyravaGold(),
            Modifier.align(Alignment.TopEnd).padding(end = 10.dp, top = 24.dp),
            end = true,
        )
        HudReadout(
            stringResource(R.string.hud_profile),
            profile ?: "—",
            cyravaGold(),
            Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 24.dp),
        )
        HudReadout(
            stringResource(R.string.hud_apps),
            appCount?.toString() ?: "—",
            MaterialTheme.colorScheme.primary,
            Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 24.dp),
            end = true,
        )
    }
}

/** Petit indicateur du viseur : intitulé en capitales, valeur colorée dessous. */
@Composable
private fun HudReadout(label: String, value: String, color: Color, modifier: Modifier = Modifier, end: Boolean = false) {
    Column(
        modifier = modifier.widthIn(max = 84.dp),
        horizontalAlignment = if (end) Alignment.End else Alignment.Start,
    ) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            value.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (end) TextAlign.End else TextAlign.Start,
        )
    }
}

/** Ligne compacte « Dernières actions » : bouclier coloré selon le résultat, appli, résultat, heure. */
@Composable
private fun RecentRow(e: LogEntry, onClick: () -> Unit) {
    val res = LocalResources.current
    val color = statusColor(e.status)
    val zone = ZoneId.systemDefault()
    val at = Instant.ofEpochMilli(e.time).atZone(zone)
    val locale = LocalConfiguration.current.locales.get(0)
    val time = if (at.toLocalDate() == LocalDate.now(zone)) {
        at.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    } else {
        at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClickLabel = stringResource(R.string.home_see_all), onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_shield),
            contentDescription = e.status.text(),
            tint = color,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.appName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(e.summaryText(res), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Spacer(Modifier.width(8.dp))
        Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Tuiles de réglages rapides et avertissement anti-triche, repliables pour alléger l'accueil. */
@Composable
private fun TipsCard() {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionCard(title = stringResource(R.string.home_tips), icon = R.drawable.ic_capture) {
        BodyText(stringResource(R.string.home_tips_anticheat))
        if (expanded) {
            BodyText(stringResource(R.string.home_tips_tiles))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && context is Activity) {
                val captureName = stringResource(R.string.tile_capture_name)
                OutlinedButton(
                    onClick = { SystemStatus.requestAddTile(context, PauseTileService::class.java, "CYRAVA", R.drawable.ic_shield) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.home_tile_add_pause)) }
                OutlinedButton(
                    onClick = { SystemStatus.requestAddTile(context, CaptureTileService::class.java, captureName, R.drawable.ic_capture) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.home_tile_add_capture)) }
            } else {
                BodyText(stringResource(R.string.home_tiles_manual))
            }
        }
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) stringResource(R.string.home_tiles_hide) else stringResource(R.string.home_tiles_show))
        }
    }
}

@Composable
private fun RestrictedSettingsGuide() {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(true) }
    SectionCard(title = stringResource(R.string.restricted_title), icon = R.drawable.ic_info, tone = CardTone.WARNING) {
        BodyText(stringResource(R.string.restricted_intro))
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                NumberedStep(1, stringResource(R.string.restricted_1))
                NumberedStep(2, stringResource(R.string.restricted_2))
                NumberedStep(3, stringResource(R.string.restricted_3))
                NumberedStep(4, stringResource(R.string.restricted_4))
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
        Button(onClick = { SystemStatus.openAppDetails(context) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.restricted_open))
        }
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) stringResource(R.string.restricted_hide) else stringResource(R.string.restricted_show))
        }
    }
}
