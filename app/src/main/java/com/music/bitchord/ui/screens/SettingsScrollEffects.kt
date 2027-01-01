package com.music.bitchord.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.EffectStrength
import com.music.bitchord.data.settings.ScrollEffects
import com.music.bitchord.ui.icons.SfIcons

/** How covers move as pages scroll and open: each movement on its own, and how far they all go. */
@Composable
internal fun SettingsPageContext.CoverMovementRows(page: String) {
    val effects by AppSettings.scrollEffects.collectAsStateWithLifecycle()
    // Reduce animation stops them all, so their switches say so rather than do nothing.
    val still = prefs.reduceAnimation
    val footer = if (still) stringResource(R.string.scroll_effects_still) else null
    SearchableSettingsGroup(search, page, header = stringResource(R.string.scroll_effects_header), footer = footer) {
        fun effect(key: String, title: String, explanation: String, checked: Boolean, change: ScrollEffects.(Boolean) -> ScrollEffects) =
            switchRow(
                key = key,
                icon = EFFECT_ICONS.getValue(key),
                title = title,
                explanation = explanation,
                checked = checked && !still,
                onChange = { AppSettings.setScrollEffects(AppSettings.scrollEffects.value.change(it)) },
                "animation", "motion", "scroll", "parallax", "cover",
                enabled = !still,
            )
        effect("effect_depth", stringResource(R.string.scroll_effects_depth), stringResource(R.string.scroll_effects_depth_s), effects.depth) { copy(depth = it) }
        effect("effect_edges", stringResource(R.string.scroll_effects_edges), stringResource(R.string.scroll_effects_edges_s), effects.edges) { copy(edges = it) }
        effect("effect_reveal", stringResource(R.string.scroll_effects_reveal), stringResource(R.string.scroll_effects_reveal_s), effects.reveal) { copy(reveal = it) }
        effect("effect_open", stringResource(R.string.scroll_effects_open), stringResource(R.string.scroll_effects_open_s), effects.open) { copy(open = it) }
        if (!still && (effects.depth || effects.edges || effects.reveal || effects.open)) {
            optionsRow(
                key = "effect_strength",
                icon = SfIcons.Tune,
                title = stringResource(R.string.scroll_effects_strength),
                explanation = stringResource(R.string.scroll_effects_strength_s),
                options = EffectStrength.entries.map { stringResource(it.label()) },
                selectedIndex = effects.strength.ordinal,
                onSelect = { AppSettings.setScrollEffects(AppSettings.scrollEffects.value.copy(strength = EffectStrength.entries[it])) },
                "animation", "motion", "performance",
            )
        }
    }
}

private val EFFECT_ICONS = mapOf(
    "effect_depth" to SfIcons.Album,
    "effect_edges" to SfIcons.Artist,
    "effect_reveal" to SfIcons.Apps,
    "effect_open" to SfIcons.Fullscreen,
)

private fun EffectStrength.label(): Int = when (this) {
    EffectStrength.SUBTLE -> R.string.scroll_effects_subtle
    EffectStrength.MEDIUM -> R.string.scroll_effects_medium
    EffectStrength.STRONG -> R.string.scroll_effects_strong
}
