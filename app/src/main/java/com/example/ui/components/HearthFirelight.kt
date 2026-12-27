package com.example.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** The same scattered number from 0 to 1 for the same [index] and [seed]. */
internal fun scattered(index: Int, seed: Int): Float {
    var mixed = index * 0x9E3779B1.toInt() + seed * 0x85EBCA77.toInt()
    mixed = (mixed xor (mixed ushr 15)) * 0x2C1B3C6D
    mixed = (mixed xor (mixed ushr 12)) * 0x297A2D39
    mixed = mixed xor (mixed ushr 15)
    return (mixed and 0xFFFFFF) / 16_777_215f
}

/** Wanders between 0 and 1 without ever repeating, about one change of mind per unit of [time]. */
private fun wander(time: Float, seed: Int): Float {
    val step = floor(time)
    val t = time - step
    val from = scattered(step.toInt(), seed)
    return from + (scattered(step.toInt() + 1, seed) - from) * t * t * (3f - 2f * t)
}

/** Averaged noise bunches up around the middle; this gives it its highs and lows back. */
private fun spread(value: Float): Float = ((value - 0.22f) / 0.56f).coerceIn(0f, 1f)

/** Brightness of the fire, 0 to 1: a slow drift with quicker, smaller licks on top. */
internal fun firelightAt(seconds: Float): Float =
    spread(0.58f * wander(seconds * 0.55f, 1) + 0.28f * wander(seconds * 1.7f, 2) + 0.14f * wander(seconds * 3.9f, 3))

/** Which side of the logs burns brighter just now. [side] tells the two apart. */
internal fun flameLickAt(seconds: Float, side: Int): Float =
    spread(0.6f * wander(seconds * 0.9f, 11 + side) + 0.4f * wander(seconds * 2.6f, 21 + side))

/** Light thrown back by the stone. It follows the fire late and more slowly than the flames move. */
internal fun stoneWarmthAt(seconds: Float): Float =
    spread(0.7f * wander(seconds * 0.55f - 0.2f, 1) + 0.3f * wander(seconds * 0.23f, 4))

/** A candle or lantern: calm for long stretches, and each on its own. */
internal fun candlelightAt(seconds: Float, light: Int): Float =
    spread(0.72f * wander(seconds * (0.31f + 0.04f * light), 31 + light) + 0.28f * wander(seconds * 1.3f, 51 + light))

@Immutable
internal data class HearthEmber(
    /** Fractions of the artwork. */
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val alpha: Float,
    val isGoldTint: Boolean
)

/** The log settles for a moment after it has been poked. */
internal const val STOKE_SECONDS = 2.1f

private const val STOKE_EMBERS = 4

/**
 * The sparks in the air at [seconds]. Now and then one comes off the logs, never more than two at a time, and
 * often there is none. For a moment after [stokedAt] a few more rise. All stay inside [area].
 */
internal fun hearthEmbersAt(seconds: Float, area: Rect?, stokedAt: Float? = null): List<HearthEmber> {
    if (area == null) return emptyList()
    return buildList {
        ember(area, seconds, period = 4.7f, chance = 0.55f, seed = 71)
        ember(area, seconds, period = 7.9f, chance = 0.45f, seed = 72)
        val sinceStoked = if (stokedAt == null) return@buildList else seconds - stokedAt
        if (sinceStoked !in 0f..STOKE_SECONDS) return@buildList
        val poke = (stokedAt * 10f).toInt()
        repeat(STOKE_EMBERS) { i ->
            val lifetime = 1.1f + 0.5f * scattered(poke + i, 81)
            rising(area, (sinceStoked - 0.14f * i) / lifetime, poke + i, seed = 82)?.let(::add)
        }
    }
}

private fun MutableList<HearthEmber>.ember(area: Rect, seconds: Float, period: Float, chance: Float, seed: Int) {
    val turn = floor(seconds / period).toInt()
    if (scattered(turn, seed) > chance) return
    val lifetime = 1.8f + 1.0f * scattered(turn, seed + 100)
    val start = turn * period + (period - lifetime) * scattered(turn, seed + 200)
    rising(area, (seconds - start) / lifetime, turn, seed + 300)?.let(::add)
}

/** One spark at [age] 0 to 1: quick off the logs, slower and fainter as it cools. */
private fun rising(area: Rect, age: Float, index: Int, seed: Int): HearthEmber? {
    if (age <= 0f || age >= 1f) return null
    val reach = 0.60f + 0.40f * scattered(index, seed + 1)
    val drift = 0.30f * (scattered(index, seed + 2) - 0.5f)
    val sway = 0.06f * sin((age * 2.4f + scattered(index, seed + 3)) * PI).toFloat()
    val x = (0.22f + 0.56f * scattered(index, seed) + drift * age + sway).coerceIn(0f, 1f)
    return HearthEmber(
        x = area.left + area.width * x,
        y = area.bottom - area.height * reach * (1f - (1f - age).pow(1.6f)),
        radiusDp = (0.65f + 0.45f * scattered(index, seed + 4)) * (1f - 0.35f * age),
        alpha = 0.85f * (age / 0.12f).coerceAtMost(1f) * (1f - age).pow(0.8f),
        isGoldTint = scattered(index, seed + 5) > 0.4f
    )
}
