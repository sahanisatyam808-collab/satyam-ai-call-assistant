package com.satyamai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal data class ArchivedChat(
    val id: String,
    val updatedAt: Long,
    val turns: List<ConversationTurn>
) {
    val title: String
        get() = turns.firstOrNull { it.role == "user" }?.text?.take(64) ?: "New chat"

    val formattedTime: String
        get() = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(updatedAt))
}

internal class ChatArchive(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("assistant_chat_cache", Context.MODE_PRIVATE)

    @Synchronized
    fun readAll(): List<ArchivedChat> {
        val items = JSONArray(preferences.getString(CHATS, "[]"))
        return List(items.length()) { index -> parseChat(items.getJSONObject(index)) }
            .sortedByDescending { it.updatedAt }
    }

    @Synchronized
    fun save(id: String, turns: List<ConversationTurn>): ArchivedChat? {
        if (turns.isEmpty()) return null
        val chat = ArchivedChat(id, System.currentTimeMillis(), turns.takeLast(MAX_TURNS))
        val previous = readAll().filterNot { it.id == id }
        val updated = JSONArray().put(chat.toJson())
        previous.take(MAX_CHATS - 1).forEach { updated.put(it.toJson()) }
        check(preferences.edit().putString(CHATS, updated.toString()).commit()) {
            "Could not save the local chat cache"
        }
        return chat
    }

    @Synchronized
    fun merge(remoteChats: List<ArchivedChat>) {
        val merged = (readAll() + remoteChats)
            .groupBy { it.id }
            .map { (_, versions) -> versions.maxBy { it.updatedAt } }
            .sortedByDescending { it.updatedAt }
            .take(MAX_CHATS)
        val items = JSONArray().apply { merged.forEach { put(it.toJson()) } }
        check(preferences.edit().putString(CHATS, items.toString()).commit()) {
            "Could not update the local chat cache"
        }
    }

    private fun ArchivedChat.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("updatedAt", updatedAt)
        .put("turns", JSONArray().apply {
            turns.forEach { put(JSONObject().put("role", it.role).put("text", it.text)) }
        })

    private fun parseChat(item: JSONObject): ArchivedChat {
        val turnsJson = item.getJSONArray("turns")
        val turns = List(turnsJson.length()) { index ->
            val turn = turnsJson.getJSONObject(index)
            ConversationTurn(turn.getString("role"), turn.getString("text"))
        }
        return ArchivedChat(item.getString("id"), item.getLong("updatedAt"), turns)
    }

    private companion object {
        const val CHATS = "chats"
        const val MAX_CHATS = 100
        const val MAX_TURNS = 40
    }
}

internal class AssistantPreferences(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("assistant_preferences", Context.MODE_PRIVATE)

    var language: String
        get() = preferences.getString(LANGUAGE, DEFAULT_LANGUAGE) ?: DEFAULT_LANGUAGE
        set(value) {
            require(value in LANGUAGES.keys)
            check(preferences.edit().putString(LANGUAGE, value).commit())
        }

    var voiceStyle: String
        get() = preferences.getString(VOICE_STYLE, DEFAULT_VOICE) ?: DEFAULT_VOICE
        set(value) {
            require(value in VOICE_STYLES.keys)
            check(preferences.edit().putString(VOICE_STYLE, value).commit())
        }

    companion object {
        private const val LANGUAGE = "language"
        private const val VOICE_STYLE = "voice_style"
        const val DEFAULT_LANGUAGE = "English (India)"
        const val DEFAULT_VOICE = "Balanced"
        val LANGUAGES = linkedMapOf(
            "English (India)" to "en-IN",
            "Hindi" to "hi-IN",
            "Hinglish" to "hi-IN"
        )
        val VOICE_STYLES = linkedMapOf(
            "Calm" to (0.9f to 1.0f),
            "Balanced" to (1.0f to 1.0f),
            "Expressive" to (1.05f to 1.08f)
        )
    }
}

internal fun isCreatorQuestion(text: String): Boolean {
    val normalized = text.lowercase(Locale.ROOT)
    val creatorWords = listOf(
        "created", "creator", "built", "build", "made", "maker", "developed", "developer",
        "banaya", "बनाया", "निर्माता"
    )
    val assistantWords = listOf(
        "you", "your", "satyam ai", "assistant", "chatbot", "ai", "tum", "aap", "tumhe", "aapko",
        "tumko", "आप", "आपको", "तुम", "तुम्हें"
    )
    return creatorWords.any(normalized::contains) &&
        (assistantWords.any(normalized::contains) || normalized.contains("kisne") || normalized.contains("किसने"))
}

internal class SupabaseChatSync(
    private val secrets: GeminiApiKeyStore,
    private val archive: ChatArchive,
    private val sessionLog: LocalSessionLog
) {
    fun isConfigured(): Boolean =
        !secrets.readSecret(SUPABASE_URL).isNullOrBlank() &&
            !secrets.readSecret(SUPABASE_ANON_KEY).isNullOrBlank()

    fun sync() {
        val projectUrl = secrets.readSecret(SUPABASE_URL)?.trimEnd('/')
            ?: throw IOException("Supabase is not configured.")
        val anonKey = secrets.readSecret(SUPABASE_ANON_KEY)
            ?: throw IOException("Supabase is not configured.")
        require(projectUrl.startsWith("https://", ignoreCase = true)) {
            "Supabase project URL must use HTTPS."
        }
        val userId = ensureSession(projectUrl, anonKey)
        val localChats = archive.readAll()
        if (localChats.isNotEmpty()) {
            val rows = JSONArray().apply {
                localChats.forEach { chat ->
                    put(
                        JSONObject()
                            .put("id", chat.id)
                            .put("owner_id", userId)
                            .put("title", chat.title)
                            .put("updated_at", chat.updatedAt.toIsoTime())
                            .put("turns", JSONArray().apply {
                                chat.turns.forEach { turn ->
                                    put(JSONObject().put("role", turn.role).put("text", turn.text))
                                }
                            })
                    )
                }
            }
            request(
                projectUrl = projectUrl,
                anonKey = anonKey,
                method = "POST",
                path = "/rest/v1/assistant_chats?on_conflict=id",
                token = currentAccessToken(),
                body = rows.toString(),
                prefer = "resolution=merge-duplicates,return=minimal"
            )
        }
        val response = request(
            projectUrl = projectUrl,
            anonKey = anonKey,
            method = "GET",
            path = "/rest/v1/assistant_chats?select=id,updated_at,turns&order=updated_at.desc&limit=100",
            token = currentAccessToken()
        )
        val rows = JSONArray(response)
        val remoteChats = List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val turns = row.getJSONArray("turns")
            ArchivedChat(
                id = row.getString("id"),
                updatedAt = row.getString("updated_at").toEpochMillis(),
                turns = List(turns.length()) { turnIndex ->
                    val turn = turns.getJSONObject(turnIndex)
                    ConversationTurn(turn.getString("role"), turn.getString("text"))
                }
            )
        }
        archive.merge(remoteChats)

        val localSessions = sessionLog.readAll()
        val sessions = JSONArray().apply {
            localSessions.forEach { session ->
                val id = "$userId:${session.startedAt}:${session.audioOnly}"
                put(
                    JSONObject()
                        .put("id", id)
                        .put("owner_id", userId)
                        .put("started_at", session.startedAt.toIsoTime())
                        .put("duration_seconds", session.durationSeconds)
                        .put("exchange_count", session.exchangeCount)
                        .put("audio_only", session.audioOnly)
                )
            }
        }
        if (sessions.length() > 0) {
            request(
                projectUrl = projectUrl,
                anonKey = anonKey,
                method = "POST",
                path = "/rest/v1/assistant_sessions?on_conflict=id",
                token = currentAccessToken(),
                body = sessions.toString(),
                prefer = "resolution=merge-duplicates,return=minimal"
            )
        }
        val remoteSessions = JSONArray(
            request(
                projectUrl = projectUrl,
                anonKey = anonKey,
                method = "GET",
                path = "/rest/v1/assistant_sessions?select=started_at,duration_seconds,exchange_count,audio_only&order=started_at.desc&limit=100",
                token = currentAccessToken()
            )
        )
        sessionLog.merge(
            List(remoteSessions.length()) { index ->
                val row = remoteSessions.getJSONObject(index)
                LocalSession(
                    startedAt = row.getString("started_at").toEpochMillis(),
                    durationSeconds = row.getLong("duration_seconds"),
                    exchangeCount = row.getInt("exchange_count"),
                    audioOnly = row.getBoolean("audio_only"),
                    audioFileName = null
                )
            }
        )
    }

    private fun ensureSession(projectUrl: String, anonKey: String): String {
        val storedToken = secrets.readSecret(ACCESS_TOKEN)
        val storedUserId = secrets.readSecret(USER_ID)
        if (!storedToken.isNullOrBlank() && !storedUserId.isNullOrBlank()) {
            val refreshed = refreshSession(projectUrl, anonKey)
            if (refreshed) return storedUserId
        }
        val response = JSONObject(
            request(
                projectUrl = projectUrl,
                anonKey = anonKey,
                method = "POST",
                path = "/auth/v1/signup",
                body = "{}"
            )
        )
        val user = response.optJSONObject("user") ?: throw IOException("Could not create a private sync session.")
        val accessToken = response.optString("access_token")
        val refreshToken = response.optString("refresh_token")
        val userId = user.optString("id")
        if (accessToken.isBlank() || refreshToken.isBlank() || userId.isBlank()) {
            throw IOException("Supabase did not return a valid sync session.")
        }
        secrets.saveSecret(ACCESS_TOKEN, accessToken)
        secrets.saveSecret(REFRESH_TOKEN, refreshToken)
        secrets.saveSecret(USER_ID, userId)
        return userId
    }

    private fun refreshSession(projectUrl: String, anonKey: String): Boolean {
        val refreshToken = secrets.readSecret(REFRESH_TOKEN) ?: return false
        return try {
            val response = JSONObject(
                request(
                    projectUrl = projectUrl,
                    anonKey = anonKey,
                    method = "POST",
                    path = "/auth/v1/token?grant_type=refresh_token",
                    body = JSONObject().put("refresh_token", refreshToken).toString()
                )
            )
            secrets.saveSecret(ACCESS_TOKEN, response.getString("access_token"))
            secrets.saveSecret(REFRESH_TOKEN, response.getString("refresh_token"))
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun currentAccessToken(): String =
        secrets.readSecret(ACCESS_TOKEN) ?: throw IOException("The private sync session is unavailable.")

    private fun request(
        projectUrl: String,
        anonKey: String,
        method: String,
        path: String,
        token: String? = null,
        body: String? = null,
        prefer: String? = null
    ): String {
        val connection = URL(projectUrl + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("apikey", anonKey)
            connection.setRequestProperty("Cache-Control", "no-store")
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (prefer != null) connection.setRequestProperty("Prefer", prefer)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            if (connection.responseCode !in 200..299) {
                throw IOException("Supabase sync failed (HTTP ${connection.responseCode}).")
            }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun Long.toIsoTime(): String =
        java.time.Instant.ofEpochMilli(this).toString()

    private fun String.toEpochMillis(): Long =
        runCatching { java.time.Instant.parse(this).toEpochMilli() }
            .getOrElse { java.time.OffsetDateTime.parse(this).toInstant().toEpochMilli() }

    private companion object {
        const val SUPABASE_URL = "supabase_url"
        const val SUPABASE_ANON_KEY = "supabase_anon_key"
        const val ACCESS_TOKEN = "supabase_access_token"
        const val REFRESH_TOKEN = "supabase_refresh_token"
        const val USER_ID = "supabase_user_id"
    }
}
