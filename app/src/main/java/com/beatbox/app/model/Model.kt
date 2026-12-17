package com.beatbox.app.model

import org.json.JSONArray
import org.json.JSONObject

const val ROWS = 8
const val STEPS = 16
const val PATTERN_SLOTS = 8
const val FORMAT_NAME = "beatbox.project"
const val FORMAT_VERSION = 3
const val V2_FORMAT_VERSION = 2
const val LEGACY_FORMAT_VERSION = 1
const val MIN_BPM = 40f
const val MAX_BPM = 240f
const val MIN_SWING = 50f
const val MAX_SWING = 75f
const val DEFAULT_BPM = 140f
const val DEFAULT_SWING = 50f
const val MAX_NAME_LENGTH = 14
const val MAX_PATTERNS = 16
const val TICKS_PER_STEP = 24
const val LOOP_TICKS = STEPS * TICKS_PER_STEP
const val BASS_ROW = 5
const val MAX_SONG_BARS = 64

/** One drum hit on the step grid: velocity 0.1..1.5, pitch in semitones -24..24, nudge in ticks -12..12. */
data class Hit(val velocity: Float = 1.0f, val semis: Int = 0, val nudge: Int = 0)

/** One note on a track's piano roll. Steps are sixteenth notes (24 ticks). */
data class Note(
    val startStep: Int,
    val lengthSteps: Int = 1,
    val semis: Int = 0,
    val velocity: Float = 1.0f,
    val slide: Boolean = false,
    /** Track (row) this note plays on. Row 6 (index 5) is the gated 808 track. */
    val row: Int = BASS_ROW,
) {
    val startTick: Int get() = startStep * TICKS_PER_STEP
    val lengthTicks: Int get() = lengthSteps * TICKS_PER_STEP
}

/** Per-row sound-editor parameters. */
data class SoundParams(
    val semitone: Int = 0,
    val trimMs: Int = 0,
    val attackMs: Int = 0,
    val releaseMs: Int = 0,
    val cutoffHz: Int = 0,
    val drive: Float = 0f,
    val reverse: Boolean = false,
) {
    companion object {
        const val MIN_SEMITONE = -24
        const val MAX_SEMITONE = 24
        const val MAX_TRIM_MS = 2000
        const val MAX_ATTACK_MS = 500
        const val MAX_RELEASE_MS = 2000
        const val MIN_CUTOFF_HZ = 150
        const val MAX_CUTOFF_HZ = 14000
    }
}

data class RowState(
    val soundId: String,
    val gain: Float = 1.0f, // mixer level 0..1.5
    val pan: Float = 0f, // -1 (left) .. 1 (right)
    val mute: Boolean = false,
    val solo: Boolean = false,
    val params: SoundParams = SoundParams(),
)

data class PatternData(val hits: List<List<Hit?>>, val notes: List<Note>)

data class ProjectData(
    val name: String?,
    val bpm: Float,
    val swing: Float,
    val rows: List<RowState>,
    val patterns: List<PatternData>,
    val song: List<Int>, // pattern index per bar slot, -1 = empty bar
)

class ProjectFormatException(message: String) : Exception(message)

object Projects {
    val DEFAULT_SOUND_IDS = listOf("kick", "snare", "clap", "hat", "ohat", "bass", "rim", "perc")
    val DEFAULT_ROW_LABELS = listOf("KICK", "SNARE", "CLAP", "CLOSED HAT", "OPEN HAT", "808", "RIM", "PERC")
    val DEFAULT_ROW_GAINS = listOf(1.0f, 0.95f, 0.95f, 0.85f, 0.8f, 0.72f, 0.85f, 0.85f)

    fun emptyHits(): List<List<Hit?>> = List(ROWS) { List(STEPS) { null } }

    fun emptyPattern(): PatternData = PatternData(emptyHits(), emptyList())

    fun defaultRows(gains: Map<String, Float>? = null): List<RowState> = (0 until ROWS).map { r ->
        val id = DEFAULT_SOUND_IDS[r]
        RowState(id, gains?.get(id) ?: DEFAULT_ROW_GAINS[r])
    }

    fun defaultProject(gains: Map<String, Float>? = null): ProjectData = ProjectData(
        name = null,
        bpm = DEFAULT_BPM,
        swing = DEFAULT_SWING,
        rows = defaultRows(gains),
        patterns = List(PATTERN_SLOTS) { emptyPattern() },
        song = emptyList(),
    )

    fun withCell(pattern: PatternData, row: Int, step: Int, hit: Hit?): PatternData {
        val rows = pattern.hits.toMutableList()
        val line = pattern.hits[row].toMutableList()
        line[step] = hit
        rows[row] = line
        return pattern.copy(hits = rows)
    }

    fun withRowCleared(pattern: PatternData, row: Int): PatternData {
        val rows = pattern.hits.toMutableList()
        rows[row] = List(STEPS) { null }
        return pattern.copy(hits = rows)
    }

    fun hitCount(pattern: PatternData): Int = pattern.hits.sumOf { line -> line.count { it != null } }

    fun isPatternEmpty(pattern: PatternData): Boolean = hitCount(pattern) == 0 && pattern.notes.isEmpty()

    fun noteAt(pattern: PatternData, step: Int, row: Int = BASS_ROW): Note? =
        pattern.notes.firstOrNull { it.startStep == step && it.row == row }

    /** All notes on one track, sorted by step. */
    fun notesForRow(pattern: PatternData, row: Int): List<Note> =
        pattern.notes.filter { it.row == row }.sortedBy { it.startStep }

    /** Tracks that currently have notes in this pattern. */
    fun noteRows(pattern: PatternData): List<Int> = pattern.notes.map { it.row }.distinct().sorted()

    /**
     * Sorted, non-overlapping notes within one bar for every track. Notes on the
     * same track are monophonic: later notes truncate earlier ones; different
     * tracks are independent.
     */
    fun normalizeNotes(notes: List<Note>): List<Note> {
        val cleaned = notes
            .filter { it.startStep in 0 until STEPS }
            .map {
                it.copy(
                    row = it.row.coerceIn(0, ROWS - 1),
                    lengthSteps = it.lengthSteps.coerceIn(1, STEPS - it.startStep),
                    semis = it.semis.coerceIn(-24, 24),
                    velocity = if (it.velocity.isFinite()) it.velocity.coerceIn(0.1f, 1.5f) else 1f,
                )
            }
        val out = ArrayList<Note>(cleaned.size)
        for (row in 0 until ROWS) {
            val rowNotes = cleaned.filter { it.row == row }.sortedBy { it.startStep }
            // One note per start step per track: keep the first.
            val unique = ArrayList<Note>()
            for (n in rowNotes) {
                if (unique.isEmpty() || unique.last().startStep != n.startStep) unique.add(n)
            }
            // Truncate overlaps so each track's line stays monophonic and well defined.
            for (i in 0 until unique.size - 1) {
                val limit = unique[i + 1].startStep - unique[i].startStep
                if (unique[i].lengthSteps > limit) unique[i] = unique[i].copy(lengthSteps = limit.coerceAtLeast(1))
            }
            out.addAll(unique)
        }
        return out
    }

    /** Adds or replaces the note starting at (startStep, row). */
    fun withNote(pattern: PatternData, note: Note?): PatternData {
        if (note == null) return pattern
        val kept = pattern.notes.filterNot { it.startStep == note.startStep && it.row == note.row }
        return pattern.copy(notes = normalizeNotes(kept + note))
    }

    /** Removes the note that starts on [startStep] of [row] and re-normalises its neighbours. */
    fun withoutNote(pattern: PatternData, startStep: Int, row: Int = BASS_ROW): PatternData {
        val kept = pattern.notes.filterNot { it.startStep == startStep && it.row == row }
        if (kept.size == pattern.notes.size) return pattern
        return pattern.copy(notes = normalizeNotes(kept))
    }

    fun withPattern(project: ProjectData, index: Int, pattern: PatternData): ProjectData {
        if (index !in project.patterns.indices) return project
        val list = project.patterns.toMutableList()
        list[index] = pattern
        return project.copy(patterns = list)
    }

    fun withRow(project: ProjectData, row: Int, state: RowState): ProjectData {
        if (row !in project.rows.indices) return project
        val list = project.rows.toMutableList()
        list[row] = state
        return project.copy(rows = list)
    }

    fun withSong(project: ProjectData, song: List<Int>): ProjectData {
        val trimmed = song.take(MAX_SONG_BARS).map { if (it in 0 until PATTERN_SLOTS) it else -1 }.toMutableList()
        while (trimmed.isNotEmpty() && trimmed.last() == -1) trimmed.removeAt(trimmed.size - 1)
        return project.copy(song = trimmed)
    }

    /** Effective mute for engine playback: explicit mutes plus solo isolation. */
    fun soloMutes(rows: List<RowState>): BooleanArray {
        val anySolo = rows.any { it.solo }
        return BooleanArray(rows.size) { i ->
            val r = rows.getOrNull(i)
            r == null || r.mute || (anySolo && !r.solo)
        }
    }

    fun songHasContent(project: ProjectData): Boolean = project.song.any { it >= 0 }

    fun songSlot(project: ProjectData, slot: Int): Int = project.song.getOrNull(slot) ?: -1
}

object ProjectCodec {
    fun toJson(p: ProjectData): String {
        val root = JSONObject()
        root.put("format", FORMAT_NAME)
        root.put("version", FORMAT_VERSION)
        root.put("name", p.name ?: JSONObject.NULL)
        root.put("bpm", round2(p.bpm).toDouble())
        root.put("swing", round2(p.swing).toDouble())

        val rows = JSONArray()
        for (r in p.rows) {
            rows.put(
                JSONObject()
                    .put("sound", r.soundId)
                    .put("gain", round2(r.gain).toDouble())
                    .put("pan", round2(r.pan).toDouble())
                    .put("mute", r.mute)
                    .put("solo", r.solo)
                    .put("params", paramsToJson(r.params))
            )
        }
        root.put("rows", rows)

        val patterns = JSONArray()
        for (pat in p.patterns) {
            patterns.put(patternToJson(pat))
        }
        root.put("patterns", patterns)

        val song = JSONArray()
        for (s in p.song) song.put(s)
        root.put("song", song)
        return root.toString(2)
    }

    private fun paramsToJson(sp: SoundParams): JSONObject = JSONObject()
        .put("semitone", sp.semitone)
        .put("trimMs", sp.trimMs)
        .put("attackMs", sp.attackMs)
        .put("releaseMs", sp.releaseMs)
        .put("cutoffHz", sp.cutoffHz)
        .put("drive", round2(sp.drive).toDouble())
        .put("reverse", sp.reverse)

    private fun patternToJson(pat: PatternData): JSONObject {
        val o = JSONObject()
        val hits = JSONArray()
        for (row in 0 until ROWS) {
            val line = JSONArray()
            for (step in 0 until STEPS) {
                val h = pat.hits.getOrNull(row)?.getOrNull(step)
                if (h == null) {
                    line.put(JSONObject.NULL)
                } else {
                    line.put(JSONObject().put("v", round2(h.velocity).toDouble()).put("p", h.semis).put("n", h.nudge))
                }
            }
            hits.put(line)
        }
        o.put("hits", hits)
        val notes = JSONArray()
        for (n in pat.notes) {
            notes.put(
                JSONObject()
                    .put("s", n.startStep)
                    .put("l", n.lengthSteps)
                    .put("p", n.semis)
                    .put("v", round2(n.velocity).toDouble())
                    .put("sl", n.slide)
                    .put("r", n.row)
            )
        }
        o.put("notes", notes)
        return o
    }

    fun fromJson(text: String): ProjectData {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw ProjectFormatException("Not a valid project file")
        }
        if (root.optString("format") != FORMAT_NAME) throw ProjectFormatException("Unrecognised project format")
        val version = root.optInt("version", -1)
        return when (version) {
            LEGACY_FORMAT_VERSION -> migrateV1(root)
            V2_FORMAT_VERSION, FORMAT_VERSION -> parseV2(root)
            else -> throw ProjectFormatException("Unsupported project version ($version)")
        }
    }

    private fun parseName(root: JSONObject): String? =
        if (root.isNull("name")) null else root.optString("name").takeIf { it.isNotBlank() }?.take(MAX_NAME_LENGTH)

    private fun parseBpm(root: JSONObject): Float =
        root.optDouble("bpm", DEFAULT_BPM.toDouble()).toFloat().let { if (it.isFinite()) it.coerceIn(MIN_BPM, MAX_BPM) else DEFAULT_BPM }

    private fun parseSwing(root: JSONObject): Float =
        root.optDouble("swing", DEFAULT_SWING.toDouble()).toFloat().let { if (it.isFinite()) it.coerceIn(MIN_SWING, MAX_SWING) else DEFAULT_SWING }

    private fun parseV2(root: JSONObject): ProjectData {
        val rows = parseRows(root.optJSONArray("rows"))
        val patternsJson = root.optJSONArray("patterns") ?: throw ProjectFormatException("Project is missing its patterns")
        val patterns = ArrayList<PatternData>()
        for (i in 0 until PATTERN_SLOTS) {
            val o = patternsJson.optJSONObject(i)
            patterns.add(if (o == null) Projects.emptyPattern() else parsePattern(o))
        }
        val song = ArrayList<Int>()
        val songJson = root.optJSONArray("song")
        if (songJson != null) {
            for (i in 0 until minOf(songJson.length(), MAX_SONG_BARS)) {
                val v = songJson.optInt(i, -1)
                song.add(if (v in 0 until PATTERN_SLOTS) v else -1)
            }
        }
        return ProjectData(parseName(root), parseBpm(root), parseSwing(root), rows, patterns, song)
    }

    private fun parseRows(rowsJson: JSONArray?): List<RowState> {
        val rows = ArrayList<RowState>()
        for (i in 0 until ROWS) {
            val o = rowsJson?.optJSONObject(i)
            if (o == null) {
                rows.add(RowState(Projects.DEFAULT_SOUND_IDS[i], Projects.DEFAULT_ROW_GAINS[i]))
            } else {
                val paramsJson = o.optJSONObject("params")
                rows.add(
                    RowState(
                        soundId = o.optString("sound", Projects.DEFAULT_SOUND_IDS[i]).ifBlank { Projects.DEFAULT_SOUND_IDS[i] },
                        gain = finiteClamp(o.optDouble("gain", 1.0).toFloat(), 0f, 1.5f, 1f),
                        pan = finiteClamp(o.optDouble("pan", 0.0).toFloat(), -1f, 1f, 0f),
                        mute = o.optBoolean("mute", false),
                        solo = o.optBoolean("solo", false),
                        params = parseParams(paramsJson),
                    )
                )
            }
        }
        return rows
    }

    private fun parseParams(o: JSONObject?): SoundParams {
        if (o == null) return SoundParams()
        val rawCutoff = o.optInt("cutoffHz", 0)
        val cutoff = if (rawCutoff <= 0) 0 else rawCutoff.coerceIn(SoundParams.MIN_CUTOFF_HZ, SoundParams.MAX_CUTOFF_HZ)
        return SoundParams(
            semitone = o.optInt("semitone", 0).coerceIn(SoundParams.MIN_SEMITONE, SoundParams.MAX_SEMITONE),
            trimMs = o.optInt("trimMs", 0).coerceIn(0, SoundParams.MAX_TRIM_MS),
            attackMs = o.optInt("attackMs", 0).coerceIn(0, SoundParams.MAX_ATTACK_MS),
            releaseMs = o.optInt("releaseMs", 0).coerceIn(0, SoundParams.MAX_RELEASE_MS),
            cutoffHz = cutoff,
            drive = finiteClamp(o.optDouble("drive", 0.0).toFloat(), 0f, 1f, 0f),
            reverse = o.optBoolean("reverse", false),
        )
    }

    private fun parsePattern(o: JSONObject): PatternData {
        val hitsJson = o.optJSONArray("hits") ?: throw ProjectFormatException("Pattern is missing its hits")
        val hits = ArrayList<List<Hit?>>()
        for (r in 0 until ROWS) {
            val lineJson = hitsJson.optJSONArray(r)
            val line = ArrayList<Hit?>()
            for (s in 0 until STEPS) {
                val h = lineJson?.optJSONObject(s)
                if (h == null) {
                    line.add(null)
                } else {
                    val v = finiteClamp(h.optDouble("v", 1.0).toFloat(), 0.1f, 1.5f, 1f)
                    line.add(Hit(v, h.optInt("p", 0).coerceIn(-24, 24), h.optInt("n", 0).coerceIn(-12, 12)))
                }
            }
            hits.add(line)
        }
        val notes = ArrayList<Note>()
        val notesJson = o.optJSONArray("notes")
        if (notesJson != null) {
            for (i in 0 until notesJson.length()) {
                val n = notesJson.optJSONObject(i) ?: continue
                notes.add(
                    Note(
                        startStep = n.optInt("s", 0).coerceIn(0, STEPS - 1),
                        lengthSteps = n.optInt("l", 1).coerceIn(1, STEPS),
                        semis = n.optInt("p", 0).coerceIn(-24, 24),
                        velocity = finiteClamp(n.optDouble("v", 1.0).toFloat(), 0.1f, 1.5f, 1f),
                        slide = n.optBoolean("sl", false),
                        row = n.optInt("r", BASS_ROW).coerceIn(0, ROWS - 1),
                    )
                )
            }
        }
        return PatternData(hits, Projects.normalizeNotes(notes))
    }

    /** Version 1 had six rows, one pattern and no note roll, mixer pan/solo or sound parameters. */
    private fun migrateV1(root: JSONObject): ProjectData {
        val rows = ArrayList<RowState>()
        val oldRows = root.optJSONArray("rows")
        for (i in 0 until ROWS) {
            if (i < 6) {
                val o = oldRows?.optJSONObject(i)
                rows.add(
                    RowState(
                        soundId = o?.optString("sound", Projects.DEFAULT_SOUND_IDS[i])?.ifBlank { Projects.DEFAULT_SOUND_IDS[i] }
                            ?: Projects.DEFAULT_SOUND_IDS[i],
                        gain = finiteClamp(o?.optDouble("gain", 1.0)?.toFloat() ?: 1f, 0f, 1.5f, 1f),
                        pan = 0f,
                        mute = o?.optBoolean("mute", false) ?: false,
                        solo = false,
                        params = SoundParams(),
                    )
                )
            } else {
                rows.add(RowState(Projects.DEFAULT_SOUND_IDS[i], Projects.DEFAULT_ROW_GAINS[i]))
            }
        }
        val patternJson = root.optJSONArray("pattern") ?: throw ProjectFormatException("Project is missing its pattern")
        val hits = ArrayList<List<Hit?>>()
        for (r in 0 until ROWS) {
            val lineJson = patternJson.optJSONArray(r)
            val line = ArrayList<Hit?>()
            for (s in 0 until STEPS) {
                val h = lineJson?.optJSONObject(s)
                if (h == null) {
                    line.add(null)
                } else {
                    val v = finiteClamp(h.optDouble("v", 1.0).toFloat(), 0.1f, 1.5f, 1f)
                    line.add(Hit(v, h.optInt("p", 0).coerceIn(-24, 24), h.optInt("n", 0).coerceIn(-12, 12)))
                }
            }
            hits.add(line)
        }
        val patterns = ArrayList<PatternData>()
        patterns.add(PatternData(hits, emptyList()))
        while (patterns.size < PATTERN_SLOTS) patterns.add(Projects.emptyPattern())
        return ProjectData(parseName(root), parseBpm(root), parseSwing(root), rows, patterns, emptyList())
    }

    private fun finiteClamp(v: Float, lo: Float, hi: Float, fallback: Float): Float =
        if (v.isFinite()) v.coerceIn(lo, hi) else fallback

    private fun round2(v: Float): Float = Math.round(v * 100f) / 100f
}
