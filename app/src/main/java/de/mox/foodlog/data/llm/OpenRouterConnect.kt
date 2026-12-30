package de.mox.foodlog.data.llm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import de.mox.foodlog.BuildConfig
import de.mox.foodlog.R
import de.mox.foodlog.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs the OpenRouter sign-in: opens the browser and turns the returned code into the stored API key. */
class OpenRouterConnect(
    private val context: Context,
    private val settings: SettingsRepository,
    private val client: OpenRouterClient,
    private val scope: CoroutineScope,
) {
    // Kept on disk: Android may end the app while the user is still signing up in the browser.
    private val prefs = context.getSharedPreferences("openrouter_auth", Context.MODE_PRIVATE)
    private val _connected = MutableStateFlow(0)

    /** Counts successful sign-ins, so an open settings screen can show the new key. */
    val connected: StateFlow<Int> = _connected

    fun start(activityContext: Context) {
        val verifier = OpenRouterAuth.randomToken()
        val state = OpenRouterAuth.randomToken()
        prefs.edit().putString("verifier", verifier).putString("state", state).apply()
        val app = if (BuildConfig.FLAVOR == "store") "byok" else "private"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(OpenRouterAuth.authUrl(app, verifier, state)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { activityContext.startActivity(intent) }.onFailure { toast(R.string.connect_failed) }
    }

    /** The browser came back. Anything that does not belong to a sign-in started here is ignored. */
    fun finish(code: String?, state: String?) {
        val verifier = prefs.getString("verifier", null) ?: return
        if (code.isNullOrBlank() || state != prefs.getString("state", null)) return
        prefs.edit().clear().apply()
        scope.launch {
            try {
                settings.saveApiKey(client.exchangeCode(code, verifier))
                _connected.value++
                withContext(Dispatchers.Main) { toast(R.string.connect_ok) }
            } catch (e: LlmException) {
                withContext(Dispatchers.Main) { toast(R.string.connect_failed) }
            }
        }
    }

    private fun toast(text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}
