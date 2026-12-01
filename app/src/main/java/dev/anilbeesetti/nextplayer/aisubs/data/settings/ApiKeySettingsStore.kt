package dev.anilbeesetti.nextplayer.aisubs.data.settings

import android.content.Context
import dev.anilbeesetti.nextplayer.feature.player.ai.DEFAULT_AI_PROMPT
import dev.anilbeesetti.nextplayer.feature.player.ai.DEFAULT_GROQ_MODEL

data class FallbackConfig(
    val apiKeys: List<String>,
    val endpointUrl: String,
    val modelId: String
)

class ApiKeySettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("subx_ai_settings", Context.MODE_PRIVATE)

    fun getRawGroqKeysText(): String =
        prefs.getString("groq_keys", null)?.takeIf { it.isNotBlank() } ?: ""

    fun getRawFallbackKeysText(): String =
        prefs.getString("fallback_keys", null)?.takeIf { it.isNotBlank() } ?: ""

    fun getGroqModel(): String =
        prefs.getString("groq_model", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_GROQ_MODEL

    fun getCustomPrompt(): String =
        prefs.getString("custom_prompt", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_AI_PROMPT

    fun getFallbackModel(): String =
        prefs.getString("fallback_model", null)?.takeIf { it.isNotBlank() }
            ?: "qwen/qwen-2.5-72b-instruct"

    fun getFallbackEndpoint(): String =
        prefs.getString("fallback_url", null)?.takeIf { it.isNotBlank() }
            ?: "https://openrouter.ai/api/v1/chat/completions"

    fun getParsedGroqKeys(): List<String> = parseKeyList(getRawGroqKeysText())

    fun getFallbackConfig(): FallbackConfig = FallbackConfig(
        apiKeys = parseKeyList(getRawFallbackKeysText()),
        endpointUrl = getFallbackEndpoint(),
        modelId = getFallbackModel()
    )

    fun saveSettings(
        groqKeysRaw: String,
        groqModel: String,
        fallbackKeysRaw: String,
        fallbackModel: String,
        fallbackUrl: String,
        customPrompt: String
    ) {
        prefs.edit()
            .putString("groq_keys", groqKeysRaw.trim())
            .putString("groq_model", groqModel.trim())
            .putString("custom_prompt", customPrompt.trim())
            .putString("fallback_keys", fallbackKeysRaw.trim())
            .putString("fallback_model", fallbackModel.trim())
            .putString("fallback_url", fallbackUrl.trim())
            .apply()
    }

    private fun parseKeyList(raw: String): List<String> =
        raw.split(',', '\n', '\r', ';', ' ')
            .map { it.trim() }
            .filter { it.length >= 12 }
            .distinct()
}
