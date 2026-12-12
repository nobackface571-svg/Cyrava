package fr.cyrava.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import fr.cyrava.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Animation de mise à jour du Centre de diagnostic (09/12/2026) : montrée UNE seule fois par version,
 * uniquement après une mise à jour (jamais à la première installation), uniquement dans le diagnostic.
 * Le numéro de version déjà animé est rangé dans un petit fichier de préférences à part, avec le style
 * choisi (vidéo du phénix ou animation classique, 12/12/2026) et la demande « revoir l'animation » ;
 * ce fichier n'entre ni dans la sauvegarde des réglages ni dans les exports.
 */
object UpdateIntro {
    private const val PREFS = "cyrava_animation_maj"
    private const val KEY = "derniere_version_animee"
    private const val KEY_VIDEO = "style_video"
    private const val KEY_REPLAY = "revoir"

    /** Vrai : vidéo du phénix (par défaut). Faux : l'animation classique d'avant (retour en arrière). */
    fun useVideo(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_VIDEO, true)

    fun setUseVideo(context: Context, value: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_VIDEO, value) }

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
    useVideo: Boolean = false,
) {
    // Vidéo du phénix (12/12/2026) : elle remplace l'envol dessiné ; la suite (anneau, contrôles) est la même.
    var videoDone by remember { mutableStateOf(!useVideo) }
    val videoFade = remember { Animatable(1f) }
    val ring = remember { Animatable(0f) }
    val logo = remember { Animatable(0f) }
    val sweep = remember { Animatable(0f) }
    val sweepAlpha = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val lines = remember { List(MAX_LINES) { Animatable(0f) } }
    val ready = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val flight = remember { Animatable(0f) }
    // Le vrai phénix de l'appli : l'icône CYRAVA (fond transparent), pas un dessin à part.
    val emblem = ImageBitmap.imageResource(R.drawable.ic_launcher_cyrava)
    val finish by rememberUpdatedState(onFinished)
    val halo by rememberInfiniteTransition(label = "halo").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 800), RepeatMode.Reverse),
        label = "halo",
    )

    // Cycle de battement d'ailes pendant l'envol (0 → 1, puis recommence) : 0,9 s par battement.
    val wingPhase by rememberInfiniteTransition(label = "ailes").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing), RepeatMode.Restart),
        label = "ailes",
    )

    LaunchedEffect(Unit) {
        if (useVideo) {
            // 1. La vidéo se joue jusqu'au bout (au plus 15 s, même si le lecteur ne prévient jamais).
            flight.snapTo(1f)
            withTimeoutOrNull(VIDEO_MAX_MS) { snapshotFlow { videoDone }.first { it } }
            videoDone = true
            launch { videoFade.animateTo(0f, tween(600)) }
        } else {
            // 1. Le phénix part du bas de l'écran et s'envole jusqu'en haut.
            flight.animateTo(1f, tween(FLIGHT_MS, easing = FastOutSlowInEasing))
        }
        // 2. Une fois sorti de l'écran : anneau, emblème, balayage, contrôles, « PRÊT ».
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
        if (!useVideo && flight.value < 1f) {
            Canvas(Modifier.fillMaxSize()) { drawFlight(flight.value, wingPhase, emblem) }
        }
        if (useVideo && videoFade.value > 0f) {
            IntroVideo(
                onEnd = { videoDone = true },
                alpha = videoFade.value,
                modifier = Modifier.fillMaxSize(),
            )
        }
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
private const val FLIGHT_MS = 3600
private const val VIDEO_MAX_MS = 15_000L

/**
 * Lecture de la vidéo du phénix (res/raw, rien ne passe par Internet). Une TextureView plutôt qu'une
 * VideoView : elle suit la transparence (fondu de sortie). L'image remplit l'écran sans être déformée
 * (recadrage centré). Lecteur en échec ou absent : [onEnd] est appelé, l'animation continue sans vidéo.
 */
@Composable
private fun IntroVideo(onEnd: () -> Unit, alpha: Float, modifier: Modifier = Modifier) {
    val end by rememberUpdatedState(onEnd)
    val holder = remember { arrayOfNulls<MediaPlayer>(1) }
    val surface = remember { arrayOfNulls<Surface>(1) }
    DisposableEffect(Unit) {
        onDispose {
            holder[0]?.release()
            holder[0] = null
            surface[0]?.release()
            surface[0] = null
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        val mp = try {
                            MediaPlayer.create(ctx, R.raw.phenix_intro)
                        } catch (_: RuntimeException) {
                            null
                        }
                        if (mp == null) {
                            end()
                            return
                        }
                        holder[0] = mp
                        surface[0] = Surface(st).also { mp.setSurface(it) }
                        fitCenterCrop(this@apply, mp.videoWidth, mp.videoHeight)
                        mp.setOnCompletionListener { end() }
                        mp.setOnErrorListener { _, _, _ -> end(); true }
                        mp.start()
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        holder[0]?.let { fitCenterCrop(this@apply, it.videoWidth, it.videoHeight) }
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        holder[0]?.release()
                        holder[0] = null
                        surface[0]?.release()
                        surface[0] = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        update = { it.alpha = alpha },
    )
}

/** Remplit la vue avec la vidéo sans la déformer : on agrandit autant en largeur qu'en hauteur, centré. */
private fun fitCenterCrop(view: TextureView, videoW: Int, videoH: Int) {
    val w = view.width.toFloat()
    val h = view.height.toFloat()
    if (w <= 0f || h <= 0f || videoW <= 0 || videoH <= 0) return
    val s = max(w / videoW, h / videoH)
    view.setTransform(Matrix().apply { setScale(videoW * s / w, videoH * s / h, w / 2f, h / 2f) })
}

/** Position de l'oiseau à l'instant [t] (0 = sous le bas de l'écran, 1 = sorti par le haut). */
private fun DrawScope.flightPoint(t: Float, span: Float): Offset {
    val y = size.height + span - t * (size.height + 2.2f * span)
    val x = size.width / 2f + sin(t * 2f * PI.toFloat()) * span * 0.18f
    return Offset(x, y)
}

/**
 * Vol complet : traînée d'étincelles bleues et dorées, flammes, ailes de lumière qui battent,
 * puis l'emblème CYRAVA lui-même (bouclier, œil et phénix de l'icône) au centre.
 */
private fun DrawScope.drawFlight(t: Float, wingPhase: Float, emblem: ImageBitmap) {
    val span = size.minDimension * 0.42f
    for (i in 1..18) {
        val ti = t - i * 0.016f
        if (ti <= 0f) continue
        val p = flightPoint(ti, span) + Offset(0f, span * 0.35f)
        val fade = 1f - i / 19f
        val wobble = sin(i * 1.7f) * span * 0.06f * (i / 18f)
        drawCircle(
            color = (if (i % 2 == 0) IntroGold else IntroBlue).copy(alpha = 0.75f * fade),
            radius = span * 0.022f * fade + 1.5f,
            center = Offset(p.x + wobble, p.y),
        )
    }
    // L'emblème grandit un peu en passant au milieu de l'écran.
    val grow = 0.85f + 0.25f * sin(t * PI.toFloat())
    val s = span * grow
    // Le corps monte quand les ailes s'abaissent, comme un vrai battement.
    val c = flightPoint(t, span) + Offset(0f, s * 0.04f * sin(wingPhase * 2f * PI.toFloat()))
    drawFlames(c, s, t)
    drawLightWings(c, s, wingPhase)
    // Halo derrière le bouclier.
    drawCircle(
        brush = Brush.radialGradient(listOf(IntroBlue.copy(alpha = 0.45f), Color.Transparent), center = c, radius = s * 0.65f),
        radius = s * 0.65f,
        center = c,
    )
    val side = (s * 1.25f).roundToInt().coerceAtLeast(1)
    drawImage(
        image = emblem,
        dstOffset = IntOffset((c.x - side / 2f).roundToInt(), (c.y - side / 2f).roundToInt()),
        dstSize = IntSize(side, side),
        filterQuality = FilterQuality.High,
    )
}

/** Plume (ou langue de feu) en forme de feuille, de [root] à [tip], de largeur [width]. */
private fun featherPath(root: Offset, tip: Offset, width: Float): Path {
    val dx = tip.x - root.x
    val dy = tip.y - root.y
    val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val nx = -dy / len * width
    val ny = dx / len * width
    val mx = root.x + dx * 0.45f
    val my = root.y + dy * 0.45f
    return Path().apply {
        moveTo(root.x, root.y)
        quadraticTo(mx + nx, my + ny, tip.x, tip.y)
        quadraticTo(mx - nx, my - ny, root.x, root.y)
        close()
    }
}

/**
 * Deux ailes d'oiseau articulées, qui partent des épaules du bouclier : un bras (épaule → poignet)
 * qui porte les plumes bleues, puis une main (poignet → bout de l'aile) qui porte les grandes plumes
 * dorées. La main suit le bras avec un léger retard et chaque plume bouge un peu après sa voisine :
 * l'aile se plie et ondule au lieu de monter et descendre d'un bloc. Elle se replie un peu en
 * remontant. [phase] de 0 à 1 sur un battement complet.
 */
private fun DrawScope.drawLightWings(c: Offset, s: Float, phase: Float) {
    val phi = phase * 2f * PI.toFloat()
    val fold = 1f - 0.22f * max(0f, cos(phi))
    val deep = Color(0xFF1E8BFF)
    for (side in listOf(-1f, 1f)) {
        // Point à [len] de [from], dans la direction [deg] (0 = vers l'extérieur, 90 = vers le haut).
        fun at(from: Offset, deg: Float, len: Float): Offset {
            val r = deg * PI.toFloat() / 180f
            return Offset(from.x + side * cos(r) * len, from.y - sin(r) * len)
        }
        val shoulder = Offset(c.x + side * s * 0.22f, c.y - s * 0.10f)
        val armDeg = 12f + 40f * sin(phi)
        val wrist = at(shoulder, armDeg, s * 0.36f * (0.9f + 0.1f * fold))
        val handDeg = armDeg - 8f + 28f * sin(phi - 0.9f)
        val tip = at(wrist, handDeg, s * 0.40f * fold)

        // Plumes du bras (bleues), le long de l'épaule au poignet.
        for (k in 0 until 8) {
            val f = k / 7f
            val root = shoulder + (wrist - shoulder) * f
            val deg = armDeg - 105f + 30f * f + 6f * sin(phi - 1.1f - 0.25f * k)
            val end = at(root, deg, s * (0.24f + 0.08f * f))
            drawPath(featherPath(root, end, s * 0.07f), Brush.linearGradient(listOf(IntroBlue, deep), start = root, end = end), alpha = 0.92f)
        }
        // Grandes plumes de la main (bleu → or), la plus longue au bout de l'aile.
        for (k in 0 until 9) {
            val f = k / 8f
            val root = wrist + (tip - wrist) * ((1f - f) * 0.55f)
            val deg = handDeg - 4f - 62f * f + 8f * sin(phi - 1.3f - 0.25f * k)
            val len = s * (0.50f - 0.16f * f) * fold
            val end = at(root, deg, len)
            val path = featherPath(root, end, len * 0.14f)
            drawPath(path, IntroGold.copy(alpha = 0.20f), style = Stroke(width = s * 0.03f))
            drawPath(path, Brush.linearGradient(listOf(IntroBlue, deep, IntroGold), start = root, end = end), alpha = 0.95f)
        }
        // Bord d'attaque lumineux : épaule → poignet → bout de l'aile.
        val edge = Path().apply {
            moveTo(shoulder.x, shoulder.y)
            lineTo(wrist.x, wrist.y)
            lineTo(tip.x, tip.y)
        }
        drawPath(edge, IntroBlue.copy(alpha = 0.35f), style = Stroke(width = s * 0.05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(edge, IntroBlue, style = Stroke(width = s * 0.018f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * Flammes sous le bouclier (or, puis orange, qui s'effacent), qui ondulent et vacillent pendant le vol.
 * Elles partent sous la pointe du bouclier pour ne pas être cachées par l'emblème.
 */
private fun DrawScope.drawFlames(c: Offset, s: Float, t: Float) {
    val orange = Color(0xFFFF8A2A)
    for (k in -2..2) {
        val root = Offset(c.x + k * s * 0.05f, c.y + s * 0.36f)
        val sway = sin(t * 60f + k * 1.3f) * s * 0.06f
        val flicker = 1f + 0.18f * sin(t * 90f + k * 2.1f)
        val tip = Offset(c.x + k * s * 0.16f + sway, c.y + s * (0.36f + (1.05f - 0.16f * abs(k)) * flicker))
        val path = featherPath(root, tip, s * (0.10f - 0.015f * abs(k)))
        // Lueur, puis la flamme.
        drawPath(path, orange.copy(alpha = 0.35f), style = Stroke(width = s * 0.05f))
        drawPath(
            path,
            Brush.linearGradient(
                0f to IntroGold,
                0.55f to orange,
                1f to orange.copy(alpha = 0f),
                start = root,
                end = tip,
            ),
        )
    }
}
