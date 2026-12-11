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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
 * Fond de toutes les pages : halo bleu nuit en haut de l'écran (maquette du 09/12/2026).
 * En thème clair, fond uni du thème.
 */
@Composable
fun CyravaBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val dark = isCyravaDark()
    val base = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier.drawBehind {
            drawRect(base)
            if (dark) {
                drawRect(
                    Brush.radialGradient(
                        0f to CyravaColors.Deep,
                        0.45f to CyravaColors.Navy,
                        1f to CyravaColors.Night.copy(alpha = 0f),
                        center = Offset(size.width / 2f, 0f),
                        radius = size.maxDimension * 0.8f,
                    ),
                )
            }
        },
        content = content,
    )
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
) {
    Text(
        text.uppercase(),
        modifier = modifier,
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
    size: Dp = 196.dp,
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
            drawCircle(color = ring, radius = r - 12.dp.toPx(), style = Stroke(width = 2.dp.toPx()))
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
                drawCircle(
                    color = gold.copy(alpha = 0.55f),
                    radius = r - 24.dp.toPx(),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
                    ),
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
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surfaceContainerLowest)
            .border(1.dp, scheme.primary.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val shape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .then(if (on) Modifier.background(gold.copy(alpha = 0.14f)).border(1.dp, gold, shape) else Modifier)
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

/** Tuile chiffrée : grand nombre, libellé dessous. Les nombres viennent toujours de l'historique réel. */
@Composable
fun StatTile(value: String, label: String, accent: Color, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.primary.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 22.sp, color = accent)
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
