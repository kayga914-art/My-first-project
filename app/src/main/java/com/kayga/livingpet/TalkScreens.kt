package com.kayga.livingpet

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ChatScreen(assistant: Assistant) {
    val prefs = assistant.prefs
    var draft by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(assistant.messages.size) {
        if (assistant.messages.isNotEmpty()) list.animateScrollToItem(assistant.messages.size - 1)
    }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Pet(Modifier.fillMaxWidth().height(110.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(assistant.messages) { m ->
                Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(shape = MaterialTheme.shapes.large,
                        color = if (m.fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                        Text(m.text, Modifier.widthIn(max = 280.dp).padding(12.dp))
                    }
                }
            }
        }
        if (assistant.status.isNotBlank()) Text(assistant.status, fontSize = 13.sp, color = MaterialTheme.colorScheme.secondary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(draft, { draft = it }, Modifier.weight(1f),
                placeholder = { Text(prefs.tr("Wax qor…", "Type…")) }, maxLines = 4)
            Button(enabled = draft.isNotBlank() && !assistant.busy, onClick = { assistant.send(draft); draft = "" }) {
                Text(prefs.tr("Dir", "Send"))
            }
        }
    }
}

@Composable
fun VoiceScreen(assistant: Assistant) {
    val prefs = assistant.prefs
    val context = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) assistant.startListening()
    }
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Pet(Modifier.fillMaxWidth().weight(1f))
        assistant.messages.lastOrNull()?.let { Text(it.text.take(300), textAlign = TextAlign.Center, maxLines = 6) }
        Text(assistant.status, color = MaterialTheme.colorScheme.secondary, textAlign = TextAlign.Center)
        if (denied) Text(prefs.tr("Ogolaanshaha makarafoonka fur: Settings > Apps > LIVING PET AI > Permissions.",
            "Allow the microphone: Settings > Apps > LIVING PET AI > Permissions."), textAlign = TextAlign.Center)
        Button(enabled = !assistant.busy, modifier = Modifier.fillMaxWidth().height(64.dp), onClick = {
            when {
                assistant.listening -> assistant.stopListening()
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> assistant.startListening()
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }) {
            Text(if (assistant.listening) prefs.tr("Jooji", "Stop") else prefs.tr("🎤 Hadal", "🎤 Speak"), fontSize = 20.sp)
        }
    }
}
