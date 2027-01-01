package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.headphones.AutoEqLibrary
import com.music.bitchord.playback.AudioRouting
import com.music.bitchord.playback.HeadphoneCatalog
import com.music.bitchord.playback.HeadphoneModel
import com.music.bitchord.playback.SoundDevice
import com.music.bitchord.playback.SoundProfiles
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.components.LocalSearchFieldOnSurface
import com.music.bitchord.ui.components.SearchField
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.SfIcons
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether headphones can be what is connected there. */
internal val SoundDevice.takesHeadphones: Boolean
    get() = kind == AudioRouting.Kind.WIRED || kind == AudioRouting.Kind.USB || kind == AudioRouting.Kind.BLUETOOTH

/** Chooses the measured correction for the headphones on the output being played through. */
@Composable
fun HeadphoneCorrectionPage(contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val device by SoundProfiles.device.collectAsStateWithLifecycle()
    Column(
        modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        val output = device?.takeIf { it.takesHeadphones }
        if (output == null) {
            SettingsGroup(topSpacing = 0.dp) {
                SettingsRow(
                    icon = SfIcons.Bluetooth,
                    title = stringResource(R.string.headphone_correction_connect),
                    subtitle = stringResource(R.string.headphone_correction_connect_subtitle),
                )
            }
        } else {
            CorrectionFor(output)
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun CorrectionFor(device: SoundDevice) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val current = rememberDeviceSound()?.headphones
    var query by rememberSaveable { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    var models by remember { mutableStateOf<List<HeadphoneModel>?>(null) }
    var failed by remember { mutableStateOf(false) }
    // The model being fetched, and the one that could not be.
    var loading by remember(device.key) { mutableStateOf<String?>(null) }
    var missed by remember(device.key) { mutableStateOf<String?>(null) }
    var fetching by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(attempt) {
        if (models != null) return@LaunchedEffect
        failed = false
        try {
            models = AutoEqLibrary.models(context)
        } catch (_: IOException) {
            failed = true
        }
    }
    val suggested by produceState<HeadphoneModel?>(null, models, device.name) {
        value = withContext(Dispatchers.Default) { models?.let { HeadphoneCatalog.match(it, device.name) } }
    }
    val results by produceState(emptyList<HeadphoneModel>(), models, query) {
        value = withContext(Dispatchers.Default) { models?.let { HeadphoneCatalog.search(it, query, MAX_RESULTS) }.orEmpty() }
    }

    fun choose(model: HeadphoneModel) {
        haptics.play(Haptic.Select)
        // The last one tapped is the one wanted, however slowly the one before it arrives.
        fetching?.cancel()
        loading = model.name
        missed = null
        fetching = scope.launch {
            try {
                SoundProfiles.setHeadphones(device, AutoEqLibrary.correctionFor(model))
            } catch (_: IOException) {
                missed = model.name
            }
            loading = null
        }
    }

    @Composable
    fun ModelRow(model: HeadphoneModel) {
        SettingsRow(
            icon = SfIcons.Bluetooth,
            title = model.name,
            subtitle = if (missed == model.name) {
                stringResource(R.string.headphone_correction_offline)
            } else {
                stringResource(R.string.headphone_correction_source, model.measurements.first().source)
            },
            onClick = { choose(model) },
            trailing = {
                when {
                    loading == model.name -> CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                    current?.model == model.name -> Icon(
                        SfIcons.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )
    }

    SettingsGroup(
        header = soundDeviceName(device),
        footer = stringResource(R.string.headphone_correction_footer),
        headerTopPadding = 0.dp,
    ) {
        if (current == null) {
            SettingsRow(
                icon = SfIcons.Bluetooth,
                title = stringResource(R.string.headphone_correction_none),
                subtitle = stringResource(R.string.headphone_correction_none_subtitle),
            )
        } else {
            fun switch(on: Boolean) {
                haptics.play(if (on) Haptic.ToggleOn else Haptic.ToggleOff)
                SoundProfiles.setHeadphones(device, current.copy(enabled = on))
            }
            SettingsRow(
                icon = SfIcons.Bluetooth,
                title = current.model,
                subtitle = stringResource(R.string.headphone_correction_source, current.source),
                checked = current.enabled,
                trailing = { IosSwitch(checked = current.enabled, onCheckedChange = ::switch) },
                onClick = { switch(!current.enabled) },
            )
            RowDivider()
            CompareSoundRow(enabled = current.enabled)
            RowDivider()
            DestructiveRow(label = stringResource(R.string.headphone_correction_remove)) {
                haptics.play(Haptic.Select)
                fetching?.cancel()
                loading = null
                SoundProfiles.setHeadphones(device, null)
            }
        }
    }

    suggested?.takeIf { it.name != current?.model && query.isBlank() }?.let { model ->
        SettingsGroup(header = stringResource(R.string.headphone_correction_suggested)) { ModelRow(model) }
    }

    SettingsHeader(stringResource(R.string.headphone_correction_search_header))
    Box(
        Modifier
            .padding(horizontal = GROUP_INSET)
            .height(46.dp)
            .background(settingsCardColor(), RoundedCornerShape(11.dp)),
    ) {
        CompositionLocalProvider(LocalSearchFieldOnSurface provides true) {
            SearchField(
                query = query,
                onQueryChange = { query = it },
                onSubmit = {},
                placeholder = stringResource(R.string.headphone_correction_search),
            )
        }
    }
    when {
        failed -> SettingsGroup(topSpacing = 12.dp) {
            SettingsRow(
                icon = SfIcons.Warning,
                title = stringResource(R.string.headphone_correction_offline),
                subtitle = stringResource(R.string.headphone_correction_retry),
                onClick = { attempt++ },
            )
        }
        models == null -> SettingsFooter(stringResource(R.string.headphone_correction_loading))
        results.isNotEmpty() -> SettingsGroup(topSpacing = 12.dp) {
            results.forEachIndexed { index, model ->
                if (index > 0) RowDivider()
                ModelRow(model)
            }
        }
        query.isNotBlank() -> SettingsFooter(stringResource(R.string.headphone_correction_no_results))
    }
}

private const val MAX_RESULTS = 30
