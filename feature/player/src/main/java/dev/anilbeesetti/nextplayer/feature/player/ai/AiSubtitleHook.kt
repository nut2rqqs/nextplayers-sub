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

data class AiKeySettings(
    val groqKeys: String,
    val fallbackKeys: String,
    val fallbackModel: String,
    val fallbackUrl: String,
)

/**
 * Bridge between the player UI (this module) and the AI subtitle engine (lives in :app, because it
 * needs the sherpa-onnx AAR). All calls come from the main thread; implementations must not touch
 * the Player themselves.
 */
interface AiSubtitleProvider {
    val cues: StateFlow<List<AiCue>>
    val status: StateFlow<String>
    val enabled: StateFlow<Boolean>

    fun setEnabled(value: Boolean)

    /** Called when the playing video changes (null = nothing playing). */
    fun onMediaChanged(uri: Uri?)

    /** Called when the user jumps to another position. */
    fun onSeek(positionMs: Long)

    /** Called ~10x/second with the current playback position (main thread). */
    fun onPosition(positionMs: Long)

    fun loadSettings(): AiKeySettings

    fun saveSettings(settings: AiKeySettings)
}

/** Set once from Application.onCreate; stays null if the AI engine is not installed. */
object AiSubtitleHook {
    @Volatile
    var provider: AiSubtitleProvider? = null
}
