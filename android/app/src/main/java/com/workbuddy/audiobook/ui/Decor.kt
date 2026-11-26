package com.workbuddy.audiobook.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Canvas 版本，复刻 Decor.kt 的藤蔓 / 草花 / 时间轴。 */

@Composable
fun VineDecor(modifier: Modifier, alpha: Float = 1f) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stem = Color(0xFF7A9D96).copy(alpha = 0.35f * alpha)
        val grass = Color(0xFF7A9D96).copy(alpha = 0.27f * alpha)
        val petal = Color(0xFFD8A9A2).copy(alpha = 0.51f * alpha)
        val center = Color(0xFFF9F8F6).copy(alpha = alpha)

        val path = Path().apply {
            moveTo(w * 0.08f, h * 0.96f)
            cubicTo(w * 0.42f, h * 0.86f, w * 0.22f, h * 0.48f, w * 0.58f, h * 0.38f)
            cubicTo(w * 0.86f, h * 0.30f, w * 0.70f, h * 0.10f, w * 0.92f, h * 0.08f)
        }
        drawPath(path, stem, style = Stroke(width = 1.6.dp.toPx()))

        listOf(
            floatArrayOf(0.10f, 0.96f, 0.06f, 0.78f, 0.02f, 0.66f),
            floatArrayOf(0.16f, 0.96f, 0.15f, 0.80f, 0.11f, 0.70f),
            floatArrayOf(0.24f, 0.96f, 0.23f, 0.82f, 0.19f, 0.74f)
        ).forEach { q ->
            drawPath(
                Path().apply {
                    moveTo(w * q[0], h * q[1])
                    quadraticBezierTo(w * q[2], h * q[3], w * q[4], h * q[5])
                },
                grass, style = Stroke(width = 1.4.dp.toPx())
            )
        }

        val cx = w * 0.92f
        val cy = h * 0.08f
        val r = 4.5.dp.toPx()
        listOf(
            Offset(cx, cy - r * 1.6f),
            Offset(cx + r * 1.5f, cy - r * 0.5f),
            Offset(cx + r * 0.9f, cy + r * 1.3f),
            Offset(cx - r * 0.9f, cy + r * 1.3f),
            Offset(cx - r * 1.5f, cy - r * 0.5f)
        ).forEach { drawCircle(color = petal, radius = r, center = it) }
        drawCircle(color = center, radius = r * 0.7f, center = Offset(cx, cy))
    }
}

@Composable
fun GrassDecor(modifier: Modifier, alpha: Float = 1f) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val grass = Color(0xFF7A9D96).copy(alpha = 0.60f * alpha)
        val petal = Color(0xFFD8A9A2).copy(alpha = 0.55f * alpha)
        val xs = listOf(0.08f, 0.16f, 0.24f, 0.72f, 0.80f, 0.88f)
        xs.forEachIndexed { i, f ->
            val x = w * f
            drawPath(
                Path().apply {
                    moveTo(x, h)
                    quadraticBezierTo(
                        x - 5.dp.toPx() + i * 2.dp.toPx(), h * 0.45f,
                        x + 6.dp.toPx(), h * 0.18f
                    )
                },
                grass, style = Stroke(width = 1.3.dp.toPx())
            )
        }
        val cx = w * 0.40f
        val cy = h * 0.36f
        val r = 2.6.dp.toPx()
        listOf(0f, -72f, -144f, -216f, -288f).forEach { deg ->
            val a = Math.toRadians(deg.toDouble())
            drawCircle(
                color = petal,
                radius = r,
                center = Offset(cx + Math.cos(a).toFloat() * r * 1.8f, cy + Math.sin(a).toFloat() * r * 1.8f)
            )
        }
        drawCircle(color = petal, radius = r * 0.6f, center = Offset(cx, cy))
    }
}

