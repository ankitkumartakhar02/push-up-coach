package com.ankit.pushupcoach

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Person(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    var gender: String, // "He" / "She"
    var dailyTarget: Int
)

data class Session(
    val id: String = UUID.randomUUID().toString(),
    val personId: String,
    val personName: String,
    val startedAtMs: Long,
    var totalReps: Int,
    var cleanReps: Int,
    var halfReps: Int,
    val durationSec: Int,
    val formScore: Int,
    var recordingPath: String? = null
) {
    val repsPerMin: Double
        get() = if (durationSec <= 0) 0.0 else totalReps * 60.0 / durationSec
    val cleanPct: Int
        get() = if (totalReps == 0) 0 else (cleanReps * 100 / totalReps)
}

/** Local-only persistence (JSON in app-private storage). No accounts, no cloud. */
class Store(context: Context) {
    private val file = File(context.filesDir, "pushup_coach_data.json")
    val people = mutableListOf<Person>()
    val sessions = mutableListOf<Session>()
    var activePersonId: String? = null
    var hinglishVoice: Boolean = true

    init { load() }

    val activePerson: Person?
        get() = people.firstOrNull { it.id == activePersonId } ?: people.firstOrNull()

    private fun load() {
        if (!file.exists()) {
            people += Person(name = "Ankit", gender = "He", dailyTarget = 50)
            people += Person(name = "Partner", gender = "She", dailyTarget = 30)
            activePersonId = people[0].id
            save()
            return
        }
        try {
            val root = JSONObject(file.readText())
            activePersonId = root.optString("activePersonId").ifBlank { null }
            hinglishVoice = root.optBoolean("hinglishVoice", true)
            val pa = root.optJSONArray("people") ?: JSONArray()
            for (i in 0 until pa.length()) {
                val o = pa.getJSONObject(i)
                people += Person(
                    o.getString("id"), o.getString("name"),
                    o.optString("gender", "He"), o.optInt("dailyTarget", 50)
                )
            }
            val sa = root.optJSONArray("sessions") ?: JSONArray()
            for (i in 0 until sa.length()) {
                val o = sa.getJSONObject(i)
                sessions += Session(
                    id = o.getString("id"),
                    personId = o.getString("personId"),
                    personName = o.optString("personName", ""),
                    startedAtMs = o.getLong("startedAtMs"),
                    totalReps = o.getInt("totalReps"),
                    cleanReps = o.getInt("cleanReps"),
                    halfReps = o.getInt("halfReps"),
                    durationSec = o.getInt("durationSec"),
                    formScore = o.getInt("formScore"),
                    recordingPath = o.optString("recordingPath").ifBlank { null }
                )
            }
            if (people.isEmpty()) {
                people += Person(name = "Ankit", gender = "He", dailyTarget = 50)
                activePersonId = people[0].id
            }
        } catch (e: Exception) {
            // Corrupt store: start clean rather than crash.
            people.clear(); sessions.clear()
            people += Person(name = "Ankit", gender = "He", dailyTarget = 50)
            activePersonId = people[0].id
        }
    }

    fun save() {
        val root = JSONObject()
        root.put("activePersonId", activePersonId ?: "")
        root.put("hinglishVoice", hinglishVoice)
        val pa = JSONArray()
        people.forEach {
            pa.put(JSONObject().apply {
                put("id", it.id); put("name", it.name)
                put("gender", it.gender); put("dailyTarget", it.dailyTarget)
            })
        }
        root.put("people", pa)
        val sa = JSONArray()
        sessions.forEach {
            sa.put(JSONObject().apply {
                put("id", it.id); put("personId", it.personId)
                put("personName", it.personName); put("startedAtMs", it.startedAtMs)
                put("totalReps", it.totalReps); put("cleanReps", it.cleanReps)
                put("halfReps", it.halfReps); put("durationSec", it.durationSec)
                put("formScore", it.formScore)
                put("recordingPath", it.recordingPath ?: "")
            })
        }
        root.put("sessions", sa)
        file.writeText(root.toString())
    }
}
