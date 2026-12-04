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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.concurrent.thread

const val PORT = 5050
const val DISCOVERY_PORT = 5051
const val MAX_PLAYERS = 4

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
val CYAN = Color(0xFF7FE3FF)

val NODES = listOf(
    0.08f to 0.10f, 0.86f to 0.07f, 0.94f to 0.28f, 0.74f to 0.36f, 0.10f to 0.52f,
    0.90f to 0.60f, 0.22f to 0.80f, 0.68f to 0.90f, 0.48f to 0.68f, 0.95f to 0.86f
)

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

// ---------------- Tor (Wi-Fi socket, host = merkez) ----------------

class Conn(val id: Int, val socket: Socket, val out: DataOutputStream)

class Net(private val onEvent: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val sender = Executors.newSingleThreadExecutor()
    private val conns = CopyOnWriteArrayList<Conn>()

    @Volatile private var server: ServerSocket? = null
    @Volatile private var udp: DatagramSocket? = null
    @Volatile private var announcing = false
    @Volatile private var accepting = false
    @Volatile private var closed = false

    private fun post(m: String) {
        if (closed) return
        main.post { if (!closed) onEvent(m) }
    }

    fun ids(): List<Int> = conns.map { it.id }.sorted()
    fun count(): Int = conns.size

    // ----- HOST -----

    fun host(port: Int) {
        accepting = true
        thread {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(port))
                server = ss
                post("#WAIT")
                announce(port)
                while (accepting && !closed) {
                    val s = ss.accept()
                    admit(s)
                }
            } catch (e: Exception) {
                if (accepting && !closed) post("#FAIL|" + (e.message ?: "nämälim ýalňyşlyk"))
            }
        }
    }

    private fun admit(s: Socket) {
        val used = conns.map { it.id }
        val id = (1 until MAX_PLAYERS).firstOrNull { it !in used }
        try {
            s.tcpNoDelay = true
            val o = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
            if (id == null) {
                o.writeUTF("FULL|0")
                o.flush()
                s.close()
                return
            }
            val c = Conn(id, s, o)
            conns.add(c)
            post("#JOIN|$id")
            thread { readLoop(c) }
        } catch (e: Exception) {
            try { s.close() } catch (e2: Exception) { }
        }
    }

    private fun readLoop(c: Conn) {
        try {
            val inp = DataInputStream(BufferedInputStream(c.socket.getInputStream()))
            while (true) {
                post("@${c.id}|" + inp.readUTF())
            }
        } catch (e: Exception) {
            conns.remove(c)
            try { c.socket.close() } catch (e2: Exception) { }
            post("#LEFT|${c.id}")
        }
    }

    // oýun başlanda täze goşulmagy ýapýar
    fun lock() {
        accepting = false
        announcing = false
        thread {
            try { server?.close() } catch (e: Exception) { }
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

    // ----- KLIENT -----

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
        s.tcpNoDelay = true
        val c = Conn(0, s, DataOutputStream(BufferedOutputStream(s.getOutputStream())))
        conns.add(c)
        post("#CONNECTED")
        try {
            val inp = DataInputStream(BufferedInputStream(s.getInputStream()))
            while (true) {
                post(inp.readUTF())
            }
        } catch (e: Exception) {
            post("#LOST")
        }
    }

    // ----- Ibermek -----

    private fun write(c: Conn, m: String) {
        try {
            sender.execute {
                try {
                    c.out.writeUTF(m)
                    c.out.flush()
                } catch (e: Exception) {
                }
            }
        } catch (e: Exception) {
        }
    }

    fun send(m: String) {
        for (c in conns) write(c, m)
    }

    fun sendTo(id: Int, m: String) {
        conns.firstOrNull { it.id == id }?.let { write(it, m) }
    }

    fun relay(m: String, exceptId: Int) {
        for (c in conns) if (c.id != exceptId) write(c, m)
    }

    fun close() {
        closed = true
        announcing = false
        accepting = false
        thread {
            try { udp?.close() } catch (e: Exception) { }
            try { server?.close() } catch (e: Exception) { }
            for (c in conns) {
                try { c.socket.close() } catch (e: Exception) { }
            }
        }
        sender.shutdown()
    }
}

// ---------------- Oýun mantygy ----------------

class Game(private val gateway: () -> String?) {
    var screen by mutableStateOf(Screen.MENU)
    var multi by mutableStateOf(false)
    var me by mutableIntStateOf(0)
    var n by mutableIntStateOf(1)               // oýunçy sany
    var hosting by mutableStateOf(false)
    var inRoom by mutableStateOf(false)         // garaşmak otagy
    var lobbyCount by mutableIntStateOf(1)
    var hostGone by mutableStateOf(false)
    var netStatus by mutableStateOf("")
    var hostIps by mutableStateOf(listOf<String>())

    var word by mutableStateOf(WORDS[0])
    var guessed by mutableStateOf(setOf<Char>())
    val scores = mutableStateListOf(0, 0, 0, 0)
    val lives = mutableStateListOf(5, 5, 5, 5)
    val gone = mutableStateListOf(false, false, false, false)
    var turn by mutableIntStateOf(0)
    var phase by mutableStateOf(Phase.SPIN)
    var current by mutableStateOf<Sector?>(null)
    var message by mutableStateOf("Çarhy aýla!")
    var spinK by mutableIntStateOf(0)
    var spinId by mutableIntStateOf(0)

    private var net: Net? = null
    private val idToIdx = mutableMapOf<Int, Int>()

    val myTurn: Boolean get() = !multi || turn == me

    fun label(p: Int): String = if (p == me) "Sen" else "${p + 1}-nji oýunçy"

    fun alive(p: Int): Boolean = !gone[p] && lives[p] > 0

    private fun aliveCount(): Int = (0 until n).count { alive(it) }

    private fun turnMsg(): String =
        if (!multi) "Çarhy aýla" else if (turn == me) "Seniň gezegiň, çarhy aýla" else "${turn + 1}-nji oýunçynyň gezegi"

    private fun nextTurn() {
        if (!multi) return
        var t = turn
        for (i in 0 until n) {
            t = (t + 1) % n
            if (alive(t)) {
                turn = t
                return
            }
        }
    }

    fun startRound(idx: Int) {
        word = WORDS[idx % WORDS.size]
        guessed = emptySet()
        for (k in 0 until MAX_PLAYERS) {
            scores[k] = 0
            lives[k] = 5
        }
        current = null
        spinId = 0
        hostGone = false
        phase = Phase.SPIN
        turn = (0 until n).firstOrNull { !gone[it] } ?: 0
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
        n = 1
        hosting = false
        inRoom = false
        for (k in 0 until MAX_PLAYERS) gone[k] = false
        screen = Screen.GAME
        startRound(randomIndex())
    }

    fun newRound() {
        if (multi && me != 0) return
        val idx = randomIndex()
        if (multi) net?.send("NEW|$idx")
        startRound(idx)
    }

    // ----- Lobby / garaşmak otagy -----

    fun openLobby() {
        closeNet()
        multi = false
        hosting = false
        inRoom = false
        lobbyCount = 1
        netStatus = ""
        hostIps = emptyList()
        screen = Screen.LOBBY
    }

    fun hostGame() {
        closeNet()
        multi = true
        me = 0
        hosting = true
        inRoom = true
        lobbyCount = 1
        hostIps = localIps()
        netStatus = "Dostlar garaşylýar..."
        net = Net { onNet(it) }.also { it.host(PORT) }
    }

    fun refreshIps() {
        hostIps = localIps()
    }

    fun autoJoin() {
        closeNet()
        multi = true
        me = 1
        hosting = false
        inRoom = false
        netStatus = "Host gözlenýär (20 sekunda çenli)..."
        net = Net { onNet(it) }.also { it.autoJoin(PORT, gateway()) }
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
        inRoom = false
        netStatus = "Birigilýär..."
        net = Net { onNet(it) }.also { it.join(ip.trim(), PORT) }
    }

    // Host oýuny başladýar
    fun startGame() {
        val nt = net ?: return
        if (!hosting) return
        val ids = nt.ids()
        if (ids.isEmpty()) return
        nt.lock()
        idToIdx.clear()
        n = 1 + ids.size
        me = 0
        for (k in 0 until MAX_PLAYERS) gone[k] = false
        val w = randomIndex()
        ids.forEachIndexed { pos, id ->
            idToIdx[id] = pos + 1
            nt.sendTo(id, "START|$w|$n|${pos + 1}")
        }
        screen = Screen.GAME
        startRound(w)
    }

    fun closeNet() {
        net?.close()
        net = null
        idToIdx.clear()
    }

    fun backToMenu() {
        closeNet()
        multi = false
        me = 0
        n = 1
        hosting = false
        inRoom = false
        hostGone = false
        lobbyCount = 1
        screen = Screen.MENU
    }

    // ----- Tordan gelen habarlar -----

    private fun onNet(m: String) {
        when {
            m.startsWith("@") -> onHostReceive(m)
            m.startsWith("#") -> onEvent(m)
            else -> onClientReceive(m)
        }
    }

    private fun onEvent(m: String) {
        when {
            m == "#WAIT" -> netStatus = "Dostlar garaşylýar..."
            m.startsWith("#JOIN|") -> {
                lobbyCount = 1 + (net?.count() ?: 0)
                net?.send("LOBBY|$lobbyCount")
            }
            m.startsWith("#LEFT|") -> {
                val id = m.substringAfter('|').toIntOrNull() ?: return
                if (screen == Screen.GAME) {
                    val idx = idToIdx[id] ?: return
                    markGone(idx)
                    net?.send("GONE|$idx")
                } else {
                    lobbyCount = 1 + (net?.count() ?: 0)
                    net?.send("LOBBY|$lobbyCount")
                }
            }
            m == "#CONNECTED" -> {
                inRoom = true
                lobbyCount = 2
                netStatus = "Birikdi! Host oýuny başlatmagyna garaş..."
            }
            m == "#LOST" -> {
                if (screen == Screen.GAME) {
                    hostGone = true
                    phase = Phase.END
                    message = "Host aýryldy"
                } else {
                    inRoom = false
                    if (!netStatus.startsWith("Otag doly")) netStatus = "Birikme kesildi"
                }
            }
            m.startsWith("#FAIL") -> netStatus = "Birigip bolmady: " + m.substringAfter('|')
        }
    }

    // klient: host-dan gelen
    private fun onClientReceive(m: String) {
        val sep = m.indexOf('|')
        if (sep < 0) return
        val cmd = m.substring(0, sep)
        val arg = m.substring(sep + 1)
        when (cmd) {
            "LOBBY" -> lobbyCount = arg.toIntOrNull() ?: lobbyCount
            "FULL" -> {
                inRoom = false
                netStatus = "Otag doly (4/4)"
            }
            "START" -> {
                val p = arg.split("|")
                if (p.size < 3) return
                val w = p[0].toIntOrNull() ?: return
                val nn = p[1].toIntOrNull() ?: return
                val idx = p[2].toIntOrNull() ?: return
                n = nn.coerceIn(2, MAX_PLAYERS)
                me = idx
                for (k in 0 until MAX_PLAYERS) gone[k] = false
                screen = Screen.GAME
                startRound(w)
            }
            "NEW" -> {
                val w = arg.toIntOrNull() ?: return
                startRound(w)
            }
            "GONE" -> {
                val g = arg.toIntOrNull() ?: return
                markGone(g)
            }
            "SPIN", "PICK", "WORD" -> {
                if (phase == Phase.SPINNING) spinDone(spinId)
                if (turn != me) applyAction(cmd, arg)
            }
        }
    }

    // host: klientden gelen (@id|CMD|arg)
    private fun onHostReceive(m: String) {
        val first = m.indexOf('|')
        if (first < 0) return
        val id = m.substring(1, first).toIntOrNull() ?: return
        val rest = m.substring(first + 1)
        val sep = rest.indexOf('|')
        if (sep < 0) return
        val cmd = rest.substring(0, sep)
        val arg = rest.substring(sep + 1)
        if (cmd != "SPIN" && cmd != "PICK" && cmd != "WORD") return
        val idx = idToIdx[id] ?: return
        if (phase == Phase.SPINNING) spinDone(spinId)
        if (idx != turn) return
        net?.relay(rest, id)
        applyAction(cmd, arg)
    }

    private fun applyAction(cmd: String, arg: String) {
        when (cmd) {
            "SPIN" -> {
                val k = arg.toIntOrNull() ?: return
                doSpin(k.coerceIn(0, SECTORS.size - 1))
            }
            "PICK" -> if (arg.isNotEmpty()) doPick(arg[0])
            "WORD" -> doWord(arg)
        }
    }

    fun markGone(idx: Int) {
        if (idx !in 0 until n || gone[idx]) return
        gone[idx] = true
        if (phase == Phase.END) return
        if (aliveCount() <= 1) {
            endLast()
            return
        }
        if (turn == idx && phase != Phase.SPINNING) {
            phase = Phase.SPIN
            nextTurn()
            message = "${label(idx)} çykdy. " + turnMsg()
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
            else if (p == me) "BANKROT! Utugyň 0 boldy" else "${label(p)} BANKROT düşdi"
            message = head + ". " + turnMsg()
        } else if (multi && gone[turn]) {
            phase = Phase.SPIN
            nextTurn()
            message = turnMsg()
        } else {
            phase = Phase.GUESS
            message = if (!multi || turn == me) "${sec.value} utuk! Harp saýla"
            else "${label(turn)} harp saýlaýar (${sec.value} utuk)"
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
                else "${label(turn)}: \"$ch\" dogry, $cnt sany"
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
        if (!multi) {
            if (lives[p] <= 0) {
                phase = Phase.END
                message = "Utuldyň! Söz: ${word.text}"
            } else {
                phase = Phase.SPIN
                message = "$reason. Çarhy aýla"
            }
            return
        }
        if (aliveCount() <= 1) {
            endLast()
            return
        }
        phase = Phase.SPIN
        nextTurn()
        val out = if (lives[p] <= 0) " ${label(p)} ýüreksiz galdy, çykdy." else ""
        message = "$reason.$out " + turnMsg()
    }

    private fun endLast() {
        phase = Phase.END
        val w = (0 until n).firstOrNull { alive(it) }
        message = if (w == null) "Oýun gutardy. Söz: ${word.text}"
        else if (w == me) "Sen ýeňdiň! Beýlekiler çykdy. Söz: ${word.text}"
        else "${label(w)} ýeňdi. Söz: ${word.text}"
    }

    private fun finish() {
        phase = Phase.END
        if (!multi) {
            message = "Ajaýyp! Sözi tapdyň!"
            return
        }
        val best = (0 until n).maxOf { scores[it] }
        val ws = (0 until n).filter { scores[it] == best }
        message = if (ws.size > 1) "Söz tapyldy! Deňme-deň: $best"
        else if (ws[0] == me) "Söz tapyldy! Sen ýeňdiň: $best"
        else "Söz tapyldy! ${label(ws[0])} ýeňdi: $best"
    }
}

// ---------------- Ekranlar ----------------

@Composable
fun App(game: Game) {
    BackHandler(enabled = game.screen != Screen.MENU) { game.backToMenu() }
    when (game.screen) {
        Screen.MENU -> MenuScreen(game)
        Screen.LOBBY -> if (game.inRoom) RoomScreen(game) else LobbyScreen(game)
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

// ---------- Dizaýn bölekleri ----------

@Composable
fun NetBackground(center: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF081029), Color(0xFF0F1D47), Color(0xFF070C20))))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pts = NODES.map { Offset(it.first * size.width, it.second * size.height) }
            for (i in pts.indices) {
                for (j in i + 1 until pts.size) {
                    val d = (pts[i] - pts[j]).getDistance()
                    if (d < size.width * 0.55f) {
                        drawLine(Color(0x2238BDF8), pts[i], pts[j], strokeWidth = 1f)
                    }
                }
            }
            pts.forEach { drawCircle(Color(0x5538BDF8), radius = 3.dp.toPx(), center = it) }
        }
        val colMod = if (center) {
            Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp)
        } else {
            Modifier.fillMaxSize().safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        }
        Column(
            modifier = colMod,
            verticalArrangement = if (center) Arrangement.Center else Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

@Composable
fun GlowTitle(text: String, size: Int = 34) {
    Text(
        text,
        color = Color(0xFFFFD54F),
        fontSize = size.sp,
        fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center,
        style = TextStyle(shadow = Shadow(Color(0xAAFFB300), Offset.Zero, 24f))
    )
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .background(Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF))), shape)
            .border(1.dp, Color(0x6690CAF9), shape)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun StepRow(num: Int, text: androidx.compose.ui.text.AnnotatedString) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(28.dp)
                .background(Color(0x221BA9D9), CircleShape)
                .border(1.5.dp, CYAN, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("$num", color = CYAN, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color(0xFFE8F1FA), fontSize = 16.sp, lineHeight = 22.sp)
    }
}

@Composable
fun GameButton(
    text: String,
    modifier: Modifier,
    top: Color,
    bottom: Color,
    border: Color,
    textColor: Color,
    enabled: Boolean,
    watermark: Boolean,
    height: Dp,
    fontSize: Int,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.45f)
            .shadow(8.dp, shape, ambientColor = bottom, spotColor = bottom)
            .background(Brush.verticalGradient(listOf(top, bottom)), shape)
            .border(1.5.dp, border, shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (watermark) {
            Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(52.dp)) {
                rotate(-18f) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.30f),
                        topLeft = Offset(size.width * 0.12f, size.height * 0.12f),
                        size = Size(size.width * 0.76f, size.height * 0.76f),
                        cornerRadius = CornerRadius(14f, 14f),
                        style = Stroke(3f)
                    )
                    val dots = listOf(0.32f to 0.32f, 0.5f to 0.5f, 0.68f to 0.68f)
                    dots.forEach { (x, y) ->
                        drawCircle(Color.White.copy(alpha = 0.30f), 4.5f, Offset(size.width * x, size.height * y))
                    }
                }
            }
        }
        Text(text, color = textColor, fontSize = fontSize.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
    }
}

@Composable
fun GoldButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, watermark: Boolean = false, onClick: () -> Unit) =
    GameButton(text, modifier, Color(0xFFFFCA4B), Color(0xFFF08A00), Color(0xFFFFE08A), Color(0xFF4A2600), enabled, watermark, 58.dp, 20, onClick)

@Composable
fun GreenButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    GameButton(text, modifier, Color(0xFF3BE05C), Color(0xFF12A83A), Color(0xFF8CFFA8), Color.White, enabled, false, 58.dp, 20, onClick)

@Composable
fun TealButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    GameButton(text, modifier, Color(0xFF4A7C96), Color(0xFF2F5970), Color(0xFF6FA3BD), Color(0xFFE3F2FD), enabled, false, 50.dp, 17, onClick)

@Composable
fun DarkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    GameButton(text, modifier, Color(0xFF2B3A4E), Color(0xFF1C2838), Color(0xFF4F647A), Color(0xFFCFD8DC), enabled, false, 50.dp, 17, onClick)

@Composable
fun ChevronDivider() {
    Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val y = size.height / 2
        val cx = size.width / 2
        val lineBrush = Brush.horizontalGradient(
            listOf(Color(0x0038BDF8), Color(0x6638BDF8), Color(0x0038BDF8))
        )
        drawLine(lineBrush, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
        val p = Path().apply {
            moveTo(cx - 8.dp.toPx(), y - 3.dp.toPx())
            lineTo(cx, y + 5.dp.toPx())
            lineTo(cx + 8.dp.toPx(), y - 3.dp.toPx())
        }
        drawPath(p, CYAN, style = Stroke(width = 2.dp.toPx()))
    }
}

@Composable
fun StatusLine(text: String) {
    if (text.isEmpty()) return
    val bad = listOf("kesildi", "bolmady", "tapylmady", "doly").any { text.contains(it) }
    val good = text.startsWith("Birikdi")
    val col = if (bad) Color(0xFFFFAB91) else if (good) Color(0xFF69F0AE) else CYAN
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text,
            color = col,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(22.dp).border(1.5.dp, col, CircleShape), contentAlignment = Alignment.Center) {
            Text(if (bad) "!" else if (good) "✓" else "…", color = col, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------- Ekranlar ----------

@Composable
fun MenuScreen(game: Game) {
    NetBackground(center = true) {
        GlowTitle("POLEÇUDES", 38)
        Spacer(Modifier.height(6.dp))
        Text("Sözi tap, utuk ýygna!", color = Color(0xFF8FB4D6), fontSize = 16.sp)
        Spacer(Modifier.height(36.dp))
        GoldButton("TEK OÝUN", Modifier.fillMaxWidth(), watermark = true) { game.startSingle() }
        Spacer(Modifier.height(14.dp))
        GreenButton("DOSTLAR BILEN (WI-FI)", Modifier.fillMaxWidth()) { game.openLobby() }
        Spacer(Modifier.height(10.dp))
        Text("4 oýunçy çenli, internet gerek däl", color = Color(0xFF6F8AA6), fontSize = 13.sp)
    }
}

@Composable
fun LobbyScreen(game: Game) {
    var ip by remember { mutableStateOf("") }
    val hl = SpanStyle(color = CYAN, fontWeight = FontWeight.Bold)
    NetBackground {
        Spacer(Modifier.height(8.dp))
        GlowTitle("Wi-Fi bilen oýna")
        Spacer(Modifier.height(18.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            StepRow(1, buildAnnotatedString {
                append("Biriniň telefonynda ")
                withStyle(hl) { append("Hotspot") }
                append(" açylýar.")
            })
            StepRow(2, buildAnnotatedString { append("Beýleki telefonlar şol hotspot-a birigýär.") })
            StepRow(3, buildAnnotatedString {
                append("Hotspot açan “")
                withStyle(hl) { append("OÝUN DÖRET") }
                append("” basýar.")
            })
            StepRow(4, buildAnnotatedString {
                append("Beýlekiler “")
                withStyle(hl) { append("AWTO GOŞUL") }
                append("” basýar.\n4 oýunçy çenli goşulyp bilýär.")
            })
        }

        Spacer(Modifier.height(20.dp))
        GoldButton("OÝUN DÖRET", Modifier.fillMaxWidth(), watermark = true) { game.hostGame() }
        Spacer(Modifier.height(14.dp))
        GreenButton("AWTO GOŞUL", Modifier.fillMaxWidth()) { game.autoJoin() }

        Spacer(Modifier.height(10.dp))
        ChevronDivider()
        Text(
            "Awto tapmasa, host-yň IP-sini el bilen ýaz:",
            color = Color(0xFF8FB4D6), fontSize = 14.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = ip,
            onValueChange = { v -> ip = v.filter { c -> c.isDigit() || c == '.' } },
            placeholder = { Text("Host-yň IP-si", color = Color(0xFF8FA3B8), fontSize = 18.sp) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF9BE7FF),
                unfocusedBorderColor = Color(0xFF6FB7DA),
                focusedContainerColor = Color(0x331A2A4A),
                unfocusedContainerColor = Color(0x331A2A4A),
                cursorColor = Color(0xFF9BE7FF),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        TealButton("IP BILEN GOŞUL", Modifier.fillMaxWidth()) { game.joinGame(ip) }

        Spacer(Modifier.height(16.dp))
        StatusLine(game.netStatus)
        Spacer(Modifier.height(16.dp))
        DarkButton("GAYTA", Modifier.fillMaxWidth()) { game.backToMenu() }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun RoomScreen(game: Game) {
    NetBackground {
        Spacer(Modifier.height(8.dp))
        GlowTitle("Garaşmak otagy", 30)
        Spacer(Modifier.height(6.dp))
        Text(
            "Oýunçylar: ${game.lobbyCount}/$MAX_PLAYERS",
            color = CYAN, fontSize = 17.sp, fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(14.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            for (k in 1..MAX_PLAYERS) {
                val filled = k <= game.lobbyCount
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .background(if (filled) Color(0xFF1FA84A) else Color(0x22FFFFFF), CircleShape)
                            .border(1.5.dp, if (filled) Color(0xFF8CFFA8) else Color(0x4490CAF9), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (filled) "✓" else "$k",
                            color = if (filled) Color.White else Color(0xFF6F8AA6),
                            fontSize = 14.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (filled) "$k-nji oýunçy" + (if (k == 1) " (host)" else "") else "garaşylýar...",
                        color = if (filled) Color.White else Color(0xFF6F8AA6),
                        fontSize = 17.sp,
                        fontWeight = if (filled) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        if (game.hosting) {
            Text("Dostlar “AWTO GOŞUL” bassyn.", color = Color(0xFFE8F1FA), fontSize = 15.sp)
            if (game.hostIps.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "(Awto işlemese IP: " + game.hostIps.joinToString("   ") + ")",
                    color = GOLD, fontSize = 14.sp, textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(10.dp))
            TealButton("IP-ni täzele", Modifier.fillMaxWidth()) { game.refreshIps() }
            Spacer(Modifier.height(12.dp))
            GreenButton("OÝUNY BAŞLA", Modifier.fillMaxWidth(), enabled = game.lobbyCount >= 2) {
                game.startGame()
            }
            if (game.lobbyCount < 2) {
                Spacer(Modifier.height(6.dp))
                Text("Başlamak üçin iň az 2 oýunçy gerek.", color = Color(0xFF8FB4D6), fontSize = 13.sp)
            }
        } else {
            Text("Host oýuny başlatmagyna garaş...", color = Color(0xFFE8F1FA), fontSize = 15.sp)
        }

        Spacer(Modifier.height(14.dp))
        StatusLine(game.netStatus)
        Spacer(Modifier.height(14.dp))
        DarkButton("ÇYK", Modifier.fillMaxWidth()) { game.backToMenu() }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun PlayerChip(name: String, score: Int, lives: Int, gone: Boolean, active: Boolean, modifier: Modifier) {
    Column(
        modifier = modifier
            .background(if (active) Color(0xFF2E3B73) else Color(0xFF1B1B38), RoundedCornerShape(10.dp))
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(name, color = if (active) GOLD else GRAY, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("$score", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            if (gone) "çykdy" else if (lives <= 0) "✖" else "♥".repeat(lives),
            color = if (gone || lives <= 0) Color(0xFF78909C) else Color(0xFFEF5350),
            fontSize = 12.sp
        )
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
    val canNew = !game.multi || (game.me == 0 && (1 until game.n).any { !game.gone[it] })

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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (p in 0 until game.n) {
                    PlayerChip(
                        name = if (p == game.me) "Sen" else "${p + 1}-nji",
                        score = game.scores[p],
                        lives = game.lives[p],
                        gone = game.gone[p],
                        active = game.turn == p && !ended,
                        modifier = Modifier.weight(1f)
                    )
                }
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
        if (ended && game.multi && game.me != 0 && !game.hostGone) {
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
