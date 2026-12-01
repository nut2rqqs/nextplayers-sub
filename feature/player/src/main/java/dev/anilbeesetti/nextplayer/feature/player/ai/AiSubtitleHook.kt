package dev.anilbeesetti.nextplayer.feature.player.ai

import android.net.Uri
import kotlinx.coroutines.flow.StateFlow

/** One AI-generated subtitle line (source language + optional Thai translation). */
data class AiCue(
    val startMs: Long,
    val endMs: Long,
    val sourceText: String,
    val translatedText: String?,
)

/** API keys, model names and the translation prompt. Stored by the engine in :app. */
data class AiKeySettings(
    val groqKeys: String,
    val groqModel: String,
    val fallbackKeys: String,
    val fallbackModel: String,
    val fallbackUrl: String,
    val customPrompt: String,
)

/** How the AI subtitle is drawn on screen. Changes apply immediately. */
data class AiDisplaySettings(
    val showSource: Boolean = true,
    val showTranslated: Boolean = true,
    val sourceSizeSp: Float = 14f,
    val translatedSizeSp: Float = 18f,
    val backgroundAlpha: Float = 0.55f,
    val bottomPaddingDp: Float = 48f,
    /** Positive = show the AI subtitle later; negative = earlier. */
    val delayMs: Long = 0L,
    val bold: Boolean = false,
)

/**
 * Default translation instruction. The engine always appends the JSON-format rules after it, so a
 * custom prompt only needs to describe tone/style (e.g. "casual spoken Thai, keep names in kana").
 */
const val DEFAULT_AI_PROMPT: String =
    "Translate each CJK subtitle JSON value into natural spoken Thai accurately " +
        "without omitting or censoring dialogue."

const val DEFAULT_GROQ_MODEL: String = "qwen/qwen3.8-27b"

/**
 * Bridge between the player UI (this module) and the AI subtitle engine (lives in :app, because it
 * needs the sherpa-onnx AAR). All calls come from the main thread; implementations must not touch
 * the Player themselves.
 */
interface AiSubtitleProvider {
    val cues: StateFlow<List<AiCue>>
    val status: StateFlow<String>
    val enabled: StateFlow<Boolean>
    val display: StateFlow<AiDisplaySettings>

    fun setEnabled(value: Boolean)

    fun updateDisplay(value: AiDisplaySettings)

    /** Called when the playing video changes (null = nothing playing). */
    fun onMediaChanged(uri: Uri?)

    /** Called when the user jumps to another position. */
    fun onSeek(positionMs: Long)

    /** Called ~10x/second with the current playback position (main thread). */
    fun onPosition(positionMs: Long)

    /** Drops cached subtitles of the current video and transcribes/translates it again. */
    fun retranslate()

    fun loadSettings(): AiKeySettings

    fun saveSettings(settings: AiKeySettings)
}

/** Set once from Application.onCreate; stays null if the AI engine is not installed. */
object AiSubtitleHook {
    @Volatile
    var provider: AiSubtitleProvider? = null
}
