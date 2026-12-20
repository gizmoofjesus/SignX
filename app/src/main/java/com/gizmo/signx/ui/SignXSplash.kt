package com.gizmo.signx.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle

private val IconInk = Color(0xFF1B2836)
private val IconBlue = Color(0xFFA8CFF5)
private val IconWhite = Color(0xFFFFFFFF)
private const val SplashMs = 1000

@Composable
fun SignXSplash(onFinished: () -> Unit) {
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        clock.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = SplashMs, easing = LinearEasing),
        )
        onFinished()
    }
    val t = clock.value
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IconInk),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ring = appear(t, 0f, 0.42f)
            val radius = size.minDimension * 0.36f * (0.86f + 0.14f * ring)
            drawCircle(
                color = IconBlue.copy(alpha = ring),
                radius = radius,
                style = Stroke(width = size.minDimension * 0.028f, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                "SignX".forEachIndexed { index, letter ->
                    val start = 0.10f + index * 0.07f
                    val shown = appear(t, start, start + 0.26f)
                    BasicText(
                        text = letter.toString(),
                        style = TextStyle(
                            color = IconWhite.copy(alpha = shown),
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        modifier = Modifier.offset(y = (8f * (1f - shown)).dp),
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.offset(y = 8.dp),
            ) {
                val dips = listOf(4, 2, 0, 0, 2, 4)
                dips.forEachIndexed { index, dip ->
                    val start = 0.52f + index * 0.04f
                    val shown = appear(t, start, start + 0.14f)
                    Box(
                        modifier = Modifier
                            .offset(y = dip.dp)
                            .size((5.5f * shown).dp)
                            .background(IconBlue.copy(alpha = shown)),
                    )
                }
            }
        }
    }
}

private fun appear(t: Float, start: Float, end: Float): Float {
    return ((t - start) / (end - start)).coerceIn(0f, 1f)
}
