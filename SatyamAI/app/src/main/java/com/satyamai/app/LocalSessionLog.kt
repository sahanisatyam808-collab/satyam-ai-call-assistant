package com.satyamai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.util.Date

internal data class LocalSession(
    val startedAt: Long,
    val durationSeconds: Long,
    val exchangeCount: Int,
    val audioOnly: Boolean,
    val audioFileName: String?
) {
    val formattedTime: String
        get() = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(startedAt))
}

internal class LocalSessionLog(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext
        .getSharedPreferences("local_voice_sessions", Context.MODE_PRIVATE)
    private val recordingsDirectory = File(appContext.filesDir, "recordings")

    fun readAll(): List<LocalSession> {
        val items = JSONArray(preferences.getString(SESSIONS, "[]"))
        return List(items.length()) { index ->
            val item = items.getJSONObject(index)
            LocalSession(
                startedAt = item.getLong("startedAt"),
                durationSeconds = item.getLong("durationSeconds"),
                exchangeCount = item.getInt("exchangeCount"),
                audioOnly = item.optBoolean("audioOnly", false),
                audioFileName = item.optString("audioFileName").takeIf(String::isNotBlank)
            )
        }.sortedByDescending { it.startedAt }
    }

    @Synchronized
    fun add(
        startedAt: Long,
        endedAt: Long,
        exchangeCount: Int,
        audioOnly: Boolean = false,
        audioFileName: String? = null
    ) {
        val previous = JSONArray(preferences.getString(SESSIONS, "[]"))
        val entry = JSONObject()
            .put("startedAt", startedAt)
            .put("durationSeconds", ((endedAt - startedAt) / 1000).coerceAtLeast(0))
            .put("exchangeCount", exchangeCount.coerceAtLeast(0))
            .put("audioOnly", audioOnly)
        if (audioFileName != null && isSafeAudioFileName(audioFileName)) {
            entry.put("audioFileName", audioFileName)
        }
        val updated = JSONArray().put(entry)
        val previousItemsToKeep = minOf(previous.length(), MAX_SESSIONS - 1)
        for (index in 0 until previousItemsToKeep) {
            updated.put(previous.getJSONObject(index))
        }
        check(preferences.edit().putString(SESSIONS, updated.toString()).commit()) {
            "Could not save local session log"
        }
        val retainedAudioFiles = buildSet {
            audioFileName?.takeIf(::isSafeAudioFileName)?.let(::add)
            for (index in 0 until previousItemsToKeep) {
                previous.optJSONObject(index)
                    ?.optString("audioFileName")
                    ?.takeIf(::isSafeAudioFileName)
                    ?.let(::add)
            }
        }

        for (index in previousItemsToKeep until previous.length()) {
            previous.optJSONObject(index)
                ?.optString("audioFileName")
                ?.takeIf(::isSafeAudioFileName)
                ?.takeIf { it !in retainedAudioFiles }
                ?.let { File(recordingsDirectory, it).delete() }
        }
    }

    @Synchronized
    fun merge(remoteSessions: List<LocalSession>) {
        val previous = JSONArray(preferences.getString(SESSIONS, "[]"))
        val existing = readAll()
        val merged = (existing + remoteSessions)
            .groupBy { "${it.startedAt}:${it.audioOnly}" }
            .map { (_, versions) -> versions.firstOrNull { it.audioFileName != null } ?: versions.first() }
            .sortedByDescending { it.startedAt }
            .take(MAX_SESSIONS)
        val retainedAudioFiles = merged.mapNotNull { it.audioFileName }.toSet()
        val updated = JSONArray().apply {
            merged.forEach { session ->
                val item = JSONObject()
                    .put("startedAt", session.startedAt)
                    .put("durationSeconds", session.durationSeconds)
                    .put("exchangeCount", session.exchangeCount)
                    .put("audioOnly", session.audioOnly)
                session.audioFileName
                    ?.takeIf(::isSafeAudioFileName)
                    ?.let { item.put("audioFileName", it) }
                put(item)
            }
        }
        check(preferences.edit().putString(SESSIONS, updated.toString()).commit()) {
            "Could not update local session summaries"
        }
        for (index in 0 until previous.length()) {
            previous.optJSONObject(index)
                ?.optString("audioFileName")
                ?.takeIf(::isSafeAudioFileName)
                ?.takeIf { it !in retainedAudioFiles }
                ?.let { File(recordingsDirectory, it).delete() }
        }
    }

    private companion object {
        const val SESSIONS = "sessions"
        const val MAX_SESSIONS = 100
    }
}

internal fun isSafeAudioFileName(fileName: String): Boolean =
    fileName.matches(Regex("""session-[0-9]+-[a-f0-9-]+\.m4a"""))
