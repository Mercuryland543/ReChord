package com.music.bitchord.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember

/** Whether the cards here are too narrow for a button on the cover; a hold still opens the menu. */
val LocalDenseGrid = compositionLocalOf { false }

/**
 * Sets the text of the cards in [content] small when the grid is [dense], so a
 * card of a five- or six-column grid still shows a word or two of its title.
 */
@Composable
fun GridDensity(dense: Boolean, content: @Composable () -> Unit) {
    val type = MaterialTheme.typography
    val cardType = remember(type, dense) {
        if (!dense) type else type.copy(
            titleMedium = type.labelMedium,
            bodyMedium = type.labelSmall,
            bodySmall = type.labelSmall,
        )
    }
    CompositionLocalProvider(LocalDenseGrid provides dense) {
        MaterialTheme(typography = cardType, content = content)
    }
}
