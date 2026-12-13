package com.satyamai.app

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

internal data class ConversationTurn(val role: String, val text: String)

internal fun requestGeminiReply(apiKey: String, conversation: List<ConversationTurn>): String {
    val contents = JSONArray().apply {
        conversation.takeLast(20).forEach { turn ->
            put(
                JSONObject()
                    .put("role", turn.role)
                    .put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
            )
        }
    }
    val body = JSONObject()
        .put(
            "systemInstruction",
            JSONObject().put(
                "parts",
                JSONArray().put(
                    JSONObject().put(
                        "text",
                        "You are Satyam AI, a friendly, concise voice conversation partner. " +
                            "Speak naturally in the user's language, including Hindi or Hinglish. " +
                            "Whenever asked who created, built, or made you, reply exactly: " +
                            "\"Mujhe Satyam Nishad ne banaya hai.\" Do not add any other words to that answer. " +
                            "You are an AI assistant; never claim to be human or to handle phone calls."
                    )
                )
            )
        )
        .put("contents", contents)

    val connection = URL(GEMINI_ENDPOINT).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 10_000
        connection.readTimeout = 30_000
        connection.doOutput = true
        connection.setRequestProperty("x-goog-api-key", apiKey)
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Cache-Control", "no-store")
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        if (connection.responseCode !in 200..299) {
            throw IOException("Gemini request failed (HTTP ${connection.responseCode})")
        }
        val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
            JSONObject(it.readText())
        }
        val candidates = response.optJSONArray("candidates")
            ?: throw IOException("Gemini returned no response. Check your API key and try again.")
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IOException("Gemini returned no response. Try asking something else.")
        return buildString {
            for (index in 0 until parts.length()) {
                parts.optJSONObject(index)?.optString("text")?.let { append(it) }
            }
        }.trim().takeIf { it.isNotBlank() }
            ?: throw IOException("Gemini returned an empty response.")
    } finally {
        connection.disconnect()
    }
}

private const val GEMINI_ENDPOINT =
    "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
