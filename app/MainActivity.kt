package com.polecudes.app

import android.content.Context
import android.graphics.Paint
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import kotlin.concurrent.thread

const val PORT = 5050
const val DISCOVERY_PORT = 5051

class MainActivity : ComponentActivity() {
    private val game = Game { gatewayIp() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { MaterialTheme { App(game) } }
    }

    @Suppress("DEPRECATION")
    private fun gatewayIp(): String? {
        return try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val g = wm.dhcpInfo.gateway
            if (g == 0) null
            else "${g and 0xff}.${(g shr 8) and 0xff}.${(g shr 16) and 0xff}.${(g shr 24) and 0xff}"
        } catch (e: Exception) {
            null
        }
    }

    override fun onDestroy() {
        game.closeNet()
        super.onDestroy()
    }
}

// ---------------- Maglumatlar ----------------

data class Word(val text: String, val hint: String)
data class Sector(val label: String, val value: Int) // value -1 = BANKROT

enum class Phase { SPIN, SPINNING, GUESS, END }
enum class Screen { MENU, LOBBY, GAME }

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

val BG = Color(0xFF12122A)
val GOLD = Color(0xFFFFD54F)
val GRAY = Color(0xFFB0BEC5)

fun localIps(): List<String> {
    return try {
        val list = NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()
        list.flatMap { ni ->
            if (!ni.isUp || ni.isLoopback) {
                emptyList()
            } else {
                ni.inetAddresses.toList()
                    .filter { it is Inet4Address && !it.isLoopbackAddress }
                    .map { it.hostAddress ?: "" }
            }
        }.filter { it.isNotEmpty() }
            .sortedBy { if (it.startsWith("192.168")) 0 else 1 }
    } catch (e: Exception) {
        emptyList()
    }
}

// ---------------- Tor (Wi-Fi socket) ----------------

class Net(private val onEvent: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val sender = Executors.newSingleThreadExecutor()

    @Volatile private var socket: Socket? = null
    @Volatile private var server: ServerSocket? = null
    @Volatile private var out: DataOutputStream? = null
    @Volatile private var udp: DatagramSocket? = null
    @Volatile private var announcing = false
    @Volatile private var closed = false

    private fun post(m: String) {
        if (closed) return
        main.post { if (!closed) onEvent(m) }
    }

    fun host(port: Int) {
        thread {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(port))
                server = ss
                post("#WAIT")
                announce(port)
                val s = ss.accept()
                announcing = false
                ss.close()
                serve(s)
            } catch (e: Exception) {
                post("#FAIL|" + (e.message ?: "nämälim ýalňyşlyk"))
            }
        }
    }

    fun join(ip: String, port: Int) {
        thread {
            try {
                val s = Socket()
                s.connect(InetSocketAddress(ip, port), 8000)
                serve(s)
            } catch (e: Exception) {
                post("#FAIL|" + (e.message ?: "nämälim ýalňyşlyk"))
            }
        }
    }

    // Host özüni Wi-Fi-da ýaýradýar (UDP broadcast)
    private fun announce(port: Int) {
        announcing = true
        thread {
            var ds: DatagramSocket? = null
            try {
                ds = DatagramSocket()
                ds.broadcast = true
                val data = "POLECUDES|$port".toByteArray()
                while (announcing && !closed) {
                    val targets = mutableSetOf("255.255.255.255")
                    try {
                        NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { ni ->
                            if (ni.isUp && !ni.isLoopback) {
                                ni.interfaceAddresses.forEach { ia ->
                                    ia.broadcast?.hostAddress?.let { targets.add(it) }
                                }
                            }
                        }
                    } catch (e: Exception) {
                    }
                    for (t in targets) {
                        try {
                            ds.send(DatagramPacket(data, data.size, InetAddress.getByName(t), DISCOVERY_PORT))
                        } catch (e: Exception) {
                        }
                    }
                    Thread.sleep(1000)
                }
            } catch (e: Exception) {
            } finally {
                try { ds?.close() } catch (e: Exception) { }
            }
        }
    }

    private fun tryConnect(ip: String, port: Int, timeout: Int): Socket? {
        val s = Socket()
        return try {
            s.connect(InetSocketAddress(ip, port), timeout)
            s
        } catch (e: Exception) {
            try { s.close() } catch (e2: Exception) { }
            null
        }
    }

    // Awto birikme: ilki gateway (hotspot), soň UDP broadcast
    fun autoJoin(port: Int, gateway: String?) {
        thread {
            try {
                var s: Socket? = null
                if (gateway != null) s = tryConnect(gateway, port, 2000)
                if (s == null && !closed) {
                    val ds = DatagramSocket(null)
                    ds.reuseAddress = true
                    ds.bind(InetSocketAddress(DISCOVERY_PORT))
                    ds.soTimeout = 1000
                    udp = ds
                    val buf = ByteArray(64)
                    var found: String? = null
                    var tries = 0
                    while (!closed && tries < 20 && found == null) {
                        try {
                            val pk = DatagramPacket(buf, buf.size)
                            ds.receive(pk)
                            val txt = String(pk.data, 0, pk.length)
                            if (txt.startsWith("POLECUDES|")) found = pk.address.hostAddress
                        } catch (e: SocketTimeoutException) {
                            tries++
                        }
                    }
                    try { ds.close() } catch (e: Exception) { }
                    if (found != null) s = tryConnect(found, port, 8000)
                }
                if (s == null) post("#FAIL|Host tapylmady. Hotspot-a birikdigiňi we host-yň OÝUN DÖRET basandygyny barla")
                else serve(s)
            } catch (e: Exception) {
                post("#FAIL|" + (e.message ?: "nämälim ýalňyşlyk"))
            }
        }
    }

    private fun serve(s: Socket) {
        socket = s
        s.tcpNoDelay = true
        out = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
        val inp = DataInputStream(BufferedInputStream(s.getInputStream()))
        post("#CONNECTED")
        try {
            while (true) {
                post(inp.readUTF())
            }
        } catch (e: Exception) {
            post("#LOST")
        }
    }

    fun send(m: String) {
        try {
            sender.execute {
                try {
                    out?.writeUTF(m)
                    out?.flush()
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
        }
    }

    fun close() {
        closed = true
        announcing = false
        thread {
            try { udp?.close() } catch (e: Exception) { }
            try { socket?.close() } catch (e: Exception) { }
            try { server?.close() } catch (e: Exception) { }
        }
        sender.shutdown()
    }
}

// ---------------- Oýun mantygy ----------------

class Game(private val gateway: () -> String?) {
    var screen by mutableStateOf(Screen.MENU)
    var multi by mutableStateOf(false)
    var me by mutableIntStateOf(0)
    var hosting by mutableStateOf(false)
    var peerGone by mutableStateOf(false)
    var netStatus by mutableStateOf("")
    var hostIps by mutableStateOf(listOf<String>())

    var word by mutableStateOf(WORDS[0])
    var guessed by mutableStateOf(setOf<Char>())
    val scores = mutableStateListOf(0, 0)
    val lives = mutableStateListOf(5, 5)
    var turn by mutableIntStateOf(0)
    var phase by mutableStateOf(Phase.SPIN)
    var current by mutableStateOf<Sector?>(null)
    var message by mutableStateOf("Çarhy aýla!")
    var spinK by mutableIntStateOf(0)
    var spinId by mutableIntStateOf(0)

    private var net: Net? = null

    val myTurn: Boolean get() = !multi || turn == me

    fun who(p: Int): String = if (p == me) "Sen" else "Dost"

    private fun turnMsg(): String =
        if (!multi) "Çarhy aýla" else if (turn == me) "Seniň gezegiň, çarhy aýla" else "Dostuň gezegi"

    private fun nextTurn() {
        if (multi) turn = 1 - turn
    }

    fun startRound(idx: Int) {
        word = WORDS[idx % WORDS.size]
        guessed = emptySet()
        scores[0] = 0
        scores[1] = 0
        lives[0] = 5
        lives[1] = 5
        turn = 0
        current = null
        spinId = 0
        peerGone = false
        phase = Phase.SPIN
        message = if (!multi) "Çarhy aýla!" else turnMsg()
    }

    private fun randomIndex(): Int {
        var i = WORDS.indices.random()
        var tries = 0
        while (WORDS[i] == word && tries < 10) {
            i = WORDS.indices.random()
            tries++
        }
        return i
    }

    fun startSingle() {
        closeNet()
        multi = false
        me = 0
        hosting = false
        screen = Screen.GAME
        startRound(randomIndex())
    }

    fun newRound() {
        if (multi && me != 0) return
        val idx = randomIndex()
        if (multi) net?.send("NEW|$idx")
        startRound(idx)
    }

    // ----- Lobby / tor -----

    fun openLobby() {
        closeNet()
        multi = false
        hosting = false
        netStatus = ""
        hostIps = emptyList()
        screen = Screen.LOBBY
    }

    fun hostGame() {
        closeNet()
        multi = true
        me = 0
        hosting = true
        hostIps = localIps()
        netStatus = "Dost garaşylýar..."
        net = Net { onNet(it) }.also { it.host(PORT) }
    }

    fun autoJoin() {
        closeNet()
        multi = true
        me = 1
        hosting = false
        netStatus = "Host gözlenýär (20 sekunda çenli)..."
        net = Net { onNet(it) }.also { it.autoJoin(PORT, gateway()) }
    }

    fun refreshIps() {
        hostIps = localIps()
    }

    fun joinGame(ip: String) {
        if (ip.isBlank()) {
            netStatus = "Dostuň IP-sini ýaz"
            return
        }
        closeNet()
        multi = true
        me = 1
        hosting = false
        netStatus = "Birigilýär..."
        net = Net { onNet(it) }.also { it.join(ip.trim(), PORT) }
    }

    fun closeNet() {
        net?.close()
        net = null
    }

    fun backToMenu() {
        closeNet()
        multi = false
        me = 0
        hosting = false
        peerGone = false
        screen = Screen.MENU
    }

    private fun onNet(m: String) {
        if (m.startsWith("#")) {
            when {
                m == "#WAIT" -> netStatus = "Dost garaşylýar..."
                m == "#CONNECTED" -> {
                    if (me == 0) {
                        val i = randomIndex()
                        net?.send("START|$i")
                        screen = Screen.GAME
                        startRound(i)
                    } else {
                        netStatus = "Birikdi! Oýun başlaýar..."
                    }
                }
                m == "#LOST" -> {
                    if (screen == Screen.GAME) {
                        peerGone = true
                        phase = Phase.END
                        message = "Dost aýryldy"
                    } else {
                        netStatus = "Birikme kesildi"
                    }
                }
                m.startsWith("#FAIL") -> netStatus = "Birigip bolmady: " + m.substringAfter('|')
            }
            return
        }
        val sep = m.indexOf('|')
        if (sep < 0) return
        val cmd = m.substring(0, sep)
        val arg = m.substring(sep + 1)
        when (cmd) {
            "START", "NEW" -> {
                val idx = arg.toIntOrNull() ?: return
                screen = Screen.GAME
                startRound(idx)
            }
            "SPIN" -> {
                if (phase == Phase.SPINNING) spinDone(spinId)
                val k = arg.toIntOrNull() ?: return
                if (turn != me) doSpin(k)
            }
            "PICK" -> {
                if (phase == Phase.SPINNING) spinDone(spinId)
                if (turn != me && arg.isNotEmpty()) doPick(arg[0])
            }
            "WORD" -> {
                if (phase == Phase.SPINNING) spinDone(spinId)
                if (turn != me) doWord(arg)
            }
        }
    }

    // ----- Oýun hereketleri -----

    fun spin() {
        if (phase != Phase.SPIN || !myTurn) return
        val k = SECTORS.indices.random()
        if (multi) net?.send("SPIN|$k")
        doSpin(k)
    }

    private fun doSpin(k: Int) {
        if (phase != Phase.SPIN) return
        spinK = k
        spinId += 1
        phase = Phase.SPINNING
        message = "Çarh aýlanýar..."
    }

    fun spinDone(id: Int) {
        if (id != spinId || phase != Phase.SPINNING) return
        val sec = SECTORS[spinK]
        current = sec
        if (sec.value < 0) {
            val p = turn
            scores[p] = 0
            nextTurn()
            phase = Phase.SPIN
            val head = if (!multi) "BANKROT! Utuklaryň 0 boldy"
            else if (p == me) "BANKROT! Utugyň 0 boldy" else "Dost BANKROT düşdi"
            message = head + ". " + turnMsg()
        } else {
            phase = Phase.GUESS
            message = if (!multi || turn == me) "${sec.value} utuk! Harp saýla"
            else "Dost harp saýlaýar (${sec.value} utuk)"
        }
    }

    fun pick(ch: Char) {
        if (phase != Phase.GUESS || !myTurn || ch in guessed) return
        if (multi) net?.send("PICK|$ch")
        doPick(ch)
    }

    private fun doPick(ch: Char) {
        if (phase != Phase.GUESS || ch in guessed) return
        guessed = guessed + ch
        val cnt = word.text.count { it == ch }
        if (cnt > 0) {
            scores[turn] = scores[turn] + (current?.value ?: 0) * cnt
            if (word.text.all { it in guessed }) {
                finish()
            } else {
                phase = Phase.SPIN
                val head = if (!multi) "Dogry! $cnt sany \"$ch\""
                else "${who(turn)}: \"$ch\" dogry, $cnt sany"
                message = head + ". " + turnMsg()
            }
        } else {
            wrong("\"$ch\" ýok")
        }
    }

    fun guessWord(input: String) {
        if ((phase != Phase.SPIN && phase != Phase.GUESS) || !myTurn) return
        val a = input.trim().uppercase()
        if (a.isEmpty()) return
        if (multi) net?.send("WORD|$a")
        doWord(a)
    }

    private fun doWord(a: String) {
        if (phase != Phase.SPIN && phase != Phase.GUESS) return
        if (a == word.text) {
            val base = current?.value?.takeIf { it > 0 } ?: 100
            val left = word.text.count { it !in guessed }
            scores[turn] = scores[turn] + base * left
            guessed = guessed + word.text.toSet()
            finish()
        } else {
            wrong("Ýalňyş söz")
        }
    }

    private fun wrong(reason: String) {
        val p = turn
        lives[p] = lives[p] - 1
        if (lives[p] <= 0) {
            phase = Phase.END
            message = if (!multi) "Utuldyň! Söz: ${word.text}"
            else if (p == me) "Ýüreklerň gutardy, Dost ýeňdi! Söz: ${word.text}"
            else "Dostuň ýürekleri gutardy, sen ýeňdiň! Söz: ${word.text}"
            return
        }
        phase = Phase.SPIN
        nextTurn()
        message = reason + ". " + turnMsg()
    }

    private fun finish() {
        phase = Phase.END
        message = if (!multi) {
            "Ajaýyp! Sözi tapdyň!"
        } else {
            val a = scores[me]
            val b = scores[1 - me]
            if (a > b) "Söz tapyldy! Sen ýeňdiň: $a - $b"
            else if (a < b) "Söz tapyldy! Dost ýeňdi: $b - $a"
            else "Deňme-deň: $a - $b"
        }
    }
}

// ---------------- Ekranlar ----------------

@Composable
fun App(game: Game) {
    BackHandler(enabled = game.screen != Screen.MENU) { game.backToMenu() }
    when (game.screen) {
        Screen.MENU -> MenuScreen(game)
        Screen.LOBBY -> LobbyScreen(game)
        Screen.GAME -> GameScreen(game)
    }
}

@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFFFB300),
    textColor: Color = Color.Black,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            disabledContainerColor = Color(0xFF455A64)
        )
    ) {
        Text(
            text,
            color = if (enabled) textColor else Color(0xFFCFD8DC),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun MenuScreen(game: Game) {
    Column(
        modifier = Modifier.fillMaxSize().background(BG).safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("POLEÇUDES", color = GOLD, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Sözi tap, utuk ýygna!", color = GRAY, fontSize = 15.sp)
        Spacer(Modifier.height(32.dp))
        BigButton("TEK OÝUN", Modifier.fillMaxWidth()) { game.startSingle() }
        Spacer(Modifier.height(12.dp))
        BigButton("DOST BILEN (WI-FI)", Modifier.fillMaxWidth(), color = Color(0xFF43A047), textColor = Color.White) {
            game.openLobby()
        }
    }
}

@Composable
fun LobbyScreen(game: Game) {
    var ip by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().background(BG).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Wi-Fi bilen oýna", color = GOLD, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(
            "1) Biriniň telefonynda Hotspot açylýar.\n" +
                "2) Beýleki telefon şol hotspot-a birigýär.\n" +
                "3) Hotspot açan \"OÝUN DÖRET\" basýar.\n" +
                "4) Beýlekisi \"AWTO GOŞUL\" basýar, host özi tapylýar.",
            color = GRAY, fontSize = 14.sp
        )
        Spacer(Modifier.height(16.dp))

        BigButton("OÝUN DÖRET", Modifier.fillMaxWidth()) { game.hostGame() }
        if (game.hosting) {
            Spacer(Modifier.height(8.dp))
            Text("Dost \"AWTO GOŞUL\" bassyn.", color = Color.White, fontSize = 15.sp)
            if (game.hostIps.isNotEmpty()) {
                Text("(Awto işlemese IP: " + game.hostIps.joinToString("   ") + ")", color = GOLD, fontSize = 14.sp)
            }
            Spacer(Modifier.height(6.dp))
            BigButton("IP-ni täzele", Modifier.fillMaxWidth(), color = Color(0xFF455A64), textColor = Color.White) {
                game.refreshIps()
            }
        }

        Spacer(Modifier.height(20.dp))
        BigButton("AWTO GOŞUL", Modifier.fillMaxWidth(), color = Color(0xFF43A047), textColor = Color.White) {
            game.autoJoin()
        }

        Spacer(Modifier.height(20.dp))
        Text("Awto tapmasa, IP-ni el bilen ýaz:", color = GRAY, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = ip,
            onValueChange = { v -> ip = v.filter { c -> c.isDigit() || c == '.' } },
            label = { Text("Dostuň IP-si", color = GRAY) },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        BigButton("IP BILEN GOŞUL", Modifier.fillMaxWidth(), color = Color(0xFF455A64), textColor = Color.White) {
            game.joinGame(ip)
        }

        Spacer(Modifier.height(12.dp))
        Text(game.netStatus, color = Color.White, fontSize = 15.sp)
        Spacer(Modifier.height(16.dp))
        BigButton("GAYTA", Modifier.fillMaxWidth(), color = Color(0xFF455A64), textColor = Color.White) {
            game.backToMenu()
        }
    }
}

@Composable
fun PlayerChip(name: String, score: Int, lives: Int, active: Boolean, modifier: Modifier) {
    Column(
        modifier = modifier
            .background(if (active) Color(0xFF2E3B73) else Color(0xFF1B1B38), RoundedCornerShape(10.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(name, color = if (active) GOLD else GRAY, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text("$score", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("♥".repeat(lives.coerceAtLeast(0)), color = Color(0xFFEF5350), fontSize = 14.sp)
    }
}

@Composable
fun GameScreen(game: Game) {
    val rotation = remember { Animatable(0f) }
    var showDialog by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }

    LaunchedEffect(game.spinId) {
        if (game.spinId > 0) {
            val id = game.spinId
            val k = game.spinK
            val s = 360f / SECTORS.size
            val d = (360f - (k * s + s / 2)) % 360f
            val c = rotation.value % 360f
            val delta = (d - c + 360f) % 360f
            rotation.animateTo(
                rotation.value + 360f * 5 + delta,
                tween(3500, easing = FastOutSlowInEasing)
            )
            game.spinDone(id)
        }
    }

    val paint = remember {
        Paint().apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }

    val phase = game.phase
    val ended = phase == Phase.END
    val canNew = !game.multi || (game.me == 0 && !game.peerGone)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BG)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { game.backToMenu() },
                contentPadding = PaddingValues(horizontal = 4.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = GRAY)
            ) { Text("← MENÝU", fontSize = 13.sp) }
            if (!game.multi) {
                Text("Utuk: ${game.scores[0]}", color = GOLD, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("♥".repeat(game.lives[0].coerceAtLeast(0)), color = Color(0xFFEF5350), fontSize = 20.sp)
            }
        }
        if (game.multi) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val a = game.me
                val b = 1 - game.me
                PlayerChip("Sen", game.scores[a], game.lives[a], game.turn == a && !ended, Modifier.weight(1f))
                PlayerChip("Dost", game.scores[b], game.lives[b], game.turn == b && !ended, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Maslahat: ${game.word.hint}", color = GRAY, fontSize = 16.sp)
        Spacer(Modifier.height(10.dp))

        val boxSize: Dp = if (game.word.text.length > 9) 26.dp else 34.dp
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            game.word.text.forEach { ch ->
                val show = ch in game.guessed || ended
                Box(
                    modifier = Modifier
                        .size(boxSize, boxSize + 8.dp)
                        .background(
                            if (ch in game.guessed) Color(0xFF2E7D32) else Color(0xFF263238),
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
            drawPath(pointer, GOLD)
        }

        Spacer(Modifier.height(8.dp))
        Text(game.message, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton(
                text = if (ended) "TÄZE OÝUN" else "ÇARHY AÝLA",
                modifier = Modifier.weight(1f),
                enabled = if (ended) canNew else (phase == Phase.SPIN && game.myTurn)
            ) { if (ended) game.newRound() else game.spin() }
            BigButton(
                text = "SÖZI TAP",
                modifier = Modifier.weight(1f),
                color = Color(0xFF43A047),
                textColor = Color.White,
                enabled = (phase == Phase.SPIN || phase == Phase.GUESS) && game.myTurn
            ) { showDialog = true }
        }
        if (ended && game.multi && game.me == 1 && !game.peerGone) {
            Spacer(Modifier.height(4.dp))
            Text("Täze oýuny host başladýar...", color = GRAY, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))

        LETTERS.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { ch ->
                    val used = ch in game.guessed
                    val hit = used && ch in game.word.text
                    Button(
                        onClick = { game.pick(ch) },
                        enabled = phase == Phase.GUESS && game.myTurn && !used,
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
                    game.guessWord(typed)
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
