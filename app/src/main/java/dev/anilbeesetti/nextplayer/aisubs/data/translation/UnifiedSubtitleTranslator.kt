package dev.anilbeesetti.nextplayer.aisubs.data.translation

import dev.anilbeesetti.nextplayer.aisubs.data.settings.ApiKeySettingsStore
import dev.anilbeesetti.nextplayer.aisubs.domain.model.SubtitleCue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class UnifiedSubtitleTranslator(
    private val settingsStore: ApiKeySettingsStore
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    /** Last HTTP status from a translation API call (-1 = network/parse error). For diagnostics. */
    @Volatile var lastHttpCode: Int = 0
        private set

    private val groqRoundRobin = AtomicInteger(0)
    private val keyCooldownUntilMs = ConcurrentHashMap<String, Long>()

    private val refusalMarkers = listOf(
        "cannot fulfill", "cannot translate", "i cannot", "as an ai",
        "inappropriate", "explicit content", "ขออภัย", "ไม่สามารถแปล"
    )

    suspend fun translateBatchWithFallback(
        batch: List<SubtitleCue>,
        previousContextLines: List<String> = emptyList()
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        if (batch.isEmpty()) return@withContext emptyMap()
        val result = mutableMapOf<Int, String>()

        // ชั้นที่ 1: หมุนเวียนคีย์ Groq (Multi-Key Round-Robin + สลับคีย์ทันทีเมื่อเจอ HTTP 429)
        val groqKeys = settingsStore.getParsedGroqKeys()
        if (groqKeys.isNotEmpty()) {
            val groqOut = callWithKeyRotation(
                keys = groqKeys,
                counter = groqRoundRobin,
                url = "https://api.groq.com/openai/v1/chat/completions",
                model = settingsStore.getGroqModel(),
                disableGroqReasoning = settingsStore.getGroqModel().contains("qwen", ignoreCase = true),
                cues = batch,
                contextLines = previousContextLines
            )
            result.putAll(groqOut)
        }

        val missingAfterGroq = batch.filter { !result.containsKey(it.id) }
        if (missingAfterGroq.isEmpty()) return@withContext result

        // Layer 2: native Gemini fallback (no OpenRouter-compatible endpoint).
        val fb = settingsStore.getGeminiConfig()
        if (fb.apiKeys.isNotEmpty() && fb.modelId.isNotBlank()) {
            var remaining = missingAfterGroq
            for (key in fb.apiKeys) {
                if (remaining.isEmpty()) break
                val fbOut = callGemini(key, fb.modelId, remaining, previousContextLines)
                result.putAll(fbOut)
                remaining = remaining.filterNot { result.containsKey(it.id) }
            }
        }

        result
    }

    /** Executes a real sample translation against configured keys; reports the first successful key without exposing secrets. */
    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        val sample = listOf(SubtitleCue(0, 0L, 1000L, "こんにちは"))
        val lines = mutableListOf<String>()
        val groqKeys = settingsStore.getParsedGroqKeys()
        if (groqKeys.isEmpty()) {
            lines += "Groq: ยังไม่ได้ใส่ key"
        } else {
            val model = settingsStore.getGroqModel()
            var success: String? = null
            var lastCode = -1
            for ((index, key) in groqKeys.withIndex()) {
                val (code, out) = executeSingleRequest(
                    "https://api.groq.com/openai/v1/chat/completions", key, model,
                    model.contains("qwen", ignoreCase = true), sample, emptyList(),
                )
                lastCode = code
                if (out.isNotEmpty()) {
                    success = out.values.first()
                    lines += "Groq ($model): OK (key ${index + 1}/${groqKeys.size}) → $success"
                    break
                }
            }
            if (success == null) lines += "Groq ($model): ล้มเหลว HTTP $lastCode (ลอง ${groqKeys.size} key)"
        }
        val fb = settingsStore.getGeminiConfig()
        if (fb.apiKeys.isEmpty() || fb.modelId.isBlank()) {
            lines += "Gemini: ยังไม่ได้ตั้งค่า"
        } else {
            var success: String? = null
            var lastGeminiCode = -1
            for ((index, key) in fb.apiKeys.withIndex()) {
                val out = callGemini(key, fb.modelId, sample, emptyList())
                lastGeminiCode = lastHttpCode
                if (out.isNotEmpty()) {
                    success = out.values.first()
                    lines += "Gemini (${fb.modelId}): OK (key ${index + 1}/${fb.apiKeys.size}) → $success"
                    break
                }
            }
            if (success == null) lines += "Gemini (${fb.modelId}): ล้มเหลว HTTP $lastGeminiCode (ลอง ${fb.apiKeys.size} key)"
        }
        lines.joinToString("\n")
    }
 

    /** Word explanations use the same Groq-first/Gemini-fallback provider path as subtitles. */
    suspend fun explainCue(cue: SubtitleCue): WordBreakdownResult = withContext(Dispatchers.IO) {
        val prompt = """Analyze this CJK dialogue line for a Thai learner without censoring slang:
"${cue.sourceText}"
Return strictly one JSON object with keys:
- "reading": romanization / pronunciation (Pinyin, Romaji, or Revised Romanization)
- "meaning_th": natural Thai translation
- "words": array of strings formatted as "คำศัพท์ (คำอ่าน) = ความหมายไทย"
Do not add markdown fences or text outside JSON.""".trimIndent()
        val raw = generateStructuredWithFallback(prompt)
        val obj = raw?.let { runCatching { json.parseToJsonElement(cleanJson(it)).jsonObject }.getOrNull() }
        val reading = obj?.get("reading")?.jsonPrimitive?.contentOrNull.orEmpty()
        val meaning = obj?.get("meaning_th")?.jsonPrimitive?.contentOrNull.orEmpty()
        val words = runCatching {
            obj?.get("words")?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
        }.getOrDefault(emptyList())
        WordBreakdownResult(
            reading = reading.ifBlank { cue.sourceText },
            meaningThai = meaning.ifBlank { cue.translatedText ?: "ไม่พบคำอธิบายจากโมเดล" },
            vocabList = words,
        )
    }

    /** Tries every configured Groq key first, then every Gemini key; returns only valid JSON. */
    private fun generateStructuredWithFallback(prompt: String): String? {
        val groqKeys = settingsStore.getParsedGroqKeys()
        val groqModel = settingsStore.getGroqModel()
        for (key in groqKeys) {
            val response = callGroqStructured(key, groqModel, prompt)
            if (isJsonObject(response)) return response
        }
        val gemini = settingsStore.getGeminiConfig()
        for (key in gemini.apiKeys) {
            val response = callGeminiStructured(key, gemini.modelId, prompt)
            if (isJsonObject(response)) return response
        }
        return null
    }

    private fun callGroqStructured(key: String, model: String, prompt: String): String? = runCatching {
        val body = buildJsonObject {
            put("model", model)
            if (model.contains("qwen", ignoreCase = true)) put("reasoning_effort", "none")
            put("temperature", 0.3)
            put("max_completion_tokens", 700)
            putJsonObject("response_format") { put("type", "json_object") }
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "user"); put("content", prompt) })
            })
        }.toString()
        val request = Request.Builder()
            .url("https://api.groq.com/openai/v1/chat/completions")
            .addHeader("Authorization", "Bearer $key")
            .post(body.toRequestBody(mediaType))
            .build()
        client.newCall(request).execute().use { response ->
            lastHttpCode = response.code
            if (!response.isSuccessful) return@runCatching null
            val raw = response.body?.string() ?: return@runCatching null
            json.parseToJsonElement(raw).jsonObject["choices"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
        }
    }.getOrNull()

    private fun callGeminiStructured(key: String, model: String, prompt: String): String? = runCatching {
        val body = buildJsonObject {
            putJsonArray("contents") {
                add(buildJsonObject {
                    putJsonArray("parts") { add(buildJsonObject { put("text", prompt) }) }
                })
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.3)
                put("responseMimeType", "application/json")
            }
        }.toString()
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .addHeader("x-goog-api-key", key)
            .post(body.toRequestBody(mediaType))
            .build()
        client.newCall(request).execute().use { response ->
            lastHttpCode = response.code
            if (!response.isSuccessful) return@runCatching null
            val raw = response.body?.string() ?: return@runCatching null
            json.parseToJsonElement(raw).jsonObject["candidates"]?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray?.firstOrNull()
                ?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
        }
    }.getOrNull()

    private fun isJsonObject(content: String?): Boolean = !content.isNullOrBlank() &&
        runCatching { json.parseToJsonElement(cleanJson(content)).jsonObject }.isSuccess

    private fun cleanJson(content: String): String =
        content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

    private fun callGemini(
        key: String,
        model: String,
        cues: List<SubtitleCue>,
        contextLines: List<String>
    ): Map<Int, String> = runCatching {
        val inputObj = buildJsonObject { cues.forEach { put(it.id.toString(), it.sourceText) } }.toString()
        val ctx = if (contextLines.isNotEmpty()) "Context:\n" + contextLines.takeLast(3).joinToString("\n") + "\n\n" else ""
        val prompt = settingsStore.getCustomPrompt() +
            "\nReturn valid JSON with identical keys only (same keys as the input object, values are Thai translations).\n\n" +
            ctx + inputObj
        val body = buildJsonObject {
            putJsonArray("contents") {
                add(buildJsonObject {
                    putJsonArray("parts") { add(buildJsonObject { put("text", prompt) }) }
                })
            }
            putJsonObject("generationConfig") {
                put("temperature", 0.4)
                put("responseMimeType", "application/json")
            }
        }.toString()
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .addHeader("x-goog-api-key", key)
            .post(body.toRequestBody(mediaType))
            .build()
        client.newCall(req).execute().use { resp ->
            lastHttpCode = resp.code
            if (!resp.isSuccessful) return@runCatching emptyMap()
            val raw = resp.body?.string() ?: return@runCatching emptyMap()
            val content = json.parseToJsonElement(raw).jsonObject["candidates"]
                ?.jsonArray?.firstOrNull()?.jsonObject?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject?.get("text")
                ?.jsonPrimitive?.contentOrNull ?: return@runCatching emptyMap()
            val cleaned = cleanJson(content)
            val parsed = json.parseToJsonElement(cleaned).jsonObject
            buildMap {
                for (cue in cues) {
                    val v = parsed[cue.id.toString()]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!v.isNullOrBlank() && refusalMarkers.none { v.lowercase().contains(it) }) put(cue.id, v)
                }
            }
        }
    }.getOrDefault(emptyMap())


    private fun callWithKeyRotation(
        keys: List<String>,
        counter: AtomicInteger,
        url: String,
        model: String,
        disableGroqReasoning: Boolean,
        cues: List<SubtitleCue>,
        contextLines: List<String>
    ): Map<Int, String> {
        val now = System.currentTimeMillis()
        val total = keys.size
        val startIdx = (counter.getAndIncrement() and Int.MAX_VALUE) % total

        for (attempt in 0 until total) {
            val key = keys[(startIdx + attempt) % total]
            val cooldownUntil = keyCooldownUntilMs[key] ?: 0L
            if (now < cooldownUntil && total > 1) continue

            val (httpCode, parsedMap) = executeSingleRequest(url, key, model, disableGroqReasoning, cues, contextLines)
            lastHttpCode = httpCode
            if (httpCode == 429) {
                // พักคีย์ที่ติด Rate Limit 60 วินาที แล้ววนไปลองคีย์ตัวถัดไปทันที
                keyCooldownUntilMs[key] = System.currentTimeMillis() + 60_000L
                continue
            }
            if (parsedMap.isNotEmpty()) return parsedMap
        }
        return emptyMap()
    }

    private fun executeSingleRequest(
        url: String,
        key: String,
        model: String,
        disableGroqReasoning: Boolean,
        cues: List<SubtitleCue>,
        contextLines: List<String>
    ): Pair<Int, Map<Int, String>> = runCatching {
        val inputObj = buildJsonObject { cues.forEach { put(it.id.toString(), it.sourceText) } }.toString()
        val ctx = if (contextLines.isNotEmpty()) "Context:\n" + contextLines.takeLast(3).joinToString("\n") + "\n\n" else ""
        // The user's custom prompt only sets style/tone; the JSON contract is always appended so parsing keeps working.
        val prompt = settingsStore.getCustomPrompt() +
            "\nReturn valid JSON with identical keys only (same keys as the input object, values are the Thai translations).\n\n" +
            ctx + inputObj

        val bodyJson = buildJsonObject {
            put("model", model)
            if (disableGroqReasoning) put("reasoning_effort", "none")
            put("temperature", 0.4)
            put("top_p", 0.8)
            put("max_completion_tokens", 1024)
            putJsonObject("response_format") { put("type", "json_object") }
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "user"); put("content", prompt) })
            })
        }.toString()

        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $key")
            .post(bodyJson.toRequestBody(mediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val code = resp.code
            if (!resp.isSuccessful) return Pair(code, emptyMap())
            val raw = resp.body?.string() ?: return Pair(code, emptyMap())
            val content = json.parseToJsonElement(raw).jsonObject["choices"]
                ?.jsonArray?.firstOrNull()?.jsonObject?.get("message")
                ?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull ?: return Pair(code, emptyMap())

            val cleaned = cleanJson(content)
            val parsed = json.parseToJsonElement(cleaned).jsonObject
            val valid = buildMap {
                for (c in cues) {
                    val v = parsed[c.id.toString()]?.jsonPrimitive?.contentOrNull?.trim()
                    if (!v.isNullOrBlank() && refusalMarkers.none { v.lowercase().contains(it) }) {
                        put(c.id, v)
                    }
                }
            }
            Pair(code, valid)
        }
    }.getOrDefault(Pair(-1, emptyMap()))
}
