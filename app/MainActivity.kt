package com.polecudes.app

import android.graphics.Paint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { GameScreen() } }
    }
}

data class Word(val text: String, val hint: String)
data class Sector(val label: String, val value: Int) // value -1 = BANKROT

enum class Phase { SPIN, SPINNING, GUESS, WON, LOST }

val WORDS = listOf(
    Word("GAPLAŇ", "Haýwan"), Word("GOÝUN", "Haýwan"), Word("DÜÝE", "Haýwan"),
    Word("BÖRI", "Haýwan"), Word("TOWUK", "Guş / Haýwan"),
    Word("ALMA", "Miwe"), Word("ÜZÜM", "Miwe"), Word("GAWUN", "Miwe"),
    Word("GARBYZ", "Miwe"), Word("ANAR", "Miwe"), Word("ALYÇA", "Miwe"),
    Word("AŞGABAT", "Şäher"), Word("DAŞOGUZ", "Şäher"), Word("TÜRKMENABAT", "Şäher"),
    Word("PLOW", "Iýmit"), Word("ÇÖREK", "Iýmit"), Word("ŞORPA", "Iýmit"), Word("MANTY", "Iýmit"),
    Word("TELEFON", "Zat"), Word("KITAP", "Zat"), Word("MEKDEP", "Ýer"),
    Word("KOMPÝUTER", "Tehnika"), Word("GARAGUM", "Tebigat"), Word("ÝYLDYZ", "Tebigat")
)

val LETTERS = "ABÇDEÄFGHIJŽKLMNŇOÖPRSŞTUÜWYÝZ".toList()

val SECTORS = listOf(
    Sector("100", 100), Sector("250", 250), Sector("BANKROT", -1), Sector("150", 150),
    Sector("500", 500), Sector("200", 200), Sector("300", 300), Sector("1000", 1000)
)

val WHEEL_COLORS = listOf(
    Color(0xFF1E88E5), Color(0xFF43A047), Color(0xFF8E24AA), Color(0xFFF4511E)
)

@Composable
fun GameScreen() {
    val scope = rememberCoroutineScope()
    val rotation = remember { Animatable(0f) }

    var word by remember { mutableStateOf(WORDS.random()) }
    var guessed by remember { mutableStateOf(setOf<Char>()) }
    var score by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(5) }
    var phase by remember { mutableStateOf(Phase.SPIN) }
    var current by remember { mutableStateOf<Sector?>(null) }
    var message by remember { mutableStateOf("Çarhy aýla!") }
    var showDialog by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }

    fun spin() {
        if (phase != Phase.SPIN) return
        phase = Phase.SPINNING
        scope.launch {
            val k = SECTORS.indices.random()
            val s = 360f / SECTORS.size
            val d = (360f - (k * s + s / 2)) % 360f
            val c = rotation.value % 360f
            val delta = (d - c + 360f) % 360f
            rotation.animateTo(
                rotation.value + 360f * 5 + delta,
                tween(3500, easing = FastOutSlowInEasing)
            )
            val sec = SECTORS[k]
            current = sec
            if (sec.value < 0) {
                score = 0
                message = "BANKROT! Utuklaryň 0 boldy"
                phase = Phase.SPIN
            } else {
                message = "${sec.value} utuk! Harp sayla"
                phase = Phase.GUESS
            }
        }
    }

    fun pick(ch: Char) {
        if (phase != Phase.GUESS || ch in guessed) return
        guessed = guessed + ch
        val cnt = word.text.count { it == ch }
        if (cnt > 0) {
            score += (current?.value ?: 0) * cnt
            if (word.text.all { it in guessed }) {
                phase = Phase.WON
                message = "Ajaýyp! Sözi tapdyň!"
            } else {
                phase = Phase.SPIN
                message = "Dogry! $cnt sany \"$ch\". Ýene aýla"
            }
        } else {
            lives--
            if (lives <= 0) {
                phase = Phase.LOST
                message = "Utuldyň! Söz: ${word.text}"
            } else {
                phase = Phase.SPIN
                message = "\"$ch\" ýok. Ýene aýla"
            }
        }
    }

    fun guessWord(input: String) {
        if (phase != Phase.SPIN && phase != Phase.GUESS) return
        val answer = input.trim().uppercase()
        if (answer.isEmpty()) return
        if (answer == word.text) {
            val base = current?.value?.takeIf { it > 0 } ?: 100
            val left = word.text.count { it !in guessed }
            score += base * left
            guessed = guessed + word.text.toSet()
            phase = Phase.WON
            message = "Ajaýyp! Sözi doly tapdyň!"
        } else {
            lives--
            if (lives <= 0) {
                phase = Phase.LOST
                message = "Utuldyň! Söz: ${word.text}"
            } else {
                message = "Ýalňyş söz. Ýürek azaldy"
            }
        }
    }

    fun newGame() {
        word = WORDS.filter { it != word }.random()
        guessed = emptySet()
        score = 0
        lives = 5
        current = null
        message = "Çarhy aýla!"
        phase = Phase.SPIN
    }

    val paint = remember {
        Paint().apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF12122A))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Utuk: $score", color = Color(0xFFFFD54F), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("♥".repeat(lives), color = Color(0xFFEF5350), fontSize = 20.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text("Maslahat: ${word.hint}", color = Color(0xFFB0BEC5), fontSize = 16.sp)
        Spacer(Modifier.height(10.dp))

        val boxSize: Dp = if (word.text.length > 9) 26.dp else 34.dp
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            word.text.forEach { ch ->
                val show = ch in guessed || phase == Phase.LOST
                Box(
                    modifier = Modifier
                        .size(boxSize, boxSize + 8.dp)
                        .background(
                            if (ch in guessed) Color(0xFF2E7D32) else Color(0xFF263238),
                            RoundedCornerShape(6.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (show) Text(ch.toString(), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Canvas(Modifier.size(230.dp)) {
            val r = size.minDimension / 2 - 14.dp.toPx()
            val c = center
            val s = 360f / SECTORS.size
            paint.textSize = 12.sp.toPx()
            rotate(rotation.value, c) {
                SECTORS.forEachIndexed { i, sec ->
                    val col = if (sec.value < 0) Color(0xFFB71C1C) else WHEEL_COLORS[i % WHEEL_COLORS.size]
                    drawArc(
                        color = col, startAngle = -90f + i * s, sweepAngle = s, useCenter = true,
                        topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r)
                    )
                    drawArc(
                        color = Color.White, startAngle = -90f + i * s, sweepAngle = s, useCenter = true,
                        topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r),
                        style = Stroke(2f)
                    )
                    rotate(i * s + s / 2, c) {
                        drawContext.canvas.nativeCanvas.drawText(sec.label, c.x, c.y - r * 0.68f, paint)
                    }
                }
            }
            val pointer = Path().apply {
                moveTo(c.x - 12.dp.toPx(), 0f)
                lineTo(c.x + 12.dp.toPx(), 0f)
                lineTo(c.x, 26.dp.toPx())
                close()
            }
            drawPath(pointer, Color(0xFFFFD54F))
        }

        Spacer(Modifier.height(8.dp))
        Text(message, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))

        val ended = phase == Phase.WON || phase == Phase.LOST
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { if (ended) newGame() else spin() },
                enabled = ended || phase == Phase.SPIN,
                modifier = Modifier.weight(1f).height(50.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFFB300),
                    disabledContainerColor = Color(0xFF455A64)
                )
            ) {
                Text(
                    if (ended) "TÄZE OÝUN" else "ÇARHY AÝLA",
                    color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold
                )
            }
            Button(
                onClick = { showDialog = true },
                enabled = phase == Phase.SPIN || phase == Phase.GUESS,
                modifier = Modifier.weight(1f).height(50.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF43A047),
                    disabledContainerColor = Color(0xFF455A64)
                )
            ) {
                Text("SÖZI TAP", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))

        LETTERS.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { ch ->
                    val used = ch in guessed
                    val hit = used && ch in word.text
                    Button(
                        onClick = { pick(ch) },
                        enabled = phase == Phase.GUESS && !used,
                        modifier = Modifier.weight(1f).height(44.dp),
                        contentPadding = PaddingValues(0.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFFB300),
                            contentColor = Color.Black,
                            disabledContainerColor = when {
                                hit -> Color(0xFF2E7D32)
                                used -> Color(0xFF5D4037)
                                else -> Color(0xFF37474F)
                            },
                            disabledContentColor = Color.White
                        )
                    ) {
                        Text(ch.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Sözi ýaz") },
            text = {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDialog = false
                    guessWord(typed)
                    typed = ""
                }) { Text("Tassykla") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDialog = false
                    typed = ""
                }) { Text("Goý bolsun") }
            }
        )
    }
}
