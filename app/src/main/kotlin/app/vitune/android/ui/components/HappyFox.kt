package app.vitune.android.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform

private const val LOOP_MS = 3_200
private val Charcoal = Color(0xFF1D1B1A)
private val Cream = Color(0xFFF7EFE4)

@Composable
fun HappyFox(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "fox")
    val bob by transition.animateFloat(
        initialValue = 0f,
        targetValue = -12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bob"
    )
    val glance by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 300
                -14f at 550
                -14f at 1000
                14f at 1300
                14f at 1750
                0f at 2000
            }
        ),
        label = "glance"
    )
    val blink by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 2100
                1f at 2200
                0f at 2300
            }
        ),
        label = "blink"
    )
    val leftEar by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 2350
                22f at 2450
                0f at 2550
                14f at 2650
                0f at 2750
            }
        ),
        label = "leftEar"
    )
    val rightEar by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 2500
                22f at 2600
                0f at 2700
                14f at 2800
                0f at 2900
            }
        ),
        label = "rightEar"
    )

    Canvas(modifier = modifier.aspectRatio(1f)) {
        withTransform({
            scale(scaleX = size.width / 296f, scaleY = size.width / 296f, pivot = Offset.Zero)
            translate(left = -108f, top = -159f + bob)
        }) {
            val face = Path().apply {
                moveTo(130f + leftEar, 172f + leftEar)
                lineTo(216f, 236f)
                lineTo(296f, 236f)
                lineTo(382f - rightEar, 172f + rightEar)
                lineTo(392f, 318f)
                lineTo(256f, 442f)
                lineTo(120f, 318f)
                close()
            }
            drawPath(face, Cream)

            listOf(178f, 292f).forEach { start ->
                val x = start + glance
                val eye = Path().apply {
                    moveTo(x, 312f)
                    quadraticTo(x + 21f, 292f + 20f * blink, x + 42f, 312f)
                }
                drawPath(eye, Charcoal, style = Stroke(width = 16f, cap = StrokeCap.Round))
            }

            drawCircle(Charcoal, radius = 20f, center = Offset(256f + glance / 2, 406f))
        }
    }
}
