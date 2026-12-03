package com.gbetton.radiator.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import kotlin.random.Random

/**
 * One glowing ember. [x] and [y] are fractions of the screen size, so the scene scales to any screen
 * without distortion; [radiusDp] is in dp, so embers keep the same size on every density.
 */
data class Ember(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val color: Color,
    val alpha: Float,
)

private const val EMBER_COUNT = 70
private const val EMBER_SEED = 5

/** Embers rise from the bottom: this exponent packs most of them into the lower part of the screen. */
private const val BOTTOM_BIAS = 2.5
private const val MAX_RISE = 0.9f
private const val MIN_RADIUS_DP = 0.8f
private const val RADIUS_RANGE_DP = 2.4f
private const val MIN_ALPHA = 0.35f
private const val ALPHA_RANGE = 0.6f

/** Builds the ember layout. The [seed] is fixed so the scene is the same on every launch. */
fun generateEmbers(
    count: Int = EMBER_COUNT,
    seed: Int = EMBER_SEED,
): List<Ember> {
    val random = Random(seed)
    return List(count) {
        Ember(
            x = random.nextFloat(),
            y =
                1f - random
                    .nextFloat()
                    .toDouble()
                    .pow(BOTTOM_BIAS)
                    .toFloat() * MAX_RISE,
            radiusDp = MIN_RADIUS_DP + random.nextFloat() * RADIUS_RANGE_DP,
            color = EmberColors[random.nextInt(EmberColors.size)],
            alpha = MIN_ALPHA + random.nextFloat() * ALPHA_RANGE,
        )
    }
}
