package com.satyamai.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private val ScreenBg = Color(0xFF171326)
private val ScreenCard = Color(0xFF2A223D)
private val ScreenAccent = Color(0xFFDAB4F2)
private val ScreenMuted = Color(0xFFB8A9C9)

private enum class AppPage { CHATS, YOU, VOICE, HISTORY, CALL_HISTORY, INSTRUCTIONS, CHAT_DETAIL }

@Composable
internal fun StandaloneApp() {
    val context = LocalContext.current
    val keyStore = remember { GeminiApiKeyStore(context) }
    val sessionLog = remember { LocalSessionLog(context) }
    val chatArchive = remember { ChatArchive(context) }
    val preferences = remember { AssistantPreferences(context) }
    val syncer = remember { SupabaseChatSync(keyStore, chatArchive, sessionLog) }
    var page by remember { mutableStateOf(AppPage.CHATS) }
    var selectedChat by remember { mutableStateOf<ArchivedChat?>(null) }

    Column(Modifier.fillMaxSize().background(ScreenBg)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (page) {
                AppPage.CHATS -> ChatsScreen(
                    archive = chatArchive,
                    sessionLog = sessionLog,
                    syncer = syncer,
                    onStart = { page = AppPage.VOICE },
                    onHistory = { page = AppPage.HISTORY },
                    onCallHistory = { page = AppPage.CALL_HISTORY },
                    onOpenChat = {
                        selectedChat = it
                        page = AppPage.CHAT_DETAIL
                    }
                )
                AppPage.YOU -> SettingsScreen(
                    store = keyStore,
                    syncer = syncer,
                    preferences = preferences,
                    onInstructions = { page = AppPage.INSTRUCTIONS }
                )
                AppPage.VOICE -> VoiceConversationScreen(
                    store = keyStore,
                    sessionLog = sessionLog,
                    archive = chatArchive,
                    syncer = syncer,
                    preferences = preferences,
                    onBack = { page = AppPage.CHATS },
                    onSettings = { page = AppPage.YOU }
                )
                AppPage.HISTORY -> LocalHistoryScreen(
                    sessionLog = sessionLog,
                    onBack = { page = AppPage.CHATS }
                )
                AppPage.CALL_HISTORY -> {
                    var configError: String? = null
                    val backendUrl = try {
                        keyStore.readSecret("call_backend_url").orEmpty()
                    } catch (_: Exception) {
                        configError = "Could not read the encrypted backend URL. Check settings on this device."
                        ""
                    }
                    CallHistoryScreen(
                        backendBaseUrl = backendUrl,
                        onBack = { page = AppPage.CHATS },
                        configurationError = configError
                            ?: if (backendUrl.isBlank()) "Add a valid HTTPS backend URL under You before loading call summaries." else null
                    )
                }
                AppPage.INSTRUCTIONS -> InstructionsScreen(onBack = { page = AppPage.YOU })
                AppPage.CHAT_DETAIL -> ChatDetailScreen(
                    chat = selectedChat,
                    onBack = { page = AppPage.CHATS }
                )
            }
        }
        if (page == AppPage.CHATS || page == AppPage.YOU) {
            NavigationBar(containerColor = ScreenCard) {
                NavigationBarItem(
                    selected = page == AppPage.CHATS,
                    onClick = { page = AppPage.CHATS },
                    icon = { Icon(Icons.Filled.Chat, contentDescription = "Chats") },
                    label = { Text("Chats") }
                )
                NavigationBarItem(
                    selected = page == AppPage.YOU,
                    onClick = { page = AppPage.YOU },
                    icon = { Icon(Icons.Filled.Person, contentDescription = "You") },
                    label = { Text("You") }
                )
            }
        }
    }
}

@Composable
private fun ChatsScreen(
    archive: ChatArchive,
    sessionLog: LocalSessionLog,
    syncer: SupabaseChatSync,
    onStart: () -> Unit,
    onHistory: () -> Unit,
    onCallHistory: () -> Unit,
    onOpenChat: (ArchivedChat) -> Unit
) {
    var chats by remember { mutableStateOf(emptyList<ArchivedChat>()) }
    var recentSessions by remember { mutableStateOf(emptyList<LocalSession>()) }
    var syncStatus by remember { mutableStateOf("Chats are cached privately on this device.") }
    LaunchedEffect(archive, sessionLog, syncer) {
        try {
            chats = archive.readAll()
            recentSessions = sessionLog.readAll().take(3)
            if (syncer.isConfigured()) {
                syncStatus = "Syncing chats securely…"
                try {
                    withContext(Dispatchers.IO) { syncer.sync() }
                    chats = archive.readAll()
                    syncStatus = "Chats are synced. Recordings remain on this device."
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    syncStatus = "Cloud sync unavailable; showing the local chat cache."
                }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            syncStatus = "Could not read the local chat cache."
        }
    }
    ScreenColumn {
        Text("Chats", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Your private conversations and call summaries", color = ScreenMuted, modifier = Modifier.padding(top = 4.dp))
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
            Text("Start a conversation")
        }
        Text(syncStatus, color = ScreenAccent, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
        Text("Recent chats", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 18.dp))
        if (chats.isEmpty()) {
            Text("Your conversations will appear here.", color = ScreenMuted, modifier = Modifier.padding(top = 8.dp))
        }
        chats.forEach { chat ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clickable { onOpenChat(chat) },
                colors = CardDefaults.cardColors(containerColor = ScreenCard),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(chat.title, fontWeight = FontWeight.SemiBold)
                    Text(chat.formattedTime, color = ScreenMuted, style = MaterialTheme.typography.bodySmall)
                    chat.turns.lastOrNull()?.let { turn ->
                        Text(
                            "${if (turn.role == "user") "You" else "Satyam AI"}: ${turn.text.take(120)}",
                            color = ScreenMuted,
                            maxLines = 2,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }
        Text("Call summaries", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp))
        if (recentSessions.isEmpty()) {
            Text("No saved session summaries yet.", color = ScreenMuted, modifier = Modifier.padding(top = 8.dp))
        }
        recentSessions.forEach { session ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = ScreenCard)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(session.formattedTime, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (session.audioOnly) "Private audio-only recording · ${session.durationSeconds}s"
                        else "Voice session · ${session.exchangeCount} exchanges · ${session.durationSeconds}s",
                        color = ScreenMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        TextButton(onClick = onCallHistory, modifier = Modifier.fillMaxWidth()) {
            Text("View incoming call summaries")
        }
        TextButton(onClick = onHistory, modifier = Modifier.fillMaxWidth()) { Text("View all session summaries") }
        Text(
            "Voice conversations do not save audio. Audio-only recordings stay in filesDir/recordings and are never uploaded or shared.",
            color = ScreenMuted,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun SettingsScreen(
    store: GeminiApiKeyStore,
    syncer: SupabaseChatSync,
    preferences: AssistantPreferences,
    onInstructions: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var keyInput by remember { mutableStateOf("") }
    var supabaseUrl by remember { mutableStateOf("") }
    var supabaseKey by remember { mutableStateOf("") }
    var backendUrl by remember { mutableStateOf("") }
    var hasKey by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var language by remember { mutableStateOf(preferences.language) }
    var voiceStyle by remember { mutableStateOf(preferences.voiceStyle) }
    LaunchedEffect(store) {
        try {
            hasKey = store.hasKey()
            supabaseUrl = store.readSecret("supabase_url").orEmpty()
            supabaseKey = store.readSecret("supabase_anon_key").orEmpty()
            backendUrl = store.readSecret("call_backend_url").orEmpty()
        } catch (_: Exception) {
            message = "Could not access encrypted settings on this device."
        }
    }
    ScreenColumn {
        Text("You", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Personal settings and privacy", color = ScreenMuted, modifier = Modifier.padding(top = 4.dp))
        Text("Voice & language", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 18.dp))
        Text("Language: $language", color = ScreenAccent, modifier = Modifier.padding(top = 8.dp))
        OutlinedButton(
            onClick = {
                val options = AssistantPreferences.LANGUAGES.keys.toList()
                language = options[(options.indexOf(language) + 1) % options.size]
                preferences.language = language
            },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
        ) { Text("Change language") }
        Text("Voice style: $voiceStyle", color = ScreenAccent, modifier = Modifier.padding(top = 8.dp))
        OutlinedButton(
            onClick = {
                val options = AssistantPreferences.VOICE_STYLES.keys.toList()
                voiceStyle = options[(options.indexOf(voiceStyle) + 1) % options.size]
                preferences.voiceStyle = voiceStyle
            },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
        ) { Text("Change voice style") }
        Text("Gemini", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp))
        Text(
            "Use your own Gemini API key. It is encrypted at rest using an AES key held by Android Keystore, and is never displayed or logged.",
            color = ScreenMuted,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            if (hasKey) "A Gemini API key is currently stored on this device."
            else "No Gemini API key is stored.",
            color = ScreenAccent,
            modifier = Modifier.padding(top = 20.dp)
        )
        OutlinedTextField(
            value = keyInput,
            onValueChange = { keyInput = it },
            label = { Text(if (hasKey) "New Gemini API key" else "Gemini API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        )
        Button(
            onClick = {
                val submittedKey = keyInput.trim()
                keyInput = ""
                message = try {
                    store.saveKey(submittedKey)
                    hasKey = true
                    "API key saved securely."
                } catch (_: Exception) {
                    "Could not save this key. Check that it is not blank and try again."
                }
            },
            enabled = keyInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        ) { Text(if (hasKey) "Update API key" else "Save API key") }
        if (hasKey) {
            OutlinedButton(
                onClick = {
                    message = try {
                        store.deleteKey()
                        hasKey = false
                        keyInput = ""
                        "API key deleted from this device."
                    } catch (_: Exception) {
                        "Could not delete the saved API key."
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) { Text("Delete API key") }
        }
        if (message.isNotBlank()) {
            Text(message, color = ScreenAccent, modifier = Modifier.padding(top = 10.dp))
        }
        Text("Incoming call summaries", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp))
        Text(
            "Optional deployed backend for incoming-call summaries. The owner access code is entered only when viewing summaries and is not saved.",
            color = ScreenMuted,
            modifier = Modifier.padding(top = 6.dp)
        )
        OutlinedTextField(
            value = backendUrl,
            onValueChange = { backendUrl = it },
            label = { Text("Backend base URL (HTTPS)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        )
        Button(
            onClick = {
                try {
                    require(backendUrl.trim().startsWith("https://", ignoreCase = true))
                    store.saveSecret("call_backend_url", backendUrl.trim().trimEnd('/'))
                    message = "Call-summary backend URL saved securely."
                } catch (_: Exception) {
                    message = "Enter a valid HTTPS backend URL."
                }
            },
            enabled = backendUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) { Text("Save backend URL") }
        Text("Supabase sync", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp))
        Text(
            "Chats sync over HTTPS and stay cached locally. Project credentials and session tokens are encrypted with Android Keystore. Private audio recordings are never synced.",
            color = ScreenMuted,
            modifier = Modifier.padding(top = 6.dp)
        )
        OutlinedTextField(
            value = supabaseUrl,
            onValueChange = { supabaseUrl = it },
            label = { Text("Supabase project URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        )
        OutlinedTextField(
            value = supabaseKey,
            onValueChange = { supabaseKey = it },
            label = { Text("Supabase anon/publishable key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
        Button(
            onClick = {
                try {
                    require(supabaseUrl.trim().startsWith("https://", ignoreCase = true))
                    require(supabaseKey.isNotBlank())
                    store.saveSecret("supabase_url", supabaseUrl.trim())
                    store.saveSecret("supabase_anon_key", supabaseKey.trim())
                    message = "Supabase settings saved securely."
                } catch (_: Exception) {
                    message = "Enter a valid HTTPS Supabase URL and anon/publishable key."
                }
            },
            enabled = supabaseUrl.isNotBlank() && supabaseKey.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        ) { Text("Save sync settings") }
        OutlinedButton(
            onClick = {
                scope.launch {
                    message = "Syncing chats…"
                    try {
                        withContext(Dispatchers.IO) { syncer.sync() }
                        message = "Chats synced successfully."
                    } catch (error: Exception) {
                        if (error is kotlinx.coroutines.CancellationException) throw error
                        message = "Cloud sync failed; local chats remain available."
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) { Text("Sync chats now") }
        OutlinedButton(
            onClick = {
                message = try {
                    listOf("supabase_url", "supabase_anon_key", "supabase_access_token", "supabase_refresh_token", "supabase_user_id")
                        .forEach(store::deleteSecret)
                    supabaseUrl = ""
                    supabaseKey = ""
                    "Sync disconnected on this device. Existing Supabase data was not deleted."
                } catch (_: Exception) {
                    "Could not remove the encrypted Supabase settings."
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) { Text("Disconnect Supabase") }
        TextButton(onClick = onInstructions, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("Instructions & privacy")
        }
    }
}

@Composable
private fun InstructionsScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    ScreenColumn {
        TextButton(onClick = onBack) { Text("← Back") }
        Text("Instructions", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Getting started", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Text(
            "1. Add your Gemini API key in You.\n2. Choose a language and voice style.\n3. Start a conversation from Chats. Speak naturally; the assistant listens again after each reply.\n4. Optionally add an HTTPS backend URL under You to view incoming-call summaries; the owner access code is not saved.\n5. For cloud sync, run the supplied Supabase schema, enable anonymous sign-ins in Supabase Auth, then enter the project URL and anon/publishable key. Chats remain cached on this device when offline.",
            color = ScreenMuted,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text("Privacy", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Text(
            "Gemini and Supabase credentials are encrypted with Android Keystore. Conversation transcripts may sync to your configured Supabase project. Audio-only recordings are stored under the app-private filesDir/recordings directory and never uploaded. Voice conversations use Android speech recognition and do not retain microphone audio.",
            color = ScreenMuted,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text("Who made Satyam AI?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Text(
            "Mujhe Satyam Nishad ne banaya hai.",
            color = ScreenAccent,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun ChatDetailScreen(chat: ArchivedChat?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    ScreenColumn {
        TextButton(onClick = onBack) { Text("← Back to Chats") }
        Text(chat?.title ?: "Chat", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        chat?.turns.orEmpty().forEach { turn ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                colors = CardDefaults.cardColors(containerColor = ScreenCard)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(if (turn.role == "user") "You" else "Satyam AI", color = ScreenAccent, fontWeight = FontWeight.SemiBold)
                    Text(turn.text, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun VoiceConversationScreen(
    store: GeminiApiKeyStore,
    sessionLog: LocalSessionLog,
    archive: ChatArchive,
    syncer: SupabaseChatSync,
    preferences: AssistantPreferences,
    onBack: () -> Unit,
    onSettings: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioRecording = remember(context) { LocalAudioRecording(context) }
    val scope = rememberCoroutineScope()
    val turns = remember { mutableStateListOf<ConversationTurn>() }
    var active by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready to start.") }
    var apiKey by remember { mutableStateOf<String?>(null) }
    var chatId by remember { mutableStateOf("") }
    var startedAt by remember { mutableStateOf(0L) }
    var exchangeCount by remember { mutableStateOf(0) }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var audioRecordingStartedAt by remember { mutableStateOf(0L) }
    var requestedAudioRecording by remember { mutableStateOf(false) }
    var replyJob by remember { mutableStateOf<Job?>(null) }
    val voiceControllerRef = remember { AtomicReference<VoiceConversationController?>(null) }
    val logGuard = remember { AtomicBoolean(false) }
    val currentActive = rememberUpdatedState(active)
    val currentStartedAt = rememberUpdatedState(startedAt)
    val currentExchangeCount = rememberUpdatedState(exchangeCount)
    val currentSessionLogGuard = rememberUpdatedState(logGuard)
    fun syncSavedData() {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (syncer.isConfigured()) syncer.sync()
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                status = "Cloud sync unavailable; saved data remains on this device."
            }
        }
    }
    fun cacheCurrentChat(syncCloud: Boolean = true) {
        archive.save(chatId, turns.toList()) ?: return
        if (!syncCloud) return
        syncSavedData()
    }
    val currentOnRecognized = rememberUpdatedState<(String) -> Unit>({ utterance ->
        if (!currentActive.value) return@rememberUpdatedState
        turns.add(ConversationTurn("user", utterance))
        cacheCurrentChat(syncCloud = false)
        if (isCreatorQuestion(utterance)) {
            val answer = "Mujhe Satyam Nishad ne banaya hai."
            turns.add(ConversationTurn("model", answer))
            exchangeCount += 1
            cacheCurrentChat()
            status = "Speaking. You can interrupt at any time."
            voiceControllerRef.get()?.speak(answer)
            return@rememberUpdatedState
        }
        val key = apiKey
        if (key == null) {
            status = "No API key is available. Add one in Settings."
            return@rememberUpdatedState
        }
        status = "Asking Gemini…"
        val requestTurns = turns.toList()
        replyJob?.cancel()
        replyJob = scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) { requestGeminiReply(key, requestTurns) }
                if (!active) return@launch
                turns.add(ConversationTurn("model", answer))
                exchangeCount += 1
                cacheCurrentChat()
                status = "Speaking. You can interrupt at any time."
                voiceControllerRef.get()?.speak(answer)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (!active) return@launch
                val message = when (error) {
                    is IOException -> error.message ?: "Network request failed."
                    else -> "Could not contact Gemini. Check your connection and API key."
                }
                status = message
                voiceControllerRef.get()?.speak("Sorry, I couldn't reach Gemini. Please try again.")
            }
        }
    })
    val currentOnStatus = rememberUpdatedState<(String) -> Unit>({ status = it })
    val currentOnSpeechFinished = rememberUpdatedState<() -> Unit>({
        if (active) status = "Listening…"
    })
    val languageTag = AssistantPreferences.LANGUAGES[preferences.language] ?: "en-IN"
    val voiceStyle = preferences.voiceStyle
    val voiceController = remember(activity, languageTag, voiceStyle) {
        activity?.let {
            VoiceConversationController(
                activity = it,
                languageTag = languageTag,
                voiceStyle = voiceStyle,
                onRecognized = { currentOnRecognized.value(it) },
                onStatus = { currentOnStatus.value(it) },
                onSpeechFinished = { currentOnSpeechFinished.value() }
            ).also(voiceControllerRef::set)
        }
    }
    DisposableEffect(voiceController) {
        onDispose {
            replyJob?.cancel()
            if (currentActive.value && currentStartedAt.value > 0 &&
                currentSessionLogGuard.value.compareAndSet(false, true)
            ) {
                runCatching {
                    sessionLog.add(
                        currentStartedAt.value,
                        System.currentTimeMillis(),
                        currentExchangeCount.value
                    )
                }
            }
            voiceController?.release()
            voiceControllerRef.set(null)
        }
    }

    fun activateSession() {
        if (activity == null) {
            status = "Voice recognition requires an Android activity."
            return
        }
        val savedKey = try {
            store.readKey()
        } catch (_: Exception) {
            status = "Could not read the encrypted API key. Update it in Settings."
            return
        }
        if (savedKey.isNullOrBlank()) {
            status = "Add your Gemini API key in Settings before starting."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            status = "Speech recognition is unavailable. Install or enable a speech recognition service."
            return
        }
        apiKey = savedKey
        turns.clear()
        chatId = UUID.randomUUID().toString()
        exchangeCount = 0
        logGuard.set(false)
        startedAt = System.currentTimeMillis()
        active = true
        status = "Listening…"
        voiceController?.startListening()
    }

    fun startAudioRecording() {
        if (active) {
            status = "Stop the voice conversation before starting an audio-only recording."
            return
        }
        try {
            audioRecording.start { message -> status = message }
            audioRecordingStartedAt = System.currentTimeMillis()
            isRecordingAudio = true
            status = "Recording audio privately on this device. Speech recognition is paused."
        } catch (error: Exception) {
            audioRecording.discard()
            status = "Could not start audio recording: ${error.message ?: "recorder unavailable"}"
        }
    }

    fun stopAudioRecording() {
        if (!isRecordingAudio) return
        val endedAt = System.currentTimeMillis()
        val audioFileName = try {
            audioRecording.finish()
        } catch (error: Exception) {
            null
        }
        val saved = runCatching {
            sessionLog.add(
                audioRecordingStartedAt,
                endedAt,
                exchangeCount = 0,
                audioOnly = true,
                audioFileName = audioFileName
            )
        }.isSuccess
        if (!saved && audioFileName != null) {
            runCatching { audioRecording.deleteSaved(audioFileName) }
        }
        isRecordingAudio = false
        audioRecordingStartedAt = 0L
        status = when {
            !saved -> "Recording stopped, but its session log could not be saved."
            audioFileName == null -> "Audio could not be finalized; session metadata was saved."
            else -> "Private audio recording finalized and session saved."
        }
        if (saved) syncSavedData()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (requestedAudioRecording) {
            requestedAudioRecording = false
            if (granted) startAudioRecording()
            else status = "Microphone permission was denied. Allow it in Android Settings to record audio."
        } else if (granted) activateSession()
        else status = "Microphone permission was denied. Allow it in Android Settings to use voice."
    }

    fun stopCurrentSession() {
        if (!active) return
        endVoiceSession(
            stop = { voiceController?.stop() },
            startedAt = startedAt,
            exchangeCount = exchangeCount,
            logGuard = logGuard,
            sessionLog = sessionLog,
            onEnded = { saved ->
                active = false
                apiKey = null
                replyJob?.cancel()
                status = if (saved) "Session saved on this device."
                else "Could not save the session log on this device."
                if (saved) syncSavedData()
            }
        )
    }

    val stopCurrentSessionState = rememberUpdatedState<() -> Unit>({
        stopCurrentSession()
        stopAudioRecording()
    })
    val stopAudioRecordingState = rememberUpdatedState<() -> Unit>({ stopAudioRecording() })
    DisposableEffect(activity) {
        val lifecycle = (activity as? LifecycleOwner)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) stopCurrentSessionState.value()
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    DisposableEffect(audioRecording) {
        onDispose {
            stopAudioRecordingState.value()
            audioRecording.discard()
        }
    }

    BackHandler {
        stopCurrentSession()
        onBack()
    }
    ScreenColumn {
        TextButton(onClick = {
            stopCurrentSession()
            onBack()
        }) { Text("← Back") }
        Text("Voice conversation", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Voice conversation uses Android speech recognition. Audio-only recording is a separate mode because both cannot reliably use the microphone at once.",
            color = ScreenMuted,
            modifier = Modifier.padding(top = 6.dp)
        )
        Text(status, color = ScreenAccent, modifier = Modifier.padding(top = 14.dp))
        if (apiKey == null && !active) {
            OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Text("Open Settings to add your Gemini API key")
            }
        }
        if (!active && !isRecordingAudio) {
            Button(
                onClick = {
                    val keyError = try {
                        if (store.readKey().isNullOrBlank()) {
                            "Add your Gemini API key in Settings before starting."
                        } else {
                            ""
                        }
                    } catch (_: Exception) {
                        "Could not read the encrypted API key. Update it in Settings."
                    }
                    if (keyError.isNotBlank()) {
                        status = keyError
                    } else if (
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        activateSession()
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            ) { Text("Start listening") }
            OutlinedButton(
                onClick = {
                    if (
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        startAudioRecording()
                    } else {
                        requestedAudioRecording = true
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) { Text("Record audio-only session") }
        } else if (active) {
            OutlinedButton(
                onClick = { stopCurrentSession() },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            ) { Text("Stop and save session") }
        } else {
            OutlinedButton(
                onClick = { stopAudioRecording() },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            ) { Text("Stop and save audio recording") }
        }
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            turns.forEach { turn ->
                Card(colors = CardDefaults.cardColors(containerColor = ScreenCard)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(
                            if (turn.role == "user") "You" else "SATYAM AI · Gemini",
                            color = ScreenAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(turn.text, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

private fun endVoiceSession(
    stop: () -> Unit,
    startedAt: Long,
    exchangeCount: Int,
    logGuard: AtomicBoolean,
    sessionLog: LocalSessionLog,
    onEnded: (Boolean) -> Unit
) {
    stop()
    val saved = if (startedAt <= 0 || !logGuard.compareAndSet(false, true)) {
        true
    } else {
        runCatching {
            sessionLog.add(startedAt, System.currentTimeMillis(), exchangeCount)
        }.isSuccess
    }
    onEnded(saved)
}

@Composable
private fun LocalHistoryScreen(sessionLog: LocalSessionLog, onBack: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    var sessions by remember { mutableStateOf(emptyList<LocalSession>()) }
    var error by remember { mutableStateOf("") }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingFileName by remember { mutableStateOf<String?>(null) }
    var playbackError by remember { mutableStateOf("") }
    fun stopPlayback() {
        player?.let { activePlayer ->
            runCatching { activePlayer.stop() }
            activePlayer.release()
        }
        player = null
        playingFileName = null
    }
    fun playRecording(fileName: String) {
        stopPlayback()
        playbackError = ""
        if (!isSafeAudioFileName(fileName)) {
            playbackError = "This recording has an invalid private file name."
            return
        }
        val file = File(File(context.filesDir, "recordings"), fileName)
        if (!file.isFile || file.length() == 0L) {
            playbackError = "This audio recording is no longer available."
            return
        }
        val mediaPlayer = MediaPlayer()
        try {
            mediaPlayer.setDataSource(file.absolutePath)
            mediaPlayer.setOnCompletionListener {
                it.release()
                if (player === it) {
                    player = null
                    playingFileName = null
                }
            }
            mediaPlayer.setOnErrorListener { failedPlayer, _, _ ->
                failedPlayer.release()
                if (player === failedPlayer) {
                    player = null
                    playingFileName = null
                }
                playbackError = "Could not play this private recording."
                true
            }
            mediaPlayer.prepare()
            mediaPlayer.start()
            player = mediaPlayer
            playingFileName = fileName
        } catch (_: Exception) {
            mediaPlayer.release()
            playbackError = "Could not play this private recording."
        }
    }
    DisposableEffect(Unit) {
        onDispose { stopPlayback() }
    }
    LaunchedEffect(sessionLog) {
        try {
            sessions = sessionLog.readAll()
        } catch (_: Exception) {
            error = "Could not read the saved local session log."
        }
    }
    ScreenColumn {
        TextButton(onClick = onBack) { Text("← Back") }
        Text("Saved sessions", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Audio recordings stay in app-private storage and are not visible in Files or public storage.",
            color = ScreenMuted,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        if (playbackError.isNotBlank()) Text(playbackError, color = MaterialTheme.colorScheme.error)
        if (sessions.isEmpty() && error.isBlank()) {
            Text("No in-app sessions saved yet.", color = ScreenMuted, modifier = Modifier.padding(top = 20.dp))
        }
        sessions.forEach { session ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = CardDefaults.cardColors(containerColor = ScreenCard)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(session.formattedTime, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (session.audioOnly) {
                            "${session.durationSeconds}s · audio-only recording"
                        } else {
                            "${session.durationSeconds}s · ${session.exchangeCount} completed exchanges"
                        },
                        color = ScreenMuted,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    val audioName = session.audioFileName
                    if (audioName != null && isSafeAudioFileName(audioName)) {
                        val audioFile = File(File(context.filesDir, "recordings"), audioName)
                        if (audioFile.isFile && audioFile.length() > 0L) {
                            if (playingFileName == audioName) {
                                OutlinedButton(onClick = { stopPlayback() }, modifier = Modifier.padding(top = 8.dp)) {
                                    Text("Stop playback")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { playRecording(audioName) },
                                    modifier = Modifier.padding(top = 8.dp)
                                ) { Text("Play recording") }
                            }
                        } else {
                            Text("Audio file unavailable", color = ScreenMuted, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 12.dp, bottom = 24.dp),
        content = content
    )
}

private class VoiceConversationController(
    activity: Activity,
    private val languageTag: String,
    voiceStyle: String,
    private val onRecognized: (String) -> Unit,
    private val onStatus: (String) -> Unit,
    private val onSpeechFinished: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val recognizer: SpeechRecognizer? = if (SpeechRecognizer.isRecognitionAvailable(activity)) {
        SpeechRecognizer.createSpeechRecognizer(activity)
    } else {
        null
    }
    private var active = false
    private var textToSpeechReady = false
    private var tts: TextToSpeech? = null
    private val voiceSettings = AssistantPreferences.VOICE_STYLES[voiceStyle]
        ?: AssistantPreferences.VOICE_STYLES.getValue(AssistantPreferences.DEFAULT_VOICE)
    private val retryListening = Runnable { startRecognition() }

    init {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                onStatus("Listening…")
            }

            override fun onBeginningOfSpeech() {
                onStatus("I’m listening…")
            }

            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                onStatus("Recognizing speech…")
            }

            override fun onError(error: Int) {
                if (!active) return
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        onStatus("I didn’t catch that. Listening again…")
                        retryAfter(600)
                    }
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_SERVER,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        onStatus("Speech recognition had a temporary problem. Retrying…")
                        retryAfter(1_200)
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        onStatus("Microphone permission is required. Allow it in Android Settings.")
                        active = false
                    }
                    else -> {
                        onStatus("Speech recognition stopped (error $error). Tap Stop, then try again.")
                        active = false
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                if (!active) return
                val utterance = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (utterance.isNullOrBlank()) {
                    onStatus("I didn’t catch that. Listening again…")
                    retryAfter(500)
                } else {
                    onRecognized(utterance)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        tts = TextToSpeech(activity.applicationContext) { result ->
            if (result == TextToSpeech.SUCCESS) {
                textToSpeechReady = true
                tts?.language = Locale.forLanguageTag(languageTag)
                tts?.setSpeechRate(voiceSettings.first)
                tts?.setPitch(voiceSettings.second)
            } else {
                onStatus("Speech output is unavailable. Replies will appear as text.")
            }
        }.also { engine ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) = resumeListening()
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    onStatus("Could not speak the reply. Listening again…")
                    resumeListening()
                }
            })
        }
    }

    fun startListening() {
        active = true
        startRecognition()
    }

    fun speak(text: String) {
        if (!active) return
        if (!textToSpeechReady) {
            onStatus("Speech output is unavailable. Listening again…")
            resumeListening()
            return
        }
        handler.removeCallbacks(retryListening)
        recognizer?.cancel()
        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply-${System.nanoTime()}")
        if (result == TextToSpeech.ERROR) {
            onStatus("Could not speak the reply. Listening again…")
            resumeListening()
        }
    }

    fun stop() {
        active = false
        handler.removeCallbacks(retryListening)
        recognizer?.cancel()
        tts?.stop()
    }

    fun release() {
        stop()
        recognizer?.destroy()
        tts?.shutdown()
        tts = null
    }

    private fun startRecognition() {
        if (!active) return
        val speechRecognizer = recognizer
        if (speechRecognizer == null) {
            active = false
            onStatus("Speech recognition is unavailable on this device.")
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            speechRecognizer.startListening(intent)
        } catch (_: SecurityException) {
            active = false
            onStatus("Microphone permission is required. Allow it in Android Settings.")
        } catch (_: RuntimeException) {
            onStatus("Could not start speech recognition. Retrying…")
            retryAfter(1_000)
        }
    }

    private fun retryAfter(delayMillis: Long) {
        handler.removeCallbacks(retryListening)
        handler.postDelayed(retryListening, delayMillis)
    }

    private fun resumeListening() {
        onSpeechFinished()
        retryAfter(250)
    }
}
