package com.sanatanai.android.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Fades and lifts content in once; [order] staggers siblings. */
@Composable
fun Modifier.entrance(order: Int = 0): Modifier {
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember {
        Animatable(if (played) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        if (!played) {
            progress.animateTo(1f,
                tween(500, delayMillis = order * 70, easing = FastOutSlowInEasing)
            )
            played = true
        }
    }

    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 24.dp.toPx()
    }
}

/** A soft saffron and sindoor glow that drifts across the screen. */
@Composable
fun Modifier.dawnGlow(): Modifier {
    val drift by rememberInfiniteTransition(label = "dawn")
        .animateFloat(0.15f, 0.85f, infiniteRepeatable(tween(9_000), RepeatMode.Reverse), label = "drift")
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    return drawBehind {
        fun glow(color: Color, x: Float, y: Float) {
            val at = Offset(size.width * x, size.height * y)
            val radius = size.width * 0.9f
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent), at, radius), radius, at)
        }
        glow(primary, drift, 0.05f)
        glow(secondary, 1f - drift, 0.95f)
    }
}

/** Saffron-to-sindoor pill button that sinks a little when pressed. */
@Composable
fun SacredButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.5f), label = "press")
    val brush = Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = source,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .heightIn(min = 52.dp)
            .then(if (enabled) Modifier.background(brush, CircleShape) else Modifier),
        content = content,
    )
}

/** Three pulsing dots while a reply is on its way. */
@Composable
fun ThinkingDots(modifier: Modifier = Modifier) {
    val phase by rememberInfiniteTransition(label = "thinking")
        .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1_100, easing = LinearEasing)), label = "phase")
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.size(40.dp, 24.dp)) {
        repeat(3) { i ->
            val wave = (sin(phase - i * 0.9f) + 1f) / 2f
            drawCircle(color.copy(alpha = 0.35f + 0.65f * wave), (3f + 1.5f * wave).dp.toPx(), Offset((6 + i * 13).dp.toPx(), size.height / 2))
        }
    }
}

/** The brand name or a page title, set in The Seasons. Plain ink, no effects. */
@Composable
fun Wordmark(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    textAlign: TextAlign? = null,
) {
    Text(text, style = style, color = MaterialTheme.colorScheme.onSurface, textAlign = textAlign, modifier = modifier)
}

/** A one-pixel outline in the quiet divider colour. */
@Composable
fun Modifier.hairline(shape: Shape): Modifier = border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)

/** Reveals a streamed reply at an even pace instead of in network-sized jumps. */
@Composable
fun rememberStreamedText(target: String, streaming: Boolean): String {
    var shown by rememberSaveable { mutableStateOf(if (streaming) 0 else target.length) }
    val latest by rememberUpdatedState(target)
    val behind = shown < target.length
    LaunchedEffect(target, streaming) {
      if (!streaming) {
        shown = target.length
        return@LaunchedEffect
       }
      while (shown < target.length) {
        delay(32)
        var next = minOf(
            target.length,
            shown + maxOf(2, (target.length - shown) / 8)
        )
        if (next < target.length && target[next - 1].isHighSurrogate()) {
            next++
        }
        shown = next
      }
    }
    return target.substring(0, minOf(shown, target.length))
}
