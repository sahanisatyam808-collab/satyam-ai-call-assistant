package com.satyamai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

// Colors
private val Bg = Color(0xFF171326)
private val CardBg = Color(0xFF2A223D)
private val Lavender = Color(0xFFDAB4F2)
private val SoftPink = Color(0xFFF2C4E0)
private val Muted = Color(0xFFB8A9C9)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SatyamAITheme {
                var backendStatus by remember { mutableStateOf("Checking backend...") }
                var showCallHistory by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    val baseUrl = BuildConfig.BACKEND_BASE_URL.trimEnd('/')
                    backendStatus = if (baseUrl.isBlank()) {
                        "Backend URL not configured"
                    } else {
                        withContext(Dispatchers.IO) {
                            try {
                                val connection = URL("$baseUrl/api/v1/health")
                                    .openConnection() as HttpURLConnection
                                connection.requestMethod = "GET"
                                connection.connectTimeout = 3_000
                                connection.readTimeout = 3_000
                                try {
                                    if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                                        "Backend connected"
                                    } else {
                                        "Backend unavailable"
                                    }
                                } finally {
                                    connection.disconnect()
                                }
                            } catch (_: IOException) {
                                "Backend unavailable"
                            }
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Bg
                ) {
                    if (showCallHistory) {
                        CallHistoryScreen(onBack = { showCallHistory = false })
                    } else {
                        SatyamHomeScreen(
                            backendStatus = backendStatus,
                            onShowCallHistory = { showCallHistory = true }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SatyamAITheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Lavender,
            secondary = SoftPink,
            background = Bg,
            surface = CardBg,
            onPrimary = Bg,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}

@Composable
fun SatyamHomeScreen(
    backendStatus: String = "Backend URL not configured",
    onShowCallHistory: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(Bg)
            .padding(horizontal = 24.dp)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(32.dp))

        // Header
        Text(
            text = "SATYAM AI",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            letterSpacing = 1.sp
        )
        Text(
            text = "Your personal incoming-call AI",
            fontSize = 15.sp,
            color = Lavender,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(modifier = Modifier.height(28.dp))

        // Heart / Avatar
        Box(
            modifier = Modifier
                .size(110.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Lavender.copy(alpha = 0.3f), SoftPink.copy(alpha = 0.15f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = null,
                tint = Lavender,
                modifier = Modifier.size(52.dp)
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Feature Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CardBg),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Soft & Caring Female Voice",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = "Hindi  •  Hinglish",
                    fontSize = 14.sp,
                    color = Lavender,
                    modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    FeatureItem(Icons.Default.Call, "Call\nAssistant")
                    FeatureItem(Icons.Default.Mic, "Voice\nAI")
                    FeatureItem(Icons.Default.Shield, "Privacy\nFirst")
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Status Section
        Text(
            text = "CALL ASSISTANT STATUS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Lavender,
            letterSpacing = 1.sp
        )

        Spacer(modifier = Modifier.height(10.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CardBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = backendStatus,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "Incoming calls only • backend health check",
                    fontSize = 13.sp,
                    color = SoftPink,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        TextButton(
            onClick = onShowCallHistory,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Text("View saved call summaries", color = Lavender)
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Info text
        Text(
            text = "SATYAM AI is planned to handle incoming calls from other people. When you call someone, you speak yourself. Real AI answering still needs a supported telephony provider and a voice backend (speech recognition + AI + voice generation).",
            fontSize = 13.sp,
            color = Muted,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "⚠ SATYAM AI must disclose that it is AI. Recording stays off unless the caller gives consent.",
            fontSize = 12.sp,
            color = Lavender.copy(alpha = 0.85f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Version
        Text(
            text = "v0.2.0  •  Incoming-only starter",
            fontSize = 11.sp,
            color = Muted.copy(alpha = 0.7f),
            modifier = Modifier.padding(bottom = 16.dp)
        )
    }
}

private data class CallSummaryItem(
    val caller: String,
    val startedAt: String,
    val durationSeconds: Int,
    val summary: String
)

@Composable
private fun CallHistoryScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val backendBaseUrl = BuildConfig.BACKEND_BASE_URL.trimEnd('/')
    val coroutineScope = rememberCoroutineScope()
    var accessCode by remember { mutableStateOf("") }
    var calls by remember { mutableStateOf(emptyList<CallSummaryItem>()) }
    var errorMessage by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(Bg)
            .padding(horizontal = 24.dp)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.Start).padding(top = 12.dp)
        ) {
            Text("← Back", color = Lavender)
        }
        Text(
            text = "Call summaries",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Text(
            text = "Enter the owner access code configured on your backend. It is not saved in the app; the short-lived session token stays in memory.",
            fontSize = 13.sp,
            color = Muted,
            textAlign = TextAlign.Center
        )
        OutlinedTextField(
            value = accessCode,
            onValueChange = { accessCode = it },
            label = { Text("Owner access code") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            enabled = !isLoading
        )
        Button(
            onClick = {
                val submittedCode = accessCode.trim()
                accessCode = ""
                errorMessage = ""
                isLoading = true
                coroutineScope.launch {
                    try {
                        calls = withContext(Dispatchers.IO) {
                            fetchCallSummaries(backendBaseUrl, submittedCode)
                        }
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        errorMessage = "Could not load call summaries. Check the backend URL and access code."
                    } finally {
                        isLoading = false
                    }
                }
            },
            enabled = accessCode.isNotBlank() && !isLoading,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) {
            Text(if (isLoading) "Loading..." else "Load summaries")
        }

        if (errorMessage.isNotBlank()) {
            Text(
                text = errorMessage,
                color = SoftPink,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        if (!isLoading && calls.isEmpty() && errorMessage.isBlank()) {
            Text(
                text = "No saved calls yet. Calls without recording consent will not have a summary.",
                color = Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 24.dp)
            )
        }
        calls.forEach { call ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CardBg)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = call.caller,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Text(
                        text = "${call.startedAt} • ${call.durationSeconds}s",
                        fontSize = 12.sp,
                        color = Lavender,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Text(
                        text = call.summary,
                        fontSize = 14.sp,
                        color = Muted,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(28.dp))
    }
}

private fun fetchCallSummaries(baseUrl: String, accessCode: String): List<CallSummaryItem> {
    if (!baseUrl.startsWith("https://", ignoreCase = true)) {
        throw IOException("The backend URL must use HTTPS")
    }
    val session = postJson(
        "$baseUrl/api/v1/auth/session",
        JSONObject().put("accessCode", accessCode).toString()
    )
    val token = session.optString("token")
    if (token.isBlank()) throw IOException("Authentication failed")
    val response = getJson("$baseUrl/api/v1/calls?limit=30", token)
    val calls = response.optJSONArray("calls") ?: throw IOException("Invalid call history response")
    return List(calls.length()) { index ->
        val call = calls.getJSONObject(index)
        CallSummaryItem(
            caller = call.optString("caller").takeUnless { it.isBlank() || it == "null" } ?: "Unknown caller",
            startedAt = call.optString("startedAt").take(16).replace('T', ' '),
            durationSeconds = call.optInt("durationSeconds"),
            summary = if (call.isNull("summary")) "No summary saved." else call.getString("summary")
        )
    }
}

private fun postJson(url: String, body: String): JSONObject = requestJson(
    url = url,
    method = "POST",
    body = body
)

private fun getJson(url: String, token: String): JSONObject = requestJson(
    url = url,
    method = "GET",
    token = token
)

private fun requestJson(
    url: String,
    method: String,
    token: String? = null,
    body: String? = null
): JSONObject {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = method
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-store")
        if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        if (connection.responseCode !in 200..299) throw IOException("Backend request failed")
        return connection.inputStream.bufferedReader(Charsets.UTF_8).use {
            JSONObject(it.readText())
        }
    } finally {
        connection.disconnect()
    }
}

@Composable
fun FeatureItem(icon: ImageVector, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Lavender.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Lavender,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = label,
            fontSize = 12.sp,
            color = Muted,
            textAlign = TextAlign.Center,
            lineHeight = 15.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF171326)
@Composable
fun PreviewHome() {
    SatyamAITheme {
        SatyamHomeScreen()
    }
}
