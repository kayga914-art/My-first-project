package com.kayga.livingpet

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Catch the star: tap as many stars as you can in 30 seconds. */
@Composable
fun GameScreen(prefs: Prefs) {
    var left by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(prefs.highScore) }
    var x by remember { mutableFloatStateOf(0.5f) }
    var y by remember { mutableFloatStateOf(0.5f) }
    var round by remember { mutableIntStateOf(0) }

    LaunchedEffect(round) {
        if (round == 0) return@LaunchedEffect
        score = 0
        left = 30
        while (left > 0) { delay(1000); left-- }
        val now = SystemClock.uptimeMillis()
        if (score > best) { best = score; prefs.highScore = score }
        PetController.feel(Mood.HAPPY, now)
        PetController.perform(Act.DANCE, now)
    }

    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(prefs.tr("Qabo xiddigta", "Catch the star"), fontSize = 22.sp)
        Text(prefs.tr("Waqti: $left · Dhibco: $score · Ugu sarreeya: $best", "Time: $left · Score: $score · Best: $best"))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (left > 0) {
                Text("⭐", fontSize = 44.sp, modifier = Modifier
                    .offset(x = (maxWidth - 64.dp) * x, y = (maxHeight - 64.dp) * y)
                    .clickable {
                        score++
                        x = Random.nextFloat()
                        y = Random.nextFloat()
                        val now = SystemClock.uptimeMillis()
                        PetController.attention(now)
                        PetController.feel(Mood.HAPPY, now)
                        PetController.perform(Act.JUMP, now, 700)
                    })
            }
        }
        Pet(Modifier.fillMaxWidth().height(160.dp))
        Button(enabled = left == 0, onClick = { round++ }) { Text(prefs.tr("Bilow", "Start")) }
    }
}
