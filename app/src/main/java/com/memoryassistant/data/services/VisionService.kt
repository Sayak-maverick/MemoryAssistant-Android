package com.memoryassistant.data.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.google.auth.oauth2.GoogleCredentials
import com.memoryassistant.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class VisionService(private val context: Context) {

    suspend fun detectLabels(imageUri: Uri): List<String> = withContext(Dispatchers.IO) {
        try {
            val accessToken = getAccessToken() ?: return@withContext emptyList()
            val base64Image = uriToBase64Jpeg(imageUri) ?: return@withContext emptyList()

            val payload = JSONObject().put(
                "requests",
                JSONArray().put(
                    JSONObject()
                        .put("image", JSONObject().put("content", base64Image))
                        .put(
                            "features",
                            JSONArray().put(
                                JSONObject()
                                    .put("type", "LABEL_DETECTION")
                                    .put("maxResults", 10)
                            )
                        )
                )
            )

            val connection = (URL(VISION_ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            connection.outputStream.use { out ->
                out.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            if (connection.responseCode !in 200..299) {
                return@withContext emptyList()
            }

            val responseBody = connection.inputStream.bufferedReader().use { it.readText() }
            val responses = JSONObject(responseBody).optJSONArray("responses") ?: return@withContext emptyList()
            val annotations = responses.optJSONObject(0)?.optJSONArray("labelAnnotations")
                ?: return@withContext emptyList()

            val labels = mutableListOf<String>()
            for (i in 0 until annotations.length()) {
                val item = annotations.optJSONObject(i) ?: continue
                val score = item.optDouble("score", 0.0)
                val description = item.optString("description", "").lowercase().trim()
                if (score > 0.7 && description.isNotEmpty() && !labels.contains(description)) {
                    labels.add(description)
                    if (labels.size >= 5) break
                }
            }
            labels
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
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

    private fun uriToBase64Jpeg(uri: Uri): String? {
        val bitmap = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input)
        } ?: return null

        val maxDimension = 1024
        val resizedBitmap = if (bitmap.width > maxDimension || bitmap.height > maxDimension) {
            val ratio = maxDimension.toFloat() / maxOf(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt(),
                (bitmap.height * ratio).toInt(),
                true
            )
        } else {
            bitmap
        }

        val outputStream = ByteArrayOutputStream()
        resizedBitmap.compress(Bitmap.CompressFormat.JPEG, 90, outputStream)
        return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
    }

    fun suggestItemName(labels: List<String>): String {
        if (labels.isEmpty()) return ""

        val priorityWords = listOf(
            "key", "wallet", "phone", "glasses", "watch",
            "bag", "backpack", "book", "headphone", "charger",
            "laptop", "tablet", "mouse", "keyboard", "camera"
        )

        for (label in labels) {
            for (word in priorityWords) {
                if (label.contains(word)) {
                    return label.replaceFirstChar { it.uppercase() }
                }
            }
        }

        return labels[0].replaceFirstChar { it.uppercase() }
    }

    companion object {
        private const val VISION_ENDPOINT = "https://vision.googleapis.com/v1/images:annotate"
    }
}
