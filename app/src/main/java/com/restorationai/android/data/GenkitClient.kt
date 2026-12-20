package com.restorationai.android.data

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.restorationai.android.BuildConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Calls the Genkit flows in functions/src/index.ts (deployed as Firebase callable functions).
 *
 * Firebase is set up from BuildConfig (FIREBASE_* in .env) instead of google-services.json, so the
 * app still builds and runs with no Firebase config: [enabled] is just false and callers fall back.
 * Calls sign in anonymously first because the functions only accept signed-in callers.
 */
object GenkitClient {
    private const val TAG = "GenkitClient"
    private const val CALL_TIMEOUT_S = 120L

    @Volatile
    private var app: FirebaseApp? = null
    private val signInLock = Mutex()

    /** True once [init] found a Firebase config. */
    val enabled: Boolean get() = app != null

    /** Call once at startup. Safe to call again; does nothing without config. */
    fun init(context: Context) {
        if (app != null) return
        val projectId = BuildConfig.FIREBASE_PROJECT_ID
        val appId = BuildConfig.FIREBASE_APP_ID
        val apiKey = BuildConfig.FIREBASE_API_KEY
        if (projectId.isEmpty() || appId.isEmpty() || apiKey.isEmpty()) {
            Log.i(TAG, "No Firebase config; Genkit flows are off")
            return
        }
        app = try {
            FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(
                context.applicationContext,
                FirebaseOptions.Builder()
                    .setProjectId(projectId)
                    .setApplicationId(appId)
                    .setApiKey(apiKey)
                    .build()
            )
        } catch (e: Exception) {
            Log.e(TAG, "Firebase init failed; Genkit flows are off", e)
            null
        }
    }

    /** Runs the `dailyNarrative` flow and returns its markdown. Throws on any failure. */
    suspend fun dailyNarrative(
        projectName: String,
        address: String,
        notes: String,
        readingsSummary: String,
        promptChoice: String
    ): String {
        val choice = if (promptChoice in setOf("narrative", "compliance", "billing")) promptChoice else "analytics"
        val result = call(
            "dailyNarrative",
            mapOf(
                "projectName" to projectName,
                "address" to address,
                "notes" to notes,
                "readingsSummary" to readingsSummary,
                "promptChoice" to choice
            )
        )
        return (result as? String)?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("dailyNarrative returned no text")
    }

    /**
     * Runs the `parseFieldLog` flow. Returns its answer as a JSON string with the keys
     * [FieldLogParser.fromGeminiJson] reads.
     */
    suspend fun parseFieldLog(text: String, roomNames: List<String>): String {
        val result = call("parseFieldLog", mapOf("text" to text, "roomNames" to roomNames))
        val map = result as? Map<*, *> ?: throw IllegalStateException("parseFieldLog returned no object")
        return JSONObject(map).toString()
    }

    private suspend fun call(name: String, data: Map<String, Any?>): Any? {
        val firebase = app ?: throw IllegalStateException("Genkit is not configured")
        ensureSignedIn(firebase)
        val callable = FirebaseFunctions.getInstance(firebase, BuildConfig.FUNCTIONS_REGION)
            .getHttpsCallable(name)
            .apply { setTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS) }
        return withTimeout(TimeUnit.SECONDS.toMillis(CALL_TIMEOUT_S + 5)) {
            callable.call(data).await().data
        }
    }

    private suspend fun ensureSignedIn(firebase: FirebaseApp) {
        val auth = FirebaseAuth.getInstance(firebase)
        if (auth.currentUser != null) return
        signInLock.withLock {
            if (auth.currentUser == null) auth.signInAnonymously().await()
        }
    }
}
