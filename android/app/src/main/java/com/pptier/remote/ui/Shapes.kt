@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.pptier.remote.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.launch

/**
 * Paints [shape] instead of cutting the content to it: Android 8 loses everything inside a cut-out shape once it's turned,
 * which left NEXT without its arrow.
 */
private fun Modifier.filled(shape: Shape, brush: Brush) = drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), brush) }

/** The expressive shapes the app morphs between. */
val ExpressiveShapes: List<RoundedPolygon> by lazy {
    listOf(
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Sunny,
        MaterialShapes.Clover4Leaf,
        MaterialShapes.SoftBurst,
        MaterialShapes.Cookie12Sided,
        MaterialShapes.Puffy,
        MaterialShapes.Gem,
        MaterialShapes.Pentagon,
        MaterialShapes.Clover8Leaf,
        MaterialShapes.Cookie6Sided,
    )
}

/** A shape partway through morphing from one polygon to another, stretched to fill its box. */
class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val cubics = morph.asCubics(progress)
        if (cubics.isEmpty()) return Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
        // Fit the real curve, not just its anchor points: a cookie's bulges reach past its anchors, and fitting the
        // anchors made the shape overflow its box and get sliced off by straight edges. Scale evenly and centre it.
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (c in cubics) {
            for (i in 0..8) {
                val t = i / 8f; val u = 1 - t
                val px = u * u * u * c.anchor0X + 3 * u * u * t * c.control0X + 3 * u * t * t * c.control1X + t * t * t * c.anchor1X
                val py = u * u * u * c.anchor0Y + 3 * u * u * t * c.control0Y + 3 * u * t * t * c.control1Y + t * t * t * c.anchor1Y
                minX = minOf(minX, px); maxX = maxOf(maxX, px); minY = minOf(minY, py); maxY = maxOf(maxY, py)
            }
        }
        val scale = minOf(size.width / (maxX - minX).coerceAtLeast(0.0001f), size.height / (maxY - minY).coerceAtLeast(0.0001f))
        val dx = (size.width - (maxX - minX) * scale) / 2
        val dy = (size.height - (maxY - minY) * scale) / 2
        fun x(v: Float) = (v - minX) * scale + dx
        fun y(v: Float) = (v - minY) * scale + dy
        val path = Path()
        path.moveTo(x(cubics[0].anchor0X), y(cubics[0].anchor0Y))
        for (c in cubics) path.cubicTo(x(c.control0X), y(c.control0Y), x(c.control1X), y(c.control1Y), x(c.anchor1X), y(c.anchor1Y))
        path.close()
        return Outline.Generic(path)
    }
}

/**
 * A blob that morphs into the next expressive shape (and spins a little) every time [signal] changes.
 * The content stays upright.
 */
@Composable
fun MorphingBadge(
    signal: Int,
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    val shapes = ExpressiveShapes
    val from = shapes[(signal + shapes.size - 1).mod(shapes.size)]
    val to = shapes[signal.mod(shapes.size)]
    val morph = remember(signal) { Morph(from, to) }
    val progress = remember { Animatable(1f) }
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(signal) {
        if (signal == 0) return@LaunchedEffect
        progress.snapTo(0f)
        launch { progress.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 320f)) }
        rotation.animateTo(rotation.value + 72f, spring(dampingRatio = 0.6f, stiffness = 180f))
    }
    Box(
        modifier
            .size(size)
            .graphicsLayer { rotationZ = rotation.value }
            .filled(MorphShape(morph, progress.value), SolidColor(color)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.graphicsLayer { rotationZ = -rotation.value }, contentAlignment = Alignment.Center) { content() }
    }
}

/** This colour as text: the bright ones (golden, lime, amber) are darkened on a light screen, where they'd hardly show. */
@Composable
fun Color.asText(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f && luminance() > 0.25f) lerp(this, Color.Black, 0.45f) else this

/** White or near-black, whichever reads better on [background]. */
fun contentColorOn(background: Color): Color = if (background.luminance() > 0.55f) Color(0xFF1B1B1F) else Color.White

/**
 * The big identity shape at the top of a screen, in the Material 3 Expressive style:
 * a soft tonal cookie behind a solid one. They turn slowly against each other and the front one breathes.
 * While [searching], rings drift outwards. When [shape] changes (something happened), it morphs with a spring.
 */
/** The back shape's share of the hero box: the rings grow from its edge to the box's edge, so nothing is ever clipped. */
private const val Back = 0.8f

@Composable
fun HeroShape(
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    searching: Boolean = false,
    shape: RoundedPolygon = MaterialShapes.Cookie9Sided,
    content: @Composable () -> Unit = {},
) {
    val t = rememberInfiniteTransition(label = "hero")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(72_000, easing = LinearEasing)), label = "turn")
    val breathe by t.animateFloat(0.965f, 1.035f, infiniteRepeatable(tween(3400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val wave by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "wave")

    var from by remember { mutableStateOf(shape) }
    var to by remember { mutableStateOf(shape) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(shape) {
        if (shape === to) return@LaunchedEffect
        from = to
        to = shape
        progress.snapTo(0f)
        progress.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 220f))
    }
    val morph = remember(from, to) { Morph(from, to) }
    val backShape = remember { MorphShape(Morph(MaterialShapes.Cookie12Sided, MaterialShapes.Cookie12Sided), 0f) }
    val searchAlpha by animateFloatAsState(if (searching) 1f else 0f, tween(600), label = "search")
    val light = remember(color) { lerp(color, Color.White, 0.22f) }

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize(Back)
                .graphicsLayer { rotationZ = turn }
                .filled(backShape, SolidColor(color.copy(alpha = 0.2f)))
        )
        if (searchAlpha > 0f) {
            // While searching, two outlines of the back shape drift outwards, half a beat apart. Each one starts exactly
            // on the back shape's edge and turns with it, so it never cuts across the shapes; it fades in over the first
            // moment and out slowly, so nothing pops.
            for (offset in listOf(0f, 0.5f)) {
                val p = (wave + offset) % 1f
                val fadeIn = FastOutSlowInEasing.transform((p / 0.2f).coerceAtMost(1f))
                val fadeOut = 1f - FastOutSlowInEasing.transform(((p - 0.2f) / 0.8f).coerceIn(0f, 1f))
                Box(
                    Modifier
                        .fillMaxSize(Back)
                        .graphicsLayer {
                            val s = 1f + (1f / Back - 1f) * LinearOutSlowInEasing.transform(p)
                            scaleX = s; scaleY = s
                            rotationZ = turn
                            alpha = fadeIn * fadeOut * 0.7f * searchAlpha
                        }
                        // Stroke the outline directly: Modifier.border clips its stroke on complex shapes, which broke the ring into arcs.
                        .drawBehind {
                            drawOutline(backShape.createOutline(this.size, layoutDirection, this), color, style = Stroke(1.5.dp.toPx()))
                        }
                )
            }
        }
        Box(
            Modifier
                .fillMaxSize(Back * 0.73f)
                .graphicsLayer { rotationZ = -turn * 0.7f; scaleX = breathe; scaleY = breathe }
                .filled(MorphShape(morph, progress.value), Brush.linearGradient(listOf(light, color))),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.graphicsLayer { rotationZ = turn * 0.7f }, contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalContentColor provides contentColorOn(color)) { content() }
            }
        }
    }
}
