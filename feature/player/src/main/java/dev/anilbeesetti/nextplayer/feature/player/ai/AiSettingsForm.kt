package dev.anilbeesetti.nextplayer.feature.player.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/**
 * API keys, model names and the custom translation prompt. Used both by the in-player AI panel
 * (inside a dialog) and by the main Settings screen, so both always show the same fields.
 */
@Composable
fun AiSettingsForm(
    provider: AiSubtitleProvider,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
) {
    val initial = remember { provider.loadSettings() }
    var groqKeys by remember { mutableStateOf(initial.groqKeys) }
    var groqModel by remember { mutableStateOf(initial.groqModel) }
    var fbKeys by remember { mutableStateOf(initial.fallbackKeys) }
    var fbModel by remember { mutableStateOf(initial.fallbackModel) }
    var fbUrl by remember { mutableStateOf(initial.fallbackUrl) }
    var prompt by remember { mutableStateOf(initial.customPrompt) }
    var showKeys by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    fun current() = AiKeySettings(
        groqKeys = groqKeys,
        groqModel = groqModel,
        fallbackKeys = fbKeys,
        fallbackModel = fbModel,
        fallbackUrl = fbUrl,
        customPrompt = prompt,
    )

    val keyTransformation = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Prompt แปลซับ (custom prompt)", style = MaterialTheme.typography.titleSmall)
        Text(
            "บอกสไตล์การแปลได้เลย เช่น \"แปลเป็นภาษาไทยพูดแบบสบาย ๆ คงชื่อเฉพาะตามต้นฉบับ\" " +
                "ระบบจะต่อกฎรูปแบบ JSON ให้เองอัตโนมัติ",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it; saved = false },
            label = { Text("Prompt") },
            minLines = 3,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { prompt = DEFAULT_AI_PROMPT; saved = false }) {
            Text("คืนค่า prompt เริ่มต้น")
        }

        Text("Groq", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = groqKeys,
            onValueChange = { groqKeys = it; saved = false },
            label = { Text("Groq API keys (คั่นด้วย , )") },
            visualTransformation = keyTransformation,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = groqModel,
            onValueChange = { groqModel = it; saved = false },
            label = { Text("Groq model") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text("Fallback (เช่น OpenRouter)", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = fbKeys,
            onValueChange = { fbKeys = it; saved = false },
            label = { Text("Fallback API keys") },
            visualTransformation = keyTransformation,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = fbModel,
            onValueChange = { fbModel = it; saved = false },
            label = { Text("Fallback model") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = fbUrl,
            onValueChange = { fbUrl = it; saved = false },
            label = { Text("Fallback URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { showKeys = !showKeys }) {
            Text(if (showKeys) "ซ่อน key" else "แสดง key")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                provider.saveSettings(current())
                saved = true
                onDone()
            }) { Text("บันทึก") }
            OutlinedButton(onClick = {
                provider.saveSettings(current())
                provider.retranslate()
                saved = true
                onDone()
            }) { Text("บันทึก + แปลคลิปนี้ใหม่") }
        }
        if (saved) {
            Text("บันทึกแล้ว", style = MaterialTheme.typography.bodySmall)
        }
    }
}
