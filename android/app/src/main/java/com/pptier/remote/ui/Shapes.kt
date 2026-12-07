@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.pptier.remote.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.launch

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
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (c in cubics) {
            minX = minOf(minX, c.anchor0X, c.anchor1X); maxX = maxOf(maxX, c.anchor0X, c.anchor1X)
            minY = minOf(minY, c.anchor0Y, c.anchor1Y); maxY = maxOf(maxY, c.anchor0Y, c.anchor1Y)
        }
        val sx = size.width / (maxX - minX).coerceAtLeast(0.0001f)
        val sy = size.height / (maxY - minY).coerceAtLeast(0.0001f)
        fun x(v: Float) = (v - minX) * sx
        fun y(v: Float) = (v - minY) * sy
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
            .clip(MorphShape(morph, progress.value))
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.graphicsLayer { rotationZ = -rotation.value }, contentAlignment = Alignment.Center) { content() }
    }
}

/** A shape that keeps slowly morphing and spinning on its own: used while waiting. */
@Composable
fun IdleMorphingBlob(size: Dp, color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    val t = rememberInfiniteTransition(label = "blob")
    val phase by t.animateFloat(0f, ExpressiveShapes.size.toFloat(), infiniteRepeatable(tween(ExpressiveShapes.size * 1400, easing = LinearEasing)), label = "phase")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "spin")
    val breathe by t.animateFloat(0.94f, 1.04f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "breathe")
    val i = phase.toInt() % ExpressiveShapes.size
    val morph = remember(i) { Morph(ExpressiveShapes[i], ExpressiveShapes[(i + 1) % ExpressiveShapes.size]) }
    val local = (phase - phase.toInt()).let { p -> (p * 1.6f - 0.3f).coerceIn(0f, 1f) } // pause on each shape, then morph
    val eased = local * local * (3 - 2 * local)
    Box(
        modifier
            .size(size)
            .graphicsLayer { rotationZ = spin; scaleX = breathe; scaleY = breathe }
            .clip(MorphShape(morph, eased))
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.graphicsLayer { rotationZ = -spin }, contentAlignment = Alignment.Center) { content() }
    }
}
