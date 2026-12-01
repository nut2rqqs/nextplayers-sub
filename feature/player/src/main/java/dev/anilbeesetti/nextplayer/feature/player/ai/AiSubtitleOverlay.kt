package dev.anilbeesetti.nextplayer.feature.player.ai

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val SEEK_JUMP_THRESHOLD_MS = 1500L

/**
 * Draws AI subtitles (source + Thai) over the video and a small "AI" chip:
 * tap = on/off (first time also downloads the model), long-press = API key settings.
 * Does nothing when no [AiSubtitleProvider] is registered.
 */
@Composable
fun AiSubtitleOverlay(player: Player?, modifier: Modifier = Modifier) {
    val provider = AiSubtitleHook.provider ?: return
    val enabled by provider.enabled.collectAsState()
    val cues by provider.cues.collectAsState()
    val status by provider.status.collectAsState()
    var positionMs by remember { mutableLongStateOf(0L) }
    var showSettings by remember { mutableStateOf(false) }

    // Runs on the main thread (Compose), so reading Player here is safe. The provider receives
    // plain numbers and hands them to background coroutines through its own thread-safe mirror.
    LaunchedEffect(player) {
        var lastUri: Uri? = null
        var lastPos = 0L
        while (true) {
            val p = player?.currentPosition ?: 0L
            val uri = player?.currentMediaItem?.localConfiguration?.uri
            if (uri != lastUri) {
                lastUri = uri
                provider.onPosition(p) // so a resumed video starts AI subtitles at the right place
                provider.onMediaChanged(uri)
            } else if (abs(p - lastPos) > SEEK_JUMP_THRESHOLD_MS) {
                provider.onSeek(p)
            }
            lastPos = p
            positionMs = p
            provider.onPosition(p)
            delay(100L)
        }
    }

    val cue = remember(cues, positionMs) {
        cues.firstOrNull { positionMs in it.startMs..it.endMs }
    }

    Box(modifier.fillMaxSize()) {
        Text(
            text = if (enabled) "AI • $status" else "AI",
            color = Color.White,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 56.dp, start = 12.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .pointerInput(enabled) {
                    detectTapGestures(
                        onTap = { provider.setEnabled(!enabled) },
                        onLongPress = { showSettings = true },
                    )
                }
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )

        if (enabled && cue != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 48.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = cue.sourceText,
                    color = Color(0xFFE0E0E0),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
                if (!cue.translatedText.isNullOrBlank()) {
                    Text(
                        text = cue.translatedText,
                        color = Color(0xFFFFEB3B),
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    if (showSettings) {
        AiSettingsDialog(
            initial = provider.loadSettings(),
            onDismiss = { showSettings = false },
            onSave = {
                provider.saveSettings(it)
                showSettings = false
            },
        )
    }
}

@Composable
private fun AiSettingsDialog(
    initial: AiKeySettings,
    onDismiss: () -> Unit,
    onSave: (AiKeySettings) -> Unit,
) {
    var groq by remember { mutableStateOf(initial.groqKeys) }
    var fbKeys by remember { mutableStateOf(initial.fallbackKeys) }
    var fbModel by remember { mutableStateOf(initial.fallbackModel) }
    var fbUrl by remember { mutableStateOf(initial.fallbackUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ตั้งค่าซับ AI") },
        text = {
            Column {
                OutlinedTextField(
                    value = groq,
                    onValueChange = { groq = it },
                    label = { Text("Groq API keys (คั่นด้วย , )") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = fbKeys,
                    onValueChange = { fbKeys = it },
                    label = { Text("Fallback API keys") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = fbModel,
                    onValueChange = { fbModel = it },
                    label = { Text("Fallback model") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = fbUrl,
                    onValueChange = { fbUrl = it },
                    label = { Text("Fallback URL") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(AiKeySettings(groq, fbKeys, fbModel, fbUrl)) }) {
                Text("บันทึก")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    )
}
