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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private val ScreenBg = Color(0xFF171326)
private val ScreenCard = Color(0xFF2A223D)
private val ScreenAccent = Color(0xFFDAB4F2)
private val ScreenMuted = Color(0xFFB8A9C9)

private enum class AppPage { HOME, SETTINGS, VOICE, HISTORY }

@Composable
internal fun StandaloneApp() {
    val context = LocalContext.current
    val keyStore = remember { GeminiApiKeyStore(context) }
    val sessionLog = remember { LocalSessionLog(context) }
    var page by remember { mutableStateOf(AppPage.HOME) }
    var hasKey by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        hasKey = try {
            keyStore.hasKey()
        } catch (_: Exception) {
            false
        }
    }

    when (page) {
        AppPage.HOME -> HomeScreen(
            hasKey = hasKey,
            onSettings = { page = AppPage.SETTINGS },
            onStart = { page = AppPage.VOICE },
            onHistory = { page = AppPage.HISTORY }
        )
        AppPage.SETTINGS -> SettingsScreen(
            store = keyStore,
            onBack = { page = AppPage.HOME },
            onKeyChanged = { hasKey = it }
        )
        AppPage.VOICE -> VoiceConversationScreen(
            store = keyStore,
            sessionLog = sessionLog,
            onBack = { page = AppPage.HOME },
            onSettings = { page = AppPage.SETTINGS }
        )
        AppPage.HISTORY -> LocalHistoryScreen(
            sessionLog = sessionLog,
            onBack = { page = AppPage.HOME }
        )
    }
}

@Composable
private fun HomeScreen(
    hasKey: Boolean,
    onSettings: () -> Unit,
    onStart: () -> Unit,
    onHistory: () -> Unit
) {
    ScreenColumn {
        Spacer(Modifier.height(32.dp))
        Text("SATYAM AI", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(
            "Private, in-app voice conversations",
            color = ScreenAccent,
            modifier = Modifier.padding(top = 6.dp)
        )
        Spacer(Modifier.height(28.dp))
        Card(colors = CardDefaults.cardColors(containerColor = ScreenCard)) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    if (hasKey) "Gemini API key is saved securely on this device."
                    else "Add your Gemini API key in Settings to start a conversation.",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Your key is encrypted with Android Keystore and sent directly to Google's Gemini API over HTTPS. Google API usage may be billed to your account.",
                    color = ScreenMuted,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
            Text("Start in-app voice conversation")
        }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("Settings · Gemini API key")
        }
        TextButton(onClick = onHistory, modifier = Modifier.fillMaxWidth()) {
            Text("View saved sessions")
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Voice conversations use speech recognition and do not save audio. You can make a separate audio-only recording; it is kept in app-private storage and is not visible in Files or public storage. Recording and speech recognition cannot reliably share the microphone, so they run in separate modes.",
            color = ScreenMuted,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun SettingsScreen(
    store: GeminiApiKeyStore,
    onBack: () -> Unit,
    onKeyChanged: (Boolean) -> Unit
) {
    BackHandler(onBack = onBack)
    var keyInput by remember { mutableStateOf("") }
    var hasKey by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(store) {
        hasKey = try {
            store.hasKey()
        } catch (_: Exception) {
            message = "Could not access encrypted settings on this device."
            false
        }
        onKeyChanged(hasKey)
    }
    ScreenColumn {
        TextButton(onClick = onBack) { Text("← Back") }
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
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
                    onKeyChanged(true)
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
                        onKeyChanged(false)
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
    }
}

@Composable
private fun VoiceConversationScreen(
    store: GeminiApiKeyStore,
    sessionLog: LocalSessionLog,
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
    val currentOnRecognized = rememberUpdatedState<(String) -> Unit>({ utterance ->
        if (!currentActive.value) return@rememberUpdatedState
        turns.add(ConversationTurn("user", utterance))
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
    val voiceController = remember(activity) {
        activity?.let {
            VoiceConversationController(
                activity = it,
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
                tts?.language = Locale.forLanguageTag("en-IN")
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
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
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
