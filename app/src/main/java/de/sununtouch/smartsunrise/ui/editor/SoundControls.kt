package de.sununtouch.smartsunrise.ui.editor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import de.sununtouch.smartsunrise.data.AppLog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.alarm.AudioController
import de.sununtouch.smartsunrise.alarm.BundledSound
import de.sununtouch.smartsunrise.alarm.GeneratedSoundFile
import de.sununtouch.smartsunrise.domain.AlarmSound
import de.sununtouch.smartsunrise.domain.BeepVoice
import de.sununtouch.smartsunrise.domain.BirdVoice
import de.sununtouch.smartsunrise.domain.ChimeVoice
import de.sununtouch.smartsunrise.domain.GeneratedVoice
import de.sununtouch.smartsunrise.domain.SeaVoice
import de.sununtouch.smartsunrise.domain.SliderMarks
import de.sununtouch.smartsunrise.domain.WindVoice
import de.sununtouch.smartsunrise.ui.common.LabeledSlider
import de.sununtouch.smartsunrise.ui.common.formatMinutesSeconds
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val TAG = "SoundControls"
private const val START_PREVIEW_MILLIS = 5_000L
private const val MILLIS_PER_SECOND = 1_000f

/** Returns the display name of the sound. It is read in the background, as this can take a moment. */
@Composable
internal fun rememberSoundTitle(sound: AlarmSound): String {
    val context = LocalContext.current
    val defaultTitle = stringResource(R.string.alarm_sound_default)
    val title by produceState(defaultTitle, sound.uri) {
        value = sound.uri?.let { soundTitle(context, it.toUri()) } ?: defaultTitle
    }
    return title
}

/**
 * The sound as a row that opens the choice of sounds in a dialog, with the settings of a generated sound below it. Used
 * where there is no room for the whole list, as in the timer settings.
 */
@Composable
internal fun SoundPicker(sound: AlarmSound, preview: SoundPreview, onUriChange: (String?) -> Unit) {
    var showChoice by rememberSaveable { mutableStateOf(false) }
    val title = rememberSoundTitle(sound)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = { showChoice = true })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.alarm_sound), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Decorative, as the role of the row already announces that it opens something.
        Icon(
            painterResource(R.drawable.ic_expand),
            contentDescription = null,
            modifier = Modifier.rotate(-90f),
        )
    }
    GeneratedVoiceControls(sound, preview, onUriChange)
    if (showChoice) SoundChoiceDialog(sound, preview, onUriChange, onDismiss = { showChoice = false })
}

/**
 * The sound of the simple editor (draft): a symbol, the name of the sound, and a button that plays it. A tap on the row
 * opens the choice of sounds in a dialog.
 */
@Composable
internal fun SoundRow(sound: AlarmSound, preview: SoundPreview, onUriChange: (String?) -> Unit) {
    var showChoice by rememberSaveable { mutableStateOf(false) }
    val title = rememberSoundTitle(sound)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(R.string.alarm_sound),
                role = Role.Button,
                onClick = { showChoice = true },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(R.drawable.ic_sound)
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.alarm_sound), style = AppTheme.type.titleMedium)
            Text(title, style = AppTheme.type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PlayButton(playing = preview.isPlaying, soundTitle = title) {
            if (preview.isPlaying) preview.stop() else preview.play(sound)
        }
    }
    GeneratedVoiceControls(sound, preview, onUriChange)
    if (showChoice) SoundChoiceDialog(sound, preview, onUriChange, onDismiss = { showChoice = false })
}

/** The settings of a generated sound, if [sound] is one. */
@Composable
internal fun GeneratedVoiceControls(sound: AlarmSound, preview: SoundPreview, onUriChange: (String?) -> Unit) {
    GeneratedVoice.fromUri(sound.uri)?.let { voice ->
        VoiceControls(
            voice = voice,
            onChange = { onUriChange(it.toUri()) },
            onChangeFinished = { preview.playChanged(sound.copy(uri = it.toUri()), START_PREVIEW_MILLIS) },
        )
    }
}

/** [SoundChoiceList] in a dialog, which stays open while a system sound or a file is being chosen. */
@Composable
private fun SoundChoiceDialog(
    sound: AlarmSound,
    preview: SoundPreview,
    onUriChange: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val close = {
        preview.stop()
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.alarm_sound)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                SoundChoiceList(sound, preview, onUriChange)
            }
        },
        confirmButton = {
            TextButton(onClick = close) { Text(stringResource(R.string.action_ok)) }
        },
    )
}

/**
 * All sounds as a radio list with a play button for each (E4): the system alarm sound, the sounds of the app, a system
 * sound or an own file in use, and two rows that open the pickers for those. A tap on a row chooses the sound, the
 * button only plays it.
 */
@Composable
internal fun SoundChoiceList(sound: AlarmSound, preview: SoundPreview, onUriChange: (String?) -> Unit) {
    val context = LocalContext.current
    val current = BundledSound.of(context, sound.uri)
    val chooseUri = { uri: String? ->
        preview.stop()
        onUriChange(uri)
    }
    val ringtoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.let {
                IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            }
            uri?.let { chooseUri(it.toString()) }
        }
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            keepReadAccess(context, uri)
            chooseUri(uri.toString())
        }
    }

    @Composable
    fun Choice(title: String, uri: String?, selected: Boolean) {
        // Follows what really plays, also when a slider or a changed setting started it, so that the stop symbol is
        // always on the row of the sound that is heard.
        val playsThis = preview.playing.let { it != null && it.uri == uri }
        SoundChoiceRow(
            title = title,
            selected = selected,
            onSelect = { if (!selected) chooseUri(uri) },
            playing = playsThis,
            onPlay = {
                if (playsThis) {
                    preview.stop()
                } else {
                    // The chosen sound plays from its start position, any other one from its beginning.
                    preview.play(sound.copy(uri = uri, startOffsetSeconds = if (selected) sound.startOffsetSeconds else 0))
                }
            },
        )
    }

    Column(modifier = Modifier.selectableGroup()) {
        Choice(stringResource(R.string.alarm_sound_default), null, selected = sound.uri == null)
        BundledSound.entries.forEach { option ->
            // Choosing a generated sound again must not throw away its adjusted settings.
            val uri = if (option == current) sound.uri else option.uri(context)
            Choice(stringResource(option.title), uri, selected = option == current)
        }
        // A system sound or a file in use gets a row of its own, so that it can be seen and played.
        if (sound.uri != null && current == null) {
            Choice(rememberSoundTitle(sound), sound.uri, selected = true)
        }
        PickerRow(stringResource(R.string.editor_sound_system_row)) { ringtoneLauncher.launch(ringtonePickerIntent(sound.uri)) }
        PickerRow(stringResource(R.string.editor_sound_file_row)) { fileLauncher.launch(arrayOf("audio/*")) }
    }
}

/**
 * A row of [SoundChoiceList] that opens a picker. It looks like the other rows, but is a button for a screen reader, as
 * it chooses nothing by itself.
 */
@Composable
private fun PickerRow(title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = false, onClick = null, modifier = Modifier.clearAndSetSemantics { })
        Text(title, style = AppTheme.type.body, modifier = Modifier.weight(1f))
    }
}

/** One sound of [SoundChoiceList], with a button that plays it. */
@Composable
private fun SoundChoiceRow(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    playing: Boolean,
    onPlay: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Null, as the whole row reacts to a tap.
        RadioButton(selected = selected, onClick = null)
        Text(title, style = AppTheme.type.body, modifier = Modifier.weight(1f))
        PlayButton(playing = playing, soundTitle = title, onClick = onPlay)
    }
}

/** A round button that plays a sound, and stops it while it plays. A screen reader hears the name of the sound. */
@Composable
internal fun PlayButton(playing: Boolean, soundTitle: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick) {
        Icon(
            painterResource(if (playing) R.drawable.ic_stop else R.drawable.ic_play),
            contentDescription = stringResource(
                if (playing) R.string.editor_sound_stop_named else R.string.editor_sound_play_named,
                soundTitle,
            ),
        )
    }
}


/** One setting of a generated sound. */
private class VoiceSlider(
    @param:StringRes val label: Int,
    val value: Int,
    val range: IntRange,
    default: Int,
    val isMillis: Boolean = false,
    val change: (Int) -> GeneratedVoice,
) {
    /** The default, 100 % where that leaves the sound as it is, and quarters on a plain percent range. */
    val marks = when {
        range == 0..100 -> SliderMarks.of(default, minor = SliderMarks.PERCENT_QUARTERS)
        !isMillis && 100 in range -> SliderMarks.of(default, 100)
        else -> SliderMarks.of(default)
    }
}

@StringRes
private fun adjustTitle(voice: GeneratedVoice): Int = when (voice) {
    is BirdVoice -> R.string.bird_adjust
    is SeaVoice -> R.string.sea_adjust
    is WindVoice -> R.string.wind_adjust
    is ChimeVoice -> R.string.chime_adjust
    is BeepVoice -> R.string.beep_adjust
}

private fun slidersOf(voice: GeneratedVoice): List<VoiceSlider> = when (voice) {
    is BirdVoice -> listOf(
        VoiceSlider(R.string.bird_pitch, voice.pitchPercent, BirdVoice.PITCH_RANGE, BirdVoice().pitchPercent) { voice.copy(pitchPercent = it) },
        VoiceSlider(R.string.bird_tempo, voice.tempoPercent, BirdVoice.TEMPO_RANGE, BirdVoice().tempoPercent) { voice.copy(tempoPercent = it) },
        VoiceSlider(R.string.bird_trill, voice.trillPercent, 0..100, BirdVoice().trillPercent) { voice.copy(trillPercent = it) },
        VoiceSlider(R.string.bird_warble, voice.warblePercent, 0..100, BirdVoice().warblePercent) { voice.copy(warblePercent = it) },
        VoiceSlider(R.string.bird_answer, voice.answerPercent, 0..100, BirdVoice().answerPercent) { voice.copy(answerPercent = it) },
    )
    is SeaVoice -> listOf(
        VoiceSlider(R.string.sea_pace, voice.pacePercent, SeaVoice.PACE_RANGE, SeaVoice().pacePercent) { voice.copy(pacePercent = it) },
        VoiceSlider(R.string.sea_power, voice.powerPercent, 0..100, SeaVoice().powerPercent) { voice.copy(powerPercent = it) },
        VoiceSlider(R.string.sea_brightness, voice.brightnessPercent, 0..100, SeaVoice().brightnessPercent) { voice.copy(brightnessPercent = it) },
        VoiceSlider(R.string.sea_foam, voice.foamPercent, 0..100, SeaVoice().foamPercent) { voice.copy(foamPercent = it) },
    )
    is WindVoice -> listOf(
        VoiceSlider(R.string.wind_strength, voice.strengthPercent, 0..100, WindVoice().strengthPercent) { voice.copy(strengthPercent = it) },
        VoiceSlider(R.string.wind_gusts, voice.gustPercent, 0..100, WindVoice().gustPercent) { voice.copy(gustPercent = it) },
        VoiceSlider(R.string.wind_pitch, voice.pitchPercent, WindVoice.PITCH_RANGE, WindVoice().pitchPercent) { voice.copy(pitchPercent = it) },
        VoiceSlider(R.string.wind_howl, voice.howlPercent, 0..100, WindVoice().howlPercent) { voice.copy(howlPercent = it) },
    )
    is BeepVoice -> listOf(
        VoiceSlider(R.string.bird_pitch, voice.pitchPercent, BeepVoice.PITCH_RANGE, BeepVoice().pitchPercent) { voice.copy(pitchPercent = it) },
        VoiceSlider(R.string.beep_gap, voice.gapMillis, BeepVoice.GAP_RANGE, BeepVoice().gapMillis, isMillis = true) { voice.copy(gapMillis = it) },
        VoiceSlider(R.string.beep_pause, voice.pauseMillis, BeepVoice.PAUSE_RANGE, BeepVoice().pauseMillis, isMillis = true) { voice.copy(pauseMillis = it) },
    )
    is ChimeVoice -> listOf(
        VoiceSlider(R.string.bird_pitch, voice.pitchPercent, ChimeVoice.PITCH_RANGE, ChimeVoice().pitchPercent) { voice.copy(pitchPercent = it) },
        VoiceSlider(R.string.bird_tempo, voice.tempoPercent, ChimeVoice.TEMPO_RANGE, ChimeVoice().tempoPercent) { voice.copy(tempoPercent = it) },
    )
}

/**
 * Adjusts a generated sound, closed at first. Each change is a new sound for the alarm, and it can be heard when a
 * slider is released, as writing a sound for every step would not keep up. A running preview just goes on until then.
 */
@Composable
private fun VoiceControls(
    voice: GeneratedVoice,
    onChange: (GeneratedVoice) -> Unit,
    onChangeFinished: (GeneratedVoice) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "arrowRotation")
    val stateText = stringResource(if (expanded) R.string.state_open else R.string.state_closed)
    // A tap on a slider ends before the new value has come back through the alarm.
    val latest = remember { mutableStateOf(voice) }
    SideEffect { latest.value = voice }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand),
                role = Role.Button,
                onClick = { expanded = !expanded },
            )
            .semantics { stateDescription = stateText }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(adjustTitle(voice)),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        // Decorative, as the row itself announces its state and action.
        Icon(
            painterResource(R.drawable.ic_expand),
            contentDescription = null,
            modifier = Modifier.rotate(arrowRotation),
        )
    }
    if (!expanded) return

    slidersOf(voice).forEach { slider ->
        LabeledSlider(
            label = stringResource(slider.label),
            value = slider.value,
            range = slider.range,
            valueText = if (slider.isMillis) {
                stringResource(R.string.value_decimal_seconds, slider.value / MILLIS_PER_SECOND)
            } else {
                stringResource(R.string.value_percent, slider.value)
            },
            onValueChange = {
                latest.value = slider.change(it)
                onChange(latest.value)
            },
            onValueChangeFinished = { onChangeFinished(latest.value) },
            marks = slider.marks,
        )
    }
}

/**
 * Plays the sound the way the alarm will, including the raised alarm volume, to give feedback while the user adjusts
 * it. A preview started by a slider ends by itself shortly after the slider is released, while one started by its
 * button keeps playing through any change.
 */
@Stable
internal class SoundPreview(private val context: Context, private val scope: CoroutineScope) {
    private val audio = AudioController(context, scope)
    private var stopJob: Job? = null
    private var replaceJob: Job? = null
    private var endsByItself = false

    var isPlaying by mutableStateOf(false)
        private set

    /** The sound that plays, or null. A change through a slider or a setting replaces it. */
    var playing by mutableStateOf<AlarmSound?>(null)
        private set

    /** Starts [sound] from its start position, without its fade-in, which would only delay the feedback. */
    fun play(sound: AlarmSound) {
        stopJob?.cancel()
        audio.stop()
        audio.start(sound.copy(fadeInEnabled = false))
        isPlaying = true
        playing = sound
        endsByItself = false
    }

    /** Ends everything, also a change that is still on its way. */
    fun stop() {
        stopJob?.cancel()
        replaceJob?.cancel()
        audio.stop()
        isPlaying = false
        playing = null
    }

    /** Follows a volume slider, and starts the sound if nothing plays yet. */
    fun adjustVolume(sound: AlarmSound, percent: Int) {
        stopJob?.cancel()
        if (!isPlaying) {
            play(sound)
            endsByItself = true
        }
        audio.setVolumePercent(percent)
    }

    /** Plays [sound] from its start position, and only for a moment unless the button had started the preview. */
    fun playBriefly(sound: AlarmSound, delayMillis: Long) {
        val ends = !isPlaying || endsByItself
        play(sound)
        endsByItself = ends
        stopAfter(delayMillis)
    }

    /** Lets [sound] be heard after a change: for a moment if nothing plays yet, and otherwise right on. */
    fun playChanged(sound: AlarmSound, delayMillis: Long) {
        if (isPlaying) replace(sound, delayMillis) else playBriefly(sound, delayMillis)
    }

    /** Moves a running preview on to [sound]. The old sound plays on until a generated sound is written. */
    private fun replace(sound: AlarmSound, delayMillis: Long) {
        replaceJob?.cancel()
        replaceJob = scope.launch {
            GeneratedVoice.fromUri(sound.uri)?.let { voice ->
                try {
                    withContext(Dispatchers.Default) { GeneratedSoundFile.fileFor(context, voice) }
                } catch (e: IOException) {
                    // Playing it tries the same again, and falls back to another sound if it fails there too.
                    AppLog.w(TAG, "Could not write the generated sound ahead", e)
                }
            }
            val ends = endsByItself
            play(sound)
            endsByItself = ends
            stopAfter(delayMillis)
        }
    }

    /** Lets a preview that a slider started end after a moment. One started by the button goes on. */
    fun stopAfter(delayMillis: Long) {
        stopJob?.cancel()
        if (!endsByItself) return
        stopJob = scope.launch {
            delay(delayMillis)
            stop()
        }
    }
}

/** A preview that ends along with its screen, and when the app goes to the background. */
@Composable
internal fun rememberSoundPreview(): SoundPreview {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = remember { SoundPreview(context, scope) }
    DisposableEffect(Unit) { onDispose { preview.stop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { preview.stop() }
    return preview
}

/** Shows the start position, if the length of the sound can be read. */
@Composable
internal fun SoundStartSlider(sound: AlarmSound, preview: SoundPreview, onOffsetChange: (Int) -> Unit) {
    val context = LocalContext.current
    val uri = sound.uri?.takeIf { GeneratedVoice.fromUri(it) == null } ?: return
    val lengthSeconds by produceState<Int?>(null, uri) {
        value = withContext(Dispatchers.IO) { soundLengthSeconds(context, uri.toUri()) }
    }
    val length = lengthSeconds?.takeIf { it > 0 } ?: return

    LabeledSlider(
        label = stringResource(R.string.alarm_sound_start),
        value = sound.startOffsetSeconds.coerceAtMost(length),
        range = 0..length,
        valueText = formatMinutesSeconds(sound.startOffsetSeconds),
        onValueChange = onOffsetChange,
        onValueChangeFinished = { preview.playBriefly(sound, START_PREVIEW_MILLIS) },
        marks = SliderMarks.of(AlarmSound().startOffsetSeconds),
    )
}

/** Starts and stops the preview. */
@Composable
internal fun SoundPreviewButton(sound: AlarmSound, preview: SoundPreview) {
    OutlinedButton(
        onClick = { if (preview.isPlaying) preview.stop() else preview.play(sound) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(if (preview.isPlaying) R.string.alarm_preview_stop else R.string.alarm_preview))
    }
}

private fun ringtonePickerIntent(currentUri: String?): Intent =
    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, currentUri?.toUri())

/** Without this, access to the file would end with the current process. */
private fun keepReadAccess(context: Context, uri: Uri) {
    try {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (e: SecurityException) {
        AppLog.w(TAG, "Could not keep access to $uri", e)
    }
}

private suspend fun soundTitle(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    BundledSound.of(context, uri.toString())?.let { return@withContext context.getString(it.title) }
    try {
        val displayName = context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        displayName ?: RingtoneManager.getRingtone(context, uri)?.getTitle(context)
    } catch (e: Exception) {
        AppLog.w(TAG, "Could not read the title of $uri", e)
        null
    }
}

private fun soundLengthSeconds(context: Context, uri: Uri): Int? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            ?.let { (it / 1000).toInt() }
    } catch (e: Exception) {
        AppLog.w(TAG, "Could not read the length of $uri", e)
        null
    } finally {
        retriever.release()
    }
}
