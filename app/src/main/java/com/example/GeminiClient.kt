package com.example

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * Ultra-lightweight Gemini REST client using only Android built-in HttpURLConnection and org.json.
 * Zero Firebase, zero Google Play Services, zero Retrofit/OkHttp dependencies.
 *
 * API Key setup:
 * - In AI Studio: add GEMINI_API_KEY in the Secrets panel.
 * - In Android Studio: replace YOUR_API_KEY in .env (or .env.example / API_KEY constant below).
 */
class GeminiClient {

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun resolveApiKey(): String {
        val fromBuildConfig = BuildConfig.GEMINI_API_KEY.trim()
        return if (fromBuildConfig.isNotEmpty() &&
            fromBuildConfig != PLACEHOLDER_KEY &&
            fromBuildConfig != "MY_GEMINI_API_KEY"
        ) {
            fromBuildConfig
        } else {
            API_KEY
        }
    }

    fun ask(
        question: String,
        preferBangla: Boolean,
        onResult: (reply: String, isError: Boolean) -> Unit
    ) {
        val key = resolveApiKey()
        if (key.isBlank() || key == PLACEHOLDER_KEY || key == "MY_GEMINI_API_KEY") {
            val msg = if (preferBangla || CommandParser.isBangla(question)) {
                "Gemini API key সেট করা হয়নি। অনুগ্রহ করে .env ফাইলে (অথবা GeminiClient.kt-এ) YOUR_API_KEY এর জায়গায় আপনার নিজের key দিন।"
            } else {
                "Gemini API key is not set yet. Replace YOUR_API_KEY in .env (or in AI Studio Secrets / GeminiClient.kt) with your own key."
            }
            mainHandler.post { onResult(msg, true) }
            return
        }

        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                val encodedKey = URLEncoder.encode(key, "UTF-8")
                val url = URL("$ENDPOINT?key=$encodedKey")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }

                val systemText = if (preferBangla || CommandParser.isBangla(question)) {
                    "You are Kotha, a friendly, fast Android voice assistant. Reply concisely in 1 to 3 short spoken sentences in natural Bangla (or match the user's language). Do not use markdown symbols like *, #, or bullet points."
                } else {
                    "You are Kotha, a friendly, fast Android voice assistant. Reply concisely in 1 to 3 short spoken sentences matching the user's language (English or Bangla). Do not use markdown symbols like *, #, or bullet points."
                }

                val payload = JSONObject().apply {
                    put(
                        "systemInstruction",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", systemText))
                        )
                    )
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", question))
                            )
                        )
                    )
                    put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", 0.7)
                            .put("maxOutputTokens", 220)
                    )
                }

                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val statusCode = connection.responseCode
                val stream = if (statusCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val responseBody = stream?.let { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
                } ?: ""

                if (statusCode in 200..299) {
                    val reply = parseGeminiReply(responseBody)
                    mainHandler.post {
                        onResult(reply ?: "Sorry, I got an empty response.", reply == null)
                    }
                } else {
                    val apiError = parseErrorMessage(responseBody)
                    val friendly = when (statusCode) {
                        400 -> "Gemini request error: ${apiError ?: "Invalid request or API key."}"
                        403 -> "Invalid Gemini API key or access denied."
                        429 -> "Gemini rate limit reached. Please try again in a moment."
                        else -> "Gemini error ($statusCode): ${apiError ?: "Please check your internet and API key."}"
                    }
                    mainHandler.post { onResult(friendly, true) }
                }
            } catch (_: java.net.UnknownHostException) {
                mainHandler.post {
                    onResult("No internet connection. Local commands like Flash, Battery, Time, and Open App still work offline.", true)
                }
            } catch (_: java.net.SocketTimeoutException) {
                mainHandler.post {
                    onResult("Gemini took too long to respond. Please try again.", true)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    onResult("Could not reach Gemini: ${e.message ?: "network error"}", true)
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun parseGeminiReply(json: String): String? {
        return try {
            val root = JSONObject(json)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: return null
            val parts = content.optJSONArray("parts") ?: return null
            if (parts.length() == 0) return null
            val text = parts.getJSONObject(0).optString("text", "").trim()
            if (text.isEmpty()) null else text
        } catch (_: Exception) {
            null
        }
    }

    private fun parseErrorMessage(json: String): String? {
        return try {
            val root = JSONObject(json)
            root.optJSONObject("error")?.optString("message", null)
        } catch (_: Exception) {
            null
        }
    }

    fun shutdown() {
        executor.shutdownNow()
    }

    companion object {
        private const val PLACEHOLDER_KEY = "YOUR_API_KEY"
        private const val API_KEY = "YOUR_API_KEY"
        private const val ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
    }
}
