package com.music.bitchord.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.music.bitchord.R

/**
 * Rows of one height that a handle drags into another order. [row] draws one,
 * and places the handle it is given; [onReorder] hears the order once, when
 * the finger lifts.
 */
@Composable
internal fun <T : Any> ArrangeableRows(
    items: List<T>,
    onReorder: (List<T>) -> Unit,
    row: @Composable (item: T, handle: @Composable () -> Unit) -> Unit,
) {
    // Not keyed on [items]: the handles' gestures hold on to this one state for as long as their rows live.
    var order by remember { mutableStateOf(items) }
    LaunchedEffect(items) { order = items }
    var dragged by remember { mutableStateOf<T?>(null) }
    var drag by remember { mutableFloatStateOf(0f) }
    var startIndex by remember { mutableIntStateOf(0) }
    var pitch by remember { mutableIntStateOf(0) }
    val currentItems by rememberUpdatedState(items)
    val currentOnReorder by rememberUpdatedState(onReorder)

    fun advance(item: T, delta: Float) {
        if (pitch <= 0) return
        // The ends of the list are the ends of the travel, from where the row began.
        drag = (drag + delta).coerceIn(-startIndex * pitch.toFloat(), (order.lastIndex - startIndex) * pitch.toFloat())
        while (true) {
            val at = order.indexOf(item)
            val offset = drag - (at - startIndex) * pitch
            val to = when {
                offset > pitch * SWAP_THRESHOLD && at < order.lastIndex -> at + 1
                offset < -pitch * SWAP_THRESHOLD && at > 0 -> at - 1
                else -> return
            }
            order = order.toMutableList().apply { add(to, removeAt(at)) }
        }
    }

    Column {
        order.forEach { item ->
            // Keyed on the item so a swap moves the row, gesture and all, rather than restarting it.
            key(item) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .zIndex(if (dragged == item) 1f else 0f)
                        .onSizeChanged { pitch = it.height }
                        .graphicsLayer {
                            translationY = if (dragged == item) drag - (order.indexOf(item) - startIndex) * pitch else 0f
                        },
                ) {
                    row(item) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(48.dp).pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = {
                                        drag = 0f
                                        startIndex = order.indexOf(item)
                                        dragged = item
                                    },
                                    onDrag = { change, delta ->
                                        change.consume()
                                        advance(item, delta.y)
                                    },
                                    onDragEnd = {
                                        dragged = null
                                        if (order != currentItems) currentOnReorder(order)
                                    },
                                    onDragCancel = {
                                        dragged = null
                                        order = currentItems
                                    },
                                )
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = stringResource(R.string.drag_to_reorder),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Past halfway, so a shake at the crossing does not flip the two rows back and forth. */
private const val SWAP_THRESHOLD = 0.6f
