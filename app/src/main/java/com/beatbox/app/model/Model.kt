package com.beatbox.app.model

import org.json.JSONArray
import org.json.JSONObject

const val ROWS = 6
const val STEPS = 16
const val FORMAT_NAME = "beatbox.project"
const val FORMAT_VERSION = 1
const val MIN_BPM = 40f
const val MAX_BPM = 240f
const val MIN_SWING = 50f
const val MAX_SWING = 75f
const val DEFAULT_BPM = 140f
const val DEFAULT_SWING = 50f
const val MAX_NAME_LENGTH = 14

/** One drum hit: velocity 0.1..1.5, pitch in semitones -24..24, nudge in ticks -12..12. */
data class Hit(val velocity: Float = 1.0f, val semis: Int = 0, val nudge: Int = 0)

typealias PatternData = List<List<Hit?>>

data class RowState(val soundId: String, val gain: Float = 1.0f, val mute: Boolean = false)

data class ProjectData(
    val name: String?,
    val bpm: Float,
    val swing: Float,
    val rows: List<RowState>,
    val pattern: PatternData,
)

class ProjectFormatException(message: String) : Exception(message)

object Projects {
    /** Default sound id per row, in kit order. */
    val DEFAULT_SOUND_IDS = listOf("kick", "snare", "clap", "hat", "ohat", "bass")

    fun emptyPattern(): PatternData = List(ROWS) { List(STEPS) { null } }

    fun defaultProject(sounds: List<Pair<String, Float>>? = null): ProjectData {
        val rows = (0 until ROWS).map { r ->
            val id = sounds?.getOrNull(r)?.first ?: DEFAULT_SOUND_IDS[r]
            val gain = sounds?.getOrNull(r)?.second ?: 1f
            RowState(id, gain, false)
        }
        return ProjectData(null, DEFAULT_BPM, DEFAULT_SWING, rows, emptyPattern())
    }

    fun withCell(pattern: PatternData, row: Int, step: Int, hit: Hit?): PatternData {
        val rows = pattern.toMutableList()
        val line = pattern[row].toMutableList()
        line[step] = hit
        rows[row] = line
        return rows
    }

    fun withRowCleared(pattern: PatternData, row: Int): PatternData {
        val rows = pattern.toMutableList()
        rows[row] = List(STEPS) { null }
        return rows
    }

    fun hitCount(pattern: PatternData): Int = pattern.sumOf { line -> line.count { it != null } }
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
            rows.put(JSONObject().put("sound", r.soundId).put("gain", round2(r.gain).toDouble()).put("mute", r.mute))
        }
        root.put("rows", rows)

        val pattern = JSONArray()
        for (row in 0 until ROWS) {
            val line = JSONArray()
            for (step in 0 until STEPS) {
                val h = p.pattern.getOrNull(row)?.getOrNull(step)
                if (h == null) {
                    line.put(JSONObject.NULL)
                } else {
                    line.put(JSONObject().put("v", round2(h.velocity).toDouble()).put("p", h.semis).put("n", h.nudge))
                }
            }
            pattern.put(line)
        }
        root.put("pattern", pattern)
        return root.toString(2)
    }

    fun fromJson(text: String): ProjectData {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw ProjectFormatException("Not a valid project file")
        }
        if (root.optString("format") != FORMAT_NAME) throw ProjectFormatException("Unrecognised project format")
        val version = root.optInt("version", -1)
        if (version != FORMAT_VERSION) throw ProjectFormatException("Unsupported project version ($version)")

        val bpm = root.optDouble("bpm", DEFAULT_BPM.toDouble()).toFloat().let {
            if (it.isFinite()) it.coerceIn(MIN_BPM, MAX_BPM) else DEFAULT_BPM
        }
        val swing = root.optDouble("swing", DEFAULT_SWING.toDouble()).toFloat().let {
            if (it.isFinite()) it.coerceIn(MIN_SWING, MAX_SWING) else DEFAULT_SWING
        }
        val name = if (root.isNull("name")) null else root.optString("name").takeIf { it.isNotBlank() }?.take(MAX_NAME_LENGTH)

        val rowsJson = root.optJSONArray("rows") ?: throw ProjectFormatException("Project is missing its rows")
        val rows = ArrayList<RowState>()
        for (i in 0 until ROWS) {
            val o = rowsJson.optJSONObject(i)
            if (o == null) {
                rows.add(RowState(Projects.DEFAULT_SOUND_IDS[i], 1f, false))
            } else {
                rows.add(
                    RowState(
                        soundId = o.optString("sound", Projects.DEFAULT_SOUND_IDS[i]).ifBlank { Projects.DEFAULT_SOUND_IDS[i] },
                        gain = o.optDouble("gain", 1.0).toFloat().let { if (it.isFinite()) it.coerceIn(0f, 2f) else 1f },
                        mute = o.optBoolean("mute", false),
                    )
                )
            }
        }

        val patternJson = root.optJSONArray("pattern") ?: throw ProjectFormatException("Project is missing its pattern")
        val pattern = ArrayList<List<Hit?>>()
        for (r in 0 until ROWS) {
            val lineJson = patternJson.optJSONArray(r)
            val line = ArrayList<Hit?>()
            for (s in 0 until STEPS) {
                val h = lineJson?.optJSONObject(s)
                if (h == null) {
                    line.add(null)
                } else {
                    val v = h.optDouble("v", 1.0).toFloat().let { if (it.isFinite()) it.coerceIn(0.1f, 1.5f) else 1f }
                    val semis = h.optInt("p", 0).coerceIn(-24, 24)
                    val nudge = h.optInt("n", 0).coerceIn(-12, 12)
                    line.add(Hit(v, semis, nudge))
                }
            }
            pattern.add(line)
        }
        return ProjectData(name, bpm, swing, rows, pattern)
    }

    private fun round2(v: Float): Float = Math.round(v * 100f) / 100f
}
