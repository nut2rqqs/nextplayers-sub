package dev.anilbeesetti.nextplayer.aisubs.data.translation

import dev.anilbeesetti.nextplayer.aisubs.domain.model.SubtitleCue

data class WordBreakdownResult(
    val reading: String,
    val meaningThai: String,
    val vocabList: List<String>
)

/**
 * Thin application-facing facade. All HTTP, key rotation, Groq/Gemini selection and JSON parsing
 * live in [UnifiedSubtitleTranslator], so player translation, batch translation and explanations
 * share one provider implementation.
 */
class SubtitleWordExplainer(private val translator: UnifiedSubtitleTranslator) {
    suspend fun explainCue(cue: SubtitleCue): WordBreakdownResult = translator.explainCue(cue)
}
