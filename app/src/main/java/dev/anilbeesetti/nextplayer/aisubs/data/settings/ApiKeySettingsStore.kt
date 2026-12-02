package dev.anilbeesetti.nextplayer.aisubs.data.settings

import android.content.Context
import dev.anilbeesetti.nextplayer.feature.player.ai.AI_CONTEXT_PRESETS
import dev.anilbeesetti.nextplayer.feature.player.ai.DEFAULT_AI_PROMPT
import dev.anilbeesetti.nextplayer.feature.player.ai.DEFAULT_GROQ_MODEL

data class GeminiConfig(
    val apiKeys: List<String>,
    val modelId: String
)

class ApiKeySettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("subx_ai_settings", Context.MODE_PRIVATE)

    fun getRawGroqKeysText(): String =
        prefs.getString("groq_keys", null)?.takeIf { it.isNotBlank() } ?: ""

    fun getRawGeminiKeysText(): String =
        prefs.getString("gemini_keys", null)?.takeIf { it.isNotBlank() }
            ?: prefs.getString("fallback_keys", null)?.takeIf { it.isNotBlank() } ?: ""

    fun getGroqModel(): String =
        prefs.getString("groq_model", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_GROQ_MODEL

    fun getRawCustomPrompt(): String = prefs.getString("custom_prompt", null) ?: ""

    fun getContextPreset(): String = prefs.getString("context_preset", null) ?: "GENERAL_MEDIA"

    fun getGlossaryText(): String = prefs.getString("glossary", null) ?: ""

    /** Final instruction sent to the model: preset (or custom prompt) + forced glossary. */
    fun getCustomPrompt(): String {
        val preset = getContextPreset()
        val base = if (preset == "CUSTOM") {
            getRawCustomPrompt().takeIf { it.isNotBlank() } ?: DEFAULT_AI_PROMPT
        } else {
            AI_CONTEXT_PRESETS[preset]?.second ?: DEFAULT_AI_PROMPT
        }
        val pairs = getGlossaryText().lines()
            .mapNotNull { line ->
                val i = line.indexOf('=')
                if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
            }
            .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
        return if (pairs.isEmpty()) {
            base
        } else {
            base + "\nGlossary - always translate these terms exactly as given:\n" +
                pairs.joinToString("\n") { "${it.first} -> ${it.second}" }
        }
    }

    fun getGeminiModel(): String =
        prefs.getString("gemini_model", null)?.takeIf { it.isNotBlank() }
            ?: prefs.getString("fallback_model", null)?.takeIf { it.isNotBlank() }
            ?: "gemini-2.5-flash"

    fun getParsedGroqKeys(): List<String> = parseKeyList(getRawGroqKeysText())

    fun getGeminiConfig(): GeminiConfig = GeminiConfig(
        apiKeys = parseKeyList(getRawGeminiKeysText()),
        modelId = getGeminiModel()
    )

    fun saveSettings(
        groqKeysRaw: String,
        groqModel: String,
        geminiKeysRaw: String,
        geminiModel: String,
        customPrompt: String,
        contextPreset: String,
        glossary: String
    ) {
        prefs.edit()
            .putString("groq_keys", groqKeysRaw.trim())
            .putString("groq_model", groqModel.trim())
            .putString("custom_prompt", customPrompt.trim())
            .putString("context_preset", contextPreset)
            .putString("glossary", glossary.trim())
            .putString("gemini_keys", geminiKeysRaw.trim())
            .putString("gemini_model", geminiModel.trim())
            // Remove old generic fallback/endpoint settings after their values are migrated.
            .remove("fallback_keys")
            .remove("fallback_model")
            .remove("fallback_url")
            .apply()
    }

    private fun parseKeyList(raw: String): List<String> =
        raw.split(',', '\n', '\r', ';', ' ')
            .map { it.trim() }
            .filter { it.length >= 12 }
            .distinct()
}
