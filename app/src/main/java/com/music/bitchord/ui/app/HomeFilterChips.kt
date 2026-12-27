package com.music.bitchord.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.viewmodel.HomeFilterFeed

/** YouTube Music's filters over its page. A tap applies one, and a tap on the applied one takes it off. */
@Composable
internal fun HomeFilterChips(feed: HomeFilterFeed) {
    val filters by feed.filters.collectAsStateWithLifecycle()
    val selected by feed.selected.collectAsStateWithLifecycle()
    if (filters.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    LazyRow(
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    ) {
        items(filters, key = { it.title }) { filter ->
            val applied = filter.title == selected?.title
            // The pill is slimmer than the 48 dp the finger gets.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .selectable(selected = applied, role = Role.Tab) { feed.toggle(filter) }
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = filter.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (applied) scheme.background else scheme.onBackground,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (applied) scheme.onBackground else scheme.onBackground.copy(alpha = 0.1f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}
