package com.cowfunk.guitar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cowfunk.guitar.audio.NativeAudioEngine
import com.cowfunk.guitar.audio.SamplePackManager
import com.cowfunk.guitar.midi.MidiInputHandler
import com.cowfunk.guitar.model.FunkChord
import com.cowfunk.guitar.model.FunkChordMapper
import com.cowfunk.guitar.model.GrooveStep
import com.cowfunk.guitar.model.StepType
import com.cowfunk.guitar.ui.UpdateDialog
import com.cowfunk.guitar.update.AndroidAppUpdater
import com.cowfunk.guitar.update.ReleaseUpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object StudioColors {
    val Bg = Color(0xFF0D1015)
    val Card = Color(0xFF151922)
    val CardBorder = Color(0xFF252C3A)
    val PadIdle = Color(0xFF1C2230)
    val PadBorder = Color(0xFF2E3749)
    val Amber = Color(0xFFF5A623)
    val AmberDim = Color(0xFF4A3412)
    val Gold = Color(0xFFFFCA62)
    val Teal = Color(0xFF4ECDC4)
    val TealDim = Color(0xFF153636)
    val ChuckDown = Color(0xFF3E4C66)
    val ChuckUp = Color(0xFF4E3F6B)
    val RestBg = Color(0xFF11151C)
    val Coral = Color(0xFFEF5350)
    val TextPrimary = Color(0xFFF2F5FA)
    val TextMuted = Color(0xFF8B95A8)
}

private val StepSubdivisions = arrayOf("1", "e", "+", "a", "2", "e", "+", "a", "3", "e", "+", "a", "4", "e", "+", "a")
private val NoteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

private fun formatVoicing(notes: IntArray): String =
    notes.joinToString("-") { NoteNames[((it % 12) + 12) % 12] }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val customDir = SamplePackManager.getCustomSamplesDir(this).absolutePath
        NativeAudioEngine.nativeStart(assets, customDir)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = StudioColors.Bg,
                    surface = StudioColors.Card,
                    primary = StudioColors.Amber,
                    secondary = StudioColors.Teal,
                    onBackground = StudioColors.TextPrimary,
                    onSurface = StudioColors.TextPrimary
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = StudioColors.Bg
                ) {
                    FunkGuitarScreen()
                }
            }
        }
    }

    override fun onDestroy() {
        NativeAudioEngine.nativeStop()
        super.onDestroy()
    }
}

@Composable
fun FunkGuitarScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    var isPlaying by remember { mutableStateOf(false) }
    var bpm by remember { mutableFloatStateOf(116f) }
    var swing by remember { mutableFloatStateOf(0.12f) }
    var strumSpreadMs by remember { mutableFloatStateOf(18f) }
    var autoWah by remember { mutableFloatStateOf(0.35f) }
    var compressor by remember { mutableFloatStateOf(0.45f) }
    var cabMix by remember { mutableFloatStateOf(0.65f) }
    var chorus by remember { mutableFloatStateOf(0.25f) }

    var selectedChordIdx by remember { mutableIntStateOf(0) }
    var activeChordLabel by remember { mutableStateOf(FunkChordMapper.defaultPads[0].name) }
    var selectedGroove by remember { mutableStateOf("Classic 16th") }
    var steps by remember {
        mutableStateOf(FunkChordMapper.grooves["Classic 16th"]!!.toList())
    }
    var playheadStep by remember { mutableIntStateOf(0) }

    // MIDI & Sample Pack state
    var midiDeviceCount by remember { mutableIntStateOf(0) }
    var customSampleCount by remember { mutableIntStateOf(SamplePackManager.countCustomSamples(context)) }
    var showSampleDialog by remember { mutableStateOf(false) }

    val wavPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val (imported, ignored) = withContext(Dispatchers.IO) {
                SamplePackManager.importWavUris(context, uris)
            }
            val customDir = SamplePackManager.getCustomSamplesDir(context).absolutePath
            val loaded = withContext(Dispatchers.IO) {
                NativeAudioEngine.nativeReloadSamples(context.assets, customDir)
            }
            customSampleCount = SamplePackManager.countCustomSamples(context)
            if (isPlaying) {
                NativeAudioEngine.nativeSetPlaying(true)
            }
            val msg = buildString {
                append("Imported $imported WAV(s), active custom: $loaded/19")
                if (ignored > 0) append(" ($ignored skipped: check filenames)")
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    val grooveNames = remember { FunkChordMapper.grooves.keys.toList() }

    DisposableEffect(context) {
        val midiHandler = MidiInputHandler(
            context = context,
            onChordSelected = { chord: FunkChord ->
                NativeAudioEngine.nativeSetChord(
                    chord.notes[0], chord.notes[1], chord.notes[2], chord.notes[3]
                )
                activeChordLabel = chord.name
                selectedChordIdx = FunkChordMapper.defaultPads.indexOfFirst { it.name == chord.name }
                if (!isPlaying) {
                    NativeAudioEngine.nativeTriggerStrum(true, 0.9f)
                }
            },
            onGrooveKeyswitch = { idx ->
                val name = grooveNames.getOrNull(idx) ?: return@MidiInputHandler
                val pattern = FunkChordMapper.grooves[name] ?: return@MidiInputHandler
                selectedGroove = name
                steps = pattern.toList()
                pattern.forEachIndexed { stepIdx, s ->
                    NativeAudioEngine.nativeSetStep(stepIdx, s.type.id, s.velocity)
                }
            },
            onManualChuck = { vel -> NativeAudioEngine.nativeTriggerChuck(true, vel) },
            onChokeAll = { NativeAudioEngine.nativeChokeAll() },
            onDeviceCountChanged = { count -> midiDeviceCount = count }
        )
        midiHandler.start()
        onDispose { midiHandler.stop() }
    }

    // Auto-update state
    var pendingUpdate by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadDetail by remember { mutableStateOf<String?>(null) }
    var autoCheckEnabled by remember { mutableStateOf(AndroidAppUpdater.isAutoCheckEnabled(context)) }

    // Push initial UI defaults to the native engine so chord/FX match on first tap.
    LaunchedEffect(Unit) {
        val initChord = FunkChordMapper.defaultPads[0]
        NativeAudioEngine.nativeSetChord(
            initChord.notes[0], initChord.notes[1], initChord.notes[2], initChord.notes[3]
        )
        steps.forEachIndexed { idx, s ->
            NativeAudioEngine.nativeSetStep(idx, s.type.id, s.velocity)
        }
        NativeAudioEngine.nativeSetBpm(bpm)
        NativeAudioEngine.nativeSetSwing(swing)
        NativeAudioEngine.nativeSetStrumSpreadMs(strumSpreadMs)
        NativeAudioEngine.nativeSetAutoWah(autoWah)
        NativeAudioEngine.nativeSetCompressor(compressor)
        NativeAudioEngine.nativeSetCabMix(cabMix)
        NativeAudioEngine.nativeSetChorus(chorus)

        if (autoCheckEnabled) {
            val result = withContext(Dispatchers.IO) {
                AndroidAppUpdater.checkForUpdate(context, includeSkipped = false)
            }
            result.getOrNull()?.let { pendingUpdate = it }
        }
    }

    // UI-only playhead poll (audio timing lives strictly in C++ onAudioReady).
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            playheadStep = NativeAudioEngine.nativeGetCurrentStep()
            delay(16L)
        }
    }

    if (showSampleDialog) {
        AlertDialog(
            onDismissRequest = { showSampleDialog = false },
            containerColor = StudioColors.Card,
            titleContentColor = StudioColors.TextPrimary,
            textContentColor = StudioColors.TextMuted,
            title = {
                Text("CUSTOM WAV SAMPLE PACK", fontSize = 15.sp, fontWeight = FontWeight.Black)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Loaded custom overrides: $customSampleCount / 19",
                        color = StudioColors.Amber,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Import 16-bit mono 44.1/48 kHz WAVs using these exact filenames to replace the built-in samples:",
                        fontSize = 12.sp
                    )
                    Text(
                        "• note_50.wav .. note_74.wav (every 3 semitones: 50,53,56,59,62,65,68,71,74)\n" +
                        "• chuck_down_0..3.wav & chuck_up_0..3.wav\n" +
                        "• slide_0.wav, slide_1.wav",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        color = StudioColors.TextPrimary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSampleDialog = false
                    wavPickerLauncher.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*"))
                }) {
                    Text("IMPORT WAVS", color = StudioColors.Amber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row {
                    if (customSampleCount > 0) {
                        TextButton(onClick = {
                            showSampleDialog = false
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    SamplePackManager.clearCustomSamples(context)
                                    val customDir = SamplePackManager.getCustomSamplesDir(context).absolutePath
                                    NativeAudioEngine.nativeReloadSamples(context.assets, customDir)
                                }
                                customSampleCount = 0
                                if (isPlaying) NativeAudioEngine.nativeSetPlaying(true)
                                Toast.makeText(context, "Restored built-in sample pack", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Text("RESET", color = StudioColors.Coral)
                        }
                    }
                    TextButton(onClick = { showSampleDialog = false }) {
                        Text("CLOSE", color = StudioColors.TextMuted)
                    }
                }
            }
        )
    }

    pendingUpdate?.let { info ->
        UpdateDialog(
            currentVersion = AndroidAppUpdater.currentVersion,
            updateInfo = info,
            isDownloading = isDownloadingUpdate,
            downloadProgress = downloadProgress,
            downloadDetail = downloadDetail,
            autoCheckEnabled = autoCheckEnabled,
            onToggleAutoCheck = { enabled ->
                autoCheckEnabled = enabled
                AndroidAppUpdater.setAutoCheckEnabled(context, enabled)
            },
            onDownloadAndInstall = {
                if (info.downloadUrl == null) {
                    AndroidAppUpdater.openReleasePage(context, info.htmlUrl)
                    return@UpdateDialog
                }
                isDownloadingUpdate = true
                downloadProgress = 0f
                downloadDetail = "Downloading v${info.version}..."
                scope.launch {
                    val dlResult = withContext(Dispatchers.IO) {
                        AndroidAppUpdater.downloadApk(context, info) { got, total ->
                            val pct = if (total > 0L) (got.toFloat() / total.toFloat()) else 0f
                            downloadProgress = pct
                            downloadDetail = if (total > 0L) {
                                "Downloading ${(pct * 100).toInt()}% (${"%.1f".format(got / 1_048_576.0)}/${"%.1f".format(total / 1_048_576.0)} MB)"
                            } else {
                                "Downloading ${"%.1f".format(got / 1_048_576.0)} MB..."
                            }
                        }
                    }
                    isDownloadingUpdate = false
                    dlResult.onSuccess { file ->
                        val msg = AndroidAppUpdater.installDownloadedApk(context, file)
                            .getOrElse { it.message ?: "Failed to launch installer" }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        pendingUpdate = null
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Update download failed", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onSkipVersion = {
                AndroidAppUpdater.setSkippedVersion(context, info.version)
                pendingUpdate = null
            },
            onOpenReleasePage = {
                AndroidAppUpdater.openReleasePage(context, info.htmlUrl)
            },
            onDismiss = { pendingUpdate = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Transport Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF1A202C), Color(0xFF141821))
                    )
                )
                .border(1.dp, StudioColors.CardBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) StudioColors.Teal else StudioColors.Amber)
                    )
                    Text(
                        "COW FUNK GUITAR",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                        color = StudioColors.TextPrimary
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill("${bpm.toInt()} BPM", StudioColors.Amber)
                    StatusPill(
                        if (isPlaying) "STEP ${"%02d".format(playheadStep + 1)}/16" else "STOPPED",
                        if (isPlaying) StudioColors.Teal else StudioColors.TextMuted
                    )
                    StatusPill(activeChordLabel, StudioColors.Gold)
                    if (midiDeviceCount > 0) {
                        StatusPill("MIDI:$midiDeviceCount", StudioColors.Teal)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF0D1015))
                            .border(
                                1.dp,
                                if (customSampleCount > 0) StudioColors.Teal.copy(alpha = 0.5f) else StudioColors.CardBorder,
                                RoundedCornerShape(6.dp)
                            )
                            .clickable { showSampleDialog = true }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (customSampleCount > 0) "WAV $customSampleCount/19" else "WAV+",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = if (customSampleCount > 0) StudioColors.Teal else StudioColors.TextMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF0D1015))
                            .border(1.dp, StudioColors.CardBorder, RoundedCornerShape(6.dp))
                            .clickable(enabled = !isCheckingUpdate) {
                                isCheckingUpdate = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        AndroidAppUpdater.checkForUpdate(context, includeSkipped = true)
                                    }
                                    isCheckingUpdate = false
                                    res.onSuccess { info ->
                                        if (info != null) {
                                            pendingUpdate = info
                                        } else {
                                            Toast.makeText(
                                                context,
                                                "CowFunkGuitar v${AndroidAppUpdater.currentVersion} is up to date",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            err.message ?: "Update check failed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (isCheckingUpdate) "..." else "v${AndroidAppUpdater.currentVersion} ↻",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = StudioColors.TextMuted
                        )
                    }
                }
            }

            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    isPlaying = !isPlaying
                    if (!isPlaying) playheadStep = 0
                    NativeAudioEngine.nativeSetPlaying(isPlaying)
                },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPlaying) StudioColors.Coral else StudioColors.Amber,
                    contentColor = Color(0xFF0D1015)
                )
            ) {
                Text(
                    if (isPlaying) "STOP" else "PLAY",
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    fontSize = 13.sp
                )
            }
        }

        // Chord Pads Card
        SectionCard(title = "CHORD PADS", subtitle = "TOP 4 STRINGS · D-G-B-e") {
            val pads = FunkChordMapper.defaultPads
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in 0..1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (col in 0..3) {
                            val idx = row * 4 + col
                            val chord = pads[idx]
                            val selected = idx == selectedChordIdx
                            val bgColor by animateColorAsState(
                                targetValue = if (selected) StudioColors.Amber else StudioColors.PadIdle,
                                animationSpec = tween(120),
                                label = "padBg"
                            )
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) StudioColors.Gold else StudioColors.PadBorder,
                                animationSpec = tween(120),
                                label = "padBorder"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(62.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bgColor)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = borderColor,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedChordIdx = idx
                                        activeChordLabel = chord.name
                                        NativeAudioEngine.nativeSetChord(
                                            chord.notes[0], chord.notes[1], chord.notes[2], chord.notes[3]
                                        )
                                        if (!isPlaying) {
                                            NativeAudioEngine.nativeTriggerStrum(true, 0.9f)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        chord.name,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = if (selected) StudioColors.Bg else StudioColors.TextPrimary
                                    )
                                    Text(
                                        formatVoicing(chord.notes),
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (selected) Color(0xFF3A2506) else StudioColors.TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Manual Performance Triggers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TriggerButton(
                label = "STRUM ↓",
                accent = StudioColors.Amber,
                modifier = Modifier.weight(1f)
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                NativeAudioEngine.nativeTriggerStrum(true, 0.95f)
            }
            TriggerButton(
                label = "STRUM ↑",
                accent = StudioColors.Gold,
                modifier = Modifier.weight(1f)
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                NativeAudioEngine.nativeTriggerStrum(false, 0.85f)
            }
            TriggerButton(
                label = "CHUCK",
                accent = StudioColors.Teal,
                modifier = Modifier.weight(1f)
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                NativeAudioEngine.nativeTriggerChuck(true, 0.8f)
            }
            TriggerButton(
                label = "MUTE",
                accent = StudioColors.Coral,
                modifier = Modifier.weight(1f)
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                NativeAudioEngine.nativeChokeAll()
            }
        }

        // Groove Sequencer Card
        SectionCard(title = "16TH-NOTE GROOVE", subtitle = "TAP STEP TO CYCLE") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FunkChordMapper.grooves.forEach { (name, pattern) ->
                    val isSelected = selectedGroove == name
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedGroove = name
                            steps = pattern.toList()
                            pattern.forEachIndexed { idx, s ->
                                NativeAudioEngine.nativeSetStep(idx, s.type.id, s.velocity)
                            }
                        },
                        label = {
                            Text(
                                name,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioColors.AmberDim,
                            selectedLabelColor = StudioColors.Gold,
                            containerColor = StudioColors.PadIdle,
                            labelColor = StudioColors.TextMuted
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = StudioColors.PadBorder,
                            selectedBorderColor = StudioColors.Amber
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            for (row in 0..1) {
                // Subdivision labels (1 e + a  2 e + a)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (col in 0..7) {
                        val idx = row * 8 + col
                        val isBeat = col % 4 == 0
                        Text(
                            text = StepSubdivisions[idx],
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontSize = 9.sp,
                            fontWeight = if (isBeat) FontWeight.ExtraBold else FontWeight.Normal,
                            color = if (isBeat) StudioColors.Amber else StudioColors.TextMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (col in 0..7) {
                        val idx = row * 8 + col
                        val step = steps[idx]
                        val isPlayhead = isPlaying && idx == playheadStep
                        val isBeat = col % 4 == 0

                        val stepBg = when {
                            isPlayhead -> StudioColors.Teal
                            step.type == StepType.DOWN_STRUM -> StudioColors.AmberDim
                            step.type == StepType.UP_STRUM -> Color(0xFF3E351A)
                            step.type == StepType.DOWN_CHUCK -> StudioColors.ChuckDown
                            step.type == StepType.UP_CHUCK -> StudioColors.ChuckUp
                            else -> StudioColors.RestBg
                        }
                        val stepBorder = when {
                            isPlayhead -> Color.White
                            isBeat -> Color(0xFF4A5568)
                            else -> StudioColors.CardBorder
                        }
                        val barColor = when {
                            isPlayhead -> StudioColors.Bg
                            step.type == StepType.DOWN_STRUM -> StudioColors.Amber
                            step.type == StepType.UP_STRUM -> StudioColors.Gold
                            step.type == StepType.DOWN_CHUCK -> Color(0xFF8FA8D6)
                            step.type == StepType.UP_CHUCK -> Color(0xFFB59AE8)
                            else -> Color.Transparent
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(stepBg)
                                .border(1.dp, stepBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val nextType = step.type.next()
                                    val nextVel = when {
                                        nextType == StepType.REST -> 0f
                                        isBeat -> 0.95f
                                        nextType == StepType.DOWN_CHUCK || nextType == StepType.UP_CHUCK -> 0.68f
                                        else -> 0.78f
                                    }
                                    val updated = GrooveStep(nextType, nextVel)
                                    steps = steps.toMutableList().also { it[idx] = updated }
                                    NativeAudioEngine.nativeSetStep(idx, updated.type.id, updated.velocity)
                                }
                        ) {
                            Text(
                                text = step.type.symbol,
                                modifier = Modifier.align(Alignment.Center),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                                color = when {
                                    isPlayhead -> StudioColors.Bg
                                    step.type == StepType.REST -> Color(0xFF4B5568)
                                    else -> StudioColors.TextPrimary
                                }
                            )
                            if (step.type != StepType.REST) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth(step.velocity.coerceIn(0.15f, 1f))
                                        .height(4.dp)
                                        .background(barColor)
                                )
                            }
                        }
                    }
                }

                if (row == 0) Spacer(modifier = Modifier.height(8.dp))
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "D Down · U Up · x Chuck D · ^ Chuck U · . Rest",
                fontSize = 10.sp,
                color = StudioColors.TextMuted,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }

        // Feel & FX Card (2-column compact sliders)
        SectionCard(title = "FEEL & FX CHAIN", subtitle = "WAH → COMP → CAB → CHORUS") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ParamTile(
                        label = "TEMPO",
                        valueText = "${bpm.toInt()} BPM",
                        value = bpm,
                        range = 75f..150f,
                        accent = StudioColors.Amber,
                        modifier = Modifier.weight(1f)
                    ) {
                        bpm = it
                        NativeAudioEngine.nativeSetBpm(it)
                    }
                    ParamTile(
                        label = "SWING",
                        valueText = "${(swing * 100).toInt()}%",
                        value = swing,
                        range = 0f..0.4f,
                        accent = StudioColors.Amber,
                        modifier = Modifier.weight(1f)
                    ) {
                        swing = it
                        NativeAudioEngine.nativeSetSwing(it)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ParamTile(
                        label = "STRUM",
                        valueText = "${strumSpreadMs.toInt()} ms",
                        value = strumSpreadMs,
                        range = 8f..32f,
                        accent = StudioColors.Gold,
                        modifier = Modifier.weight(1f)
                    ) {
                        strumSpreadMs = it
                        NativeAudioEngine.nativeSetStrumSpreadMs(it)
                    }
                    ParamTile(
                        label = "AUTO-WAH",
                        valueText = "${(autoWah * 100).toInt()}%",
                        value = autoWah,
                        range = 0f..1f,
                        accent = StudioColors.Teal,
                        modifier = Modifier.weight(1f)
                    ) {
                        autoWah = it
                        NativeAudioEngine.nativeSetAutoWah(it)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ParamTile(
                        label = "COMP",
                        valueText = "${(compressor * 100).toInt()}%",
                        value = compressor,
                        range = 0f..1f,
                        accent = StudioColors.Teal,
                        modifier = Modifier.weight(1f)
                    ) {
                        compressor = it
                        NativeAudioEngine.nativeSetCompressor(it)
                    }
                    ParamTile(
                        label = "CAB IR",
                        valueText = "${(cabMix * 100).toInt()}%",
                        value = cabMix,
                        range = 0f..1f,
                        accent = StudioColors.Gold,
                        modifier = Modifier.weight(1f)
                    ) {
                        cabMix = it
                        NativeAudioEngine.nativeSetCabMix(it)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ParamTile(
                        label = "CHORUS",
                        valueText = "${(chorus * 100).toInt()}%",
                        value = chorus,
                        range = 0f..1f,
                        accent = StudioColors.Teal,
                        modifier = Modifier.weight(1f)
                    ) {
                        chorus = it
                        NativeAudioEngine.nativeSetChorus(it)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioColors.Card)
            .border(1.dp, StudioColors.CardBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
                color = StudioColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                color = StudioColors.TextMuted
            )
        }
        content()
    }
}

@Composable
private fun StatusPill(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF0D1015))
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = accent
        )
    }
}

@Composable
private fun TriggerButton(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.4.sp,
            color = accent
        )
    }
}

@Composable
private fun ParamTile(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(StudioColors.PadIdle)
            .border(1.dp, StudioColors.CardBorder, RoundedCornerShape(12.dp))
            .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = StudioColors.TextMuted
            )
            Text(
                text = valueText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = accent
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color(0xFF2B3342)
            )
        )
    }
}
