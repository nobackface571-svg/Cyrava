package fr.cyrava.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import fr.cyrava.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Animation de mise à jour du Centre de diagnostic (09/12/2026) : montrée UNE seule fois par version,
 * uniquement après une mise à jour (jamais à la première installation), uniquement dans le diagnostic.
 * Le numéro de version déjà animé est rangé dans un petit fichier de préférences à part, avec la
 * demande « revoir l'animation » ;
 * ce fichier n'entre ni dans la sauvegarde des réglages ni dans les exports.
 */
object UpdateIntro {
    private const val PREFS = "cyrava_animation_maj"
    private const val KEY = "derniere_version_animee"
    private const val KEY_REPLAY = "revoir"

    /** Demandé dans les réglages : l'animation repasse à la prochaine ouverture du Centre de diagnostic. */
    fun replayNext(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_REPLAY, true) }

    /**
     * Vrai si l'animation doit être montrée maintenant. Elle passe une fois par mise à jour installée :
     * la clé retenue est la version + la date de cette mise à jour, car les APK signés gardent le même
     * numéro (ex. 1.1.0-beta.4) d'une compilation à l'autre ; avec le numéro seul, la 2e mise à jour
     * du même numéro n'avait plus d'animation (constaté le 09/12/2026). Marquée vue tout de suite :
     * même interrompue, elle ne revient qu'à la mise à jour suivante. Jamais après une 1re installation.
     */
    fun consume(context: Context, version: String): Boolean {
        val replay = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (replay.getBoolean(KEY_REPLAY, false)) {
            replay.edit { putBoolean(KEY_REPLAY, false) }
            return true
        }
        val info = packageInfo(context) ?: return false
        if (info.lastUpdateTime <= info.firstInstallTime) return false
        val key = "$version@${info.lastUpdateTime}"
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY, null) == key) return false
        prefs.edit { putString(KEY, key) }
        return true
    }

    @Suppress("DEPRECATION") // getPackageInfo(String, Int) : suffisant pour lire ses propres dates.
    private fun packageInfo(context: Context): PackageInfo? = try {
        context.packageManager.getPackageInfo(context.packageName, 0)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** Vérification réelle : l'appli ne détient pas la permission Internet. */
    fun hasNoInternet(context: Context): Boolean =
        context.packageManager.checkPermission(Manifest.permission.INTERNET, context.packageName) !=
            PackageManager.PERMISSION_GRANTED
}

/** Une ligne de contrôle de l'animation : [ok] doit venir d'une observation réelle, jamais d'une valeur fixe. */
data class IntroCheck(val label: String, val ok: Boolean, val value: String? = null)

private val IntroBlue = Color(0xFF3FC3FF)
private val IntroGold = Color(0xFFF2C25A)
private val IntroMuted = Color(0xFFA9BFCD)
private val IntroText = Color(0xFFEFF7FB)

/**
 * Écran d'animation : anneau lumineux, emblème, balayage radar, puis les contrôles un par un.
 * « PRÊT » n'apparaît que si tous les contrôles sont bons, sinon « À VÉRIFIER ».
 * Le bouton « Passer » l'arrête à tout moment. Avec les animations désactivées dans Android,
 * Compose affiche directement l'état final.
 */
@Composable
fun UpdateIntroOverlay(
    version: String,
    checks: List<IntroCheck>,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Vidéo du phénix et envol dessiné retirés le 12/12/2026 (jugés moins réussis que la suite) :
    // l'animation commence directement par l'anneau, l'emblème et les contrôles.
    val ring = remember { Animatable(0f) }
    val logo = remember { Animatable(0f) }
    val sweep = remember { Animatable(0f) }
    val sweepAlpha = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val lines = remember { List(MAX_LINES) { Animatable(0f) } }
    val ready = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val finish by rememberUpdatedState(onFinished)
    val halo by rememberInfiniteTransition(label = "halo").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 800), RepeatMode.Reverse),
        label = "halo",
    )

    LaunchedEffect(Unit) {
        // Anneau, emblème, balayage, contrôles, « PRÊT ».
        coroutineScope {
            launch { ring.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
            launch { delay(300); logo.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
            launch {
                delay(800)
                sweepAlpha.animateTo(1f, tween(300))
            }
            launch {
                delay(800)
                sweep.animateTo(2f, tween(2200, easing = LinearEasing))
                sweepAlpha.animateTo(0f, tween(300))
            }
            launch { delay(1100); title.animateTo(1f, tween(450)) }
            lines.forEachIndexed { i, a -> launch { delay(1600L + 400L * i); a.animateTo(1f, tween(450)) } }
            launch { delay(1600L + 400L * MAX_LINES + 300L); ready.animateTo(1f, tween(700)) }
        }
        delay(700)
        fade.animateTo(0f, tween(500))
        finish()
    }

    val allOk = checks.all { it.ok }
    Box(
        modifier = modifier
            .graphicsLayer { alpha = fade.value }
            .background(Brush.radialGradient(listOf(Color(0xFF0D2E5E), Color(0xFF050C1C), Color(0xFF02050C))))
            // Les touches ne traversent pas l'animation vers l'écran en dessous.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        TextButton(
            onClick = onFinished,
            // Sous la barre d'état : l'animation couvre maintenant tout l'écran.
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp),
        ) { Text(stringResource(R.string.intro_skip), color = IntroMuted) }

        Column(
            modifier = Modifier.align(Alignment.Center).systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    val s = 0.6f + 0.4f * ring.value
                    drawCircle(
                        color = IntroBlue.copy(alpha = ring.value * 0.25f * halo),
                        radius = r * s,
                        style = Stroke(width = 14.dp.toPx()),
                    )
                    drawCircle(
                        color = IntroBlue.copy(alpha = ring.value),
                        radius = r * s - 1.dp.toPx(),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    drawCircle(
                        color = IntroGold.copy(alpha = ring.value * 0.6f),
                        radius = (r - 10.dp.toPx()) * s,
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                        ),
                    )
                    if (sweepAlpha.value > 0f) {
                        val inset = 4.dp.toPx()
                        rotate(sweep.value * 360f) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    0f to Color.Transparent,
                                    0.78f to Color.Transparent,
                                    1f to IntroBlue.copy(alpha = 0.55f),
                                    center = center,
                                ),
                                startAngle = 280f,
                                sweepAngle = 80f,
                                useCenter = true,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - 2 * inset, size.height - 2 * inset),
                                alpha = sweepAlpha.value,
                            )
                        }
                    }
                }
                Image(
                    painter = painterResource(R.drawable.cyrava_emblem),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(160.dp)
                        .graphicsLayer {
                            alpha = logo.value
                            val k = 0.6f + 0.4f * logo.value
                            scaleX = k
                            scaleY = k
                        }
                        .clip(CircleShape),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = title.value
                    translationY = (1f - title.value) * 8.dp.toPx()
                },
            ) {
                Text(
                    stringResource(R.string.intro_updated),
                    color = IntroMuted,
                    fontSize = 11.sp,
                    letterSpacing = 3.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.intro_version, version),
                    color = IntroBlue,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                )
            }

            Column(Modifier.width(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                checks.take(MAX_LINES).forEachIndexed { i, check ->
                    val a = lines[i].value
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.graphicsLayer {
                            alpha = a
                            translationY = (1f - a) * 8.dp.toPx()
                        },
                    ) {
                        Text(check.label, color = IntroMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        check.value?.let {
                            Text(it, color = IntroText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                        }
                        Icon(
                            painter = painterResource(if (check.ok) R.drawable.ic_check else R.drawable.ic_warning),
                            contentDescription = stringResource(if (check.ok) R.string.intro_ok else R.string.intro_not_ok),
                            tint = if (check.ok) IntroBlue else IntroGold,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Text(
                stringResource(if (allOk) R.string.intro_ready else R.string.intro_attention),
                color = IntroGold,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (3f + 7f * (1f - ready.value)).sp,
                modifier = Modifier.graphicsLayer { alpha = ready.value },
            )
        }
    }
}

private const val MAX_LINES = 4
