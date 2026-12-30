package com.kayga.livingpet

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

@Composable
fun Pet(modifier: Modifier) {
    AndroidView(factory = { PetView(it, roam = true) }, modifier = modifier)
}

@Composable
fun HomeScreen(prefs: Prefs, go: (Screen) -> Unit) {
    val context = LocalContext.current
    var floating by remember { mutableStateOf(OverlayService.running) }
    LaunchedEffect(Unit) { while (true) { floating = OverlayService.running; delay(500) } }

    fun startPet() { context.startForegroundService(Intent(context, OverlayService::class.java)) }
    // The notification is optional: the pet starts whether or not it is allowed.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startPet() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("LIVING PET AI", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
        Pet(Modifier.fillMaxWidth().height(220.dp))
        Text(prefs.petName, fontSize = 18.sp)
        Button(onClick = {
            when {
                floating -> context.stopService(Intent(context, OverlayService::class.java))
                !Settings.canDrawOverlays(context) -> context.startActivity(Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                Build.VERSION.SDK_INT >= 33 -> notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> startPet()
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Text(if (floating) prefs.tr("Qari xayawaanka dul sabaynaya", "Hide floating pet")
                 else prefs.tr("Sii daa dusha apps-ka", "Let it float over apps"))
        }
        Text(prefs.tr("Marka hore ogolow 'Appear on top', ku soo noqo, oo mar kale riix. Taabo: falcelin · Laba jeer: cod · Hayn dheer: hurdo · Jiid: dhaqaaji.",
            "First allow 'Appear on top', come back, press again. Tap: react · Double tap: voice · Hold: sleep · Drag: move."), fontSize = 12.sp)
        val items = listOf(
            Screen.PET to prefs.tr("Qolka ciyaarta", "Pet room"), Screen.CHAT to prefs.tr("Sheeko qoraal", "AI Chat"),
            Screen.VOICE to prefs.tr("Cod", "Voice"), Screen.GAMES to prefs.tr("Ciyaaro", "Games"),
            Screen.PET_SETTINGS to prefs.tr("Xayawaanka", "Pet settings"), Screen.LANGUAGE to prefs.tr("Luqadda", "Language"),
            Screen.ANIMATION to prefs.tr("Dhaqdhaqaaqa", "Animation"), Screen.PRIVACY to prefs.tr("Asturnaanta", "Privacy"),
            Screen.AI to prefs.tr("Xiriirka AI", "AI setup"))
        items.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (screen, label) ->
                    FilledTonalButton(onClick = { go(screen) }, modifier = Modifier.weight(1f).height(52.dp)) { Text(label) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun PetScreen(prefs: Prefs) {
    fun act(a: Act, mood: Mood = Mood.HAPPY) {
        val now = SystemClock.uptimeMillis()
        PetController.attention(now)
        PetController.feel(mood, now)
        PetController.perform(a, now)
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pet(Modifier.fillMaxWidth().weight(1f))
        val buttons: List<Pair<String, () -> Unit>> = listOf(
            prefs.tr("Soco", "Walk") to { act(Act.WALK) },
            prefs.tr("Bood", "Jump") to { act(Act.JUMP) },
            prefs.tr("Fadhiiso", "Sit") to { act(Act.SIT) },
            prefs.tr("Seexo", "Sleep") to { act(Act.SLEEP, Mood.NEUTRAL) },
            prefs.tr("Ciyaar", "Play") to { act(Act.PLAY) },
            prefs.tr("Qoob-ka", "Dance") to { act(Act.DANCE) },
            prefs.tr("Farxad", "Happy") to { act(Act.IDLE, Mood.HAPPY) },
            prefs.tr("Murugo", "Sad") to { act(Act.IDLE, Mood.SAD) },
            prefs.tr("Yaab", "Surprise") to { act(Act.IDLE, Mood.SURPRISED) })
        buttons.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (label, onClick) ->
                    FilledTonalButton(onClick = onClick, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(4.dp)) { Text(label) }
                }
            }
        }
    }
}
