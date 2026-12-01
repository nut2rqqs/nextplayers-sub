package dev.anilbeesetti.nextplayer.aisubs

import android.content.Context
import android.net.Uri
import dev.anilbeesetti.nextplayer.aisubs.asr.SenseVoicePipeline
import dev.anilbeesetti.nextplayer.aisubs.data.model.ModelDownloadManager
import dev.anilbeesetti.nextplayer.aisubs.data.settings.ApiKeySettingsStore
import dev.anilbeesetti.nextplayer.aisubs.data.translation.HybridGroqTranslator
import dev.anilbeesetti.nextplayer.aisubs.data.translation.MlKitOfflineTranslator
import dev.anilbeesetti.nextplayer.feature.player.ai.AiCue
import dev.anilbeesetti.nextplayer.feature.player.ai.AiKeySettings
import dev.anilbeesetti.nextplayer.feature.player.ai.AiSubtitleProvider
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * AI subtitle engine behind [AiSubtitleProvider]. Thread rules:
 * - UI calls arrive on the main thread and only pass plain numbers/URIs (never a Player).
 * - Heavy work (model load, ASR, translation) runs on background dispatchers.
 * - Background code reads the playback position only through [posMs].
 */
class AiSubtitleProviderImpl(context: Context) : AiSubtitleProvider {

    private val appContext = context.applicationContext

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            CoroutineExceptionHandler { _, e -> _status.value = "ข้อผิดพลาด: ${e.message ?: e.javaClass.simpleName}" },
    )

    private val settingsStore = ApiKeySettingsStore(appContext)
    private val modelDir = File(appContext.filesDir, "sensevoice").apply { mkdirs() }
    private val downloader = ModelDownloadManager(modelDir)
    private val translator = HybridGroqTranslator(
        settingsStore = settingsStore,
        offlineTranslator = MlKitOfflineTranslator(),
    )
    private val prefs = appContext.getSharedPreferences("ai_subs_ui", Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    private val _cues = MutableStateFlow<List<AiCue>>(emptyList())
    private val _status = MutableStateFlow("พร้อม")
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    override val cues: StateFlow<List<AiCue>> = _cues.asStateFlow()
    override val status: StateFlow<String> = _status.asStateFlow()

    private val posMs = AtomicLong(0L)

    @Volatile
    private var currentUri: Uri? = null
    private var pipeline: SenseVoicePipeline? = null
    private var startJob: Job? = null
    private var downloadJob: Job? = null

    override fun setEnabled(value: Boolean) {
        _enabled.value = value
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        if (value) {
            startForCurrent()
        } else {
            startJob?.cancel()
            pipeline?.resetForNewVideo()
            _cues.value = emptyList()
            _status.value = "ปิดอยู่"
        }
    }

    override fun onMediaChanged(uri: Uri?) {
        currentUri = uri
        startJob?.cancel()
        pipeline?.resetForNewVideo()
        _cues.value = emptyList()
        if (_enabled.value) startForCurrent()
    }

    override fun onSeek(positionMs: Long) {
        posMs.set(positionMs)
        if (_enabled.value) startForCurrent()
    }

    override fun onPosition(positionMs: Long) {
        posMs.set(positionMs)
    }

    override fun loadSettings() = AiKeySettings(
        groqKeys = settingsStore.getRawGroqKeysText(),
        fallbackKeys = settingsStore.getRawFallbackKeysText(),
        fallbackModel = settingsStore.getFallbackModel(),
        fallbackUrl = settingsStore.getFallbackEndpoint(),
    )

    override fun saveSettings(settings: AiKeySettings) {
        settingsStore.saveSettings(
            groqKeysRaw = settings.groqKeys,
            fallbackKeysRaw = settings.fallbackKeys,
            fallbackModel = settings.fallbackModel,
            fallbackUrl = settings.fallbackUrl,
        )
    }

    private fun startForCurrent() {
        val uri = currentUri ?: return
        if (uri.scheme != "content" && uri.scheme != "file") {
            _status.value = "รองรับเฉพาะไฟล์ในเครื่อง"
            return
        }
        if (!downloader.checkInstalled()) {
            startDownload()
            return
        }
        val startMs = posMs.get()
        startJob?.cancel()
        startJob = scope.launch {
            val p = ensurePipeline()
            p.startOrSeek(uri, startMs, srtFileFor(uri)) { posMs.get() }
        }
    }

    @Synchronized
    private fun ensurePipeline(): SenseVoicePipeline {
        pipeline?.let { return it }
        val p = SenseVoicePipeline(appContext, modelDir, translator, scope)
        pipeline = p
        scope.launch {
            p.cues.collect { list ->
                _cues.value = list.map { AiCue(it.startMs, it.endMs, it.sourceText, it.translatedText) }
            }
        }
        scope.launch { p.statusText.collect { _status.value = it } }
        return p
    }

    private fun startDownload() {
        if (downloadJob?.isActive == true) return
        _status.value = "กำลังดาวน์โหลดโมเดล..."
        downloadJob = scope.launch {
            val watcher = launch {
                downloader.state.collect { st ->
                    if (st.isDownloading) {
                        _status.value = "ดาวน์โหลดโมเดล ${st.progressPercent}%"
                    } else if (st.errorMessage != null) {
                        _status.value = st.errorMessage
                    }
                }
            }
            downloader.downloadSenseVoiceModel(
                onComplete = {
                    ensurePipeline().reloadModelIfAvailable()
                    if (_enabled.value) startForCurrent()
                },
            )
            watcher.cancel()
        }
    }

    private fun srtFileFor(uri: Uri): File {
        val dir = File(appContext.cacheDir, "ai_srt").apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(24)
        return File(dir, "$hash.srt")
    }

    private companion object {
        const val KEY_ENABLED = "enabled"
    }
}
