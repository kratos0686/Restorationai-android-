package com.restorationai.android.data

import android.util.Log
import com.restorationai.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object GeminiClient {

    private const val TAG = "GeminiClient"
    private const val MODEL_NAME = "gemini-3.5-flash"

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Checks if a valid API key is present. Only debug builds carry a key (from the
     * developer's local .env); release builds always use the offline fallback until
     * Gemini calls are routed through a backend.
     */
    /** True when some AI path is available: the Genkit backend or a debug key. */
    fun aiAvailable(): Boolean = GenkitClient.enabled || hasValidKey()

    fun hasValidKey(): Boolean {
        val key = BuildConfig.GEMINI_API_KEY
        return key.isNotEmpty() && key != "MY_GEMINI_API_KEY"
    }

    /**
     * Writes the daily note from what was logged. Tries the Genkit backend, then a debug key; with
     * neither, or when they fail, the phone lists the logged facts itself ([DailyNote.offline]).
     */
    suspend fun writeDailyNote(projectName: String, address: String, notes: String, logged: String): String =
        withContext(Dispatchers.IO) {
            val offline = DailyNote.offline(projectName, address, notes, logged)
            // With nothing logged there is nothing to write from, so don't ask an AI to fill the page.
            if (logged.isBlank()) return@withContext offline
            if (GenkitClient.enabled) {
                try {
                    return@withContext GenkitClient.dailyNarrative(projectName, address, notes, logged, "narrative")
                } catch (e: Exception) {
                    Log.w(TAG, "Genkit dailyNarrative failed, falling back", e)
                }
            }
            if (!hasValidKey()) return@withContext offline
            try {
                val body = JSONObject().put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", DailyNote.prompt(projectName, address, notes, logged)))
                        )
                    )
                )
                val request = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent")
                    // Key goes in a header, not the URL, so it doesn't end up in proxy/server logs.
                    .header("x-goog-api-key", BuildConfig.GEMINI_API_KEY)
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Daily note failed with status ${response.code}, listing the logged facts instead")
                        return@withContext offline
                    }
                    JSONObject(response.body?.string().orEmpty())
                        .optJSONArray("candidates")?.optJSONObject(0)
                        ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
                        ?.takeIf { it.isNotBlank() } ?: offline
                }
            } catch (e: Exception) {
                Log.w(TAG, "Daily note fell back to the logged facts", e)
                offline
            }
        }

    /**
     * Reads a technician's voice or typed field log. Uses Gemini when a key is set and fills any gap
     * from the phone's own reading; with no key or no network it reads the log on the phone.
     */
    suspend fun parseFieldLog(text: String, roomNames: List<String>): FieldLog = withContext(Dispatchers.IO) {
        val local = FieldLogParser.parse(text, roomNames)
        if (GenkitClient.enabled) {
            try {
                val answer = GenkitClient.parseFieldLog(text, roomNames)
                FieldLogParser.fromGeminiJson(answer, roomNames)?.let { return@withContext FieldLogParser.merge(it, local) }
            } catch (e: Exception) {
                Log.w(TAG, "Genkit parseFieldLog failed, falling back", e)
            }
        }
        if (!hasValidKey()) return@withContext local
        try {
            fun prop(type: String) = JSONObject().put("type", type).put("nullable", true)
            val schema = JSONObject()
                .put("type", "OBJECT")
                .put(
                    "properties", JSONObject()
                        .put("roomName", prop("STRING"))
                        .put("tempF", prop("NUMBER"))
                        .put("rhPercent", prop("NUMBER"))
                        .put("mcPercent", prop("NUMBER"))
                        .put("material", prop("STRING"))
                        .put("location", prop("STRING"))
                        .put("tasks", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                )
            val prompt = """
                A water damage restoration technician dictated this field log. Pull out what they said, and use null for anything they didn't say. Don't guess.
                - roomName: the room, picked from this job's rooms if it is one of them: ${roomNames.joinToString(", ").ifEmpty { "none set up yet" }}
                - tempF and rhPercent: the air reading (temperature in Fahrenheit, relative humidity in percent)
                - mcPercent, material and location: a moisture meter reading, the material it was taken on, and where (for example "North wall")
                - tasks: short to-dos the tech mentioned, in their words
                Log: "$text"
            """.trimIndent()
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseSchema", schema))
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent")
                .header("x-goog-api-key", BuildConfig.GEMINI_API_KEY)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Field log parse failed with status ${response.code}, reading it on the phone")
                    return@withContext local
                }
                val answer = JSONObject(response.body?.string() ?: return@withContext local)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
                    ?: return@withContext local
                FieldLogParser.fromGeminiJson(answer, roomNames)?.let { FieldLogParser.merge(it, local) } ?: local
            }
        } catch (e: Exception) {
            Log.w(TAG, "Field log parse fell back to the phone", e)
            local
        }
    }
}
