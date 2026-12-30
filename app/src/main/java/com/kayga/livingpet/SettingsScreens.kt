package com.kayga.livingpet

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, fontSize = 22.sp)
        content()
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}

/** Restart the floating window so a new size or speed takes effect. */
private fun refreshPet(context: android.content.Context) {
    if (OverlayService.running) context.startForegroundService(Intent(context, OverlayService::class.java))
}

@Composable
fun PetSettings(prefs: Prefs) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(prefs.petName) }
    var size by remember { mutableFloatStateOf(prefs.petSize.toFloat()) }
    Page(prefs.tr("Xayawaanka", "Pet settings")) {
        OutlinedTextField(name, { name = it.take(20); prefs.petName = name.ifBlank { "Nuur" } },
            label = { Text(prefs.tr("Magaca", "Name")) }, singleLine = true)
        Text(prefs.tr("Cabbirka markuu dul sabaynayo: ", "Floating size: ") + size.toInt())
        Slider(size, { size = it }, valueRange = 80f..220f,
            onValueChangeFinished = { prefs.petSize = size.toInt(); refreshPet(context) })
    }
}

@Composable
fun LanguageSettings(prefs: Prefs, onChange: (String) -> Unit) {
    var speak by remember { mutableStateOf(prefs.speak) }
    var cloud by remember { mutableStateOf(prefs.cloudVoice) }
    Page(prefs.tr("Luqadda", "Language")) {
        listOf("so" to "Af-Soomaali", "en" to "English").forEach { (code, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(prefs.language == code, onClick = { prefs.language = code; onChange(code) })
                Text(label)
            }
        }
        Toggle(prefs.tr("Jawaab cod ah", "Spoken answers"), speak) { speak = it; prefs.speak = it }
        Toggle(prefs.tr("Codka AI (Soomaali wanaagsan, wuxuu cunaa quota)", "AI voice (better Somali, uses quota)"), cloud) {
            cloud = it; prefs.cloudVoice = it
        }
    }
}

@Composable
fun AnimationSettings(prefs: Prefs) {
    var energy by remember { mutableIntStateOf(prefs.energy) }
    Page(prefs.tr("Dhaqdhaqaaqa", "Animation")) {
        Text(prefs.tr("Intee ayuu iskii u dhaqaaqaa?", "How much does it move on its own?"))
        listOf(prefs.tr("Deggan", "Calm"), prefs.tr("Caadi", "Normal"), prefs.tr("Firfircoon", "Very active")).forEachIndexed { i, label ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(energy == i, onClick = { energy = i; prefs.energy = i; PetController.energy = i })
                Text(label)
            }
        }
        var chatty by remember { mutableStateOf(prefs.chatty) }
        Toggle(prefs.tr("Kaligiis ha hadlo (qoraal yar)", "Let it speak up by itself (short text)"), chatty) { chatty = it; prefs.chatty = it }
        Pet(Modifier.fillMaxWidth().height(220.dp))
    }
}

@Composable
fun PrivacySettings(assistant: Assistant) {
    val prefs = assistant.prefs
    var remember_ by remember { mutableStateOf(prefs.remember) }
    var done by remember { mutableStateOf("") }
    Page(prefs.tr("Asturnaanta", "Privacy")) {
        Toggle(prefs.tr("Xasuuso wada sheekaysiga", "Remember conversations"), remember_) { remember_ = it; prefs.remember = it }
        Text(prefs.tr(
            "Sheekada iyo furaha API waxaa lagu kaydiyaa telefoonka oo sir ah (Android Keystore). Markaad AI la hadasho, qoraalka ama codkaaga iyo fariimihii u dambeeyay waxaa loo diraa Google. Qorshaha bilaashka ah Google wuu isticmaali karaa si uu adeeggiisa u wanaajiyo, markaa ha u sheegin sir.",
            "History and the API key are stored encrypted on the phone (Android Keystore). When you talk to the AI, your text or voice and recent messages are sent to Google. On the free tier Google may use them to improve its products, so do not share secrets."))
        Button(onClick = { assistant.clearHistory(); done = prefs.tr("Sheekadii waa la tirtiray", "History deleted") }) {
            Text(prefs.tr("Tirtir sheekada", "Delete history"))
        }
        OutlinedButton(onClick = { prefs.apiKey = ""; done = prefs.tr("Furaha waa la tirtiray", "Key deleted") }) {
            Text(prefs.tr("Tirtir furaha API", "Delete API key"))
        }
        Text(done, color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
fun AiSettings(prefs: Prefs) {
    val context = LocalContext.current
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(prefs.model) }
    var saved by remember { mutableStateOf(prefs.apiKey.isNotBlank()) }
    Page(prefs.tr("Xiriirka AI", "AI setup")) {
        Text(prefs.tr("1. Riix batoonka hoose. 2. Ku gal Google. 3. 'Create API key'. 4. Koobiyee furaha, halkan ku dheji, oo keydi.",
            "1. Press the button below. 2. Sign in with Google. 3. 'Create API key'. 4. Copy it, paste it here, save."))
        FilledTonalButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }) { Text(prefs.tr("Fur Google AI Studio", "Open Google AI Studio")) }
        OutlinedTextField(key, { key = it }, label = { Text("API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Button(enabled = key.isNotBlank(), onClick = { prefs.apiKey = key; key = ""; saved = true }) {
            Text(prefs.tr("Keydi", "Save"))
        }
        Text(if (saved) prefs.tr("✓ Fure waa la keydiyay", "✓ A key is saved") else prefs.tr("Fure ma jiro", "No key yet"))
        OutlinedTextField(model, { model = it.trim(); prefs.model = model }, label = { Text("Model") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
    }
}
