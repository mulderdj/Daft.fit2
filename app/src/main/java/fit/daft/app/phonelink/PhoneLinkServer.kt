package fit.daft.app.phonelink

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom

data class PhoneLinkState(
    val running: Boolean = false,
    val url: String? = null,
    val pin: String = "",
    val recentRequests: Int = 0,
    val error: String? = null,
)

data class PhoneLinkTelemetrySnapshot(
    val status: String,
    val workoutName: String,
    val trainerMode: String,
    val targetLabel: String,
    val power3s: Int,
    val heartRate: Int,
    val cadence: Int,
    val speedKmh: Double,
    val distanceKm: Double,
    val elapsedSec: Int,
    val tss: Double,
    val wBalPct: Int,
    val sportType: String = "CYCLING",
    val paceLabel: String = "—:—",
    val inclinePct: Double = 0.0,
    val beaconActive: Boolean = false,
)

/**
 * Local-network-only (RFC 1918 Wi-Fi / loopback) HTTP companion server with 6-digit PIN authentication
 * so a nearby laptop or tablet browser can view live DAFT.fit telemetry and adjust trainer targets.
 */
class PhoneLinkServer(
    private val scope: CoroutineScope,
    private val telemetryProvider: () -> PhoneLinkTelemetrySnapshot,
    private val onCommand: (String) -> Unit,
) {
    private val _state = MutableStateFlow(PhoneLinkState())
    val state: StateFlow<PhoneLinkState> = _state.asStateFlow()

    private val random = SecureRandom()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var activePin: String = ""

    fun start(port: Int = 8765) {
        if (_state.value.running) return
        val bindAddr = findPrivateLanAddress() ?: InetAddress.getByName("127.0.0.1")
        activePin = "%06d".format(random.nextInt(1_000_000))

        acceptJob = scope.launch(Dispatchers.IO) {
            val socket = runCatching { ServerSocket(port, 8, bindAddr) }
                .recoverCatching { ServerSocket(0, 8, bindAddr) }
                .getOrElse { err ->
                    _state.update { it.copy(running = false, error = err.message ?: "Failed to start PhoneLink") }
                    return@launch
                }
            serverSocket = socket
            val boundPort = socket.localPort
            val hostStr = bindAddr.hostAddress ?: "127.0.0.1"
            _state.value = PhoneLinkState(
                running = true,
                url = "http://$hostStr:$boundPort",
                pin = activePin,
                recentRequests = 0,
                error = null,
            )

            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch(Dispatchers.IO) { handleClient(client) }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        activePin = ""
        _state.value = PhoneLinkState(running = false)
    }

    private fun isValidPin(providedPin: String): Boolean {
        val expected = activePin
        if (expected.isEmpty() || providedPin.isEmpty()) return false
        return MessageDigest.isEqual(
            providedPin.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            val remote = s.inetAddress
            if (remote == null || (!remote.isLoopbackAddress && !remote.isSiteLocalAddress)) {
                return
            }
            s.soTimeout = 4000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val out = s.getOutputStream()
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1]

            val headers = mutableMapOf<String, String>()
            var line = reader.readLine()
            var headerCount = 0
            while (!line.isNullOrEmpty() && headerCount < 40) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
                headerCount++
                line = reader.readLine()
            }

            val contentLen = (headers["content-length"]?.toIntOrNull() ?: 0).coerceIn(0, 2048)
            val body = if (contentLen > 0) {
                val buf = CharArray(contentLen)
                var read = 0
                while (read < contentLen) {
                    val n = reader.read(buf, read, contentLen - read)
                    if (n <= 0) break
                    read += n
                }
                String(buf, 0, read)
            } else ""

            val providedPin = headers["x-daft-pin"].orEmpty()

            when {
                method == "GET" && (path == "/" || path == "/index.html") -> {
                    writeResponse(out, 200, "text/html; charset=utf-8", companionHtml())
                }
                method == "GET" && path == "/api/telemetry" -> {
                    if (!isValidPin(providedPin)) {
                        writeResponse(out, 401, "application/json", """{"error":"Invalid PIN"}""")
                        return
                    }
                    _state.update { it.copy(recentRequests = it.recentRequests + 1) }
                    val snap = telemetryProvider()
                    val json = buildString {
                        append('{')
                        append(""""status":"${esc(snap.status)}",""")
                        append(""""workoutName":"${esc(snap.workoutName)}",""")
                        append(""""trainerMode":"${esc(snap.trainerMode)}",""")
                        append(""""targetLabel":"${esc(snap.targetLabel)}",""")
                        append(""""power3s":${snap.power3s},""")
                        append(""""heartRate":${snap.heartRate},""")
                        append(""""cadence":${snap.cadence},""")
                        append(""""speedKmh":${"%.1f".format(snap.speedKmh)},""")
                        append(""""distanceKm":${"%.2f".format(snap.distanceKm)},""")
                        append(""""elapsedSec":${snap.elapsedSec},""")
                        append(""""tss":${"%.1f".format(snap.tss)},""")
                        append(""""wBalPct":${snap.wBalPct},""")
                        append(""""sportType":"${esc(snap.sportType)}",""")
                        append(""""paceLabel":"${esc(snap.paceLabel)}",""")
                        append(""""inclinePct":${"%.1f".format(snap.inclinePct)},""")
                        append(""""beaconActive":${snap.beaconActive}""")
                        append('}')
                    }
                    writeResponse(out, 200, "application/json", json)
                }
                method == "POST" && path == "/api/control" -> {
                    if (!isValidPin(providedPin)) {
                        writeResponse(out, 401, "application/json", """{"error":"Invalid PIN"}""")
                        return
                    }
                    val cmd = body.trim().lowercase()
                    val allowed = setOf("inc", "dec", "erg", "resistance", "slope", "lap", "pause", "resume")
                    if (cmd !in allowed) {
                        writeResponse(out, 400, "application/json", """{"error":"Unknown command"}""")
                        return
                    }
                    onCommand(cmd)
                    writeResponse(out, 200, "application/json", """{"ok":true}""")
                }
                else -> writeResponse(out, 404, "text/plain", "Not Found")
            }
        }
    }

    private fun writeResponse(out: OutputStream, code: Int, contentType: String, body: String) {
        val statusText = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            else -> "Not Found"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $code $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun esc(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", " ")
        .replace("\r", " ")
        .replace("\t", " ")

    private fun findPrivateLanAddress(): InetAddress? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && addr.isSiteLocalAddress) {
                        return addr
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun companionHtml(): String = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>DAFT.fit PhoneLink Companion</title>
          <style>
            body{margin:0;background:#101112;color:#f2f3f4;font-family:system-ui,sans-serif;padding:20px;}
            .wrap{max-width:720px;margin:0 auto;}
            .card{background:#1a1b1d;border:1px solid #3a3d41;border-radius:4px;padding:16px;margin-bottom:14px;}
            .grid{display:grid;grid-template-columns:repeat(3,1fr);gap:10px;}
            .lbl{font-size:11px;letter-spacing:1px;color:#a3a7ad;text-transform:uppercase;}
            .val{font-size:38px;font-weight:700;margin-top:4px;}
            .accent{color:#0099cc;} .hr{color:#ff5c7a;} .good{color:#00cc99;}
            button{background:#242628;color:#f2f3f4;border:1px solid #3a3d41;border-radius:4px;padding:12px 16px;font-weight:600;cursor:pointer;margin-right:8px;margin-top:8px;}
            button.primary{background:#0099cc;color:#000;border-color:#0099cc;}
            input{background:#242628;color:#f2f3f4;border:1px solid #3a3d41;border-radius:4px;padding:10px;font-size:16px;width:140px;letter-spacing:3px;}
          </style>
        </head>
        <body>
          <div class="wrap">
            <div class="card">
              <div class="lbl">DAFT.FIT PHONELINK COMPANION</div>
              <div style="margin-top:8px;">
                <input id="pin" placeholder="6-digit PIN" maxlength="6" />
                <button class="primary" onclick="connect()">Connect</button>
                <span id="conn" style="margin-left:10px;color:#a3a7ad;">Enter PIN shown on Android</span>
              </div>
            </div>
            <div class="card">
              <div class="lbl" id="workout">FREE RIDE</div>
              <div class="grid" style="margin-top:10px;">
                <div><div class="lbl">Power (3s)</div><div class="val accent" id="p">--</div></div>
                <div><div class="lbl">Heart Rate</div><div class="val hr" id="hr">--</div></div>
                <div><div class="lbl">Cadence</div><div class="val" id="cad">--</div></div>
                <div><div class="lbl">Target</div><div class="val" id="tgt">--</div></div>
                <div><div class="lbl">W'bal</div><div class="val good" id="wb">--</div></div>
                <div><div class="lbl">TSS</div><div class="val" id="tss">--</div></div>
              </div>
            </div>
            <div class="card">
              <div class="lbl">TRAINER & RIDE CONTROLS</div>
              <div>
                <button onclick="cmd('dec')">− Target</button>
                <button onclick="cmd('inc')">+ Target</button>
                <button onclick="cmd('erg')">ERG</button>
                <button onclick="cmd('resistance')">RES</button>
                <button onclick="cmd('slope')">SLOPE</button>
                <button onclick="cmd('lap')">LAP</button>
                <button onclick="cmd('pause')">PAUSE</button>
                <button class="primary" onclick="cmd('resume')">RESUME</button>
              </div>
            </div>
          </div>
          <script>
            let activePin = '';
            let timer = null;
            function connect() {
              activePin = document.getElementById('pin').value.trim();
              if (timer) clearInterval(timer);
              poll();
              timer = setInterval(poll, 1000);
            }
            async function poll() {
              if (!activePin) return;
              try {
                const res = await fetch('/api/telemetry', { headers: { 'X-Daft-Pin': activePin } });
                if (!res.ok) { document.getElementById('conn').textContent = 'Invalid PIN'; return; }
                const d = await res.json();
                const isRun = d.sportType && d.sportType.indexOf('RUN') !== -1;
                const beaconTag = d.beaconActive ? ' · BEACON LIVE' : '';
                document.getElementById('conn').textContent = d.status + ' · ' + d.distanceKm + ' km' + beaconTag;
                document.getElementById('workout').textContent = d.workoutName + ' · ' + (isRun ? d.sportType : d.trainerMode);
                document.getElementById('p').textContent = isRun ? (d.paceLabel + ' /km') : (d.power3s + ' W');
                document.getElementById('hr').textContent = d.heartRate > 0 ? d.heartRate + ' bpm' : '--';
                document.getElementById('cad').textContent = d.cadence + (isRun ? ' spm' : ' rpm');
                document.getElementById('tgt').textContent = isRun ? (d.inclinePct + '% inc') : d.targetLabel;
                document.getElementById('wb').textContent = d.wBalPct + '%';
                document.getElementById('tss').textContent = d.tss;
              } catch (e) { document.getElementById('conn').textContent = 'Disconnected'; }
            }
            async function cmd(c) {
              if (!activePin) return;
              await fetch('/api/control', { method: 'POST', headers: { 'X-Daft-Pin': activePin }, body: c });
              poll();
            }
          </script>
        </body>
        </html>
    """.trimIndent()
}
