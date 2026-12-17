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
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.beatbox.app.audio.AudioEngine
import com.beatbox.app.audio.EngineApi
import com.beatbox.app.audio.EngineStatus
import com.beatbox.app.audio.SoundLibrary
import com.beatbox.app.audio.WavDecodeException
import com.beatbox.app.audio.WavEncoder
import com.beatbox.app.input.ButtonEvent
import com.beatbox.app.input.PadButton
import com.beatbox.app.model.DEFAULT_BPM
import com.beatbox.app.model.DEFAULT_SWING
import com.beatbox.app.model.Hit
import com.beatbox.app.model.MAX_BPM
import com.beatbox.app.model.MAX_NAME_LENGTH
import com.beatbox.app.model.MAX_SWING
import com.beatbox.app.model.MIN_BPM
import com.beatbox.app.model.MIN_SWING
import com.beatbox.app.model.PatternData
import com.beatbox.app.model.ProjectCodec
import com.beatbox.app.model.ProjectData
import com.beatbox.app.model.ProjectStore
import com.beatbox.app.model.Projects
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.RowState
import com.beatbox.app.model.STEPS
import com.beatbox.app.storage.DataStore
import com.beatbox.app.storage.FileDataStore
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
import kotlin.math.roundToInt

class BeatboxViewModel(app: Application) : AndroidViewModel(app) {
    private val engine: EngineApi = engineFactory(app)
    private val storageManager = StorageManager(app)
    @Volatile private var dataStore: DataStore = storageManager.internalStore()
    @Volatile private var library = SoundLibrary(app, dataStore)
    @Volatile private var store = ProjectStore(dataStore)
    private val updater = Updater(app)
    private var pendingRelease: ReleaseInfo? = null
    private var pendingAsset: ReleaseAsset? = null

    private val _state = MutableStateFlow(UiState(project = Projects.defaultProject()))
    val state: StateFlow<UiState> = _state.asStateFlow()
    val playhead = MutableStateFlow(-1)
    private val _traceStats = MutableStateFlow(TraceStats())
    val traceStats: StateFlow<TraceStats> = _traceStats.asStateFlow()

    private val nativeIds = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val decodedCache = java.util.concurrent.ConcurrentHashMap<String, com.beatbox.app.audio.DecodedAudio>()
    @Volatile private var loadedRate = 0
    @Volatile private var engineBusy = false
    @Volatile private var enginePending = false
    @Volatile private var activityStarted = false

    private val undoStack = ArrayDeque<PatternData>()
    private val redoStack = ArrayDeque<PatternData>()
    private var clipboard: PatternData? = null
    private var pendingA: PendingA? = null
    private var toastJob: Job? = null
    private val traceWindow = ArrayDeque<Double>()
    private var stoppedByLifecycle = false

    private class PendingA(
        val row: Int,
        val step: Int,
        val snapshot: PatternData,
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
            library.load()
            val restored = store.loadAutosave()
            val initial = restored ?: defaultProjectFromLibrary()
            withContext(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        project = sanitizeProject(initial),
                        library = library.sounds.toList(),
                        kitCursor = 0,
                        storageLabel = dataStore.kindLabel,
                    )
                }
                ensureEngine()
                maybeAutoCheck()
            }
        }
        viewModelScope.launch(Dispatchers.Main) {
            while (isActive) {
                if (engine.isCreated) {
                    val step = engine.currentStep()
                    if (playhead.value != step) playhead.value = step
                }
                delay(if (_state.value.playing) 24L else 120L)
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

    // ---------------------------------------------------------------------
    // Engine lifecycle
    // ---------------------------------------------------------------------

    private fun defaultProjectFromLibrary(): ProjectData =
        Projects.defaultProject(library.sounds.take(ROWS).map { it.id to it.gain }).let { p ->
            // Prefer the canonical kit order for the six rows.
            val rows = (0 until ROWS).map { r ->
                val def = Projects.DEFAULT_SOUND_IDS[r]
                val info = library.find(def) ?: library.sounds.getOrNull(r)
                RowState(info?.id ?: def, info?.gain ?: 1f, false)
            }
            p.copy(rows = rows)
        }

    private fun sanitizeProject(p: ProjectData): ProjectData {
        var missing = 0
        val rows = (0 until ROWS).map { r ->
            val rs = p.rows.getOrNull(r) ?: RowState(Projects.DEFAULT_SOUND_IDS[r], 1f, false)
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
                            // Stopped while we were starting (activity went to background).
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
                    TAG,
                    "engine ready: rate=${status.sampleRate} burst=${status.framesPerBurst} buffer=${status.bufferFrames} " +
                        "sharing=${status.sharingLabel} perf=${status.performanceLabel} sounds=${nativeIds.size} reloaded=$reloaded",
                )
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(engine = EngineUi.Ready(status)) }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "engine start failed", t)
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
            if (forceReload || rateChanged) {
                engine.loadSound(nid, decoded.samples, decoded.sampleRate, info.chokeGroup)
                anyReload = true
            }
        }
        loadedRate = engine.sampleRate()
        rateChanged = false
        val p = _state.value.project
        applyRowsLocked(p)
        applyPatternLocked(p.pattern)
        engine.setTempo(p.bpm)
        engine.setSwing(p.swing)
        return anyReload
    }

    private var rateChanged = false

    private fun applyRowsLocked(p: ProjectData) {
        for (r in 0 until ROWS) {
            val rs = p.rows.getOrNull(r) ?: continue
            val info = library.find(rs.soundId) ?: library.find(Projects.DEFAULT_SOUND_IDS[r]) ?: library.sounds.firstOrNull()
            val nid = info?.let { nativeIds[it.id] } ?: -1
            engine.setRowSound(r, nid, info?.chokeGroup ?: 0)
            engine.setRowGain(r, rs.gain)
            engine.setRowMute(r, rs.mute)
        }
    }

    private fun applyPatternLocked(pattern: PatternData) {
        val velocity = FloatArray(ROWS * STEPS)
        val semis = IntArray(ROWS * STEPS)
        val nudges = IntArray(ROWS * STEPS)
        for (r in 0 until ROWS) {
            val line = pattern.getOrNull(r) ?: continue
            for (s in 0 until STEPS) {
                val h = line.getOrNull(s) ?: continue
                val i = r * STEPS + s
                velocity[i] = h.velocity
                semis[i] = h.semis
                nudges[i] = h.nudge
            }
        }
        engine.commitPattern(velocity, semis, nudges)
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
                            Log.i(TAG, "engine rate changed to ${st.sampleRate}; sounds reloaded")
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
                    _state.update {
                        it.copy(engine = EngineUi.Error(describeOboeError(st.lastResult), st.lastResult))
                    }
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
        cancelPendingA()
        autosaveNow()
        if (_state.value.playing) {
            engine.setPlaying(false)
            _state.update { it.copy(playing = false) }
        }
        stoppedByLifecycle = true
        engine.stop()
        playhead.value = -1
        _state.update { it.copy(aHeld = false, l2Held = false) }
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
        cancelPendingA()
        playhead.value = -1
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

    // ---------------------------------------------------------------------
    // Input handling
    // ---------------------------------------------------------------------

    fun onButton(button: PadButton, pressed: Boolean, repeat: Boolean, timeNanos: Long) {
        if (!pressed) {
            onRelease(button)
            return
        }
        val s = _state.value

        // Modifier tracking works in every state, including overlays.
        if (button == PadButton.L2) {
            if (!s.l2Held) _state.update { it.copy(l2Held = true) }
            return
        }

        val eng = s.engine
        if (eng is EngineUi.Error) {
            if (!repeat && (button == PadButton.A || button == PadButton.START || button == PadButton.B)) retryEngine()
            return
        }
        if (eng is EngineUi.Loading || eng is EngineUi.Reconnecting) {
            if (eng is EngineUi.Reconnecting && !repeat && button == PadButton.A) retryEngine()
            return
        }

        if (s.l2Held && s.overlay == null) {
            when (button) {
                PadButton.B -> {
                    cancelPendingA()
                    undo()
                    return
                }
                PadButton.A -> {
                    cancelPendingA()
                    redo()
                    return
                }
                PadButton.X -> {
                    cancelPendingA()
                    copyPattern()
                    return
                }
                PadButton.Y -> {
                    cancelPendingA()
                    pastePattern()
                    return
                }
                else -> {}
            }
        }

        val overlay = s.overlay
        if (overlay != null) {
            handleOverlayButton(overlay, button, repeat, timeNanos)
            return
        }

        when (s.screen) {
            Screen.BEAT -> handleBeatButton(button, repeat, timeNanos)
            Screen.KIT -> handleKitButton(button, repeat, timeNanos)
        }
    }

    private fun onRelease(button: PadButton) {
        when (button) {
            PadButton.L2 -> _state.update { it.copy(l2Held = false) }
            PadButton.A -> if (pendingA != null) commitPendingA()
            else -> {}
        }
    }

    private fun handleBeatButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        when (button) {
            PadButton.LEFT, PadButton.RIGHT, PadButton.UP, PadButton.DOWN -> {
                val pa = pendingA
                if (pa != null) {
                    editPending(pa, button, s.l2Held, timeNanos)
                    return
                }
                if (s.l2Held && (button == PadButton.LEFT || button == PadButton.RIGHT) && s.cursor.focus == Focus.GRID) {
                    jumpBeat(if (button == PadButton.LEFT) -4 else 4)
                    return
                }
                moveCursor(button, s.l2Held)
            }
            PadButton.A -> {
                if (repeat) return
                onAPress(timeNanos)
            }
            PadButton.B -> {
                if (repeat) return
                if (pendingA != null) {
                    cancelPendingA()
                } else if (s.cursor.focus != Focus.GRID) {
                    _state.update { it.copy(cursor = it.cursor.copy(focus = Focus.GRID)) }
                }
            }
            PadButton.X -> {
                if (repeat) return
                commitPendingA()
                openKitForRow(s.cursor.row)
            }
            PadButton.Y -> {
                if (repeat) return
                commitPendingA()
                _state.update { it.copy(overlay = Overlay.RowMenu(s.cursor.row, 0)) }
            }
            PadButton.START -> {
                if (repeat) return
                commitPendingA()
                togglePlay()
            }
            PadButton.SELECT -> {
                if (repeat) return
                commitPendingA()
                openMenu()
            }
            PadButton.L1, PadButton.R1 -> {
                if (repeat) return
                commitPendingA()
                switchScreen()
            }
            PadButton.L2, PadButton.R2 -> {}
        }
    }

    private fun handleKitButton(button: PadButton, repeat: Boolean, timeNanos: Long) {
        val s = _state.value
        when (button) {
            PadButton.UP -> moveKitCursor(-1, timeNanos, preview = !repeat)
            PadButton.DOWN -> moveKitCursor(1, timeNanos, preview = !repeat)
            PadButton.A -> {
                if (repeat) return
                assignSelectedSound(timeNanos)
            }
            PadButton.B -> {
                if (repeat) return
                _state.update { it.copy(screen = Screen.BEAT) }
            }
            PadButton.X -> {
                if (repeat) return
                _events.tryEmit(UiEvent.ImportRequest)
            }
            PadButton.L1, PadButton.R1 -> {
                if (repeat) return
                _state.update { it.copy(screen = Screen.BEAT) }
            }
            PadButton.START -> {
                if (repeat) return
                togglePlay()
            }
            PadButton.SELECT -> {
                if (repeat) return
                openMenu()
            }
            else -> {}
        }
    }

    // One-shot events for the Activity (file picker).
    private val _events = kotlinx.coroutines.flow.MutableSharedFlow<UiEvent>(extraBufferCapacity = 4)
    val events: kotlinx.coroutines.flow.SharedFlow<UiEvent> = _events

    fun uiEventConsumed() {}

    private fun moveCursor(dir: PadButton, big: Boolean) {
        val s = _state.value
        val c = s.cursor
        val nc: Cursor = when (c.focus) {
            Focus.GRID -> when (dir) {
                PadButton.LEFT -> c.copy(step = (c.step + STEPS - 1) % STEPS)
                PadButton.RIGHT -> c.copy(step = (c.step + 1) % STEPS)
                PadButton.UP -> if (c.row == 0) c.copy(focus = Focus.TEMPO) else c.copy(row = c.row - 1)
                PadButton.DOWN -> if (c.row < ROWS - 1) c.copy(row = c.row + 1) else c
                else -> c
            }
            Focus.TEMPO -> when (dir) {
                PadButton.UP -> c.copy(focus = Focus.SWING)
                PadButton.DOWN -> c.copy(focus = Focus.GRID)
                PadButton.LEFT -> {
                    setBpm(_state.value.project.bpm - if (big) 5f else 1f)
                    return
                }
                PadButton.RIGHT -> {
                    setBpm(_state.value.project.bpm + if (big) 5f else 1f)
                    return
                }
                else -> c
            }
            Focus.SWING -> when (dir) {
                PadButton.DOWN -> c.copy(focus = Focus.TEMPO)
                PadButton.LEFT -> {
                    setSwing(_state.value.project.swing - if (big) 5f else 1f)
                    return
                }
                PadButton.RIGHT -> {
                    setSwing(_state.value.project.swing + if (big) 5f else 1f)
                    return
                }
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
        val step = ((c.step + delta) % STEPS + STEPS) % STEPS
        _state.update { it.copy(cursor = c.copy(step = step)) }
    }

    private fun onAPress(timeNanos: Long) {
        val s = _state.value
        if (s.screen != Screen.BEAT) return
        val c = s.cursor
        if (c.focus != Focus.GRID) return
        if (pendingA != null) return
        val existing = s.project.pattern[c.row][c.step]
        pendingA = PendingA(c.row, c.step, s.project.pattern)
        _state.update {
            it.copy(
                aHeld = true,
                flashCell = if (existing == null) c.row * STEPS + c.step else it.flashCell,
                flashTick = if (existing == null) it.flashTick + 1 else it.flashTick,
            )
        }
        if (existing == null) {
            // Instant audible feedback; the hit itself is committed on release.
            engine.triggerRow(c.row, 0.9f, 0, timeNanos)
        }
    }

    private fun editPending(pa: PendingA, dir: PadButton, big: Boolean, timeNanos: Long) {
        val s = _state.value
        val hit = s.project.pattern[pa.row][pa.step] ?: return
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
        val pat = Projects.withCell(s.project.pattern, pa.row, pa.step, newHit)
        _state.update {
            it.copy(
                project = it.project.copy(pattern = pat),
                flashCell = pa.row * STEPS + pa.step,
                flashTick = it.flashTick + 1,
            )
        }
        applyPatternLocked(pat)
        engine.triggerRow(pa.row, newHit.velocity, newHit.semis, timeNanos)
    }

    private fun commitPendingA() {
        val pa = pendingA ?: return
        pendingA = null
        val s = _state.value
        val cur = s.project.pattern[pa.row][pa.step]
        if (!pa.edited && cur == null) {
            // Empty cell tapped: add the hit.
            val pat = Projects.withCell(s.project.pattern, pa.row, pa.step, Hit())
            pushUndo(pa.snapshot)
            _state.update {
                it.copy(
                    project = it.project.copy(pattern = pat),
                    dirty = true,
                    aHeld = false,
                    flashCell = pa.row * STEPS + pa.step,
                    flashTick = it.flashTick + 1,
                )
            }
            applyPatternLocked(pat)
        } else if (!pa.edited && cur != null) {
            // Filled cell tapped: remove the hit.
            val pat = Projects.withCell(s.project.pattern, pa.row, pa.step, null)
            pushUndo(pa.snapshot)
            _state.update {
                it.copy(project = it.project.copy(pattern = pat), dirty = true, aHeld = false)
            }
            applyPatternLocked(pat)
        } else {
            // Edited while held: commit the edit without toggling.
            pushUndo(pa.snapshot)
            _state.update { it.copy(dirty = true, aHeld = false) }
        }
    }

    private fun cancelPendingA() {
        if (pendingA == null) return
        pendingA = null
        _state.update { it.copy(aHeld = false) }
    }

    private fun togglePlay() {
        val s = _state.value
        if (s.engine !is EngineUi.Ready) return
        val next = !s.playing
        engine.setPlaying(next)
        _state.update { it.copy(playing = next) }
        if (!next) playhead.value = -1
    }

    private fun switchScreen() {
        _state.update {
            val next = if (it.screen == Screen.BEAT) Screen.KIT else Screen.BEAT
            val idx = if (next == Screen.KIT) indexOfSound(it.project.rows[it.cursor.row].soundId) else it.kitCursor
            it.copy(screen = next, kitCursor = if (idx >= 0) idx else it.kitCursor)
        }
    }

    private fun openKitForRow(row: Int) {
        val s = _state.value
        val idx = indexOfSound(s.project.rows[row].soundId)
        _state.update {
            it.copy(
                screen = Screen.KIT,
                cursor = it.cursor.copy(row = row, focus = Focus.GRID),
                kitCursor = if (idx >= 0) idx else 0,
            )
        }
    }

    private fun indexOfSound(id: String): Int = library.sounds.indexOfFirst { it.id == id }

    private fun moveKitCursor(delta: Int, timeNanos: Long, preview: Boolean) {
        val s = _state.value
        val n = library.sounds.size
        if (n == 0) return
        val idx = ((s.kitCursor + delta) % n + n) % n
        _state.update { it.copy(kitCursor = idx) }
        if (preview) previewSound(library.sounds[idx], timeNanos)
    }

    private fun rowLabelFor(s: UiState, row: Int): String {
        val id = s.project.rows.getOrNull(row)?.soundId
        val name = s.library.firstOrNull { it.id == id }?.name ?: UiState.DEFAULT_ROW_LABELS[row]
        return rowLabelOf(name)
    }

    private fun previewSound(info: com.beatbox.app.audio.SoundInfo, timeNanos: Long) {
        val nid = nativeIds[info.id] ?: return
        engine.triggerSound(nid, 0.9f, info.chokeGroup, timeNanos)
    }

    private fun assignSelectedSound(timeNanos: Long) {
        val s = _state.value
        val info = library.sounds.getOrNull(s.kitCursor) ?: return
        val row = s.cursor.row
        val rows = s.project.rows.toMutableList()
        val old = rows[row]
        if (old.soundId != info.id) {
            rows[row] = old.copy(soundId = info.id, mute = false)
            val p = s.project.copy(rows = rows)
            _state.update { it.copy(project = p, dirty = true, screen = Screen.BEAT) }
            applyRowsLocked(p)
        } else {
            _state.update { it.copy(screen = Screen.BEAT) }
        }
        previewSound(info, timeNanos)
        val rowLabel = rowLabelOf(info.name)
        showMessage("${rowLabelFor(s, row)} → $rowLabel")
    }

    // ---------------------------------------------------------------------
    // Undo / redo / copy / paste
    // ---------------------------------------------------------------------

    private fun pushUndo(snapshot: PatternData) {
        undoStack.addLast(snapshot)
        while (undoStack.size > 64) undoStack.removeFirst()
        redoStack.clear()
        _state.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false) }
    }

    private fun undo() {
        val prev = undoStack.removeLastOrNull() ?: run { showMessage("Nothing to undo"); return }
        val s = _state.value
        redoStack.addLast(s.project.pattern)
        _state.update {
            it.copy(
                project = it.project.copy(pattern = prev),
                dirty = true,
                canUndo = undoStack.isNotEmpty(),
                canRedo = true,
            )
        }
        applyPatternLocked(prev)
        showMessage("Undo")
    }

    private fun redo() {
        val next = redoStack.removeLastOrNull() ?: run { showMessage("Nothing to redo"); return }
        val s = _state.value
        undoStack.addLast(s.project.pattern)
        _state.update {
            it.copy(
                project = it.project.copy(pattern = next),
                dirty = true,
                canUndo = true,
                canRedo = redoStack.isNotEmpty(),
            )
        }
        applyPatternLocked(next)
        showMessage("Redo")
    }

    private fun copyPattern() {
        clipboard = _state.value.project.pattern
        showMessage("Pattern copied")
    }

    private fun pastePattern() {
        val clip = clipboard ?: run { showMessage("Nothing copied yet"); return }
        val s = _state.value
        pushUndo(s.project.pattern)
        _state.update { it.copy(project = it.project.copy(pattern = clip), dirty = true) }
        applyPatternLocked(clip)
        showMessage("Pattern pasted")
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
            is Overlay.Projects -> handleProjectsButton(overlay, button, repeat)
            is Overlay.Confirm -> handleConfirmButton(overlay, button)
            is Overlay.NameEditor -> handleNameEditorButton(overlay, button, repeat)
            is Overlay.Message -> if (!repeat && (button == PadButton.A || button == PadButton.B || button == PadButton.START)) {
                _state.update { it.copy(overlay = null) }
            }
            is Overlay.Storage -> handleStorageButton(overlay, button, repeat)
            is Overlay.Update -> handleUpdateButton(overlay, button, repeat)
        }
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
                3 -> startExport()
                4 -> openStorageOverlay()
                5 -> openUpdateOverlay()
                6 -> requestNewProject()
                7 -> showEngineStatus()
                8 -> showHelp()
                else -> _state.update { it.copy(overlay = null) }
            }
            else -> {}
        }
    }

    private fun handleRowMenuButton(overlay: Overlay.RowMenu, button: PadButton) {
        val items = 3
        when (button) {
            PadButton.UP -> _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + items - 1) % items)) }
            PadButton.DOWN -> _state.update { it.copy(overlay = overlay.copy(index = (overlay.index + 1) % items)) }
            PadButton.B -> _state.update { it.copy(overlay = null) }
            PadButton.A -> {
                val s = _state.value
                val row = overlay.row
                when (overlay.index) {
                    0 -> {
                        val rows = s.project.rows.toMutableList()
                        val cur = rows[row]
                        rows[row] = cur.copy(mute = !cur.mute)
                        val p = s.project.copy(rows = rows)
                        _state.update { it.copy(project = p, dirty = true, overlay = null) }
                        engine.setRowMute(row, rows[row].mute)
                        showMessage("${rowLabelFor(s, row)} ${if (rows[row].mute) "muted" else "unmuted"}")
                    }
                    1 -> {
                        val pat = Projects.withRowCleared(s.project.pattern, row)
                        pushUndo(s.project.pattern)
                        _state.update { it.copy(project = it.project.copy(pattern = pat), dirty = true, overlay = null) }
                        applyPatternLocked(pat)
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
                    _state.update { it.copy(overlay = Overlay.Message("Projects", listOf("No saved projects yet.", "Use Save from the project menu to store a beat."))) }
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
                        undoStack.clear(); redoStack.clear(); pendingA = null
                        _state.update {
                            it.copy(
                                project = fresh, dirty = false, overlay = null, cursor = Cursor(), screen = Screen.BEAT,
                                canUndo = false, canRedo = false, playing = false,
                            )
                        }
                        engine.setPlaying(false)
                        applyRowsLocked(fresh)
                        applyPatternLocked(fresh.pattern)
                        engine.setTempo(fresh.bpm)
                        engine.setSwing(fresh.swing)
                        playhead.value = -1
                        showMessage("New beat")
                    }
                    ConfirmAction.SAVE_OVERWRITE -> {
                        val name = overlay.payload ?: return
                        saveProjectAs(name)
                    }
                    ConfirmAction.DELETE_PROJECT -> {
                        val name = overlay.payload ?: return
                        val ok = store.delete(name)
                        if (_state.value.project.name == name) _state.update { it.copy(project = it.project.copy(name = null)) }
                        showMessage(if (ok) "Deleted \"$name\"" else "Could not delete \"$name\"")
                        openProjectsOverlay()
                    }
                }
            }
            else -> {}
        }
    }

    private fun startSave(askName: Boolean) {
        if (askName) {
            val suggested = _state.value.project.name ?: store.nextSuggestedName()
            _state.update { it.copy(overlay = Overlay.NameEditor(suggested, 0, 0)) }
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
                _state.update { it.copy(overlay = Overlay.Menu(1)) }
                return
            }
            PadButton.START -> {
                if (repeat) return
                val name = o.text.trim()
                if (name.isEmpty()) {
                    showMessage("Name can't be empty")
                    _state.update { it.copy(overlay = o) }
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
                undoStack.clear(); redoStack.clear(); pendingA = null
                _state.update {
                    it.copy(
                        project = clean, dirty = false, overlay = null, cursor = Cursor(), screen = Screen.BEAT,
                        canUndo = false, canRedo = false, playing = false,
                    )
                }
                engine.setPlaying(false)
                applyRowsLocked(clean)
                applyPatternLocked(clean.pattern)
                engine.setTempo(clean.bpm)
                engine.setSwing(clean.swing)
                playhead.value = -1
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
            handleConfirmButton(
                Overlay.Confirm("New beat", "", ConfirmAction.NEW_PROJECT, index = 1),
                PadButton.A,
            )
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
        if (tr.samples > 0) {
            lines.add("Input → render (${tr.samples} hits): median ${fmt(tr.medianMs)} ms · p95 ${fmt(tr.p95Ms)} ms · max ${fmt(tr.maxMs)} ms")
            lines.add("Excludes output buffer and hardware latency.")
        } else {
            lines.add("Input → render: no hits measured yet. Press A a few times.")
        }
        lines.add("Sounds loaded: ${nativeIds.size} of ${library.sounds.size}")
        _state.update { it.copy(overlay = Overlay.Message("Engine status", lines)) }
    }

    private fun fmt(v: Double) = String.format(Locale.US, "%.1f", v)

    private fun showHelp() {
        val lines = listOf(
            "D-pad — move cursor; ▲ from top row reaches BPM and swing",
            "A — add or remove a hit · hold A + D-pad — volume (▲▼) and pitch (◀▶)",
            "Start — play / stop loop",
            "X — change the sound on the selected row",
            "Y — row menu (mute, clear)",
            "L1 / R1 — switch Beat and Kit screens",
            "Select — project menu (save, load, export WAV, status)",
            "L2 + B / A — undo / redo · L2 + X / Y — copy / paste pattern",
            "L2 + ◀▶ — jump one beat · L2 while editing — coarse steps",
        )
        _state.update { it.copy(overlay = Overlay.Message("Controls", lines)) }
    }

    // ---------------------------------------------------------------------
    // Import / export
    // ---------------------------------------------------------------------

    fun importWavFile(displayName: String, bytes: ByteArray) {
        viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) {
                    val added = library.importWav(displayName, bytes)
                    val decoded = library.decoded(added) ?: throw WavDecodeException("Could not decode the imported sound")
                    decodedCache[added.id] = decoded
                    val nid = engine.createSound()
                    if (nid >= 0) {
                        nativeIds[added.id] = nid
                        engine.loadSound(nid, decoded.samples, decoded.sampleRate, added.chokeGroup)
                    }
                    added
                }
                val idx = library.sounds.indexOfFirst { it.id == info.id }.coerceAtLeast(0)
                _state.update {
                    it.copy(
                        library = library.sounds.toList(),
                        kitCursor = idx,
                        screen = Screen.KIT,
                        overlay = null,
                    )
                }
                previewSound(info, android.os.SystemClock.uptimeMillis() * 1_000_000L)
                showMessage("Imported \"${info.name}\"")
            } catch (e: WavDecodeException) {
                _state.update {
                    it.copy(
                        overlay = Overlay.Message(
                            "Import failed",
                            listOf("That file can't be used: ${e.message ?: "unknown WAV problem"}.", "Only uncompressed PCM or float WAV files up to 30 seconds work."),
                            MessageTone.ERROR,
                        )
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        overlay = Overlay.Message(
                            "Import failed",
                            listOf("The file could not be read from storage."),
                            MessageTone.ERROR,
                        )
                    )
                }
            }
        }
    }

    private fun startExport() {
        val s = _state.value
        val project = s.project
        if (Projects.hitCount(project.pattern) == 0) {
            _state.update {
                it.copy(overlay = Overlay.Message("Export WAV", listOf("This pattern is empty.", "Add a few hits before exporting.")))
            }
            return
        }
        if (s.engine !is EngineUi.Ready) return
        engine.setPlaying(false)
        _state.update { it.copy(playing = false, overlay = null) }
        playhead.value = -1
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Thread.sleep(90) // let the transport stop fade finish before the offline render
                } catch (_: InterruptedException) {
                }
                renderExport(project)
            }
            _state.update { it.copy(overlay = Overlay.Message(result.title, result.lines, result.tone)) }
        }
    }

    private data class ExportResult(val title: String, val lines: List<String>, val tone: MessageTone = MessageTone.INFO)

    private fun renderExport(project: ProjectData): ExportResult {
        return try {
            val loops = 4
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
                    String.format(Locale.US, "%.1f s · %d Hz · 16-bit stereo · %d bars + tail", seconds, rate, loops),
                    String.format(Locale.US, "Peak %.1f dBFS · %d hits", peakDb, Projects.hitCount(project.pattern)),
                ),
            )
        } catch (t: Throwable) {
            Log.e(TAG, "export failed", t)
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
            // Internal app storage: also publish to the shared Music folder so the
            // WAV is easy to find in Files, music apps and when copying to a PC.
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
                    dataStore = newStore
                    library = newLib
                    store = newProjStore
                }
                r
            }
            val (copied, ok) = result
            if (ok) {
                _state.update {
                    val maxIdx = (library.sounds.size - 1).coerceAtLeast(0)
                    it.copy(
                        library = library.sounds.toList(),
                        kitCursor = it.kitCursor.coerceIn(0, maxIdx),
                        storageLabel = newStore.kindLabel,
                    )
                }
                showMessage("Moved $copied file${if (copied == 1) "" else "s"} → ${newStore.kindLabel}")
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
                    else -> st.overlay
                },
            )
        }
        if (ui is UpdateUi.Available && !manual) {
            showMessage("Update v${ui.version} available — Project menu ▸ Check for updates")
        }
    }

    private fun handleUpdateButton(overlay: Overlay.Update, button: PadButton, repeat: Boolean) {
        if (repeat) return
        when (val u = overlay.state) {
            is UpdateUi.Checking, is UpdateUi.Downloading -> {}
            is UpdateUi.Available -> when (button) {
                PadButton.A -> startUpdateDownload(u)
                PadButton.B -> _state.update { it.copy(overlay = null) }
                else -> {}
            }
            is UpdateUi.Ready -> when (button) {
                PadButton.A -> launchInstaller(u.filePath, u.version)
                PadButton.B -> _state.update { it.copy(overlay = null) }
                else -> {}
            }
            else -> if (button == PadButton.A || button == PadButton.B || button == PadButton.START) {
                _state.update { it.copy(overlay = null) }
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

    /** Called from the Activity when window focus is lost so held keys do not stick. */
    fun onFocusLost() {
        cancelPendingA()
        if (_state.value.l2Held) _state.update { it.copy(l2Held = false) }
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

    private fun retryEngine() {
        cancelPendingA()
        _state.update { it.copy(engine = EngineUi.Loading) }
        // Make sure a closed/failed stream is fully torn down before reopening.
        viewModelScope.launch(Dispatchers.IO) {
            try { engine.stop() } catch (_: Exception) {}
            withContext(Dispatchers.Main) { ensureEngine() }
        }
    }

    // Oboe / AAudio result codes.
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
        try { engine.stop() } catch (_: Exception) {}
        engine.destroy()
        abandonFocus()
    }

    companion object {
        private const val TAG = "BeatboxEngine"

        /** Overridable in JVM/Robolectric tests so the UI can run without native audio. */
        @Volatile
        var engineFactory: (Application) -> EngineApi = { AudioEngine() }
    }
}

sealed interface UiEvent {
    data object ImportRequest : UiEvent
    data object ChooseFolderRequest : UiEvent
}
