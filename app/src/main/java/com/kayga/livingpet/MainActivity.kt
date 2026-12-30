package com.kayga.livingpet

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope

enum class Screen { HOME, PET, CHAT, VOICE, GAMES, PET_SETTINGS, LANGUAGE, ANIMATION, PRIVACY, AI }

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf(Screen.HOME)
    private lateinit var assistant: Assistant

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        assistant = Assistant(this, lifecycleScope)
        PetController.energy = assistant.prefs.energy
        savedInstanceState?.getString("screen")?.let { screen = Screen.valueOf(it) } ?: openFrom(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF9D86FF), secondary = Color(0xFF5FE1FF),
                background = Color(0xFF12102A), surface = Color(0xFF1D1940), surfaceVariant = Color(0xFF27225A))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    private fun openFrom(intent: Intent) {
        intent.getStringExtra("screen")?.let { name -> Screen.entries.firstOrNull { it.name == name }?.let { screen = it } }
        // Used only by the automatic build test.
        if (BuildConfig.DEBUG && intent.getBooleanExtra("float", false)) startForegroundService(Intent(this, OverlayService::class.java))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", screen.name)
    }

    override fun onStart() { super.onStart(); OverlayService.appOpen = true }
    override fun onStop() { OverlayService.appOpen = false; assistant.pause(); super.onStop() }
    override fun onDestroy() { assistant.close(); super.onDestroy() }

    @Composable
    private fun App() {
        // Reading the language here redraws every label when it changes.
        var language by remember { mutableStateOf(assistant.prefs.language) }
        val context = LocalContext.current
        fun tr(so: String, en: String) = if (language == "so") so else en
        BackHandler(screen != Screen.HOME) { screen = Screen.HOME }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
            if (screen != Screen.HOME) {
                TextButton(onClick = { screen = Screen.HOME }, modifier = Modifier.padding(start = 8.dp)) {
                    Text("← " + tr("Bogga hore", "Home"))
                }
            }
            key(language) {
                when (screen) {
                    Screen.HOME -> HomeScreen(assistant.prefs) { screen = it }
                    Screen.PET -> PetScreen(assistant.prefs)
                    Screen.CHAT -> ChatScreen(assistant)
                    Screen.VOICE -> VoiceScreen(assistant)
                    Screen.GAMES -> GameScreen(assistant.prefs)
                    Screen.PET_SETTINGS -> PetSettings(assistant.prefs)
                    Screen.LANGUAGE -> LanguageSettings(assistant.prefs) { language = it }
                    Screen.ANIMATION -> AnimationSettings(assistant.prefs)
                    Screen.PRIVACY -> PrivacySettings(assistant)
                    Screen.AI -> AiSettings(assistant.prefs)
                }
            }
        }
    }
}
