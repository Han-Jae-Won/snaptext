package com.snaptext

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.core.content.FileProvider
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** How the result screen's "PC로" button sends text to a computer. */
enum class PcMethod(val label: String, val sub: String) {
    BROWSER("PC 브라우저로", "같은 Wi-Fi의 PC에서 주소를 열어 두면 바로 나타나요"),
    EMAIL("나에게 메일로", "내 메일 주소로 메일을 열어요"),
    FILE("텍스트 파일로", "Quick Share 등으로 .txt 파일을 보내요"),
}

/** Texts waiting for the PC page. Newest first; kept only in memory. */
object PcInbox {
    data class Entry(val id: Long, val time: Long, val text: String)

    private val lock = Any()
    private val entries = ArrayDeque<Entry>()
    private var nextId = 1L

    fun push(text: String) {
        if (text.isBlank()) return
        synchronized(lock) {
            entries.addFirst(Entry(nextId++, System.currentTimeMillis(), text))
            while (entries.size > 30) entries.removeLast()
        }
    }

    fun snapshot(): List<Entry> = synchronized(lock) { entries.toList() }
}

/**
 * "PC 브라우저로 받기": a tiny web page served from the phone on the local Wi-Fi. The PC opens
 * http://<phone ip>:<port>, enters the 4-digit code once, and every new text appears there.
 * Nothing leaves the local network; the server lives only while the app's process does.
 */
object PcServer {
    private const val TAG = "SnapText"
    private const val FIRST_PORT = 8765

    @Volatile var port: Int = 0
        private set
    @Volatile private var server: ServerSocket? = null
    @Volatile private var lastPollMs = 0L
    private val pool = Executors.newFixedThreadPool(4)

    val running get() = server != null

    /** True when a PC page asked for news in the last few seconds. */
    val pcConnected get() = running && SystemClock.elapsedRealtime() - lastPollMs < 5_000

    @Synchronized
    fun start() {
        if (server != null) return
        val socket = (FIRST_PORT until FIRST_PORT + 10).firstNotNullOfOrNull { p -> runCatching { ServerSocket(p) }.getOrNull() }
            ?: return
        server = socket
        port = socket.localPort
        thread(name = "pc-link", isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute { runCatching { handle(client) }.onFailure { Log.w(TAG, "pc-link", it) } }
            }
        }
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        port = 0
    }

    /** The phone's Wi-Fi address as the PC should type it, or null when not on a network. */
    fun address(context: Context): String? {
        if (!running) return null
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val props = cm.getLinkProperties(cm.activeNetwork) ?: return null
        val ip = props.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?: return null
        return "http://${ip.hostAddress}:$port"
    }

    private fun handle(client: Socket) = client.use { s ->
        s.soTimeout = 5_000
        val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
        val requestLine = try {
            reader.readLine()
        } catch (_: SocketTimeoutException) {
            null
        } ?: return
        val headers = HashMap<String, String>()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val parts = requestLine.split(" ")
        val method = parts.getOrNull(0).orEmpty()
        val path = parts.getOrNull(1).orEmpty()
        val out = s.getOutputStream()
        when {
            method != "GET" -> respond(out, 405, "text/plain", "Method Not Allowed")
            path == "/" || path.startsWith("/?") -> respond(out, 200, "text/html; charset=utf-8", PAGE)
            path.startsWith("/api/items") -> {
                val code = headers["x-snaptext-code"].orEmpty()
                if (code != PcCode.current) {
                    respond(out, 401, "application/json", """{"error":"code"}""")
                } else {
                    lastPollMs = SystemClock.elapsedRealtime()
                    val after = Uri.parse("http://x$path").getQueryParameter("after")?.toLongOrNull() ?: 0L
                    val json = PcInbox.snapshot().filter { it.id > after }.joinToString(",", "[", "]") {
                        """{"id":${it.id},"time":${it.time},"text":${jsonString(it.text)}}"""
                    }
                    respond(out, 200, "application/json; charset=utf-8", json)
                }
            }
            else -> respond(out, 404, "text/plain", "Not Found")
        }
    }

    private fun respond(out: OutputStream, status: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when (status) { 200 -> "OK"; 401 -> "Unauthorized"; 404 -> "Not Found"; else -> "Error" }
        val head = "HTTP/1.1 $status $reason\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    internal fun jsonString(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    private val PAGE = """
<!DOCTYPE html>
<html lang="ko"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>스냅텍스트</title>
<style>
body{font-family:-apple-system,"Malgun Gothic",sans-serif;max-width:760px;margin:24px auto;padding:0 16px;background:#f5f6f8;color:#1b1c1f}
h1{font-size:20px;margin:0 0 4px}.sub{color:#666;font-size:13px;margin-bottom:16px}
.card{background:#fff;border-radius:14px;padding:14px 16px;margin:10px 0;box-shadow:0 1px 3px rgba(0,0,0,.08)}
.meta{display:flex;justify-content:space-between;align-items:center;color:#888;font-size:12px;margin-bottom:6px}
pre{white-space:pre-wrap;word-break:break-word;margin:0;font:15px/1.5 inherit}
button{border:0;border-radius:10px;background:#2f6bff;color:#fff;padding:7px 14px;font-size:13px;cursor:pointer}
button.done{background:#2e9d5b}input{font-size:22px;letter-spacing:8px;width:120px;text-align:center;padding:8px;border-radius:10px;border:1px solid #ccc}
.new{outline:2px solid #2f6bff}
</style></head><body>
<h1>스냅텍스트</h1><div class="sub" id="status">폰에서 찍으면 여기에 바로 나타나요.</div>
<div id="login" style="display:none" class="card">폰 설정 화면에 보이는 4자리 코드를 넣어 주세요.<br><br>
<input id="code" maxlength="4" inputmode="numeric"> <button onclick="save()">연결</button></div>
<div id="list"></div>
<script>
let code=localStorage.getItem('snaptext-code')||'',last=0,first=true;
function save(){code=document.getElementById('code').value.trim();localStorage.setItem('snaptext-code',code);poll();}
function copy(t,b){const a=document.createElement('textarea');a.value=t;document.body.appendChild(a);a.select();document.execCommand('copy');a.remove();b.textContent='복사됨';b.className='done';setTimeout(()=>{b.textContent='복사';b.className=''},1500);}
function add(it){const c=document.createElement('div');c.className='card'+(first?'':' new');
const m=document.createElement('div');m.className='meta';m.textContent=new Date(it.time).toLocaleTimeString();
const b=document.createElement('button');b.textContent='복사';b.onclick=()=>copy(it.text,b);m.appendChild(b);
const p=document.createElement('pre');p.textContent=it.text;c.appendChild(m);c.appendChild(p);
const l=document.getElementById('list');l.insertBefore(c,l.firstChild);
if(!first){setTimeout(()=>c.classList.remove('new'),4000);}}
async function poll(){try{const r=await fetch('/api/items?after='+last,{headers:{'X-SnapText-Code':code}});
if(r.status==401){document.getElementById('login').style.display='block';document.getElementById('status').textContent='코드를 넣어 주세요.';return;}
document.getElementById('login').style.display='none';document.getElementById('status').textContent='연결됨 · 폰에서 찍으면 여기에 나타나요. 복사 버튼을 누르세요.';
const items=await r.json();items.reverse().forEach(it=>{add(it);last=Math.max(last,it.id);});first=false;}
catch(e){document.getElementById('status').textContent='폰을 찾을 수 없어요. 폰에서 스냅텍스트를 켜 두고, 같은 Wi-Fi인지 확인해 주세요.';}
setTimeout(poll,1000);}
poll();
</script></body></html>
""".trimIndent()
}

/** The 4-digit code the PC page must send; made once per install. */
object PcCode {
    @Volatile var current: String = ""
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences("pc_link", Context.MODE_PRIVATE)
        current = prefs.getString("code", null) ?: (1000..9999).random().toString().also {
            prefs.edit().putString("code", it).apply()
        }
    }
}

/** The "PC로" button's other two ways: a mail to myself, or a .txt file through the share sheet. */
object PcSend {
    fun email(context: Context, text: String, to: String) {
        val subject = "스냅텍스트 " + SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(Date())
        val uri = Uri.parse("mailto:" + Uri.encode(to.trim()))
        val intent = Intent(Intent.ACTION_SENDTO, uri)
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, text)
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(to.trim()).filter { it.isNotEmpty() }.toTypedArray())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { ShareHelper.copyToClipboard(context, text, "메일 앱이 없어서 클립보드에 복사했어요.") }
    }

    fun textFile(context: Context, text: String) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "SnapText_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".txt")
        file.writeText(text)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("SnapText", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, "PC로 파일 보내기")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }
}
