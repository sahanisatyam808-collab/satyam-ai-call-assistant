package com.satyamai.app

import android.content.Context
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.UUID

internal class LocalAudioRecording(context: Context) {
    private val recordingsDirectory = File(context.applicationContext.filesDir, "recordings")
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null

    fun start(onError: (String) -> Unit): String {
        check(recorder == null) { "A recording is already active." }
        check(recordingsDirectory.exists() || recordingsDirectory.mkdirs()) {
            "Could not create the private recordings directory."
        }
        val fileName = "session-${System.currentTimeMillis()}-${UUID.randomUUID()}.m4a"
        val file = File(recordingsDirectory, fileName)
        val newRecorder = MediaRecorder()
        try {
            newRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            newRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            newRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            newRecorder.setOutputFile(file.absolutePath)
            newRecorder.setOnErrorListener { _, what, extra ->
                mainHandler.post {
                    onError("Audio recorder reported an error ($what/$extra). Stop the recording to save or discard it.")
                }
            }
            newRecorder.prepare()
            newRecorder.start()
        } catch (error: Exception) {
            runCatching { newRecorder.reset() }
            newRecorder.release()
            file.delete()
            throw error
        }
        recorder = newRecorder
        currentFile = file
        return fileName
    }

    fun finish(): String? {
        val activeRecorder = recorder ?: return null
        val file = currentFile
        recorder = null
        currentFile = null
        val stopped = try {
            activeRecorder.stop()
            true
        } catch (_: RuntimeException) {
            false
        } finally {
            activeRecorder.release()
        }
        if (!stopped || file == null || !file.isFile || file.length() == 0L) {
            file?.delete()
            throw IllegalStateException("The audio recording could not be finalized.")
        }
        return file.name
    }

    fun discard() {
        val activeRecorder = recorder
        recorder = null
        val file = currentFile
        currentFile = null
        if (activeRecorder != null) {
            runCatching { activeRecorder.stop() }
            activeRecorder.release()
        }
        file?.delete()
    }

    fun deleteSaved(fileName: String) {
        require(isSafeAudioFileName(fileName)) { "Invalid private recording filename." }
        val file = File(recordingsDirectory, fileName)
        if (file.exists() && !file.delete()) {
            throw IllegalStateException("Could not remove the private recording.")
        }
    }
}
