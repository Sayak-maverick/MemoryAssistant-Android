package com.memoryassistant.data.services

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.util.Base64
import com.google.auth.oauth2.GoogleCredentials
import com.memoryassistant.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class AudioService(private val context: Context) {

    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var currentAudioFile: File? = null

    @Throws(IOException::class)
    fun startRecording(): File {
        val fileName = "audio_${System.currentTimeMillis()}.3gp"
        val audioFile = File(context.filesDir, fileName)
        currentAudioFile = audioFile

        @Suppress("DEPRECATION")
        mediaRecorder = MediaRecorder().apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP)
            setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
            setOutputFile(audioFile.absolutePath)

            try {
                prepare()
                start()
            } catch (e: IOException) {
                throw IOException("Failed to start recording: ${e.message}")
            }
        }

        return audioFile
    }

    fun stopRecording(): Uri? {
        mediaRecorder?.apply {
            try {
                stop()
                release()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        mediaRecorder = null
        return currentAudioFile?.let { Uri.fromFile(it) }
    }

    fun cancelRecording() {
        mediaRecorder?.apply {
            try {
                stop()
                release()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        mediaRecorder = null
        currentAudioFile?.delete()
        currentAudioFile = null
    }

    fun isRecording(): Boolean = mediaRecorder != null

    fun playAudio(audioUri: Uri, onComplete: (() -> Unit)? = null) {
        stopPlayback()
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(context, audioUri)
                prepare()
                start()
                setOnCompletionListener {
                    stopPlayback()
                    onComplete?.invoke()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            onComplete?.invoke()
        }
    }

    fun stopPlayback() {
        mediaPlayer?.apply {
            if (isPlaying) stop()
            release()
        }
        mediaPlayer = null
    }

    fun isPlaying(): Boolean = mediaPlayer?.isPlaying == true

    suspend fun transcribeAudio(audioUri: Uri): String = withContext(Dispatchers.IO) {
        try {
            val accessToken = getAccessToken() ?: return@withContext ""
            val audioBytes = context.contentResolver.openInputStream(audioUri)?.use { it.readBytes() }
                ?: return@withContext ""
            val base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP)

            val altLanguages = JSONArray(
                listOf(
                    "es-ES", "fr-FR", "de-DE", "it-IT", "pt-BR",
                    "zh-CN", "ja-JP", "ko-KR", "ar-SA", "hi-IN",
                    "ru-RU", "nl-NL", "pl-PL", "tr-TR", "vi-VN"
                )
            )

            val payload = JSONObject()
                .put(
                    "config",
                    JSONObject()
                        .put("encoding", "AMR")
                        .put("sampleRateHertz", 8000)
                        .put("languageCode", "en-US")
                        .put("alternativeLanguageCodes", altLanguages)
                        .put("enableAutomaticPunctuation", true)
                )
                .put("audio", JSONObject().put("content", base64Audio))

            val connection = (URL(SPEECH_ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 20_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            connection.outputStream.use { out ->
                out.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            if (connection.responseCode !in 200..299) {
                return@withContext ""
            }

            val responseBody = connection.inputStream.bufferedReader().use { it.readText() }
            val results = JSONObject(responseBody).optJSONArray("results") ?: return@withContext ""

            val parts = mutableListOf<String>()
            for (i in 0 until results.length()) {
                val transcript = results.optJSONObject(i)
                    ?.optJSONArray("alternatives")
                    ?.optJSONObject(0)
                    ?.optString("transcript", "")
                    ?.trim()
                if (!transcript.isNullOrEmpty()) {
                    parts.add(transcript)
                }
            }
            parts.joinToString(" ").trim()
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }

    private fun getAccessToken(): String? {
        return context.resources.openRawResource(R.raw.vision_credentials).use { stream ->
            val credentials = GoogleCredentials.fromStream(stream)
                .createScoped(listOf("https://www.googleapis.com/auth/cloud-platform"))
            credentials.refreshIfExpired()
            credentials.accessToken?.tokenValue
        }
    }

    fun release() {
        cancelRecording()
        stopPlayback()
    }

    companion object {
        private const val SPEECH_ENDPOINT = "https://speech.googleapis.com/v1/speech:recognize"
    }
}
