package com.programminghut.pose_detection

import android.content.Intent
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.forEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.programminghut.pose_detection.ui.theme.Acid
import com.programminghut.pose_detection.ui.theme.Ink
import com.programminghut.pose_detection.ui.theme.Paper
import com.programminghut.pose_detection.ui.theme.Pose_detectionTheme

/** Single-action import home for TheDrop. Media type is detected after selection. */
class UrbanCameraSelectionActivity : ComponentActivity() {
    private lateinit var mediaPicker: ActivityResultLauncher<Array<String>>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        mediaPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(::openEditor)
        }

        setContent {
            Pose_detectionTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    TheDropHome(
                        onImport = { mediaPicker.launch(arrayOf("image/*", "video/*")) }
                    )
                }
            }
        }
    }

    private fun openEditor(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // A temporary URI grant is still forwarded to the editor below.
        }

        val mimeType = contentResolver.getType(uri).orEmpty()
        val isImage = mimeType.startsWith("image/")
        val isVideo = mimeType.startsWith("video/")
        if (!isImage && !isVideo) {
            Toast.makeText(this, "Formato non supportato", Toast.LENGTH_LONG).show()
            return
        }

        val sourceName = contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }

        startActivity(Intent(this, UrbanCameraActivityRefactored::class.java).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("isMediaPlayback", true)
            putExtra("mediaPlaybackUri", uri.toString())
            putExtra("playbackFromImage", isImage)
            // Photo projects default to 8s and can be changed in-editor. The legacy
            // video exporter remains capped at 5s until it streams frames via Media3.
            putExtra("playbackDurationSeconds", if (isImage) 8 else 5)
            putExtra("sourceName", sourceName ?: if (isImage) "STILL/01" else "VIDEO/01")
        })
    }
}

/**
 * docs/03 Piano v7 K1 (punto 1): vera deformazione ad acqua, non un bagliore di luce
 * (J11). Due fasi separate, come descritto dal fondatore ("touch → ripple →
 * deformazione locale → propagazione → dissipazione"): mentre si tocca, una
 * depressione locale ("dimple") segue il dito; al rilascio, un anello si propaga
 * verso l'esterno e dissolve. `content` è il binding implicito di
 * `RenderEffect.createRuntimeShaderEffect(shader, "content")` — riceve quello che
 * l'`Image` sotto avrebbe disegnato, non un bitmap passato a mano.
 */
private const val WATER_RIPPLE_AGSL = """
    uniform shader content;
    uniform float2 center;
    uniform float pressAmount;
    uniform float releaseAmount;
    uniform float releaseTime;

    half4 main(float2 fragCoord) {
        float2 diff = fragCoord - center;
        float dist = length(diff);
        float2 dir = dist > 0.001 ? diff / dist : float2(0.0, 0.0);

        float dimpleRadius = 130.0;
        float dimple = pressAmount * exp(-(dist * dist) / (2.0 * dimpleRadius * dimpleRadius));
        float dimpleDisp = -48.0 * dimple;

        float waveRadius = releaseTime * 480.0;
        float ringWidth = 120.0;
        float ringFalloff = (dist - waveRadius) / ringWidth;
        float ring = releaseAmount * exp(-(ringFalloff * ringFalloff));
        float ringDisp = 42.0 * ring;

        float2 displaced = fragCoord - dir * (dimpleDisp + ringDisp);
        return content.eval(displaced);
    }
"""

@Composable
private fun TheDropHome(onImport: () -> Unit) {
    // docs/03 Piano v7 K1: sostituisce lo zoom di J11 con un pan orizzontale
    // lentissimo — un "respiro" laterale, non un loop che si nota. `scale` fisso
    // (non animato) dà il margine per panoramicare senza scoprire i bordi
    // dell'immagine ritagliata da ContentScale.Crop.
    val motion = rememberInfiniteTransition()
    val idlePanX = motion.animateFloat(
        initialValue = -22f,
        targetValue = 22f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 46_000),
            repeatMode = RepeatMode.Reverse
        )
    )

    // Costruito una sola volta: il costruttore di RuntimeShader (API 33+) va toccato
    // solo dentro il ramo già protetto da questo stesso controllo di versione — mai
    // incondizionatamente, o il verifier di un device più vecchio potrebbe risentirne.
    val useRippleShader = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val animationScope = rememberCoroutineScope()

    // --- Percorso Android 13+: deformazione vera via AGSL RuntimeShader. ---
    val rippleCenter = remember { mutableStateOf(Offset.Zero) }
    val pressAmount = remember { Animatable(0f) }
    val releaseAmount = remember { Animatable(0f) }
    val releaseTime = remember { Animatable(0f) }
    val runtimeShader = remember { if (useRippleShader) RuntimeShader(WATER_RIPPLE_AGSL) else null }

    // --- Fallback < Android 13: il bagliore di J11, tenuto identico al codice già
    // verificato stasera (mai testabile qui — questo device è API 36) invece di
    // scrivere un secondo effetto mai collaudato per il percorso che conta di meno. ---
    var liquidCenter by remember { mutableStateOf(Offset.Zero) }
    val liquidRadius = remember { Animatable(0f) }
    val liquidAlpha = remember { Animatable(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .onSizeChanged { boxSize = it }
            .pointerInput(useRippleShader) {
                forEachGesture {
                    awaitPointerEventScope {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (useRippleShader) {
                            rippleCenter.value = down.position
                            animationScope.launch { releaseAmount.snapTo(0f) }
                            animationScope.launch { pressAmount.animateTo(1f, tween(140)) }
                        } else {
                            liquidCenter = down.position
                            animationScope.launch { liquidRadius.animateTo(420f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
                            animationScope.launch { liquidAlpha.animateTo(1f, tween(180)) }
                        }
                        // `awaitPointerEventScope`'s receiver is suspension-restricted — only
                        // pointer-input suspend calls are allowed inside it, so every animation
                        // above/below runs on the composable's own scope instead of blocking
                        // (or being rejected by) this gesture-tracking coroutine.
                        val pointerId = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) break
                            if (useRippleShader) rippleCenter.value = change.position else liquidCenter = change.position
                        }
                        if (useRippleShader) {
                            animationScope.launch { pressAmount.animateTo(0f, tween(220)) }
                            animationScope.launch {
                                releaseTime.snapTo(0f)
                                releaseTime.animateTo(1.2f, tween(1200, easing = LinearEasing))
                            }
                            animationScope.launch {
                                releaseAmount.snapTo(1f)
                                releaseAmount.animateTo(0f, tween(1200, easing = FastOutSlowInEasing))
                            }
                        } else {
                            animationScope.launch { liquidAlpha.animateTo(0f, tween(900, easing = FastOutSlowInEasing)) }
                            animationScope.launch { liquidRadius.animateTo(520f, tween(900, easing = FastOutSlowInEasing)) }
                        }
                    }
                }
            }
    ) {
        Image(
            painter = painterResource(R.drawable.thedrop_post_industrial_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.06f
                    scaleY = 1.06f
                    if (useRippleShader) {
                        translationX = idlePanX.value
                        translationY = 0f
                        if (runtimeShader != null && boxSize.width > 0) {
                            runtimeShader.setFloatUniform("center", rippleCenter.value.x, rippleCenter.value.y)
                            runtimeShader.setFloatUniform("pressAmount", pressAmount.value)
                            runtimeShader.setFloatUniform("releaseAmount", releaseAmount.value)
                            runtimeShader.setFloatUniform("releaseTime", releaseTime.value)
                            renderEffect = AndroidRenderEffect
                                .createRuntimeShaderEffect(runtimeShader, "content")
                                .asComposeRenderEffect()
                        }
                    } else {
                        // Lieve richiamo verso il punto toccato — si spegne con liquidAlpha,
                        // quindi torna a riposo esattamente quando il bagliore si dissolve.
                        val pull = liquidAlpha.value * 0.025f
                        translationX = idlePanX.value + (liquidCenter.x - boxSize.width / 2f) * pull
                        translationY = (liquidCenter.y - boxSize.height / 2f) * pull
                    }
                }
                .alpha(0.58f)
        )

        Box(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.28f)))

        if (!useRippleShader && liquidAlpha.value > 0.001f) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = liquidRadius.value.coerceAtLeast(1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Acid.copy(alpha = 0.5f), Acid.copy(alpha = 0f)),
                        center = liquidCenter,
                        radius = radius
                    ),
                    radius = radius,
                    center = liquidCenter,
                    alpha = liquidAlpha.value,
                    blendMode = BlendMode.Plus
                )
            }
        }

        // The exposed grid anchors the typography and remains useful without motion.
        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            repeat(3) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .border(0.5.dp, Paper.copy(alpha = 0.13f))
                )
            }
        }

        // Ghosted architectural mark: pure graphic depth, echoes the index number
        // already in the header instead of repeating a word already on screen.
        Text(
            text = "00",
            color = Paper,
            fontSize = 260.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.SansSerif,
            letterSpacing = (-8).sp,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .graphicsLayer {
                    alpha = 0.05f
                    rotationZ = -7f
                    translationX = 60f
                }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Paper)
                    .background(Ink.copy(alpha = 0.82f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TechnicalLabel("THEDROP / 00")
                TechnicalLabel("LOCAL / ON DEVICE")
            }

            Spacer(Modifier.height(90.dp))

            // Un solo "IMPORT" come architettura tipografica — non ripetuto una seconda
            // volta come accento, non preceduto da un'etichetta tecnica come "SOURCE
            // SELECTOR" che non appartiene al linguaggio del prodotto (docs/03 Piano v5
            // J-punto 16). Il resto dell'identità passa da motion/immagine/microcopy.
            Text(
                text = "IMPORT",
                color = Paper,
                fontSize = 76.sp,
                lineHeight = 65.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = (-4).sp,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    scaleY = 1.23f
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
            )

            Spacer(Modifier.height(22.dp))
            Text(
                text = "TURN A MOMENT INTO A DROP.",
                color = Acid,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Ink.copy(alpha = 0.82f))
                    .border(1.dp, Paper.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TechnicalLabel("01 / SELECT FILE")
                TechnicalLabel("AUTO-DETECT TYPE")
            }
            Spacer(Modifier.height(12.dp))
            HardShadowButton(label = "IMPORT MEDIA  →", onClick = onImport)
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun HardShadowButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Paper)
            .padding(end = 6.dp, bottom = 6.dp)
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().height(66.dp),
            shape = RectangleShape,
            elevation = ButtonDefaults.buttonElevation(0.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Acid, contentColor = Ink)
        ) {
            Text(
                label,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                fontSize = 18.sp,
                letterSpacing = 0.8.sp
            )
        }
    }
}

@Composable
private fun TechnicalLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Acid,
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = modifier
    )
}
