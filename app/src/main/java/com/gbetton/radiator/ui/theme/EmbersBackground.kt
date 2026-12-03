package com.gbetton.radiator.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.tooling.preview.Preview

private const val GLOW_ALPHA = 0.35f
private const val GLOW_RADIUS = 0.8f

/**
 * Night background with glowing embers rising from the bottom (option "Braises la nuit", issue #17).
 * It is drawn in code rather than as a bitmap, so it stays sharp at every size. The embers are
 * static. Its [content] uses the theme's light text color: transparent containers such as a
 * Scaffold over it would otherwise fall back to black text.
 */
@Composable
fun EmbersBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val embers = remember { generateEmbers() }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(modifier = modifier.drawBehind { drawEmbers(embers) }, content = content)
    }
}

private fun DrawScope.drawEmbers(embers: List<Ember>) {
    drawRect(Brush.verticalGradient(listOf(NightTop, NightBottom)))
    drawRect(
        Brush.radialGradient(
            colors = listOf(Glow.copy(alpha = GLOW_ALPHA), Color.Transparent),
            center = Offset(size.width / 2, size.height),
            radius = size.maxDimension * GLOW_RADIUS,
        ),
    )
    embers.forEach { ember ->
        drawCircle(
            color = ember.color,
            radius = ember.radiusDp * density,
            center = Offset(ember.x * size.width, ember.y * size.height),
            alpha = ember.alpha,
        )
    }
}

@Preview(widthDp = 360, heightDp = 780)
@Composable
private fun EmbersBackgroundPreview() {
    RadiatorTheme {
        EmbersBackground {}
    }
}
