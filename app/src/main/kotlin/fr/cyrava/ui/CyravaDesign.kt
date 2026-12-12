package fr.cyrava.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.cyrava.R

/** Couleurs de marque CYRAVA (icône : bleu électrique et or), identiques en thème clair et sombre. */
object CyravaColors {
    val Night = Color(0xFF03070F)
    val Navy = Color(0xFF061128)
    val Deep = Color(0xFF0C2A55)
    val Cyan = Color(0xFF3FC3FF)
    val Gold = Color(0xFFF2C25A)
    val Green = Color(0xFF4ADE9B)
    val Red = Color(0xFFFF6B6B)
    val Text = Color(0xFFE8F1FF)
    val TextMuted = Color(0xFF9FB3D4)
}

/** Vrai quand le thème affiché est sombre (fond de la maquette). */
@Composable
fun isCyravaDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/*
 * Couleurs pour du TEXTE vert / or / rouge (relecture CodeRabbit, PR 38, 12/12/2026) : les couleurs vives
 * de la maquette sont gardées en thème sombre ; en thème clair, elles deviennent illisibles sur fond
 * clair (contraste 1,5 à 2,6 pour 1), d'où des teintes foncées (contraste 5 à 6 pour 1).
 */
@Composable
fun cyravaGreen(): Color = if (isCyravaDark()) CyravaColors.Green else Color(0xFF0F7A4A)

@Composable
fun cyravaGold(): Color = if (isCyravaDark()) CyravaColors.Gold else Color(0xFF8A5A00)

@Composable
fun cyravaRed(): Color = if (isCyravaDark()) CyravaColors.Red else Color(0xFFB3261E)

/**
 * Date du jour, relue au retour dans l'appli et à chaque minuit (relecture CodeRabbit, PR 38) : sert de
 * clé aux calculs « 7 derniers jours » / « aujourd'hui », sinon ils restent sur la veille après minuit.
 */
@Composable
fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now() }
    LaunchedEffect(today) {
        val zone = ZoneId.systemDefault()
        val nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        delay((nextMidnight - System.currentTimeMillis()).coerceAtLeast(1_000L))
        today = LocalDate.now()
    }
    return today
}

/**
 * Calque plein écran posé au-dessus de toute l'appli, barre d'onglets comprise (animation de mise à jour
 * du Centre de diagnostic). Fourni par [MainScreen] ; null ailleurs.
 */
val LocalFullScreenLayer = staticCompositionLocalOf<MutableState<(@Composable () -> Unit)?>?> { null }

/** État de protection affiché sur l'accueil, dans l'ordre de priorité des problèmes. */
enum class ProtectionState(@StringRes val titleRes: Int, val accent: Color) {
    LOADING(R.string.home_state_loading, CyravaColors.TextMuted),
    SERVICE_OFF(R.string.home_state_off, CyravaColors.Red),
    SERVICE_STOPPED(R.string.home_state_stopped, CyravaColors.Red),
    NO_APPS(R.string.home_state_no_apps, CyravaColors.Gold),
    PAUSED(R.string.home_state_paused, CyravaColors.TextMuted),
    ACTIVE(R.string.home_state_active, CyravaColors.Cyan),
}

/**
 * Coins « cockpit » (maquette HUD du 12/12/2026) : deux coins presque droits, deux coins arrondis.
 * [HudShape] et [HudShapeMirror] alternent pour donner un rythme aux cartes et aux boutons.
 */
val HudShape = RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 4.dp, bottomStart = 18.dp)
val HudShapeMirror = RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomEnd = 18.dp, bottomStart = 4.dp)
private val HudShapeSmall = RoundedCornerShape(topStart = 3.dp, topEnd = 14.dp, bottomEnd = 3.dp, bottomStart = 14.dp)

/**
 * Fond de toutes les pages : halo bleu nuit en haut de l'écran (maquette du 09/12/2026) et, depuis la
 * maquette HUD du 12/12/2026, une fine grille en nid d'abeilles. En thème clair, fond uni du thème.
 * Le tracé de la grille est préparé une seule fois par taille d'écran (drawWithCache), pas à chaque image.
 */
@Composable
fun CyravaBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val dark = isCyravaDark()
    val base = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier.drawWithCache {
            val halo = Brush.radialGradient(
                0f to CyravaColors.Deep,
                0.45f to CyravaColors.Navy,
                1f to CyravaColors.Night.copy(alpha = 0f),
                center = Offset(size.width / 2f, 0f),
                radius = size.maxDimension * 0.8f,
            )
            val grid = if (dark) hexGrid(size, 28.dp.toPx(), 48.dp.toPx()) else null
            val gridStroke = Stroke(width = 0.6.dp.toPx())
            onDrawBehind {
                drawRect(base)
                if (dark) {
                    drawRect(halo)
                    if (grid != null) drawPath(grid, color = Color(0xFF1E6BFF).copy(alpha = 0.16f), style = gridStroke)
                }
            }
        },
        content = content,
    )
}

/** Grille en nid d'abeilles : un motif de [w]×[h] répété sur toute la surface. */
private fun hexGrid(area: Size, w: Float, h: Float): Path {
    val path = Path()
    if (w <= 0f || h <= 0f) return path
    var y = 0f
    while (y < area.height) {
        var x = 0f
        while (x < area.width) {
            val hw = w / 2f
            val q = h / 6f
            path.moveTo(x + hw, y)
            path.lineTo(x + w, y + q)
            path.lineTo(x + w, y + 3 * q)
            path.lineTo(x + hw, y + 4 * q)
            path.lineTo(x, y + 3 * q)
            path.lineTo(x, y + q)
            path.close()
            path.moveTo(x + hw, y + 4 * q)
            path.lineTo(x + hw, y + h)
            x += w
        }
        y += h
    }
    return path
}

/** Titre de marque : capitales très grasses et espacées, en or (police du téléphone). */
@Composable
fun BrandTitle(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 19.sp,
    letterSpacing: TextUnit = 2.sp,
    color: Color = MaterialTheme.colorScheme.tertiary,
    textAlign: TextAlign = TextAlign.Start,
    glow: Boolean = false,
) {
    Text(
        text.uppercase(),
        modifier = modifier,
        // Halo lumineux de la couleur du texte (maquette HUD du 12/12/2026), seulement en thème sombre.
        style = if (glow && isCyravaDark()) {
            LocalTextStyle.current.copy(shadow = Shadow(color = color.copy(alpha = 0.75f), blurRadius = 22f))
        } else {
            LocalTextStyle.current
        },
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = fontSize,
        letterSpacing = letterSpacing,
        color = color,
        textAlign = textAlign,
    )
}

/** Emblème CYRAVA (phénix, bouclier et œil) arrondi, avec un léger halo bleu. */
@Composable
fun CyravaEmblem(size: Dp, modifier: Modifier = Modifier, decorative: Boolean = false) {
    val glow = MaterialTheme.colorScheme.primary
    val corner = size * 0.27f
    Image(
        painter = painterResource(R.drawable.cyrava_emblem),
        contentDescription = if (decorative) null else stringResource(R.string.emblem),
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .drawBehind {
                val spread = 3.dp.toPx()
                drawRoundRect(
                    color = glow.copy(alpha = 0.35f),
                    topLeft = Offset(-spread, -spread),
                    size = Size(this.size.width + 2 * spread, this.size.height + 2 * spread),
                    cornerRadius = CornerRadius(corner.toPx() + spread),
                )
            }
            .clip(RoundedCornerShape(corner)),
    )
}

/**
 * Grand emblème de l'accueil : anneau lumineux (couleur de l'état), anneau doré en pointillés, logo au centre.
 * Le halo respire seulement quand la protection tourne vraiment. [onClick] déclenche l'action principale.
 */
@Composable
fun EmblemOrb(
    state: ProtectionState,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 210.dp,
) {
    val active = state == ProtectionState.ACTIVE
    val ring = if (state == ProtectionState.PAUSED) Color(0xFF33415C) else state.accent
    val gold = CyravaColors.Gold
    // Mouvements quand la protection tourne (09/12/2026) : halo qui respire, anneau doré qui tourne,
    // balayage radar, emblème qui flotte doucement. Tout s'arrête en pause ou si le service est coupé.
    val motion = rememberInfiniteTransition(label = "emblème")
    val breath by motion.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1600), RepeatMode.Reverse),
        label = "halo",
    )
    val spin by motion.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 14000, easing = LinearEasing), RepeatMode.Restart),
        label = "anneau",
    )
    val sweep by motion.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 3200, easing = LinearEasing), RepeatMode.Restart),
        label = "radar",
    )
    // Maquette HUD du 12/12/2026 : anneau bleu segmenté qui tourne en sens inverse et ligne de scan sur le logo.
    val spinBack by motion.animateFloat(
        initialValue = 0f,
        targetValue = -360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 22000, easing = LinearEasing), RepeatMode.Restart),
        label = "anneau extérieur",
    )
    val scan by motion.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scan",
    )
    val bob by motion.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "flotte",
    )
    val title = stringResource(state.titleRes)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClickLabel = actionLabel, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$title. $actionLabel" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val glow = if (active) breath else 0.35f
            // Halo diffus, puis anneau net.
            drawCircle(
                brush = Brush.radialGradient(
                    0.62f to Color.Transparent,
                    0.86f to ring.copy(alpha = 0.40f * glow),
                    1f to Color.Transparent,
                    center = center,
                    radius = r,
                ),
                radius = r,
            )
            // Anneau extérieur segmenté (long, court), qui tourne en sens inverse quand la protection tourne.
            rotate(if (active) spinBack else 0f) {
                drawCircle(
                    color = ring.copy(alpha = 0.9f),
                    radius = r - 5.dp.toPx(),
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(34.dp.toPx(), 10.dp.toPx(), 7.dp.toPx(), 10.dp.toPx())),
                    ),
                )
            }
            drawCircle(color = ring, radius = r - 13.dp.toPx(), style = Stroke(width = 1.5.dp.toPx()))
            if (active) {
                // Balayage radar sous l'anneau doré.
                rotate(sweep) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.80f to Color.Transparent,
                            1f to ring.copy(alpha = 0.45f),
                            center = center,
                        ),
                        radius = r - 14.dp.toPx(),
                    )
                }
            }
            rotate(if (active) spin else 0f) {
                // Graduations dorées (comme un cadran), puis un arc doré plus vif qui tourne avec elles.
                val tickR = r - 23.dp.toPx()
                drawCircle(
                    color = gold.copy(alpha = 0.7f),
                    radius = tickR,
                    style = Stroke(
                        width = 5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.5.dp.toPx(), 5.dp.toPx())),
                    ),
                )
                drawArc(
                    color = gold,
                    startAngle = -90f,
                    sweepAngle = 80f,
                    useCenter = false,
                    topLeft = Offset(center.x - tickR - 4.dp.toPx(), center.y - tickR - 4.dp.toPx()),
                    size = Size((tickR + 4.dp.toPx()) * 2, (tickR + 4.dp.toPx()) * 2),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Image(
            painter = painterResource(R.drawable.cyrava_emblem),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size * 0.66f)
                .alpha(if (active || state == ProtectionState.LOADING) 1f else 0.45f)
                .graphicsLayer {
                    if (active) {
                        translationY = bob * 3.dp.toPx()
                        val k = 1f + 0.025f * (bob + 1f) / 2f
                        scaleX = k
                        scaleY = k
                    }
                }
                .clip(CircleShape),
        )
        if (active) {
            // Ligne de scan qui balaie le logo de haut en bas (seulement quand la protection tourne).
            Canvas(
                Modifier
                    .size(size * 0.66f)
                    .clip(CircleShape),
            ) {
                val y = this.size.height * scan
                val band = 10.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.5f to CyravaColors.Cyan.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                        startY = y - band,
                        endY = y + band,
                    ),
                    topLeft = Offset(0f, y - band),
                    size = Size(this.size.width, band * 2),
                )
                drawLine(
                    color = Color(0xFFBFEFFF),
                    start = Offset(0f, y),
                    end = Offset(this.size.width, y),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
        }
    }
}

/** Sélecteur à segments façon maquette : l'option choisie est encadrée d'or. */
@Composable
fun <T> SegmentedChoice(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val gold = scheme.tertiary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(HudShape)
            .background(scheme.surfaceContainerLowest)
            .border(1.dp, scheme.primary.copy(alpha = 0.30f), HudShape)
            .padding(5.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val shape = HudShapeSmall
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .then(
                        if (on) {
                            // Choix actif : dégradé doré du haut vers le bas et bord doré net (maquette HUD).
                            Modifier
                                .background(Brush.verticalGradient(listOf(gold.copy(alpha = 0.30f), gold.copy(alpha = 0.06f))))
                                .border(1.5.dp, gold, shape)
                        } else {
                            Modifier
                        },
                    )
                    .selectable(selected = on, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(value) })
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) gold else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

/**
 * Tuile chiffrée : grand nombre, libellé dessous. Les nombres viennent toujours de l'historique réel.
 * Avec [progress] (entre 0 et 1, calculé lui aussi à partir de l'historique réel), le nombre est posé dans
 * une jauge circulaire (maquette HUD du 12/12/2026). Sans [progress], tuile simple comme avant.
 */
@Composable
fun StatTile(value: String, label: String, accent: Color, modifier: Modifier = Modifier, progress: Float? = null) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(HudShape)
            .background(scheme.surfaceContainerLow)
            .border(1.dp, accent.copy(alpha = 0.40f), HudShape)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (progress != null) {
            val track = scheme.surfaceContainerHighest
            val fraction = progress.coerceIn(0f, 1f)
            Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 5.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                    drawArc(track, -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                    if (fraction > 0f) {
                        drawArc(accent, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                }
                Text(value, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 18.sp, color = accent, maxLines = 1)
            }
        } else {
            Text(value, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 22.sp, color = accent)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

/** Petit intitulé de section (capitales espacées, gris bleuté). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        letterSpacing = 2.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Ligne de la liste « À régler » : icône d'état, texte, action. */
@Composable
fun ChecklistRow(
    title: String,
    detail: String,
    ok: Boolean,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = 2.dp).size(26.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(if (ok) R.drawable.ic_check else R.drawable.ic_warning),
                contentDescription = if (ok) stringResource(R.string.check_ok) else stringResource(R.string.check_todo),
                tint = color,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null) {
                TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) {
                    Text(actionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Jauge « radar » (maquette HUD du 12/12/2026) : cercles concentriques, balayage qui tourne, arc vert
 * de la part [fraction] (entre 0 et 1, toujours calculée sur des données réelles) et [value] au centre.
 */
@Composable
fun RadarGauge(fraction: Float, value: String, caption: String, modifier: Modifier = Modifier, size: Dp = 128.dp) {
    val scheme = MaterialTheme.colorScheme
    val grid = scheme.surfaceContainerHighest
    val sweepColor = scheme.primary
    val arc = CyravaColors.Green
    val f = fraction.coerceIn(0f, 1f)
    val motion = rememberInfiniteTransition(label = "radar")
    val sweep by motion.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 4000, easing = LinearEasing), RepeatMode.Restart),
        label = "balayage",
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val stroke = 4.dp.toPx()
            val ringR = r - stroke
            listOf(ringR, ringR * 0.68f, ringR * 0.38f).forEach { drawCircle(grid, radius = it, style = Stroke(1.dp.toPx())) }
            drawLine(grid, Offset(center.x, center.y - ringR), Offset(center.x, center.y + ringR), strokeWidth = 1.dp.toPx())
            drawLine(grid, Offset(center.x - ringR, center.y), Offset(center.x + ringR, center.y), strokeWidth = 1.dp.toPx())
            rotate(sweep) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1f to sweepColor.copy(alpha = 0.40f),
                        center = center,
                    ),
                    radius = ringR,
                )
            }
            if (f > 0f) {
                drawArc(
                    color = arc,
                    startAngle = -90f,
                    sweepAngle = 360f * f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringR, center.y - ringR),
                    size = Size(ringR * 2, ringR * 2),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 24.sp, color = scheme.onSurface, maxLines = 1)
            Text(
                caption.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                letterSpacing = 1.5.sp,
                color = arc,
                maxLines = 1,
            )
        }
    }
}

/**
 * Petit graphique en barres des 7 derniers jours (maquette HUD du 12/12/2026). [values] vient de
 * l'historique réel ; la dernière barre (aujourd'hui) est dorée. Aucune barre quand tout vaut 0.
 */
@Composable
fun WeekBars(values: List<Int>, labels: List<String>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(
        modifier = modifier.fillMaxWidth().height(86.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEachIndexed { i, v ->
            val today = i == values.lastIndex
            val color = if (today) scheme.tertiary else scheme.primary
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$v", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = if (v > 0) color else scheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(maxOf(48f * v / max, 2f).dp)
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 8.dp))
                        .background(
                            if (v > 0) Brush.verticalGradient(listOf(color, color.copy(alpha = 0.45f)))
                            else Brush.verticalGradient(listOf(scheme.surfaceContainerHighest, scheme.surfaceContainerHighest)),
                        ),
                )
                Spacer(Modifier.height(3.dp))
                Text(labels.getOrElse(i) { "" }, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = scheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}
