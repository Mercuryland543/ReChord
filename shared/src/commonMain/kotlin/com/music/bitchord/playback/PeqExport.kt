package com.music.bitchord.playback

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * This curve as an Equalizer APO text file, the format [PeqProfileParser] reads back and the one
 * most DAC apps and other equalisers import. Null when the curve changes nothing.
 */
fun EqCurve.toEqualizerApoText(name: String): String? {
    val filters = gainsDb.indices.mapNotNull { slot ->
        val gain = gainsDb[slot]
        if (abs(gain) < 0.05f) return@mapNotNull null
        val fixed = EqLayout.slots.getOrNull(slot)
        val kind = kinds?.getOrNull(slot) ?: fixed?.kind ?: return@mapNotNull null
        val hz = frequenciesHz?.getOrNull(slot) ?: fixed?.frequencyHz ?: return@mapNotNull null
        val token = when (kind) {
            FilterKind.BELL -> "PK"
            FilterKind.LOW_SHELF -> "LSC"
            FilterKind.HIGH_SHELF -> "HSC"
        }
        "ON $token Fc ${decimals(hz, 10)} Hz Gain ${decimals(gain, 10)} dB Q ${decimals(qs[slot], 1000)}"
    }
    if (filters.isEmpty() && abs(preampDb) < 0.05f) return null
    return buildString {
        appendLine("# Name: ${name.replace('\n', ' ').replace('\r', ' ').trim()}")
        appendLine("Preamp: ${decimals(preampDb, 10)} dB")
        filters.forEachIndexed { index, filter -> appendLine("Filter ${index + 1}: $filter") }
    }
}

/** [value] rounded to one part in [scale], always with a point as the decimal mark. */
private fun decimals(value: Float, scale: Int): String {
    val scaled = (value.toDouble() * scale).roundToInt()
    val whole = abs(scaled) / scale
    val fraction = (abs(scaled) % scale).toString().padStart(scale.toString().length - 1, '0')
    return "${if (scaled < 0) "-" else ""}$whole.$fraction"
}
