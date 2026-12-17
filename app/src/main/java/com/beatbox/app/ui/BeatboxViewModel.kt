package com.beatbox.app.ui

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.beatbox.app.audio.AudioEngine
import com.beatbox.app.audio.DecodedAudio
import com.beatbox.app.audio.EngineApi
import com.beatbox.app.audio.EngineStatus
import com.beatbox.app.audio.KitFolder
import com.beatbox.app.audio.KitZip
import com.beatbox.app.audio.SoundInfo
import com.beatbox.app.audio.SoundLibrary
import com.beatbox.app.audio.WavDecodeException
import com.beatbox.app.audio.WavEncoder
import com.beatbox.app.input.PadButton
import com.beatbox.app.model.BASS_ROW
import com.beatbox.app.model.DEFAULT_BPM
import com.beatbox.app.model.DEFAULT_SWING
import com.beatbox.app.model.Hit
import com.beatbox.app.model.MAX_BPM
import com.beatbox.app.model.MAX_NAME_LENGTH
import com.beatbox.app.model.MAX_SWING
import com.beatbox.app.model.MIN_BPM
import com.beatbox.app.model.MIN_SWING
import com.beatbox.app.model.Note
import com.beatbox.app.model.PATTERN_SLOTS
import com.beatbox.app.model.PatternData
import com.beatbox.app.model.PresetStore
import com.beatbox.app.model.ProjectCodec
import com.beatbox.app.model.ProjectData
import com.beatbox.app.model.ProjectStore
import com.beatbox.app.model.Projects
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.RowState
import com.beatbox.app.model.STEPS as STEP_COUNT
import com.beatbox.app.model.SoundParams
import com.beatbox.app.storage.DataStore
import com.beatbox.app.storage.StorageManager
import com.beatbox.app.updater.CheckOutcome
import com.beatbox.app.updater.ReleaseAsset
import com.beatbox.app.updater.ReleaseInfo
import com.beatbox.app.updater.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

class BeatboxViewModel(app: Application) : AndroidViewModel(app) {
    private val engine: EngineApi = engineFactory(app)
    private val storageManager = StorageManager(app)
    @Volatile private var dataStore: DataStore = storageManager.internalStore()
    @Volatile private var library = SoundLibrary(app, dataStore)
    @Volatile private var store = ProjectStore(dataStore)
    @Volatile private var presetStore = PresetStore(dataStore)
    private val updater = updaterFactory(app)
    private var pendingRelease: ReleaseInfo? = null
    private var pendingAsset: ReleaseAsset? = null

    private val _state = MutableStateFlow(UiState(project = Projects.defaultProject()))
    val state: StateFlow<UiState> = _state.asStateFlow()
    val playhead = MutableStateFlow(-1)
    val bar = MutableStateFlow(-1)
    val levels = MutableStateFlow(List(ROWS) { 0f })
    private val _traceStats = MutableStateFlow(TraceStats())
    val traceStats: StateFlow<TraceStats> = _traceStats.asStateFlow()

    private val nativeIds = ConcurrentHashMap<String, Int>()
    private val loadedNative: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val decodedCache = ConcurrentHashMap<String, DecodedAudio>()
    @Volatile private var loadedRate = 0
    @Volatile private var engineBusy = false
    @Volatile private var enginePending = false
    @Volatile private var activityStarted = false
    private var rateChanged = false

    private val undoStack = ArrayDeque<ProjectData>()
    private val redoStack = ArrayDeque<ProjectData>()
    private var clipboard: PatternData? = null
    private var pendingA: PendingA? = null
    private var pendingNote: PendingNote? = null
    private var repeatRow = -1
    private var padReturnScreen: Screen = Screen.BEAT
    private var toastJob: Job? = null
    private val traceWindow = ArrayDeque<Double>()
    private val levelHold = FloatArray(ROWS)

    private class PendingA(
        val row: Int,
        val step: Int,
        val snapshot: ProjectData,
        var edited: Boolean = false,
    )

    private class PendingNote(
        val step: Int,
        val snapshot: ProjectData,
        val existed: Boolean,
        var edited: Boolean = false,
    )

    private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        viewModelScope.launch(Dispatchers.Main) {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    hasAudioFocus = false
                    pauseTransportForInterruption()
                }
                AudioManager.AUDIOFOCUS_GAIN -> hasAudioFocus = true
            }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            dataStore = storageManager.open()
            library = SoundLibrary(getApplication(), dataStore)
            store = ProjectStore(dataStore)
            presetStore = PresetStore(dataStore)
            library.load()
            val restored = store.loadAutosave()
            val initial = restored ?: defaultProjectFromLibrary()
            val presetNames = presetStore.names()
            val savedAccent = AccentChoice.fromName(storageManager.accentName)
            val folderLabel = KitFolder.label(getApplication(), storageManager.kitFolderUri)
            withContext(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        accent = savedAccent,
                        project = sanitizeProject(initial),
                        presets = presetNames,
                        kitCursor = 0,
                        kitIndex = 0,
                        kitsFolderLabel = folderLabel,
                        storageLabel = dataStore.kindLabel,
                    ).withLibrarySnapshot()
                }
                if (!storageManager.tourSeen && restored == null && _state.value.overlay == null) {
                    _state.update { it.copy(overlay = Overlay.Message(QUICK_START_TITLE, QUICK_START_LINES)) }
                }
                scanKitsFolder(manual = false)
                ensureEngine()
                maybeAutoCheck()
            }
        }
        viewModelScope.launch(Dispatchers.Main) {
            while (isActive) {
                if (engine.isCreated) {
                    val step = engine.currentStep()
                    if (playhead.value != step) playhead.value = step
                    if (_state.value.playing) {
                        val b = engine.currentBar()
                        if (bar.value != b) bar.value = b
                    } else if (bar.value != -1) {
                        bar.value = -1
                    }
                    if (_state.value.screen == Screen.MIXER) updateLevels()
                }
                delay(if (_state.value.playing) 24L else 100L)
            }
        }
        viewModelScope.launch(Dispatchers.Main) {
            while (isActive) {
                delay(400L)
                pollStatus()
                drainTrace()
            }
        }
    }

    private fun updateLevels() {
        if (!engine.isCreated) return
        val raw = engine.getLevels()
        var changed = false
        val out = ArrayList<Float>(ROWS)
        for (r in 0 until ROWS) {
            val target = raw.getOrNull(r) ?: 0f
            val held = levelHold[r] * 0.80f
            val v = maxOf(target, held)
            levelHold[r] = v
            val shown = v.coerceIn(0f, 1.2f)
            if (kotlin.math.abs(shown - levels.value.getOrElse(r) { 0f }) > 0.01f) changed = true
            out.add(shown)
        }
        if (changed) levels.value = out
    }

    // ---------------------------------------------------------------------
    // Engine lifecycle
    // ---------------------------------------------------------------------

    private data class KitScanResult(
        val zipCount: Int,
        val installed: Int,
        val skipped: Int,
        val errors: List<String>,
        val lastKitId: String?,
        val skippedScan: Boolean,
    )

    /** Rebuilds library/kits/kitCursor in the state from the live SoundLibrary. */
    private fun UiState.withLibrarySnapshot(): UiState {
        val lib = this@BeatboxViewModel.library
        val k = lib.kitList
        val ki = kitIndex.coerceIn(0, (k.size - 1).coerceAtLeast(0))
        val kit = k.getOrNull(ki)
        val ids = kit?.soundIds?.toHashSet() ?: emptySet()
        val count = lib.sounds.count { it.id in ids }
        return copy(
            library = lib.sounds.toList(),
            kits = k,
            kitIndex = ki,
            kitCursor = kitCursor.coerceIn(0, (count - 1).coerceAtLeast(0)),
        )
    }

    private fun defaultProjectFromLibrary(): ProjectData {
        val gains = library.sounds.associate { it.id to it.gain }
        return Projects.defaultProject(gains)
    }

    private fun sanitizeProject(p: ProjectData): ProjectData {
        var missing = 0
        val rows = (0 until ROWS).map { r ->
            val rs = p.rows.getOrNull(r) ?: RowState(Projects.DEFAULT_SOUND_IDS[r], Projects.DEFAULT_ROW_GAINS[r])
            if (library.find(rs.soundId) != null) {
                rs
            } else {
                missing++
                val fallback = library.find(Projects.DEFAULT_SOUND_IDS[r]) ?: library.sounds.firstOrNull()
                rs.copy(soundId = fallback?.id ?: rs.soundId)
            }
        }
        if (missing > 0) showMessage("$missing missing sound${if (missing == 1) "" else "s"} replaced with kit defaults")
        return p.copy(rows = rows)
    }

    /** Starts the stream and pushes the current project into the engine. Safe to call repeatedly. */
    fun ensureEngine() {
        if (engineBusy) {
            enginePending = true
            return
        }
        engineBusy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                engine.create()
                val rc = engine.start()
                if (rc != 0) {
                    withContext(Dispatchers.Main) {
                        _state.update { it.copy(engine = EngineUi.Error(describeOboeError(rc), rc)) }
                    }
                    return@launch
                }
                val status = engine.status()
                if (status == null || !status.ready) {
                    withContext(Dispatchers.Main) {
                        if (status?.state == EngineStatus.STATE_STOPPED) {
                            _state.update { it.copy(engine = EngineUi.Loading) }
                        } else {
                            _state.update {
                                it.copy(engine = EngineUi.Error("Audio stream did not start", status?.lastResult ?: -1))
                            }
                        }
                    }
                    return@launch
                }
                val reloaded = loadSoundsAndApplyLocked(forceReload = loadedRate != status.sampleRate || nativeIds.isEmpty())
                Log.i(
                    "BeatboxEngine",
                    "engine ready: rate=${status.sampleRate} burst=${status.framesPerBurst} buffer=${status.bufferFrames} " +
                        "sharing=${status.sharingLabel} perf=${status.performanceLabel} sounds=${nativeIds.size} reloaded=$reloaded",
                )
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(engine = EngineUi.Ready(status)) }
                }
            } catch (t: Throwable) {
                Log.e("BeatboxEngine", "engine start failed", t)
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(engine = EngineUi.Error("Audio engine failed to start", -1)) }
                }
            } finally {
                withContext(Dispatchers.Main) {
                    engineBusy = false
                    if (enginePending) {
                        enginePending = false
                        ensureEngine()
                    } else if (activityStarted && _state.value.engine is EngineUi.Loading) {
                        ensureEngine()
                    }
                }
            }
        }
    }

    private fun loadSoundsAndApplyLocked(forceReload: Boolean): Boolean {
        var anyReload = false
        for (info in library.sounds) {
            var nid = nativeIds[info.id]
            val decoded = decodedCache[info.id] ?: library.decoded(info)?.also { decodedCache[info.id] = it }
            if (decoded == null) continue
            if (nid == null) {
                nid = engine.createSound()
                if (nid < 0) continue
                nativeIds[info.id] = nid
            }
            if (forceReload || rateChanged || !loadedNative.contains(nid)) {
                engine.loadSound(nid, decoded.samples, decoded.sampleRate, info.chokeGroup)
                loadedNative.add(nid)
                anyReload = true
            }
        }
        loadedRate = engine.sampleRate()
        rateChanged = false
        syncAllToEngine()
        return anyReload
    }

    private fun resolveSound(soundId: String, row: Int): SoundInfo? =
        library.find(soundId) ?: library.find(Projects.DEFAULT_SOUND_IDS.getOrElse(row) { "" }) ?: library.sounds.firstOrNull()

    private fun syncRowToEngine(row: Int, project: ProjectData = _state.value.project) {
        val rs = project.rows.getOrNull(row) ?: return
        val mutes = Projects.soloMutes(project.rows)
        val info = resolveSound(rs.soundId, row)
        val nid = info?.let { nativeIds[it.id] } ?: -1
        val sp = rs.params
        engine.setRowSound(row, nid, info?.chokeGroup ?: 0)
        engine.setRowGain(row, rs.gain)
        engine.setRowPan(row, rs.pan)
        engine.setRowMute(row, mutes[row])
        engine.setRowParams(row, sp.semitone, sp.trimMs, sp.attackMs, sp.releaseMs, sp.cutoffHz, sp.drive, sp.reverse)
    }

    private fun syncRowsToEngine(project: ProjectData = _state.value.project) {
        for (r in 0 until ROWS) syncRowToEngine(r, project)
    }

    private fun uploadPattern(patternIndex: Int) {
        val pat = _state.value.project.patterns.getOrNull(patternIndex) ?: return
        val velocity = FloatArray(ROWS * STEP_COUNT)
        val semis = IntArray(ROWS * STEP_COUNT)
        val nudges = IntArray(ROWS * STEP_COUNT)
        for (r in 0 until ROWS) {
            val line = pat.hits.getOrNull(r) ?: continue
            for (s in 0 until STEP_COUNT) {
                val h = line.getOrNull(s) ?: continue
                val i = r * STEP_COUNT + s
                velocity[i] = h.velocity
                semis[i] = h.semis
                nudges[i] = h.nudge
            }
        }
        // Per-track piano-roll notes: flat 6-int records
        // [startTick, lengthTicks, semis, slide, velocityMilli, row].
        val notes = IntArray(pat.notes.size * 6)
        pat.notes.forEachIndexed { i, n ->
            notes[i * 6] = n.startTick
            notes[i * 6 + 1] = n.lengthTicks
            notes[i * 6 + 2] = n.semis
            notes[i * 6 + 3] = if (n.slide) 1 else 0
            notes[i * 6 + 4] = (n.velocity * 1000f).roundToInt()
            notes[i * 6 + 5] = n.row.coerceIn(0, ROWS - 1)
        }
        engine.setPattern(patternIndex, velocity, semis, nudges, notes)
    }

    private fun uploadSong() {
        val s = _state.value
        val order = s.project.song.map { it }.toIntArray()
        engine.setSong(order, s.songMode, s.patternIndex)
    }

    private fun syncAllToEngine() {
        val p = _state.value.project
        syncRowsToEngine(p)
        for (i in 0 until PATTERN_SLOTS) uploadPattern(i)
        uploadSong()
        engine.setTempo(p.bpm)
        engine.setSwing(p.swing)
    }

    private fun pollStatus() {
        if (!engine.isCreated) return
        val st = engine.status() ?: return
        val cur = _state.value.engine
        when (st.state) {
            EngineStatus.STATE_READY -> {
                if (cur !is EngineUi.Ready || cur.status.sampleRate != st.sampleRate || cur.status.xRuns != st.xRuns ||
                    cur.status.sharingMode != st.sharingMode
                ) {
                    if (loadedRate != 0 && st.sampleRate != loadedRate) {
                        rateChanged = true
                        viewModelScope.launch(Dispatchers.IO) {
                            loadSoundsAndApplyLocked(forceReload = true)
                            Log.i("BeatboxEngine", "engine rate changed to ${st.sampleRate}; sounds reloaded")
                        }
                    }
                    _state.update { it.copy(engine = EngineUi.Ready(st)) }
                }
            }
            EngineStatus.STATE_RECONNECTING -> {
                if (cur !is EngineUi.Reconnecting) {
                    _state.update { it.copy(engine = EngineUi.Reconnecting(st)) }
                }
            }
            EngineStatus.STATE_ERROR -> {
                if (cur !is EngineUi.Error) {
                    _state.update { it.copy(engine = EngineUi.Error(describeOboeError(st.lastResult), st.lastResult)) }
                }
            }
            else -> {}
        }
    }

    private fun drainTrace() {
        if (!engine.isCreated) return
        val flat = engine.drainTrace()
        if (flat.isEmpty()) return
        val n = flat.size / 4
        for (i in 0 until n) {
            val inputNs = flat[i * 4]
            val renderNs = flat[i * 4 + 1]
            val offset = flat[i * 4 + 2]
            val row = flat[i * 4 + 3]
            val ms = (renderNs - inputNs) / 1_000_000.0
            if (ms < 0.0 || ms > 3000.0) continue
            traceWindow.addLast(ms)
            while (traceWindow.size > 64) traceWindow.removeFirst()
            Log.d("BeatboxTrace", String.format(Locale.US, "row=%d offset_frames=%d dispatch_to_render_ms=%.2f", row, offset, ms))
        }
        val sorted = traceWindow.sorted()
        if (sorted.isNotEmpty()) {
            _traceStats.value = TraceStats(
                samples = sorted.size,
                medianMs = sorted[sorted.size / 2],
                p95Ms = sorted[((sorted.size - 1) * 0.95).roundToInt()],
                maxMs = sorted.last(),
            )
        }
    }

    // ---------------------------------------------------------------------
    // Activity / lifecycle hooks
    // ---------------------------------------------------------------------

    fun onActivityStart() {
        activityStarted = true
        requestFocusIfNeeded()
        ensureEngine()
    }

    fun onActivityStop() {
        activityStarted = false
        cancelPendingEdits()
        autosaveNow()
        if (_state.value.playing) {
            engine.setPlaying(false)
            _state.update { it.copy(playing = false) }
        }
        stopRepeat()
        engine.stop()
        playhead.value = -1
        bar.value = -1
        _state.update { it.copy(aHeld = false, l2Held = false, padBank = PAD_BANK_A, repeatHeld = false) }
        abandonFocus()
    }

    private fun autosaveNow() {
        try {
            store.autosave(ProjectCodec.toJson(_state.value.project))
        } catch (_: Exception) {
        }
    }

    private fun pauseTransportForInterruption() {
        if (_state.value.playing) {
            engine.setPlaying(false)
            _state.update { it.copy(playing = false) }
        }
        cancelPendingEdits()
        stopRepeat()
        playhead.value = -1
        bar.value = -1
    }

    private fun requestFocusIfNeeded() {
        if (hasAudioFocus) return
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
            .also { focusRequest = it }
        val result = audioManager.requestAudioFocus(req)
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        if (!hasAudioFocus) return
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        hasAudioFocus = false
    }

    /** Called from the Activity when window focus is lost so held keys do not stick. */
    fun onFocusLost() {
        cancelPendingEdits()
        stopRepeat()
        if (_state.value.l2Held) _state.update { it.copy(l2Held = false, padBank = PAD_BANK_A, repeatHeld = false) }
    }

    // ---------------------------------------------------------------------
    // Input handling
    // ---------------------------------------------------------------------

    fun onButton(button: PadButton, pressed: Boolean, repeat: Boolean, timeNanos: Long) {
        if (!pressed) {
            onRelease(button)
            return
        }
        val s = _state.value

        if (button == PadButton.L2) {
            _state.update { it.copy(l2Held = true, padBank = if (it.screen == Screen.PADS) PAD_BANK_B else PAD_BANK_A) }
            return
        }

        // Overlays (Quick start, drawer, menus, dialogs) are handled before the
        // audio gate so they can always be read and dismissed, even while the
        // engine is still starting or showing an error.
        val overlay = s.overlay
        if (overlay != null) {
            handleOverlayButton(overlay, button, repeat, timeNanos)
            return
        }

        val eng = s.engine
        if (eng is EngineUi.Error) {
            if (!repeat && (button == PadButton.A || button == PadButton.START || button == PadButton.B)) retryEngine()
            return
        }
        if (eng is EngineUi.Loading || eng is EngineUi.Reconnecting) {
            if (eng is EngineUi.Reconnecting && !repeat && (button == PadButton.A || button == PadButton.B)) retryEngine()
            return
        }

        // R2 toggles pad mode from anywhere (the build-plan PAD MODE on/off key).
        if (button == PadButton.R2) {
            if (!repeat) togglePadMode()
            return
        }

        if (s.screen == Screen.PADS) {
            handlePadsButton(button, repeat, timeNanos)
            return
        }

        if (s.l2Held) {
            if (handleL2Layer(button, repeat, timeNanos)) return
        }

        when (s.screen) {
            Screen.BEAT -> handleBeatButton(button, repeat, timeNanos)
            Screen.SOUND -> handleSoundButton(button, repeat, timeNanos)
            Screen.PIANO -> handlePianoButton(button, repeat, timeNanos)
            Screen.SONG -> handleSongButton(button, repeat, timeNanos)
            Screen.MIXER -> handleMixerButton(button, repeat, timeNanos)
            Screen.KIT -> handleKitButton(button, repeat, timeNanos)
            Screen.SETTINGS -> handleSettingsButton(button, repeat)
            Screen.PADS -> {}
        }
    }

    private fun onRelease(button: PadButton) {
        val s = _state.value
        when (button) {
            PadButton.L2 -> _state.update { it.copy(l2Held = false, padBank = PAD_BANK_A) }
            PadButton.A -> {
                if (s.overlay == null) {
                    if (s.screen == Screen.BEAT && pendingA != null) commitPendingA()
                    else if (s.screen == Screen.PIANO && pendingNote != null) commitPendingNote()
                    else if (s.screen == Screen.PADS) stopRepeat()
                }
            }
            PadButton.R1 -> {
                if (s.repeatHeld) _state.update { it.copy(repeatHeld = false) }
                stopRepeat()
            }
            else -> {
                if (s.screen == Screen.PADS && s.overlay == null && isPadButton(button)) stopRepeat()
            }
        }
    }

    private fun isPadButton(button: PadButton): Boolean = when (button) {
        PadButton.UP, PadButton.DOWN, PadButton.LEFT, PadButton.RIGHT, PadButton.A, PadButton.B, PadButton.X, PadButton.Y -> true
        else -> false
    }

    private fun padIndexOf(button: PadButton): Int = when (button) {
        PadButton.UP -> 0
        PadButton.DOWN -> 1
        PadButton.LEFT -> 2
        PadButton.RIGHT -> 3
        PadButton.A -> 4
        PadButton.B -> 5
        PadButton.X -> 6
        PadButton.Y -> 7
        else -> -1
    }

    private fun togglePadMode() {
        val s = _state.value
        if (s.screen == Screen.PADS) {
            stopRepeat()
            _state.update { it.copy(screen = padReturnScreen, aHeld = false) }
        } else {
            cancelPendingEdits()
            padReturnScreen = s.screen
            _state.update { it.copy(screen = Screen.PADS, cursor = it.cursor.copy(focus = Focus.GRID)) }
            showMessage("Pad mode — R2 exits")
        }
    }

    private fun stopRepeat() {
        if (repeatRow >= 0) {
            engine.setRowRepeat(repeatRow, false)
            repeatRow = -1
        }
    }

    /** Global shift-layer combos. Returns true when the button was consumed. */
    private fun handleL2Layer(button: PadButton, repeat: Boolean, timeNanos: Long): Boolean {
        val s = _state.value
        when (button) {
            PadButton.START -> {
                if (!repeat) { commitPendingEdits(); toggleSongMode() }
                return true
            }
            PadButton.B -> {
                cancelPendingEditsQuiet()
                undo()
                return true
            }
            PadButton.A -> {
                cancelPendingEditsQuiet()
                redo()
                return true
            }
            PadButton.X -> {
                cancelPendingEditsQuiet()
                copyPattern()
                return true
            }
            PadButton.Y -> {
                cancelPendingEditsQuiet()
                if (s.screen == Screen.SOUND) openPresetsOverlay() else pastePattern()
                return true
            }
            PadButton.UP, PadButton.DOWN -> {
                // Leave the D-pad to the screen when it owns ▲▼ for coarse values.
                if (s.screen == Screen.SOUND) return false
                if (s.screen == Screen.BEAT && s.cursor.focus != Focus.GRID) return false
                if (s.screen == Screen.PIANO) {
                    if (pendingNote != null) return false
                    val dir = if (button == PadButton.UP) -1 else 1
                    switchRollRow(dir)
                    return true
                }
                if (s.screen == Screen.SONG) return false
                val dir = if (button == PadButton.UP) -1 else 1
                switchPattern(dir)
                return true
            }
            PadButton.LEFT, PadButton.RIGHT -> {
                val dir = if (button == PadButton.LEFT) -1 else 1
                return when (s.screen) {
                    Screen.SOUND -> false
                    Screen.MIXER -> false
                    Screen.PIANO -> {
                        if (pendingNote != null) false else {
                            jumpPianoStep(dir * 4)
                            true
                        }
                    }
                    Screen.BEAT -> {
                        if (pendingA != null) false
                        else if (s.cursor.focus == Focus.GRID) {
                            jumpBeat(dir * 4)
                            true
                        } else false
                    }
                    else -> false
                }
            }
            else -> return false
        }
    }

    // ---------------------------------------------------------------------
    // Shared screen actions
    // ---------------------------------------------------------------------

    private fun handleCommonScreenButton(button: PadButton, repeat: Boolean): Boolean {
        val s = _state.value
        when (button) {
            PadButton.START -> {
                if (!repeat) { commitPendingEdits(); togglePlay() }
                return true
            }
            PadButton.SELECT -> {
                if (!repeat) { commitPendingEdits(); openDrawer() }
                return true
            }
            PadButton.L1 -> {
                if (!repeat) { cancelPendingEditsQuiet(); gotoPrevScreen() }
                return true
            }
            PadButton.R1 -> {
                if (!repeat) { cancelPendingEditsQuiet(); gotoNextScreen() }
                return true
            }
            PadButton.B -> {
                if (repeat) return true
                if (pendingA != null || pendingNote != null) {
                    cancelPendingEdits()
                } else if (s.screen != Screen.BEAT) {
                    _state.update { it.copy(screen = Screen.BEAT) }
                } else if (s.cursor.focus != Focus.GRID) {
                    _state.update { it.copy(cursor = it.cursor.copy(focus = Focus.GRID)) }
                }
                return true
            }
            else -> return false
        }
    }

    private fun gotoNextScreen() {
        val s = _state.value
        var next = s.screen.next()
        if (next == Screen.KIT) {
            val idx = indexOfSound(s.project.rows.getOrElse(s.cursor.row) { s.project.rows[0] }.soundId)
            if (idx >= 0) _state.update { it.copy(screen = next, kitCursor = idx) } else _state.update { it.copy(screen = next) }
        } else {
            _state.update { it.copy(screen = next) }
        }
    }

    private fun gotoPrevScreen() {
        val s = _state.value
        var prev = s.screen.prev()
        if (prev == Screen.KIT) {
            val idx = indexOfSound(s.project.rows.getOrElse(s.cursor.row) { s.project.rows[0] }.soundId)
            if (idx >= 0) _state.update { it.copy(screen = prev, kitCursor = idx) } else _state.update { it.copy(screen = prev) }
        } else {
            _state.update { it.copy(screen = prev) }
        }
    }

    private fun togglePlay() {
        val s = _state.value
        if (s.engine !is EngineUi.Ready) return
        val next = !s.playing
        engine.setPlaying(next)
        _state.update { it.copy(playing = next) }
        if (!next) {
            playhead.value = -1
            bar.value = -1
            stopRepeat()
        }
    }

    private fun toggleSongMode() {
        val s = _state.value
        val next = !s.songMode
        if (next && !Projects.songHasContent(s.project)) {
            showMessage("Playlist is empty — add bars on the Playlist screen")
            return
        }
        if (s.playing) {
            engine.setPlaying(false)
            playhead.value = -1
            bar.value = -1
            _state.update { it.copy(playing = false, songMode = next) }
        } else {
            _state.update { it.copy(songMode = next) }
        }
        uploadSong()
        showMessage(if (next) "Playlist mode — L2+Start for pattern mode" else "Pattern mode")
    }

    private fun switchPattern(delta: Int) {
        val s = _state.value
        cancelPendingEditsQuiet()
        val next = ((s.patternIndex + delta) % PATTERN_SLOTS + PATTERN_SLOTS) % PATTERN_SLOTS
        if (next == s.patternIndex) return
        _state.update { it.copy(patternIndex = next) }
        uploadSong()
        showMessage("Pattern ${patternLetter(next)}")
    }

    // ---------------------------------------------------------------------
    // Project edit helpers
    // ---------------------------------------------------------------------

    private fun editProject(undoBase: ProjectData?, block: (ProjectData) -> ProjectData): Boolean {
        val cur = _state.value.project
        val next = block(cur)
        if (next == cur) return false
        if (undoBase != null && undoBase != next) pushUndoSnapshot(undoBase)
        _state.update { it.copy(project = next, dirty = true) }
        return true
    }

    private fun pushUndoSnapshot(snapshot: ProjectData) {
        undoStack.addLast(snapshot)
        while (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        _state.update { it.copy(canUndo = true, canRedo = false) }
    }

    private fun pushUndo() = pushUndoSnapshot(_state.value.project)

    private fun undo() {
        val prev = undoStack.removeLastOrNull() ?: run { showMessage("Nothing to undo"); return }
        val cur = _state.value.project
        redoStack.addLast(cur)
        _state.update {
            it.copy(
                project = prev,
                dirty = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = true,
            )
        }
        syncAllToEngine()
        showMessage("Undo")
    }

    private fun redo() {
        val next = redoStack.removeLastOrNull() ?: run { showMessage("Nothing to redo"); return }
        val cur = _state.value.project
        undoStack.addLast(cur)
        _state.update {
            it.copy(
                project = next,
                dirty = true,
                canUndo = true,
                canRedo = redoStack.isNotEmpty(),
            )
        }
        syncAllToEngine()
        showMessage("Redo")
    }

    private fun copyPattern() {
        clipboard = _state.value.activePattern
        showMessage("Pattern ${patternLetter(_state.value.patternIndex)} copied")
    }

    private fun pastePattern() {
        val clip = clipboard ?: run { showMessage("Nothing copied yet"); return }
        val s = _state.value
        val idx = s.patternIndex
        editProject(s.project) { Projects.withPattern(it, idx, clip) }
        uploadPattern(idx)
        showMessage("Pattern pasted into ${patternLetter(idx)}")
    }

    // ---------------------------------------------------------------------
    // Beat screen
    // ---------------------------------------------------------------------

    private fun handleBeatButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        when (button) {
            PadButton.LEFT, PadButton.RIGHT, PadButton.UP, PadButton.DOWN -> {
                val pa = pendingA
                if (pa != null) {
                    editPending(pa, button, s.l2Held, timeNanos)
                    return
                }
                if (repeat && s.cursor.focus == Focus.GRID) return
                moveCursor(button, s.l2Held)
            }
            PadButton.A -> if (!repeat) onAPress(timeNanos)
            PadButton.Y -> {
                if (!repeat) {
                    commitPendingEdits()
                    _state.update { it.copy(overlay = Overlay.RowMenu(s.cursor.row, 0)) }
                }
            }
            PadButton.X -> {
                if (!repeat) {
                    commitPendingEdits()
                    openKitForRow(s.cursor.row)
                }
            }
            else -> handleCommonScreenButton(button, repeat)
        }
    }

    private fun moveCursor(dir: PadButton, big: Boolean) {
        val s = _state.value
        val c = s.cursor
        val nc: Cursor = when (c.focus) {
            Focus.GRID -> when (dir) {
                PadButton.LEFT -> c.copy(step = (c.step + STEP_COUNT - 1) % STEP_COUNT)
                PadButton.RIGHT -> c.copy(step = (c.step + 1) % STEP_COUNT)
                PadButton.UP -> if (c.row == 0) c.copy(focus = Focus.TEMPO) else c.copy(row = c.row - 1)
                PadButton.DOWN -> if (c.row < ROWS - 1) c.copy(row = c.row + 1) else c
                else -> c
            }
            // Top-strip fields: ▲▼ change the value, ◀▶ move between BPM and Swing,
            // B returns to the grid. (Left/right no longer change the number.)
            Focus.TEMPO -> when (dir) {
                PadButton.UP -> {
                    setBpm(_state.value.project.bpm + if (big) 5f else 1f)
                    return
                }
                PadButton.DOWN -> {
                    setBpm(_state.value.project.bpm - if (big) 5f else 1f)
                    return
                }
                PadButton.LEFT, PadButton.RIGHT -> c.copy(focus = Focus.SWING)
                else -> c
            }
            Focus.SWING -> when (dir) {
                PadButton.UP -> {
                    setSwing(_state.value.project.swing + if (big) 5f else 1f)
                    return
                }
                PadButton.DOWN -> {
                    setSwing(_state.value.project.swing - if (big) 5f else 1f)
                    return
                }
                PadButton.LEFT, PadButton.RIGHT -> c.copy(focus = Focus.TEMPO)
                else -> c
            }
        }
        _state.update { it.copy(cursor = nc) }
    }

    private fun setBpm(value: Float) {
        val v = value.coerceIn(MIN_BPM, MAX_BPM)
        if (v == _state.value.project.bpm) return
        engine.setTempo(v)
        _state.update { it.copy(project = it.project.copy(bpm = v), dirty = true) }
    }

    private fun setSwing(value: Float) {
        val v = value.coerceIn(MIN_SWING, MAX_SWING)
        if (v == _state.value.project.swing) return
        engine.setSwing(v)
        _state.update { it.copy(project = it.project.copy(swing = v), dirty = true) }
    }

    private fun jumpBeat(delta: Int) {
        val c = _state.value.cursor
        if (c.focus != Focus.GRID) return
        val step = ((c.step + delta) % STEP_COUNT + STEP_COUNT) % STEP_COUNT
        _state.update { it.copy(cursor = c.copy(step = step)) }
    }

    private fun onAPress(timeNanos: Long) {
        val s = _state.value
        val c = s.cursor
        if (c.focus != Focus.GRID || pendingA != null) return
        val existing = s.activePattern.hits.getOrNull(c.row)?.getOrNull(c.step)
        pendingA = PendingA(c.row, c.step, s.project)
        _state.update {
            it.copy(
                aHeld = true,
                flashCell = if (existing == null) c.row * STEP_COUNT + c.step else it.flashCell,
                flashTick = if (existing == null) it.flashTick + 1 else it.flashTick,
            )
        }
        if (existing == null) engine.triggerRow(c.row, 0.9f, 0, timeNanos)
    }

    private fun editPending(pa: PendingA, dir: PadButton, big: Boolean, timeNanos: Long) {
        val s = _state.value
        val hit = s.activePattern.hits.getOrNull(pa.row)?.getOrNull(pa.step) ?: return
        val stepV = if (big) 0.2f else 0.05f
        val newHit = when (dir) {
            PadButton.UP -> hit.copy(velocity = (hit.velocity + stepV).coerceAtMost(1.5f))
            PadButton.DOWN -> hit.copy(velocity = (hit.velocity - stepV).coerceAtLeast(0.1f))
            PadButton.LEFT -> hit.copy(semis = (hit.semis - if (big) 12 else 1).coerceIn(-24, 24))
            PadButton.RIGHT -> hit.copy(semis = (hit.semis + if (big) 12 else 1).coerceIn(-24, 24))
            else -> hit
        }
        if (newHit == hit) return
        pa.edited = true
        val idx = s.patternIndex
        val pat = Projects.withCell(s.activePattern, pa.row, pa.step, newHit)
        editProject(null) { Projects.withPattern(it, idx, pat) }
        _state.update { it.copy(flashCell = pa.row * STEP_COUNT + pa.step, flashTick = it.flashTick + 1) }
        uploadPattern(idx)
        engine.triggerRow(pa.row, newHit.velocity, newHit.semis, timeNanos)
    }

    private fun commitPendingA() {
        val pa = pendingA ?: return
        pendingA = null
        val s = _state.value
        val cur = s.activePattern.hits.getOrNull(pa.row)?.getOrNull(pa.step)
        val idx = s.patternIndex
        if (!pa.edited && cur == null) {
            val pat = Projects.withCell(s.activePattern, pa.row, pa.step, Hit())
            pushUndoSnapshot(pa.snapshot)
            editProject(null) { Projects.withPattern(it, idx, pat) }
            _state.update { it.copy(aHeld = false, flashCell = pa.row * STEP_COUNT + pa.step, flashTick = it.flashTick + 1) }
            uploadPattern(idx)
        } else if (!pa.edited && cur != null) {
            val pat = Projects.withCell(s.activePattern, pa.row, pa.step, null)
            pushUndoSnapshot(pa.snapshot)
            editProject(null) { Projects.withPattern(it, idx, pat) }
            _state.update { it.copy(aHeld = false) }
            uploadPattern(idx)
        } else {
            pushUndoSnapshot(pa.snapshot)
            _state.update { it.copy(dirty = true, aHeld = false) }
        }
    }

    /** B/Cancel during a held edit: reverts live changes made since the press. */
    private fun cancelPendingA() {
        val pa = pendingA ?: return
        pendingA = null
        if (pa.edited) {
            val idx = _state.value.patternIndex
            val orig = pa.snapshot.patterns.getOrNull(idx)
            if (orig != null) {
                editProject(null) { Projects.withPattern(it, idx, orig) }
                uploadPattern(idx)
            }
        }
        _state.update { it.copy(aHeld = false) }
    }

    private fun cancelPendingEdits() {
        cancelPendingA()
        cancelPendingNote()
    }

    private fun cancelPendingEditsQuiet() {
        cancelPendingEdits()
    }

    private fun commitPendingEdits() {
        if (pendingA != null) commitPendingA()
        if (pendingNote != null) commitPendingNote()
    }

    // ---------------------------------------------------------------------
    // Pads screen
    // ---------------------------------------------------------------------

    private fun handlePadsButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        when (button) {
            PadButton.L2 -> {}
            PadButton.L1 -> {
                if (repeat) return
                val next = !s.recordArmed
                _state.update { it.copy(recordArmed = next) }
                showMessage(
                    if (next) {
                        if (s.playing) "Record armed — pad hits land on the current step" else "Record armed — starts capturing while playing"
                    } else "Record off"
                )
            }
            PadButton.R1 -> if (!repeat) _state.update { it.copy(repeatHeld = true) }
            PadButton.R2 -> if (!repeat) _state.update { it.copy(screen = Screen.BEAT) }
            PadButton.START -> if (!repeat) togglePlay()
            PadButton.SELECT -> if (!repeat) openDrawer()
            else -> {
                if (repeat) return
                val pad = padIndexOf(button)
                if (pad >= 0) hitPad(pad, timeNanos)
            }
        }
    }

    private fun hitPad(pad: Int, timeNanos: Long) {
        val s = _state.value
        val target = padTarget(s, pad)
        val now = timeNanos
        _state.update { it.copy(padFlash = pad, padFlashTick = it.padFlashTick + 1) }

        if (target.rowIndex >= 0) {
            val row = target.rowIndex
            engine.triggerRow(row, 0.9f, 0, now)
            // Record onto the grid when armed and the transport is running.
            if (s.recordArmed && s.playing) {
                val step = engine.currentStep().let { if (it in 0 until STEP_COUNT) it else 0 }
                val active = s.activePattern
                if (active.hits.getOrNull(row)?.getOrNull(step) == null) {
                    val idx = s.patternIndex
                    val pat = Projects.withCell(active, row, step, Hit())
                    pushUndoSnapshot(s.project)
                    editProject(null) { Projects.withPattern(it, idx, pat) }
                    uploadPattern(idx)
                    _state.update { it.copy(flashCell = row * STEP_COUNT + step, flashTick = it.flashTick + 1) }
                }
            }
            if (s.repeatHeld) {
                stopRepeat()
                engine.setRowRepeat(row, true)
                repeatRow = row
            }
        } else {
            val info = target.sound
            if (info != null) {
                val nid = nativeIds[info.id]
                if (nid != null) engine.triggerSound(nid, 0.9f, info.chokeGroup, now)
            }
        }
    }

    // ---------------------------------------------------------------------
    // Sound editor screen
    // ---------------------------------------------------------------------

    private fun handleSoundButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        when (button) {
            PadButton.UP -> if (repeat) return else adjustSoundCursor(-1)
            PadButton.DOWN -> if (repeat) return else adjustSoundCursor(1)
            PadButton.LEFT -> adjustSoundParam(-1, s.l2Held, repeat)
            PadButton.RIGHT -> adjustSoundParam(1, s.l2Held, repeat)
            PadButton.A -> {
                if (repeat) return
                val row = (s.cursor.row + 1) % ROWS
                _state.update { it.copy(cursor = it.cursor.copy(row = row, focus = Focus.GRID)) }
                showMessage("Editing ${rowLabelOf(resolveSound(s.project.rows[row].soundId, row)?.name ?: Projects.DEFAULT_ROW_LABELS[row])}")
            }
            PadButton.X -> if (!repeat) previewRow(s.cursor.row, timeNanos)
            PadButton.Y -> if (!repeat) openPresetSaveEditor()
            else -> handleCommonScreenButton(button, repeat)
        }
    }

    private fun adjustSoundCursor(delta: Int) {
        _state.update { it.copy(soundCursor = ((it.soundCursor + delta) % SOUND_PARAM_COUNT + SOUND_PARAM_COUNT) % SOUND_PARAM_COUNT) }
    }

    private fun adjustSoundParam(dir: Int, big: Boolean, repeat: Boolean) {
        val s = _state.value
        val row = s.cursor.row
        val rs = s.project.rows.getOrNull(row) ?: return
        val index = s.soundCursor
        val p = rs.params
        val np: SoundParams = when (index) {
            0 -> p.copy(semitone = (p.semitone + dir * (if (big) 12 else 1)).coerceIn(SoundParams.MIN_SEMITONE, SoundParams.MAX_SEMITONE))
            1 -> p.copy(trimMs = (p.trimMs + dir * (if (big) 100 else 10)).coerceIn(0, SoundParams.MAX_TRIM_MS))
            2 -> p.copy(attackMs = (p.attackMs + dir * (if (big) 50 else 10)).coerceIn(0, SoundParams.MAX_ATTACK_MS))
            3 -> p.copy(releaseMs = (p.releaseMs + dir * (if (big) 200 else 25)).coerceIn(0, SoundParams.MAX_RELEASE_MS))
            4 -> p.copy(cutoffHz = stepCutoff(p.cutoffHz, dir, if (big) 4 else 1))
            5 -> p.copy(drive = (p.drive + dir * (if (big) 0.2f else 0.05f)).coerceIn(0f, 1f))
            else -> p.copy(reverse = !p.reverse)
        }
        if (np == p) return
        editProject(if (repeat) null else s.project) { Projects.withRow(it, row, rs.copy(params = np)) }
        syncRowToEngine(row)
    }

    private fun stepCutoff(current: Int, dir: Int, steps: Int): Int {
        val ladder = intArrayOf(0, 150, 250, 400, 600, 900, 1300, 1900, 2800, 4000, 5600, 8000, 11000, 14000)
        var idx = ladder.indexOfFirst { it >= current }
        if (idx < 0) idx = ladder.size - 1
        if (ladder[idx] != current) idx = (idx - 1).coerceAtLeast(0)
        val next = (idx + dir * steps).coerceIn(0, ladder.size - 1)
        return ladder[next]
    }

    private fun previewRow(row: Int, timeNanos: Long) {
        val s = _state.value
        val rs = s.project.rows.getOrNull(row) ?: return
        val sp = rs.params
        engine.triggerRow(row, 1.0f, 0, timeNanos)
        _state.update { it.copy(flashCell = row * STEP_COUNT, flashTick = it.flashTick + 1) }
        if (sp.reverse) showMessage("Preview ${rowLabelFor(s, row)} (reversed)")
    }

    private fun openPresetSaveEditor() {
        val names = presetStore.names()
        var n = 1
        var suggested: String
        do {
            suggested = "Preset " + n.toString().padStart(2, '0')
            n++
        } while (names.contains(suggested) && n < 100)
        _state.update { it.copy(overlay = Overlay.NameEditor(suggested, 0, 0, NamePurpose.PRESET)) }
    }

    private fun openPresetsOverlay() {
        val names = presetStore.names()
        if (names.isEmpty()) {
            _state.update {
                it.copy(
                    overlay = Overlay.Message(
                        "PRESETS",
                        listOf("No presets saved yet.", "On the Sound screen, press Y to store the current row settings."),
                    )
                )
            }
        } else {
            _state.update { it.copy(overlay = Overlay.Presets(0, names)) }
        }
    }

    private fun applyPreset(name: String) {
        viewModelScope.launch {
            val preset = withContext(Dispatchers.IO) { presetStore.load(name) }
            if (preset == null) {
                showMessage("Preset \"$name\" could not be read")
                return@launch
            }
            val s = _state.value
            val row = s.cursor.row
            val rs = s.project.rows.getOrNull(row) ?: return@launch
            val base = s.project
            editProject(base) { Projects.withRow(it, row, rs.copy(params = preset.params)) }
            syncRowToEngine(row)
            _state.update { it.copy(overlay = null) }
            showMessage("Preset \"$name\" → ${rowLabelFor(s, row)}")
            engine.triggerRow(row, 1.0f, 0, uptimeNanos())
        }
    }

    private fun savePresetFromEditor(name: String) {
        val clean = name.trim().take(MAX_NAME_LENGTH)
        if (clean.isEmpty()) return
        val s = _state.value
        val params = s.project.rows.getOrNull(s.cursor.row)?.params ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { presetStore.save(clean, params) }
            val names = withContext(Dispatchers.IO) { presetStore.names() }
            _state.update { it.copy(overlay = null, presets = names) }
            showMessage(if (ok) "Preset \"$clean\" saved" else "Could not save preset")
        }
    }

    // ---------------------------------------------------------------------
    // Piano roll (808)
    // ---------------------------------------------------------------------

    private fun switchRollRow(delta: Int) {
        val s = _state.value
        val next = ((s.rollRow + delta) % ROWS + ROWS) % ROWS
        val note = Projects.noteAt(s.activePattern, s.pianoCursor.step, next)
        _state.update {
            it.copy(
                rollRow = next,
                pianoCursor = PianoCursor(s.pianoCursor.step, note?.semis ?: s.pianoCursor.semis),
            )
        }
        showMessage("Roll track ${next + 1}: ${rowLabelFor(s, next)} · ${if (next == BASS_ROW) "gated 808" else "one-shot"}")
    }

    private fun jumpPianoStep(delta: Int) {
        val s = _state.value
        val c = s.pianoCursor
        val step = ((c.step + delta) % STEP_COUNT + STEP_COUNT) % STEP_COUNT
        val note = Projects.noteAt(s.activePattern, step, s.rollRow)
        _state.update { it.copy(pianoCursor = PianoCursor(step, note?.semis ?: c.semis)) }
    }

    private fun handlePianoButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        when (button) {
            PadButton.LEFT, PadButton.RIGHT, PadButton.UP, PadButton.DOWN -> {
                val pn = pendingNote
                if (pn != null) {
                    editPendingNote(pn, button, s.l2Held, timeNanos)
                    return
                }
                val c = s.pianoCursor
                when (button) {
                    PadButton.LEFT, PadButton.RIGHT -> {
                        if (repeat) return
                        val step = if (button == PadButton.LEFT) (c.step + STEP_COUNT - 1) % STEP_COUNT else (c.step + 1) % STEP_COUNT
                        val note = Projects.noteAt(s.activePattern, step, s.rollRow)
                        _state.update { it.copy(pianoCursor = PianoCursor(step, note?.semis ?: c.semis)) }
                    }
                    PadButton.UP -> _state.update { it.copy(pianoCursor = c.copy(semis = (c.semis + 1).coerceAtMost(PIANO_MAX_SEMIS))) }
                    PadButton.DOWN -> _state.update { it.copy(pianoCursor = c.copy(semis = (c.semis - 1).coerceAtLeast(PIANO_MIN_SEMIS))) }
                    else -> {}
                }
            }
            PadButton.A -> if (!repeat) onPianoAPress(timeNanos)
            PadButton.X -> if (!repeat) toggleSlideAtCursor()
            PadButton.Y -> if (!repeat) clearRoll()
            else -> handleCommonScreenButton(button, repeat)
        }
    }

    private fun onPianoAPress(timeNanos: Long) {
        val s = _state.value
        if (pendingNote != null) return
        val step = s.pianoCursor.step
        val existing = Projects.noteAt(s.activePattern, step, s.rollRow)
        pendingNote = PendingNote(step, s.project, existing != null)
        _state.update { it.copy(aHeld = true) }
        if (existing == null) engine.triggerRow(s.rollRow, 0.9f, s.pianoCursor.semis, timeNanos)
    }

    private fun editPendingNote(pn: PendingNote, dir: PadButton, big: Boolean, timeNanos: Long) {
        val s = _state.value
        val note = Projects.noteAt(s.activePattern, pn.step, s.rollRow) ?: return
        val nn: Note = when (dir) {
            PadButton.LEFT -> note.copy(lengthSteps = (note.lengthSteps - if (big) 4 else 1).coerceAtLeast(1))
            PadButton.RIGHT -> note.copy(lengthSteps = (note.lengthSteps + if (big) 4 else 1).coerceAtMost(STEP_COUNT - note.startStep))
            PadButton.UP -> note.copy(velocity = (note.velocity + if (big) 0.2f else 0.05f).coerceAtMost(1.5f))
            PadButton.DOWN -> note.copy(velocity = (note.velocity - if (big) 0.2f else 0.05f).coerceAtLeast(0.1f))
            else -> note
        }
        if (nn == note) return
        pn.edited = true
        val idx = s.patternIndex
        val pat = Projects.withNote(s.activePattern, nn)
        editProject(null) { Projects.withPattern(it, idx, pat) }
        uploadPattern(idx)
        engine.triggerRow(s.rollRow, nn.velocity, nn.semis, timeNanos)
    }

    private fun commitPendingNote() {
        val pn = pendingNote ?: return
        pendingNote = null
        val s = _state.value
        val idx = s.patternIndex
        val existing = Projects.noteAt(s.activePattern, pn.step, s.rollRow)
        if (pn.edited) {
            pushUndoSnapshot(pn.snapshot)
            _state.update { it.copy(dirty = true, aHeld = false) }
        } else if (pn.existed && existing != null) {
            pushUndoSnapshot(pn.snapshot)
            val pat = Projects.withoutNote(s.activePattern, pn.step, s.rollRow)
            editProject(null) { Projects.withPattern(it, idx, pat) }
            _state.update { it.copy(aHeld = false) }
            uploadPattern(idx)
        } else if (!pn.existed && existing == null) {
            pushUndoSnapshot(pn.snapshot)
            val note = Note(startStep = pn.step, lengthSteps = 1, semis = s.pianoCursor.semis, velocity = 1.0f, slide = false, row = s.rollRow)
            val pat = Projects.withNote(s.activePattern, note)
            editProject(null) { Projects.withPattern(it, idx, pat) }
            _state.update { it.copy(aHeld = false) }
            uploadPattern(idx)
        } else {
            _state.update { it.copy(aHeld = false) }
        }
    }

    private fun cancelPendingNote() {
        val pn = pendingNote ?: return
        pendingNote = null
        if (pn.edited) {
            val idx = _state.value.patternIndex
            val orig = pn.snapshot.patterns.getOrNull(idx)
            if (orig != null) {
                editProject(null) { Projects.withPattern(it, idx, orig) }
                uploadPattern(idx)
            }
        }
        _state.update { it.copy(aHeld = false) }
    }

    private fun toggleSlideAtCursor() {
        val s = _state.value
        val note = Projects.noteAt(s.activePattern, s.pianoCursor.step, s.rollRow)
        if (note == null) {
            showMessage("No note at step ${s.pianoCursor.step + 1} on this track")
            return
        }
        if (s.rollRow != BASS_ROW) {
            showMessage("Slide glides the 808 track (row ${BASS_ROW + 1}) only")
            return
        }
        val idx = s.patternIndex
        val pat = Projects.withNote(s.activePattern, note.copy(slide = !note.slide))
        editProject(s.project) { Projects.withPattern(it, idx, pat) }
        uploadPattern(idx)
        showMessage(if (!note.slide) "Slide on" else "Slide off")
    }

    private fun clearRoll() {
        val s = _state.value
        val kept = s.activePattern.notes.filterNot { it.row == s.rollRow }
        if (kept.size == s.activePattern.notes.size) {
            showMessage("Roll is already empty for ${rowLabelFor(s, s.rollRow)}")
            return
        }
        val idx = s.patternIndex
        val pat = s.activePattern.copy(notes = kept)
        editProject(s.project) { Projects.withPattern(it, idx, pat) }
        uploadPattern(idx)
        showMessage("Roll cleared for ${rowLabelFor(s, s.rollRow)}")
    }

    // ---------------------------------------------------------------------
    // Song screen
    // ---------------------------------------------------------------------

    private fun handleSongButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        when (button) {
            PadButton.LEFT -> {
                if (!repeat) _state.update { it.copy(songCursor = (it.songCursor - 1).coerceAtLeast(0)) }
            }
            PadButton.RIGHT -> {
                if (!repeat) _state.update { it.copy(songCursor = (it.songCursor + 1).coerceAtMost(SONG_MAX_SLOTS - 1)) }
            }
            PadButton.UP -> cycleSongSlot(-1, repeat)
            PadButton.DOWN -> cycleSongSlot(1, repeat)
            PadButton.A -> {
                if (repeat) return
                val slot = s.songCursor
                val cur = Projects.songSlot(s.project, slot)
                if (cur < 0) {
                    // Empty bar: place the active pattern here.
                    setSongSlot(slot, s.patternIndex, undoBase = s.project)
                    showMessage("Pattern ${patternLetter(s.patternIndex)} placed on bar ${slot + 1}")
                } else {
                    // Filled bar: make that block the pattern you are editing.
                    _state.update { it.copy(patternIndex = cur) }
                    uploadSong()
                    showMessage("Editing pattern ${patternLetter(cur)} · open Beat to change it")
                }
            }
            PadButton.X -> {
                if (repeat) return
                val slot = s.songCursor
                val cur = Projects.songSlot(s.project, slot)
                if (cur < 0) {
                    showMessage("Bar ${slot + 1} is already empty")
                } else {
                    setSongSlot(slot, -1, undoBase = s.project)
                    showMessage("Bar ${slot + 1} cleared")
                }
            }
            PadButton.Y -> {
                if (repeat) return
                if (!Projects.songHasContent(s.project)) {
                    showMessage("Playlist is already empty")
                } else {
                    editProject(s.project) { Projects.withSong(it, emptyList()) }
                    afterSongEdit()
                    showMessage("Playlist cleared")
                }
            }
            PadButton.START -> if (!repeat) playPlaylist()
            else -> handleCommonScreenButton(button, repeat)
        }
    }

    /** START on the Playlist screen: play the arranged song from bar 1 (or stop). */
    private fun playPlaylist() {
        val s = _state.value
        if (s.engine !is EngineUi.Ready) return
        if (!Projects.songHasContent(s.project)) {
            showMessage("Playlist is empty — press A on a bar to place pattern ${patternLetter(s.patternIndex)}")
            return
        }
        commitPendingEdits()
        if (s.playing && s.songMode) {
            engine.setPlaying(false)
            _state.update { it.copy(playing = false) }
            playhead.value = -1
            bar.value = -1
            return
        }
        // Restart from the top in playlist mode so bar 1 is the first thing heard.
        engine.setPlaying(false)
        _state.update { it.copy(playing = false, songMode = true) }
        uploadSong()
        engine.setPlaying(true)
        _state.update { it.copy(playing = true) }
        playhead.value = -1
        bar.value = 0
    }

    private fun cycleSongSlot(delta: Int, repeat: Boolean) {
        val s = _state.value
        val cur = Projects.songSlot(s.project, s.songCursor)
        // order: -1, 0..7 then back to -1
        val next = when {
            cur < 0 && delta > 0 -> 0
            cur < 0 -> PATTERN_SLOTS - 1
            delta > 0 -> if (cur + 1 >= PATTERN_SLOTS) -1 else cur + 1
            else -> if (cur - 1 < 0) -1 else cur - 1
        }
        setSongSlot(s.songCursor, next, undoBase = if (repeat) null else s.project)
    }

    private fun setSongSlot(slot: Int, value: Int, undoBase: ProjectData?) {
        val s = _state.value
        editProject(undoBase) { p ->
            val list = ArrayList<Int>()
            for (i in 0 until slot) list.add(p.song.getOrElse(i) { -1 })
            list.add(value)
            for (i in slot + 1 until p.song.size) list.add(p.song[i])
            Projects.withSong(p, list)
        }
        afterSongEdit()
    }

    private fun afterSongEdit() {
        val s = _state.value
        val empty = !Projects.songHasContent(s.project)
        if (empty && s.songMode) {
            _state.update { it.copy(songMode = false) }
        }
        uploadSong()
        if (empty && s.songMode) showMessage("Playlist is empty — back to pattern mode")
    }

    // ---------------------------------------------------------------------
    // Mixer screen
    // ---------------------------------------------------------------------

    private fun handleMixerButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        val row = s.mixerCursor.coerceIn(0, ROWS - 1)
        val rs = s.project.rows.getOrNull(row) ?: return
        when (button) {
            PadButton.UP -> if (!repeat) _state.update { it.copy(mixerCursor = (row + ROWS - 1) % ROWS) }
            PadButton.DOWN -> if (!repeat) _state.update { it.copy(mixerCursor = (row + 1) % ROWS) }
            PadButton.LEFT, PadButton.RIGHT -> {
                val dir = if (button == PadButton.LEFT) -1 else 1
                val np = if (s.l2Held) {
                    rs.copy(pan = (rs.pan + dir * 0.1f).coerceIn(-1f, 1f).let { Math.round(it * 100f) / 100f })
                } else {
                    rs.copy(gain = (rs.gain + dir * 0.05f).coerceIn(0f, 1.5f).let { Math.round(it * 1000f) / 1000f })
                }
                if (np == rs) return
                editProject(if (repeat) null else s.project) { Projects.withRow(it, row, np) }
                syncRowToEngine(row)
            }
            PadButton.A -> {
                if (repeat) return
                editProject(s.project) { Projects.withRow(it, row, rs.copy(mute = !rs.mute)) }
                syncRowsToEngine()
                showMessage("${rowLabelFor(s, row)} ${if (!rs.mute) "muted" else "unmuted"}")
            }
            PadButton.X -> {
                if (repeat) return
                editProject(s.project) { Projects.withRow(it, row, rs.copy(solo = !rs.solo)) }
                syncRowsToEngine()
                showMessage("${rowLabelFor(s, row)} ${if (!rs.solo) "solo" else "solo off"}")
            }
            PadButton.Y -> {
                if (repeat) return
                editProject(s.project) { Projects.withRow(it, row, rs.copy(gain = 1f, pan = 0f, mute = false, solo = false)) }
                syncRowsToEngine()
                showMessage("${rowLabelFor(s, row)} reset")
            }
            else -> handleCommonScreenButton(button, repeat)
        }
    }

    // ---------------------------------------------------------------------
    // Kit screen
    // ---------------------------------------------------------------------

    private fun handleKitButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        val list = kitSounds(s)
        when (button) {
            PadButton.UP, PadButton.DOWN -> {
                val n = list.size
                if (n == 0) return
                val idx = ((s.kitCursor + (if (button == PadButton.UP) -1 else 1)) % n + n) % n
                _state.update { it.copy(kitCursor = idx) }
                if (!repeat) previewSound(list[idx], timeNanos)
            }
            PadButton.LEFT, PadButton.RIGHT -> {
                if (!repeat) switchKit(if (button == PadButton.LEFT) -1 else 1, timeNanos)
            }
            PadButton.A -> {
                if (repeat) return
                assignSelectedSound(timeNanos)
            }
            PadButton.X -> {
                if (repeat) return
                _events.tryEmit(UiEvent.ImportKitRequest)
            }
            PadButton.Y -> {
                if (repeat) return
                _state.update { it.copy(overlay = Overlay.KitMenu(0)) }
            }
            else -> handleCommonScreenButton(button, repeat)
        }
    }

    /** Moves between kits on the Kits screen and previews the first sound of the new kit. */
    private fun switchKit(delta: Int, timeNanos: Long = 0L) {
        val s = _state.value
        if (s.kits.isEmpty()) return
        val next = ((s.kitIndex + delta) % s.kits.size + s.kits.size) % s.kits.size
        _state.update { it.copy(kitIndex = next, kitCursor = 0) }
        val first = kitSounds(_state.value).firstOrNull()
        if (first != null) {
            if (timeNanos != 0L) previewSound(first, timeNanos) else previewSound(first, uptimeNanos())
        }
    }

    private fun handleKitMenuButton(overlay: Overlay.KitMenu, button: PadButton, repeat: Boolean) {
        val n = KIT_MENU_ITEMS.size
        when (button) {
            PadButton.UP -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + n - 1) % n)) }
            PadButton.DOWN -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + 1) % n)) }
            PadButton.B, PadButton.SELECT -> if (!repeat) _state.update { it.copy(overlay = null) }
            PadButton.A -> {
                if (repeat) return
                when (overlay.index) {
                    KIT_MENU_IMPORT_ZIP -> {
                        _state.update { it.copy(overlay = null) }
                        _events.tryEmit(UiEvent.ImportKitRequest)
                    }
                    KIT_MENU_IMPORT_WAV -> {
                        _state.update { it.copy(overlay = null) }
                        _events.tryEmit(UiEvent.ImportRequest)
                    }
                    KIT_MENU_FOLDER -> {
                        _state.update { it.copy(overlay = null) }
                        _events.tryEmit(UiEvent.ChooseKitsFolderRequest)
                    }
                    KIT_MENU_RESCAN -> {
                        _state.update { it.copy(overlay = null) }
                        scanKitsFolder(manual = true)
                    }
                    KIT_MENU_DELETE -> {
                        _state.update { it.copy(overlay = null) }
                        deleteSelectedKit()
                    }
                    else -> _state.update { it.copy(overlay = null) }
                }
            }
            else -> {}
        }
    }

    private fun deleteSelectedKit() {
        val s = _state.value
        val kit = s.kits.getOrNull(s.kitIndex) ?: return
        if (kit.builtin || kit.id == SoundLibrary.USER_KIT_ID) {
            showMessage("${kit.name} can't be deleted")
            return
        }
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                val ok = library.deleteKit(kit.id)
                if (ok) loadSoundsAndApplyLocked(forceReload = false)
                ok
            }
            if (!removed) {
                showMessage("Could not delete ${kit.name}")
                return@launch
            }
            _state.update { st ->
                val fixed = sanitizeProject(st.project)
                st.copy(project = fixed, kitIndex = 0, kitCursor = 0).withLibrarySnapshot()
            }
            syncAllToEngine()
            showMessage("Kit \"${kit.name}\" deleted")
        }
    }

    private fun previewSound(info: SoundInfo, timeNanos: Long) {
        val nid = nativeIds[info.id] ?: return
        engine.triggerSound(nid, 0.9f, info.chokeGroup, timeNanos)
    }

    private fun assignSelectedSound(timeNanos: Long) {
        val s = _state.value
        val info = kitSounds(s).getOrNull(s.kitCursor) ?: return
        val row = s.cursor.row
        val old = s.project.rows.getOrNull(row) ?: return
        if (old.soundId != info.id) {
            editProject(s.project) { Projects.withRow(it, row, old.copy(soundId = info.id, mute = false)) }
            syncRowToEngine(row)
            _state.update { it.copy(screen = Screen.BEAT) }
        } else {
            _state.update { it.copy(screen = Screen.BEAT) }
        }
        previewSound(info, timeNanos)
        showMessage("${rowLabelFor(s, row)} → ${rowLabelOf(info.name)}")
    }

    private fun indexOfSound(id: String): Int = library.sounds.indexOfFirst { it.id == id }

    private fun openKitForRow(row: Int) {
        val s = _state.value
        val soundId = s.project.rows.getOrElse(row) { s.project.rows[0] }.soundId
        val kitIdx = s.kits.indexOfFirst { soundId in it.soundIds }
        _state.update {
            it.copy(
                screen = Screen.KIT,
                cursor = it.cursor.copy(row = row, focus = Focus.GRID),
                kitIndex = if (kitIdx >= 0) kitIdx else 0,
                kitCursor = if (kitIdx >= 0) it.kits[kitIdx].soundIds.indexOf(soundId).coerceAtLeast(0) else 0,
            )
        }
    }

    private fun openSoundForRow(row: Int) {
        _state.update { it.copy(screen = Screen.SOUND, cursor = it.cursor.copy(row = row, focus = Focus.GRID), soundCursor = 0) }
    }

    private fun rowLabelFor(s: UiState, row: Int): String {
        val id = s.project.rows.getOrNull(row)?.soundId
        val name = s.library.firstOrNull { it.id == id }?.name ?: Projects.DEFAULT_ROW_LABELS.getOrElse(row) { "ROW ${row + 1}" }
        return rowLabelOf(name)
    }

    // ---------------------------------------------------------------------
    // Overlays
    // ---------------------------------------------------------------------

    private fun openMenu() {
        _state.update { it.copy(overlay = Overlay.Menu(0)) }
    }

    private fun handleOverlayButton(overlay: Overlay, button: PadButton, repeat: Boolean, timeNanos: Long) {
        when (overlay) {
            is Overlay.Menu -> handleMenuButton(overlay, button)
            is Overlay.RowMenu -> handleRowMenuButton(overlay, button)
            is Overlay.KitMenu -> handleKitMenuButton(overlay, button, repeat)
            is Overlay.Projects -> handleProjectsButton(overlay, button, repeat)
            is Overlay.Presets -> handlePresetsButton(overlay, button, repeat)
            is Overlay.Confirm -> handleConfirmButton(overlay, button)
            is Overlay.NameEditor -> handleNameEditorButton(overlay, button, repeat)
            is Overlay.Message -> if (!repeat && (button == PadButton.A || button == PadButton.B || button == PadButton.START)) {
                if (overlay.title == QUICK_START_TITLE) storageManager.markTourSeen()
                _state.update { it.copy(overlay = null) }
            }
            is Overlay.Storage -> handleStorageButton(overlay, button, repeat)
            is Overlay.Update -> handleUpdateButton(overlay, button, repeat)
            is Overlay.Drawer -> handleDrawerButton(overlay, button, repeat)
        }
    }

    private fun openDrawer() {
        val idx = when (_state.value.screen) {
            Screen.PADS -> 1
            else -> _state.value.screen.ordinal.coerceIn(0, DRAWER_SCREEN_COUNT - 1)
        }
        _state.update { it.copy(overlay = Overlay.Drawer(idx)) }
    }

    /** Hardware Back button / gesture: open the project menu, or close what is open. */
    fun onSystemBack() {
        val s = _state.value
        if (s.l2Held) _state.update { it.copy(l2Held = false, padBank = PAD_BANK_A) }
        if (s.overlay != null) {
            _state.update { it.copy(overlay = null) }
            return
        }
        if (s.engine is EngineUi.Error) return
        commitPendingEdits()
        openMenu()
    }

    private fun handleDrawerButton(overlay: Overlay.Drawer, button: PadButton, repeat: Boolean) {
        val items = DRAWER_ITEMS
        val n = items.size
        when (button) {
            PadButton.UP -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + n - 1) % n)) }
            PadButton.DOWN -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + 1) % n)) }
            PadButton.LEFT -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index - DRAWER_SCREEN_COUNT).let { if (it < 0) overlay.index.coerceAtMost(DRAWER_SCREEN_COUNT - 1) else it })) }
            PadButton.RIGHT -> if (!repeat) {
                val cur = overlay.index
                val target = if (cur < DRAWER_SCREEN_COUNT) (cur + DRAWER_SCREEN_COUNT).coerceAtMost(n - 1) else (cur - DRAWER_SCREEN_COUNT).coerceAtLeast(0)
                _state.update { it.copy(overlay = overlay.copy(index = target)) }
            }
            PadButton.B, PadButton.SELECT -> if (!repeat) _state.update { it.copy(overlay = null) }
            PadButton.A -> {
                if (repeat) return
                val item = items.getOrNull(overlay.index) ?: return
                when (item.action) {
                    DrawerAction.SCREEN -> item.screen?.let { selectScreen(it) }
                    DrawerAction.NEW_PROJECT -> {
                        _state.update { it.copy(overlay = null) }
                        requestNewProject()
                    }
                    DrawerAction.OPEN_PROJECT -> openProjectsOverlay()
                    DrawerAction.IMPORT_SOUNDS -> {
                        _state.update { it.copy(overlay = null) }
                        _events.tryEmit(UiEvent.ImportRequest)
                    }
                    DrawerAction.IMPORT_KIT -> {
                        _state.update { it.copy(overlay = null) }
                        _events.tryEmit(UiEvent.ImportKitRequest)
                    }
                    DrawerAction.PROJECT_MENU -> openMenu()
                    DrawerAction.TOUR -> showTour()
                    DrawerAction.HELP -> showHelp()
                    DrawerAction.CLOSE -> _state.update { it.copy(overlay = null) }
                }
            }
            else -> {}
        }
    }

    /** Switches to a screen chosen from the drawer or tab rail. */
    fun selectScreen(target: Screen) {
        val s = _state.value
        cancelPendingEditsQuiet()
        if (target == Screen.PADS) {
            if (s.screen != Screen.PADS) {
                stopRepeat()
                padReturnScreen = s.screen
                _state.update {
                    it.copy(overlay = null, screen = Screen.PADS, cursor = it.cursor.copy(focus = Focus.GRID))
                }
            } else {
                _state.update { it.copy(overlay = null) }
            }
            return
        }
        if (s.screen == Screen.PADS) stopRepeat()
        var newState = s.copy(overlay = null, screen = target)
        if (target == Screen.KIT) {
            val soundId = s.project.rows.getOrElse(s.cursor.row) { s.project.rows[0] }.soundId
            val kitIdx = s.kits.indexOfFirst { soundId in it.soundIds }
            if (kitIdx >= 0) {
                newState = newState.copy(
                    kitIndex = kitIdx,
                    kitCursor = s.kits[kitIdx].soundIds.indexOf(soundId).coerceAtLeast(0),
                )
            }
            newState = newState.copy(cursor = newState.cursor.copy(focus = Focus.GRID))
        }
        _state.update { newState }
    }

    // ---------------------------------------------------------------------
    // Settings screen
    // ---------------------------------------------------------------------

    private fun handleSettingsButton(button: PadButton, repeat: Boolean) {
        val s = _state.value
        when (button) {
            PadButton.UP, PadButton.DOWN -> {
                if (repeat) return
                val n = SETTINGS_ROW_COUNT
                val next = ((s.settingsCursor + (if (button == PadButton.UP) -1 else 1)) % n + n) % n
                _state.update { it.copy(settingsCursor = next) }
            }
            PadButton.LEFT, PadButton.RIGHT -> {
                if (s.settingsCursor == 0) {
                    changeAccent(if (button == PadButton.LEFT) -1 else 1)
                } else {
                    handleCommonScreenButton(button, repeat)
                }
            }
            PadButton.A -> {
                if (repeat) return
                if (s.settingsCursor == 0) {
                    changeAccent(1)
                } else {
                    when (s.settingsCursor) {
                        SETTINGS_ACTION_FOLDER -> _events.tryEmit(UiEvent.ChooseKitsFolderRequest)
                        SETTINGS_ACTION_RESCAN -> scanKitsFolder(manual = true)
                        SETTINGS_ACTION_IMPORT_ZIP -> _events.tryEmit(UiEvent.ImportKitRequest)
                        SETTINGS_ACTION_STORAGE -> openStorageOverlay()
                        SETTINGS_ACTION_UPDATES -> openUpdateOverlay()
                        SETTINGS_ACTION_TOUR -> showTour()
                        SETTINGS_ACTION_HELP -> showHelp()
                    }
                }
            }
            else -> handleCommonScreenButton(button, repeat)
        }
    }

    private fun changeAccent(delta: Int) {
        val choices = AccentChoice.entries
        val cur = _state.value.accent
        val next = choices[((cur.ordinal + delta) % choices.size + choices.size) % choices.size]
        _state.update { it.copy(accent = next) }
        storageManager.saveAccent(next.name)
        showMessage("Accent: ${next.label}")
    }

    private fun handleMenuButton(overlay: Overlay.Menu, button: PadButton) {
        when (button) {
            PadButton.UP -> _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + MENU_ITEMS.size - 1) % MENU_ITEMS.size)) }
            PadButton.DOWN -> _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + 1) % MENU_ITEMS.size)) }
            PadButton.B, PadButton.SELECT -> _state.update { it.copy(overlay = null) }
            PadButton.A -> when (overlay.index) {
                0 -> startSave(askName = _state.value.project.name == null)
                1 -> startSave(askName = true)
                2 -> openProjectsOverlay()
                3 -> requestNewProject()
                MENU_IMPORT -> {
                    _state.update { it.copy(overlay = null) }
                    _events.tryEmit(UiEvent.ImportRequest)
                }
                MENU_EXPORT -> startExport()
                MENU_STORAGE -> openStorageOverlay()
                MENU_UPDATES -> openUpdateOverlay()
                MENU_STATUS -> showEngineStatus()
                MENU_HELP -> showHelp()
                else -> _state.update { it.copy(overlay = null) }
            }
            else -> {}
        }
    }

    private fun handleRowMenuButton(overlay: Overlay.RowMenu, button: PadButton) {
        val items = ROW_MENU_SIZE
        when (button) {
            PadButton.UP -> _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + items - 1) % items)) }
            PadButton.DOWN -> _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + 1) % items)) }
            PadButton.B -> _state.update { it.copy(overlay = null) }
            PadButton.A -> {
                val s = _state.value
                val row = overlay.row
                when (overlay.index) {
                    0 -> {
                        _state.update { it.copy(overlay = null) }
                        openSoundForRow(row)
                    }
                    1 -> {
                        val rows = s.project.rows.toMutableList()
                        val cur = rows[row]
                        rows[row] = cur.copy(mute = !cur.mute)
                        editProject(s.project) { it.copy(rows = rows) }
                        syncRowsToEngine()
                        _state.update { it.copy(overlay = null) }
                        showMessage("${rowLabelFor(s, row)} ${if (rows[row].mute) "muted" else "unmuted"}")
                    }
                    2 -> {
                        val idx = s.patternIndex
                        val pat = Projects.withRowCleared(s.activePattern, row)
                        editProject(s.project) { Projects.withPattern(it, idx, pat) }
                        uploadPattern(idx)
                        _state.update { it.copy(overlay = null) }
                        showMessage("${rowLabelFor(s, row)} row cleared")
                    }
                    else -> _state.update { it.copy(overlay = null) }
                }
            }
            else -> {}
        }
    }

    private fun openProjectsOverlay() {
        viewModelScope.launch(Dispatchers.IO) {
            val items = store.list()
            withContext(Dispatchers.Main) {
                if (items.isEmpty()) {
                    _state.update { it.copy(overlay = Overlay.Message("PROJECTS", listOf("No saved projects yet.", "Use Save from the project menu to store a beat."))) }
                } else {
                    _state.update { it.copy(overlay = Overlay.Projects(0, items)) }
                }
            }
        }
    }

    private fun handleProjectsButton(overlay: Overlay.Projects, button: PadButton, repeat: Boolean) {
        val n = overlay.items.size
        if (n == 0) return
        when (button) {
            PadButton.UP -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + n - 1) % n)) }
            PadButton.DOWN -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + 1) % n)) }
            PadButton.B -> if (!repeat) _state.update { it.copy(overlay = null) }
            PadButton.A -> {
                if (repeat) return
                loadProject(overlay.items[overlay.index].name)
            }
            PadButton.X -> {
                if (repeat) return
                val name = overlay.items[overlay.index].name
                _state.update {
                    it.copy(
                        overlay = Overlay.Confirm(
                            title = "Delete project",
                            message = "Delete \"$name\"? This cannot be undone.",
                            action = ConfirmAction.DELETE_PROJECT,
                            payload = name,
                            index = 0,
                        )
                    )
                }
            }
            else -> {}
        }
    }

    private fun handlePresetsButton(overlay: Overlay.Presets, button: PadButton, repeat: Boolean) {
        val n = overlay.items.size
        if (n == 0) return
        when (button) {
            PadButton.UP -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + n - 1) % n)) }
            PadButton.DOWN -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + 1) % n)) }
            PadButton.B -> if (!repeat) _state.update { it.copy(overlay = null) }
            PadButton.A -> {
                if (repeat) return
                applyPreset(overlay.items[overlay.index])
            }
            PadButton.X -> {
                if (repeat) return
                val name = overlay.items[overlay.index]
                _state.update {
                    it.copy(
                        overlay = Overlay.Confirm(
                            title = "Delete preset",
                            message = "Delete preset \"$name\"?",
                            action = ConfirmAction.DELETE_PRESET,
                            payload = name,
                            index = 0,
                        )
                    )
                }
            }
            else -> {}
        }
    }

    private fun handleConfirmButton(overlay: Overlay.Confirm, button: PadButton) {
        when (button) {
            PadButton.LEFT, PadButton.RIGHT, PadButton.UP, PadButton.DOWN -> _state.update { it.copy(overlay = overlay.copy(index = 1 - overlay.index)) }
            PadButton.B -> _state.update { it.copy(overlay = null) }
            PadButton.A -> {
                val confirmed = overlay.index == 1
                if (!confirmed) {
                    _state.update { it.copy(overlay = null) }
                    return
                }
                when (overlay.action) {
                    ConfirmAction.NEW_PROJECT -> {
                        val fresh = defaultProjectFromLibrary().copy(bpm = DEFAULT_BPM, swing = DEFAULT_SWING)
                        undoStack.clear(); redoStack.clear(); pendingA = null; pendingNote = null
                        _state.update {
                            it.copy(
                                project = fresh, dirty = false, overlay = null, cursor = Cursor(), screen = Screen.BEAT,
                                canUndo = false, canRedo = false, playing = false, patternIndex = 0, songMode = false,
                                pianoCursor = PianoCursor(), songCursor = 0, mixerCursor = 0, soundCursor = 0,
                            )
                        }
                        engine.setPlaying(false)
                        syncAllToEngine()
                        playhead.value = -1
                        bar.value = -1
                        showMessage("New beat")
                    }
                    ConfirmAction.SAVE_OVERWRITE -> {
                        val name = overlay.payload ?: return
                        saveProjectAs(name)
                    }
                    ConfirmAction.DELETE_PROJECT -> {
                        val name = overlay.payload ?: return
                        viewModelScope.launch {
                            val ok = withContext(Dispatchers.IO) { store.delete(name) }
                            if (_state.value.project.name == name) _state.update { it.copy(project = it.project.copy(name = null)) }
                            showMessage(if (ok) "Deleted \"$name\"" else "Could not delete \"$name\"")
                            openProjectsOverlay()
                        }
                    }
                    ConfirmAction.DELETE_PRESET -> {
                        val name = overlay.payload ?: return
                        viewModelScope.launch {
                            withContext(Dispatchers.IO) { presetStore.delete(name) }
                            val names = withContext(Dispatchers.IO) { presetStore.names() }
                            _state.update { it.copy(presets = names) }
                            showMessage("Preset \"$name\" deleted")
                            openPresetsOverlay()
                        }
                    }
                }
            }
            else -> {}
        }
    }

    private fun startSave(askName: Boolean) {
        if (askName) {
            val suggested = _state.value.project.name ?: store.nextSuggestedName()
            _state.update { it.copy(overlay = Overlay.NameEditor(suggested, 0, 0, NamePurpose.PROJECT)) }
        } else {
            val name = _state.value.project.name ?: return
            saveProjectAs(name)
        }
    }

    private fun saveProjectAs(name: String) {
        val clean = name.trim().take(MAX_NAME_LENGTH).ifBlank { return }
        val s = _state.value
        val p = s.project.copy(name = clean)
        val ok = store.save(clean, ProjectCodec.toJson(p))
        if (ok) {
            _state.update { it.copy(project = p, dirty = false, overlay = null) }
            showMessage("Saved \"$clean\"")
        } else {
            _state.update { it.copy(overlay = Overlay.Message("Save failed", listOf("The project could not be written to storage.", "Check free space and try again."), MessageTone.ERROR)) }
        }
    }

    private fun handleNameEditorButton(overlay: Overlay.NameEditor, button: PadButton, repeat: Boolean) {
        val rows = NAME_CHARS
        val cols = rows[0].length
        var o = overlay
        when (button) {
            PadButton.UP -> o = o.copy(row = (o.row + rows.size - 1) % rows.size)
            PadButton.DOWN -> o = o.copy(row = (o.row + 1) % rows.size)
            PadButton.LEFT -> if (!repeat) o = o.copy(col = (o.col + cols - 1) % cols)
            PadButton.RIGHT -> if (!repeat) o = o.copy(col = (o.col + 1) % cols)
            PadButton.A -> {
                if (repeat) return
                if (o.text.length < MAX_NAME_LENGTH) o = o.copy(text = (o.text + rows[o.row][o.col]).trimStart(' '))
            }
            PadButton.X -> if (!repeat) o = o.copy(text = o.text.dropLast(1))
            PadButton.Y -> {
                if (repeat) return
                if (o.text.length < MAX_NAME_LENGTH && o.text.isNotEmpty() && !o.text.endsWith(" ")) o = o.copy(text = o.text + " ")
            }
            PadButton.B -> {
                if (repeat) return
                _state.update { it.copy(overlay = if (o.purpose == NamePurpose.PROJECT) Overlay.Menu(1) else null) }
                return
            }
            PadButton.START -> {
                if (repeat) return
                val name = o.text.trim()
                if (name.isEmpty()) {
                    showMessage("Name can't be empty")
                    _state.update { it.copy(overlay = o) }
                } else if (o.purpose == NamePurpose.PRESET) {
                    savePresetFromEditor(name)
                } else if (store.exists(name)) {
                    _state.update {
                        it.copy(
                            overlay = Overlay.Confirm(
                                title = "Overwrite project",
                                message = "\"$name\" already exists. Replace it?",
                                action = ConfirmAction.SAVE_OVERWRITE,
                                payload = name,
                                index = 0,
                            )
                        )
                    }
                } else {
                    saveProjectAs(name)
                }
                return
            }
            else -> {}
        }
        _state.update { it.copy(overlay = o) }
    }

    private fun loadProject(name: String) {
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { store.load(name) }
                val clean = sanitizeProject(loaded.copy(name = loaded.name ?: name))
                undoStack.clear(); redoStack.clear(); pendingA = null; pendingNote = null
                _state.update {
                    it.copy(
                        project = clean, dirty = false, overlay = null, cursor = Cursor(), screen = Screen.BEAT,
                        canUndo = false, canRedo = false, playing = false, patternIndex = 0, songMode = false,
                        pianoCursor = PianoCursor(), songCursor = 0, mixerCursor = 0, soundCursor = 0,
                    )
                }
                engine.setPlaying(false)
                syncAllToEngine()
                playhead.value = -1
                bar.value = -1
                showMessage("Loaded \"${clean.name}\"")
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        overlay = Overlay.Message(
                            "Could not open project",
                            listOf("\"$name\" could not be read.", "A backup copy was not available either."),
                            MessageTone.ERROR,
                        )
                    )
                }
            }
        }
    }

    private fun requestNewProject() {
        if (!_state.value.dirty) {
            handleConfirmButton(Overlay.Confirm("New beat", "", ConfirmAction.NEW_PROJECT, index = 1), PadButton.A)
            return
        }
        _state.update {
            it.copy(
                overlay = Overlay.Confirm(
                    title = "Start a new beat?",
                    message = "Unsaved changes to this beat will be lost.",
                    action = ConfirmAction.NEW_PROJECT,
                    index = 0,
                )
            )
        }
    }

    private fun showEngineStatus() {
        val s = _state.value
        val st = when (val e = s.engine) {
            is EngineUi.Ready -> e.status
            is EngineUi.Reconnecting -> e.status
            else -> null
        }
        val tr = _traceStats.value
        val lines = ArrayList<String>()
        if (st != null) {
            lines.add("Output: ${st.sampleRate} Hz · ${st.sharingLabel} · ${st.performanceLabel}")
            lines.add("Frames per burst: ${st.framesPerBurst} · buffer ${st.bufferFrames} frames")
            val ms = if (st.sampleRate > 0) st.bufferFrames * 1000.0 / st.sampleRate else 0.0
            lines.add("Buffer length: ${String.format(Locale.US, "%.1f", ms)} ms")
            lines.add("Underruns (xruns): ${if (st.xRuns < 0) "n/a" else st.xRuns.toString()}")
        } else {
            lines.add("Output: not available")
        }
        lines.add("Playing: pattern ${patternLetter(s.patternIndex)} · ${if (s.songMode) "song mode" else "pattern mode"}")
        if (tr.samples > 0) {
            lines.add("Input → render (${tr.samples} hits): median ${fmt(tr.medianMs)} ms · p95 ${fmt(tr.p95Ms)} ms · max ${fmt(tr.maxMs)} ms")
            lines.add("Excludes output buffer and hardware latency.")
        } else {
            lines.add("Input → render: no hits measured yet. Press A or a pad a few times.")
        }
        lines.add("Sounds loaded: ${nativeIds.size} of ${library.sounds.size} · presets: ${s.presets.size}")
        _state.update { it.copy(overlay = Overlay.Message("Engine status", lines)) }
    }

    private fun fmt(v: Double) = String.format(Locale.US, "%.1f", v)

    private fun showTour() {
        _state.update { it.copy(overlay = Overlay.Message(QUICK_START_TITLE, QUICK_START_LINES)) }
    }

    private fun showHelp() {
        val lines = listOf(
            "SELECT drawer · BACK menu · B back to Beat · L1/R1 screens · R2 pads · START play/stop",
            "BEAT: D-pad cursor · A toggle hit · hold A+▲▼ volume, A+◀▶ pitch · X kit · Y track menu",
            "BPM & SWING: ▲ from top row → BPM · ▲▼ changes value (L2 ±5) · ◀▶ moves BPM ↔ Swing · B grid",
            "PADS: D-pad+A/B/X/Y hit pads · hold L2 = bank B · L1 record-arm · hold R1+pad repeat · R2 exits",
            "SOUND: A next track · ▲▼ parameter · ◀▶ adjust (L2 coarse) · X preview · Y save · L2+Y load preset",
            "PIANO ROLL: every track has its own roll · L2+▲▼ picks the track · ◀▶ step · ▲▼ key · A note",
            "  hold A+◀▶ length, hold A+▲▼ velocity · X slide (808 row only) · Y clears this track's roll",
            "PLAYLIST: ◀▶ bar · ▲▼ pattern · A place (filled bar = edit it) · X clear bar · Y clear · START plays",
            "MIXER: ▲▼ track · ◀▶ level · L2+◀▶ pan · A mute · X solo · Y reset track",
            "KITS: ◀▶ switches kit · ▲▼ picks a sound (previews) · A assigns to the selected track · X imports a kit ZIP",
            "  Y opens the kit menu: import ZIP/WAVs, kits folder, rescan, delete kit · every .zip in the kits folder loads automatically",
            "SETTINGS: ▲▼ row · ◀▶ changes the accent colour · A opens the focused action (kits folder, storage, updates, tour)",
            "L2 layer: B/A undo/redo · X/Y copy/paste pattern · ▲▼ pattern A–H (on Roll: track) · ◀▶ jump",
            "Left stick works like the D-pad. B never opens menus or closes the app. SELECT = tabs, BACK = menu.",
        )
        _state.update { it.copy(overlay = Overlay.Message("Controls", lines)) }
    }

    // ---------------------------------------------------------------------
    // Import / export
    // ---------------------------------------------------------------------

    private val _events = kotlinx.coroutines.flow.MutableSharedFlow<UiEvent>(extraBufferCapacity = 4)
    val events: kotlinx.coroutines.flow.SharedFlow<UiEvent> = _events

    fun importWavFile(displayName: String, bytes: ByteArray) {
        importWavFiles(listOf(displayName to bytes), emptyList())
    }

    /**
     * Imports one or more WAV files into the shared library (persisted in the
     * active storage, visible to every project). Files that cannot be decoded are
     * reported together in one summary instead of failing the whole batch.
     */
    fun importWavFiles(files: List<Pair<String, ByteArray>>, preFailures: List<String> = emptyList()) {
        if (files.isEmpty() && preFailures.isEmpty()) return
        viewModelScope.launch {
            val imported = ArrayList<SoundInfo>()
            val failed = ArrayList<String>(preFailures)
            withContext(Dispatchers.IO) {
                for ((name, bytes) in files) {
                    try {
                        val added = library.importWav(name, bytes)
                        val decoded = library.decoded(added) ?: throw WavDecodeException("Could not decode the file")
                        decodedCache[added.id] = decoded
                        val nid = engine.createSound()
                        if (nid >= 0) {
                            nativeIds[added.id] = nid
                            engine.loadSound(nid, decoded.samples, decoded.sampleRate, added.chokeGroup)
                            loadedNative.add(nid)
                        }
                        imported.add(added)
                    } catch (e: WavDecodeException) {
                        failed.add("$name — ${e.message ?: "unsupported WAV"}")
                    } catch (e: Exception) {
                        failed.add("$name — could not be read")
                    }
                }
            }
            if (imported.isNotEmpty()) {
                val last = imported.last()
                _state.update { st ->
                    val ns = st.withLibrarySnapshot()
                    val userIdx = ns.kits.indexOfFirst { it.id == SoundLibrary.USER_KIT_ID }.coerceAtLeast(0)
                    val inKit = ns.kits.getOrNull(userIdx)?.soundIds?.indexOf(last.id)?.coerceAtLeast(0) ?: 0
                    ns.copy(
                        kitIndex = userIdx,
                        kitCursor = inKit,
                        screen = Screen.KIT,
                        overlay = null,
                        cursor = ns.cursor.copy(focus = Focus.GRID),
                    )
                }
                previewSound(last, uptimeNanos())
            }
            if (failed.isEmpty()) {
                if (imported.size == 1) {
                    showMessage("Imported \"${imported[0].name}\" — available in every project")
                } else {
                    showMessage("Imported ${imported.size} sounds — available in every project")
                }
            } else {
                val lines = ArrayList<String>()
                if (imported.isEmpty()) {
                    lines.add("None of the selected files could be imported.")
                } else {
                    val names = imported.take(6).joinToString(", ") { it.name } + if (imported.size > 6) "…" else ""
                    lines.add("Imported ${imported.size} sound${if (imported.size == 1) "" else "s"}: $names")
                }
                lines.add("")
                lines.add("Skipped ${failed.size}:")
                failed.take(6).forEach { lines.add("· $it") }
                if (failed.size > 6) lines.add("· …and ${failed.size - 6} more")
                lines.add("")
                lines.add("WAV only (PCM or float, up to 30 s). Imported sounds are stored once in ${_state.value.storageLabel} and can be assigned in any project.")
                _state.update {
                    it.withLibrarySnapshot().copy(
                        overlay = Overlay.Message(
                            if (imported.isEmpty()) "Import failed" else "Import finished",
                            lines,
                            if (imported.isEmpty()) MessageTone.ERROR else MessageTone.INFO,
                        ),
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Drum-kit ZIPs: import, kits folder scanning, kit deletion
    // ---------------------------------------------------------------------

    /** Installs one or more drum-kit ZIP archives (from the file picker) as named kits. */
    fun importKitZipFiles(files: List<Pair<String, ByteArray>>, preFailures: List<String> = emptyList()) {
        if (files.isEmpty() && preFailures.isEmpty()) return
        viewModelScope.launch {
            val errors = ArrayList<String>(preFailures)
            var installed = 0
            var added = 0
            var skipped = 0
            var lastKitId: String? = null
            var lastName = ""
            withContext(Dispatchers.IO) {
                for ((name, bytes) in files) {
                    val res = library.installKitZip(name, bytes)
                    if (res.error != null) {
                        errors.add("$name — ${res.error}")
                    } else {
                        installed++
                        added += res.added
                        skipped += res.skipped
                        lastKitId = res.kit?.id
                        lastName = res.kit?.name ?: name
                    }
                }
                if (installed > 0) loadSoundsAndApplyLocked(forceReload = false)
            }
            if (installed > 0) {
                _state.update { st ->
                    val ns = st.withLibrarySnapshot()
                    val idx = ns.kits.indexOfFirst { it.id == lastKitId }
                    if (idx >= 0) {
                        ns.copy(kitIndex = idx, kitCursor = 0, screen = Screen.KIT, cursor = ns.cursor.copy(focus = Focus.GRID))
                    } else ns
                }
                kitSounds(_state.value).firstOrNull()?.let { previewSound(it, uptimeNanos()) }
            }
            if (errors.isEmpty()) {
                val sk = if (skipped > 0) " · $skipped skipped" else ""
                if (installed == 1) {
                    showMessage("Kit \"$lastName\" installed — $added sound${if (added == 1) "" else "s"}$sk")
                } else if (installed > 1) {
                    showMessage("Installed $installed kits — $added sounds")
                }
            } else {
                val lines = ArrayList<String>()
                if (installed > 0) {
                    lines.add("Installed $installed kit${if (installed == 1) "" else "s"} ($added sound${if (added == 1) "" else "s"}).")
                } else {
                    lines.add("No kits were installed.")
                }
                lines.add("")
                lines.add("Problems (${errors.size}):")
                errors.take(6).forEach { lines.add("· $it") }
                if (errors.size > 6) lines.add("· …and ${errors.size - 6} more")
                lines.add("")
                lines.add("A kit is a .zip archive containing WAV files (folders inside the ZIP are fine). Up to ${KitZip.MAX_SOUNDS} sounds per kit, 12 MB per WAV.")
                _state.update {
                    it.withLibrarySnapshot().copy(
                        overlay = Overlay.Message(
                            if (installed == 0) "Kit import failed" else "Kit import finished",
                            lines,
                            if (installed == 0) MessageTone.ERROR else MessageTone.INFO,
                        ),
                    )
                }
            }
        }
    }

    /** Surfaces a kit-import error raised before the archive could be read. */
    fun importKitFileError(message: String) {
        _state.update {
            it.copy(
                overlay = Overlay.Message(
                    "Kit import failed",
                    listOf(message, "Choose a .zip drum-kit archive with WAV files inside."),
                    MessageTone.ERROR,
                )
            )
        }
    }

    /** Scans the kits folder (custom SAF folder or the default drop folder) and installs every ZIP it finds. */
    private fun scanKitsFolder(manual: Boolean) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val treeStr = storageManager.kitFolderUri
            val result: KitScanResult = withContext(Dispatchers.IO) {
                val fingerprint = if (treeStr != null) {
                    runCatching { KitFolder.treeFingerprint(app, Uri.parse(treeStr)) }.getOrDefault("tree")
                } else {
                    KitFolder.defaultFingerprint(app)
                }
                if (!manual && storageManager.kitScanKey == fingerprint) {
                    return@withContext KitScanResult(0, 0, 0, emptyList(), null, true)
                }
                val zips = try {
                    if (treeStr != null) KitFolder.readTreeZips(app, Uri.parse(treeStr)) else KitFolder.readDefaultZips(app)
                } catch (_: Exception) {
                    emptyList()
                }
                var installed = 0
                var skipped = 0
                var lastId: String? = null
                val errors = ArrayList<String>()
                for (z in zips) {
                    val res = library.installKitZip(z.name, z.bytes)
                    if (res.error != null) {
                        errors.add("${z.name} — ${res.error}")
                    } else {
                        installed++
                        skipped += res.skipped
                        lastId = res.kit?.id
                    }
                }
                if (installed > 0) loadSoundsAndApplyLocked(forceReload = false)
                storageManager.saveKitScanKey(fingerprint)
                KitScanResult(zips.size, installed, skipped, errors, lastId, false)
            }
            if (result.skippedScan) return@launch
            withContext(Dispatchers.Main) {
                if (result.installed > 0) {
                    _state.update { st ->
                        val ns = st.withLibrarySnapshot()
                        val idx = result.lastKitId?.let { id -> ns.kits.indexOfFirst { it.id == id } } ?: -1
                        if (idx >= 0) ns.copy(kitIndex = idx, kitCursor = 0) else ns
                    }
                }
                if (manual) {
                    when {
                        result.errors.isNotEmpty() -> {
                            val lines = ArrayList<String>()
                            lines.add("Checked ${result.zipCount} archive${if (result.zipCount == 1) "" else "s"} in the kits folder.")
                            if (result.installed > 0) lines.add("Loaded ${result.installed} kit${if (result.installed == 1) "" else "s"}.")
                            lines.add("")
                            lines.add("Problems (${result.errors.size}):")
                            result.errors.take(6).forEach { lines.add("· $it") }
                            if (result.errors.size > 6) lines.add("· …and ${result.errors.size - 6} more")
                            _state.update { it.copy(overlay = Overlay.Message("Kits folder", lines, MessageTone.INFO)) }
                        }
                        result.installed > 0 -> showMessage("Loaded ${result.installed} kit${if (result.installed == 1) "" else "s"} from your kits folder")
                        else -> showMessage(if (result.zipCount == 0) "No .zip kits found in the kits folder" else "Kits in the folder are already loaded")
                    }
                } else if (result.installed > 0) {
                    showMessage("Loaded ${result.installed} kit${if (result.installed == 1) "" else "s"} from your kits folder")
                }
            }
        }
    }

    /** The user picked a folder to use as the kits folder (SAF tree). */
    fun onKitsFolderChosen(uri: Uri) {
        storageManager.saveKitFolder(uri.toString())
        storageManager.saveKitScanKey(null)
        val label = KitFolder.label(getApplication(), uri.toString())
        _state.update { it.copy(kitsFolderLabel = label, overlay = null) }
        showMessage("Kits folder: $label")
        scanKitsFolder(manual = true)
    }

    fun onKitsFolderPickerCancelled() {
        showMessage("Kits folder unchanged")
    }

    /** Surfaces an import error raised before decoding could start (e.g. unreadable URI). */
    fun importWavFileError(message: String) {
        _state.update {
            it.copy(
                overlay = Overlay.Message(
                    "Import failed",
                    listOf(message, "Choose an uncompressed WAV file up to 30 seconds long."),
                    MessageTone.ERROR,
                )
            )
        }
    }

    private fun startExport() {
        val s = _state.value
        val project = s.project
        if (s.engine !is EngineUi.Ready) return
        val songExport = s.songMode && Projects.songHasContent(project)
        if (songExport) {
            if (project.song.none { idx -> idx >= 0 && !Projects.isPatternEmpty(project.patterns.getOrElse(idx) { Projects.emptyPattern() }) }) {
                _state.update { it.copy(overlay = Overlay.Message("Export WAV", listOf("The song only contains empty patterns.", "Add some hits before exporting."))) }
                return
            }
        } else if (Projects.isPatternEmpty(s.activePattern)) {
            _state.update {
                it.copy(overlay = Overlay.Message("Export WAV", listOf("This pattern is empty.", "Add a few hits before exporting.")))
            }
            return
        }
        engine.setPlaying(false)
        uploadSong()
        _state.update { it.copy(playing = false, overlay = null) }
        playhead.value = -1
        bar.value = -1
        val loops = if (songExport) 1 else 4
        val barsLabel = if (songExport) "${project.song.count { it >= 0 }} bars (song)" else "4 bars (pattern ${patternLetter(s.patternIndex)})"
        val hitsCount = if (songExport) {
            project.song.filter { it >= 0 }.distinct().sumOf { idx ->
                val p = project.patterns.getOrElse(idx) { Projects.emptyPattern() }
                Projects.hitCount(p) + p.notes.size
            }
        } else {
            Projects.hitCount(s.activePattern) + s.activePattern.notes.size
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Thread.sleep(90)
                } catch (_: InterruptedException) {
                }
                renderExport(project, loops, barsLabel, hitsCount)
            }
            _state.update { it.copy(overlay = Overlay.Message(result.title, result.lines, result.tone)) }
        }
    }

    private data class ExportResult(val title: String, val lines: List<String>, val tone: MessageTone = MessageTone.INFO)

    private fun renderExport(project: ProjectData, loops: Int, barsLabel: String, hitsCount: Int): ExportResult {
        return try {
            val tail = 1.5f
            val pcm = engine.renderOffline(project.bpm, project.swing, loops, tail)
            if (pcm.isEmpty()) {
                return ExportResult("Export failed", listOf("The engine returned no audio."), MessageTone.ERROR)
            }
            val rate = engine.sampleRate()
            val wav = WavEncoder.encodePcm16Stereo(pcm, rate)
            val base = sanitizeFileName(project.name ?: "Beatbox")
            val written = writeExport("$base.wav", wav) ?: return ExportResult(
                "Export failed",
                listOf("Could not write the WAV file to storage."),
                MessageTone.ERROR,
            )
            var peak = 0f
            for (v in pcm) {
                val a = if (v < 0) -v else v
                if (a > peak) peak = a
            }
            val peakDb = if (peak > 0f) 20.0 * kotlin.math.log10(peak.toDouble()) else -120.0
            val seconds = pcm.size / 2.0 / rate
            ExportResult(
                "Exported WAV",
                listOf(
                    written,
                    String.format(Locale.US, "%.1f s · %d Hz · 16-bit stereo · %s + tail", seconds, rate, barsLabel),
                    String.format(Locale.US, "Peak %.1f dBFS · %d hits/notes", peakDb, hitsCount),
                ),
            )
        } catch (t: Throwable) {
            Log.e("BeatboxEngine", "export failed", t)
            ExportResult("Export failed", listOf("Something went wrong while rendering the WAV."), MessageTone.ERROR)
        }
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.trim().map { c -> if (c.isLetterOrDigit() || c == ' ' || c == '-' || c == '_') c else '_' }.joinToString("").trim().trim('_')
        return cleaned.ifBlank { "Beatbox" }.take(40)
    }

    private fun writeExport(fileName: String, wav: ByteArray): String? {
        var finalName = fileName
        var n = 1
        while (dataStore.exists("exports/$finalName")) {
            finalName = fileName.removeSuffix(".wav") + "-$n.wav"
            n++
        }
        if (!dataStore.writeBytes("exports/$finalName", wav)) return null
        if (storageManager.kind == StorageManager.KIND_INTERNAL) {
            publishShared(finalName, wav)?.let { return it }
        }
        return "${dataStore.kindLabel} › exports/$finalName"
    }

    private fun publishShared(fileName: String, wav: ByteArray): String? {
        val app = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return try {
                val resolver = app.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-wav")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Beatbox")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri: Uri = resolver.insert(MediaStore.Files.getContentUri("external"), values) ?: return null
                try {
                    resolver.openOutputStream(uri)?.use { it.write(wav) } ?: throw IOException("no output stream")
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    "Music/Beatbox/$fileName"
                } catch (_: Exception) {
                    resolver.delete(uri, null, null)
                    null
                }
            } catch (_: Exception) {
                null
            }
        }
        return try {
            val dir = File(app.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: return null, "Beatbox")
            dir.mkdirs()
            var f = File(dir, fileName)
            var n = 1
            while (f.exists()) {
                f = File(dir, fileName.removeSuffix(".wav") + "-$n.wav")
                n++
            }
            f.writeBytes(wav)
            "Music/Beatbox/${f.name}"
        } catch (_: Exception) {
            null
        }
    }

    // ---------------------------------------------------------------------
    // Storage location
    // ---------------------------------------------------------------------

    private fun storageOptions(): List<StorageOption> {
        val opts = ArrayList<StorageOption>()
        val kind = storageManager.kind
        opts.add(StorageOption(StorageKind.INTERNAL, "App storage", "Private space inside the app", kind == StorageManager.KIND_INTERNAL))
        val sd = storageManager.sdStore()
        if (sd != null) {
            opts.add(StorageOption(StorageKind.SD, "SD card (app folder)", sd.locationLabel, kind == StorageManager.KIND_SD))
        }
        val safDetail = if (kind == StorageManager.KIND_SAF) dataStore.locationLabel else "Pick any folder with the system picker"
        opts.add(StorageOption(StorageKind.CHOOSE_FOLDER, "Choose a folder…", safDetail, kind == StorageManager.KIND_SAF))
        return opts
    }

    private fun openStorageOverlay() {
        _state.update { it.copy(overlay = Overlay.Storage(0, storageOptions())) }
    }

    private fun handleStorageButton(overlay: Overlay.Storage, button: PadButton, repeat: Boolean) {
        val n = overlay.options.size
        if (n == 0) return
        when (button) {
            PadButton.UP -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + n - 1) % n)) }
            PadButton.DOWN -> if (!repeat) _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + 1) % n)) }
            PadButton.B -> if (!repeat) _state.update { it.copy(overlay = Overlay.Menu(4)) }
            PadButton.A -> {
                if (repeat) return
                when (overlay.options[overlay.index].kind) {
                    StorageKind.INTERNAL -> switchStorage(StorageManager.KIND_INTERNAL, storageManager.internalStore(), null)
                    StorageKind.SD -> {
                        val sd = storageManager.sdStore()
                        if (sd == null) showMessage("No SD card available") else switchStorage(StorageManager.KIND_SD, sd, null)
                    }
                    StorageKind.CHOOSE_FOLDER -> {
                        _state.update { it.copy(overlay = null) }
                        _events.tryEmit(UiEvent.ChooseFolderRequest)
                    }
                }
            }
            else -> {}
        }
    }

    fun onFolderPickerCancelled() {
        showMessage("Folder not changed")
    }

    fun onFolderChosen(uri: Uri) {
        viewModelScope.launch(Dispatchers.Main) {
            val newStore = runCatching { storageManager.safStore(uri) }.getOrNull()
            if (newStore == null) {
                showMessage("That folder can't be used")
                return@launch
            }
            val writable = withContext(Dispatchers.IO) {
                if (newStore.writeBytes(".beatbox_probe", "ok".toByteArray())) {
                    newStore.delete(".beatbox_probe")
                    true
                } else false
            }
            if (!writable) {
                _state.update {
                    it.copy(
                        overlay = Overlay.Message(
                            "Folder not usable",
                            listOf("Beatbox cannot write to that folder.", "Choose another folder or keep app storage."),
                            MessageTone.ERROR,
                        )
                    )
                }
                return@launch
            }
            switchStorage(StorageManager.KIND_SAF, newStore, uri)
        }
    }

    private fun switchStorage(newKind: String, newStore: DataStore, safUri: Uri?) {
        val same = newKind == storageManager.kind &&
            (newKind != StorageManager.KIND_SAF || safUri?.toString() == storageManager.safUri)
        if (same) {
            _state.update { it.copy(overlay = null) }
            showMessage("Already using this location")
            return
        }
        _state.update { it.copy(overlay = null) }
        autosaveNow()
        showMessage("Moving data…")
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val oldStore = dataStore
                val r = storageManager.copyData(oldStore, newStore)
                if (r.second) {
                    storageManager.saveChoice(newKind, safUri)
                    val newLib = SoundLibrary(getApplication(), newStore)
                    newLib.load()
                    val newProjStore = ProjectStore(newStore)
                    val newPresets = PresetStore(newStore)
                    dataStore = newStore
                    library = newLib
                    store = newProjStore
                    presetStore = newPresets
                    decodedCache.clear()
                    loadSoundsAndApplyLocked(forceReload = false)
                }
                r
            }
            val (copied, ok) = result
            if (ok) {
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            project = sanitizeProject(it.project),
                            presets = presetStore.names(),
                            kitIndex = 0,
                            kitCursor = 0,
                            storageLabel = newStore.kindLabel,
                        ).withLibrarySnapshot()
                    }
                    syncAllToEngine()
                    showMessage("Moved $copied file${if (copied == 1) "" else "s"} → ${newStore.kindLabel}")
                }
            } else {
                showMessage("Could not move all data — keeping the previous location")
            }
        }
    }

    // ---------------------------------------------------------------------
    // Updates (GitHub Releases)
    // ---------------------------------------------------------------------

    private fun maybeAutoCheck() {
        val now = System.currentTimeMillis()
        val last = storageManager.lastUpdateCheckMs
        if (last != 0L && now - last < 12L * 60 * 60 * 1000L) return
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { updater.check() }
            storageManager.markUpdateChecked(now)
            if (outcome is CheckOutcome.Available) applyUpdateOutcome(outcome, manual = false)
        }
    }

    private fun openUpdateOverlay() {
        _state.update { it.copy(overlay = Overlay.Update(UpdateUi.Checking)) }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { updater.check() }
            storageManager.markUpdateChecked(System.currentTimeMillis())
            applyUpdateOutcome(outcome, manual = true)
        }
    }

    private fun applyUpdateOutcome(outcome: CheckOutcome, manual: Boolean) {
        val current = updater.currentVersion
        val ui: UpdateUi = when (outcome) {
            is CheckOutcome.Available -> {
                pendingRelease = outcome.release
                pendingAsset = outcome.asset
                UpdateUi.Available(outcome.release.version, outcome.release.notes, outcome.asset.sizeBytes, current)
            }
            is CheckOutcome.UpToDate -> UpdateUi.UpToDate(current)
            CheckOutcome.NoReleases -> UpdateUi.NoReleases
            is CheckOutcome.Failed -> UpdateUi.Failed(outcome.message)
        }
        _state.update { st ->
            val ov = st.overlay
            st.copy(
                updateBadge = if (ui is UpdateUi.Available) "v${ui.version}" else st.updateBadge,
                overlay = when {
                    manual && ov is Overlay.Update -> Overlay.Update(ui)
                    // Launch check found a newer release: show the update card right away.
                    // It may take the place of the first-run Quick start card; closing the
                    // update brings Quick start back until it has been read once.
                    ui is UpdateUi.Available &&
                        (ov == null || (ov is Overlay.Message && ov.title == QUICK_START_TITLE)) ->
                        Overlay.Update(ui)
                    else -> st.overlay
                },
            )
        }
    }

    /** Closes the update card; if Quick start has not been seen yet, it reappears. */
    private fun closeUpdateOverlay() {
        val next: Overlay? = if (!storageManager.tourSeen) {
            Overlay.Message(QUICK_START_TITLE, QUICK_START_LINES)
        } else null
        _state.update { it.copy(overlay = next) }
    }

    private fun handleUpdateButton(overlay: Overlay.Update, button: PadButton, repeat: Boolean) {
        if (repeat) return
        when (val u = overlay.state) {
            is UpdateUi.Checking, is UpdateUi.Downloading -> {}
            is UpdateUi.Available -> when (button) {
                PadButton.A -> startUpdateDownload(u)
                PadButton.B -> closeUpdateOverlay()
                else -> {}
            }
            is UpdateUi.Ready -> when (button) {
                PadButton.A -> launchInstaller(u.filePath, u.version)
                PadButton.B -> closeUpdateOverlay()
                else -> {}
            }
            else -> if (button == PadButton.A || button == PadButton.B || button == PadButton.START) {
                closeUpdateOverlay()
            }
        }
    }

    private fun startUpdateDownload(u: UpdateUi.Available) {
        val asset = pendingAsset ?: return
        _state.update { it.copy(overlay = Overlay.Update(UpdateUi.Downloading(u.version, 0, asset.sizeBytes))) }
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                updater.download(asset) { done, total ->
                    _state.update { st ->
                        val ov = st.overlay
                        if (ov is Overlay.Update && ov.state is UpdateUi.Downloading) {
                            st.copy(overlay = Overlay.Update(UpdateUi.Downloading(u.version, done, total)))
                        } else st
                    }
                }
            }
            if (file == null) {
                _state.update { it.copy(overlay = Overlay.Update(UpdateUi.Failed("Download failed. Check your connection and try again."))) }
                return@launch
            }
            val problem = withContext(Dispatchers.IO) { updater.verifyUpdate(file) }
            if (problem != null) {
                file.delete()
                _state.update { it.copy(overlay = Overlay.Update(UpdateUi.Failed(problem))) }
            } else {
                _state.update { it.copy(overlay = Overlay.Update(UpdateUi.Ready(u.version, file.absolutePath))) }
            }
        }
    }

    private fun launchInstaller(path: String, version: String) {
        val app = getApplication<Application>()
        val file = File(path)
        if (!file.isFile) {
            _state.update { it.copy(overlay = Overlay.Update(UpdateUi.Failed("The downloaded update is missing. Download it again."))) }
            return
        }
        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.update { it.copy(overlay = Overlay.Update(UpdateUi.Ready(version, path))) }
            showMessage("Allow installs from this source, then press A")
            try {
                val intent = Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${app.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(intent)
            } catch (_: Exception) {
                showMessage("Allow installs for Beatbox in Android settings")
            }
            return
        }
        try {
            val uri = FileProvider.getUriForFile(app, app.packageName + ".updates", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(intent)
            _state.update { it.copy(overlay = null) }
        } catch (_: Exception) {
            _state.update { it.copy(overlay = Overlay.Update(UpdateUi.Failed("Could not open the Android installer."))) }
        }
    }

    // ---------------------------------------------------------------------
    // Misc
    // ---------------------------------------------------------------------

    private fun retryEngine() {
        cancelPendingEdits()
        _state.update { it.copy(engine = EngineUi.Loading) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                engine.stop()
            } catch (_: Exception) {
            }
            withContext(Dispatchers.Main) { ensureEngine() }
        }
    }

    private fun describeOboeError(code: Int): String = when (code) {
        -899 -> "Audio device was disconnected"
        -889 -> "Audio output is unavailable"
        -883 -> "Audio format is not supported by this device"
        -895 -> "Audio stream could not be started"
        -869 -> "Audio stream was closed"
        -898 -> "Audio output rejected the request"
        -885 -> "Audio device timed out"
        -881 -> "Audio service is unavailable"
        -887 -> "Not enough memory for audio"
        else -> "Audio output could not be opened (code $code)"
    }

    private fun uptimeNanos(): Long = SystemClock.uptimeMillis() * 1_000_000L

    private fun showMessage(text: String) {
        toastJob?.cancel()
        _state.update { it.copy(toast = text) }
        toastJob = viewModelScope.launch(Dispatchers.Main) {
            delay(2600)
            _state.update { if (it.toast == text) it.copy(toast = null) else it }
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            engine.stop()
        } catch (_: Exception) {
        }
        engine.destroy()
        abandonFocus()
    }

    companion object {
        private const val TAG = "BeatboxEngine"

        /** Overridable in JVM/Robolectric tests so the UI can run without native audio. */
        @Volatile
        var engineFactory: (Application) -> EngineApi = { AudioEngine() }

        /** Overridable in tests so the launch update card can be exercised offline. */
        @Volatile
        var updaterFactory: (Application) -> Updater = { Updater(it) }
    }
}

sealed interface UiEvent {
    data object ImportRequest : UiEvent
    data object ImportKitRequest : UiEvent
    data object ChooseFolderRequest : UiEvent
    data object ChooseKitsFolderRequest : UiEvent
}
