package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.example.ui.theme.harnexColors
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Monochrome halftone dot-matrix arc backdrop inspired by the reference workspace headers.
 * Draws dynamically using DrawScope size without hardcoded screen metrics.
 */
@Composable
fun HalftoneHeaderCanvas(
    modifier: Modifier = Modifier,
    seedPhase: Float = 0f
) {
    val dotTint = MaterialTheme.harnexColors.dotMatrixTint
    Canvas(modifier = modifier) {
        val step = 11.5f
        val cols = (size.width / step).toInt()
        val rows = (size.height / step).toInt()
        if (cols <= 0 || rows <= 0) return@Canvas

        val centerX = size.width * 0.5f
        val horizonY = size.height * 0.34f
        val maxDist = sqrt((centerX * centerX) + (size.height * size.height)) * 0.62f

        for (r in 0..rows) {
            val y = r * step + step * 0.5f
            val yEdgeFade = (1f - (y / size.height)).coerceIn(0f, 1f)
            for (c in 0..cols) {
                val x = c * step + step * 0.5f
                val dx = (x - centerX) * 0.85f
                val dy = (y - horizonY) * 1.15f
                val dist = sqrt(dx * dx + dy * dy)
                val radial = (1f - (dist / maxDist)).coerceIn(0f, 1f)
                if (radial <= 0.04f) continue

                val wave = 0.55f + 0.45f * sin(x * 0.025f + seedPhase) * cos(y * 0.032f - seedPhase * 0.5f)
                val intensity = (radial * radial * (0.4f + 0.6f * wave) * (0.35f + 0.65f * yEdgeFade)).coerceIn(0f, 1f)
                if (intensity < 0.06f) continue

                val radius = (1.1f + intensity * 2.1f)
                drawCircle(
                    color = dotTint.copy(alpha = (intensity * 0.28f).coerceIn(0.01f, 0.28f)),
                    radius = radius,
                    center = Offset(x, y)
                )
            }
        }
    }
}
