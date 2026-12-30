package com.music.bitchord.ui.components.pinch

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.music.bitchord.data.settings.LibraryViewType
import com.music.bitchord.ui.components.LibraryGridSpec
import kotlin.math.ln

/** Every view a pinch goes through, from the fewest and largest items to the most and smallest. */
internal val PINCH_LADDER = listOf(
    LibraryViewType.LIST_LARGE,
    LibraryViewType.LIST,
    LibraryViewType.GRID_2,
    LibraryViewType.GRID_3,
    LibraryViewType.GRID_4,
    LibraryViewType.GRID_5,
    LibraryViewType.GRID_6,
)

/** Where this layout stands on [PINCH_LADDER]: Auto counts as the columns it came out at. */
internal val LibraryGridSpec.pinchStep: Int
    get() = if (large) 0 else columns.coerceIn(1, PINCH_LADDER.lastIndex)

/** The view one step from this one, or null past either end. */
fun LibraryGridSpec.pinchedTo(larger: Boolean): LibraryViewType? =
    PINCH_LADDER.getOrNull(pinchStep + if (larger) -1 else 1)

/** How far the fingers move apart or together, as a ratio, before a pinch counts. */
private val PINCH_SLOP = ln(1.06f)

/** The ratio that carries the list the whole way to the next view. */
private val PINCH_FULL = ln(1.45f)

/** Which way [ratio] pinches: true for apart, false for together, null while it is too little to tell. */
internal fun pinchDirection(ratio: Float): Boolean? {
    val travel = ln(ratio)
    return if (travel > PINCH_SLOP) true else if (travel < -PINCH_SLOP) false else null
}

/** How much of the way to the next view [ratio] is, 0 to 1. */
internal fun pinchFraction(ratio: Float, larger: Boolean): Float {
    val travel = ln(ratio) * if (larger) 1f else -1f
    return ((travel - PINCH_SLOP) / (PINCH_FULL - PINCH_SLOP)).coerceIn(0f, 1f)
}

/**
 * Where the covers of one layout stand, worked out from those on screen, so
 * that an item only one of the two layouts shows still has somewhere to come
 * from or go to.
 */
internal class CoverLattice(
    private val columns: Int,
    private val anchorIndex: Int,
    private val anchor: Rect,
    private val pitchX: Float,
    private val pitchY: Float,
) {
    fun coverAt(index: Int): Rect {
        val across = index % columns - anchorIndex % columns
        val down = index / columns - anchorIndex / columns
        return anchor.translate(Offset(across * pitchX, down * pitchY))
    }

    companion object {
        /** Null without a cover to measure from. [rowHeight] stands in when all are in one row. */
        fun of(covers: Map<Int, Rect>, columns: Int, near: Int, rowHeight: Float): CoverLattice? {
            val anchorIndex = covers.keys.minByOrNull { kotlin.math.abs(it - near) } ?: return null
            val anchor = covers.getValue(anchorIndex)
            val row = covers.keys.filter { it / columns == anchorIndex / columns }
            val left = row.minBy { it % columns }
            val right = row.maxBy { it % columns }
            val pitchX = if (left == right) anchor.width * 1.1f
            else (covers.getValue(right).left - covers.getValue(left).left) / (right - left)
            val top = covers.keys.minBy { it / columns }
            val bottom = covers.keys.maxBy { it / columns }
            val rows = bottom / columns - top / columns
            val pitchY = if (rows == 0) rowHeight
            else (covers.getValue(bottom).top - covers.getValue(top).top) / rows
            return CoverLattice(columns, anchorIndex, anchor, pitchX, pitchY)
        }
    }
}

internal fun lerpRect(from: Rect, to: Rect, fraction: Float): Rect = Rect(
    Offset(
        from.left + (to.left - from.left) * fraction,
        from.top + (to.top - from.top) * fraction,
    ),
    Size(
        (from.width + (to.width - from.width) * fraction).coerceAtLeast(1f),
        (from.height + (to.height - from.height) * fraction).coerceAtLeast(1f),
    ),
)

/** 0 up to [from], 1 past [to], straight in between. */
internal fun ramp(value: Float, from: Float, to: Float): Float = ((value - from) / (to - from)).coerceIn(0f, 1f)

/**
 * Where the rest of [item] goes while its [cover] is at [now]: held to the edge
 * of the cover it was laid out against, so the text is pushed along by a cover
 * that grows instead of being run over by it.
 */
internal fun restAt(item: Rect, cover: Rect, now: Rect): Offset {
    val beside = maxOf(item.right - cover.right, cover.left - item.left) > item.bottom - cover.bottom
    val shift = when {
        !beside -> now.bottomLeft - cover.bottomLeft
        item.right - cover.right >= cover.left - item.left -> now.centerRight - cover.centerRight
        else -> now.centerLeft - cover.centerLeft
    }
    return item.topLeft + shift
}
