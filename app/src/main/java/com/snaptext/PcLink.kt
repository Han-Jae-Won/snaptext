package com.snaptext

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** How the result screen's "PC로" button sends text to a computer. */
enum class PcMethod(val label: String, val sub: String) {
    BROWSER("PC 브라우저로", "같은 Wi-Fi의 PC에서 주소를 열어 두면 바로 나타나요"),
    EMAIL("나에게 메일로", "내 메일 주소로 메일을 열어요"),
    FILE("텍스트 파일로", "Quick Share 등으로 .txt 파일을 보내요"),
}

/**
 * "PC 브라우저로 받기": a tiny web page served from the phone on the local Wi-Fi. The PC opens
 * http://<phone ip>:<port> and enters the pairing code once; texts sent with the "PC로" button
 * appear there. Only devices on the local network may connect, wrong codes lock the page for a
 * while (see [PcGuard]), and the server stops by itself after [IDLE_STOP_MS] without use.
 */
object PcServer {
    private const val TAG = "SnapText"
    private const val FIRST_PORT = 8765
    /** Stops by itself when no PC has fetched and nothing was sent for this long. */
    const val IDLE_STOP_MS = 10 * 60 * 1000L

    @Volatile var port: Int = 0
        private set
    @Volatile private var server: ServerSocket? = null
    @Volatile private var lastPollMs = 0L
    @Volatile private var lastUseMs = 0L
    /** Called (on a background thread) when the server stopped itself for being idle. */
    @Volatile var onIdleStop: (() -> Unit)? = null

    private val guard = PcGuard { SystemClock.elapsedRealtime() }
    // At most 4 requests at once and 16 waiting; anything more is dropped instead of piling up.
    private val pool = ThreadPoolExecutor(
        4, 4, 30, TimeUnit.SECONDS, ArrayBlockingQueue(16), ThreadPoolExecutor.AbortPolicy(),
    )

    val running get() = server != null

    /** True when a PC page asked for news in the last few seconds. */
    val pcConnected get() = running && SystemClock.elapsedRealtime() - lastPollMs < 5_000

    @Synchronized
    fun start(): Boolean {
        if (server != null) return true
        val socket = (FIRST_PORT until FIRST_PORT + 10).firstNotNullOfOrNull { p -> runCatching { ServerSocket(p) }.getOrNull() }
            ?: return false
        server = socket
        port = socket.localPort
        lastUseMs = SystemClock.elapsedRealtime()
        thread(name = "pc-link", isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                if (!PcHttp.isLocalPeer(client.inetAddress)) {
                    runCatching { client.close() }
                    continue
                }
                try {
                    pool.execute { runCatching { handle(client) }.onFailure { Log.w(TAG, "pc-link", it) } }
                } catch (_: RejectedExecutionException) {
                    runCatching { client.close() }
                }
            }
        }
        thread(name = "pc-link-idle", isDaemon = true) {
            while (server === socket) {
                SystemClock.sleep(30_000)
                if (server === socket && SystemClock.elapsedRealtime() - lastUseMs > IDLE_STOP_MS) {
                    stop()
                    onIdleStop?.invoke()
                }
            }
        }
        return true
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        port = 0
        PcInbox.clear()
    }

    /** Puts a text on the PC page (the "PC로" button). */
    fun send(text: String) {
        lastUseMs = SystemClock.elapsedRealtime()
        PcInbox.push(text)
    }

    /** Makes a new pairing code; any PC paired with the old one must enter the new one. */
    fun newCode(context: Context) {
        PcCode.regenerate(context)
        guard.reset()
    }

    /** The phone's Wi-Fi address as the PC should type it, or null when not on a network. */
    fun address(context: Context): String? {
        if (!running) return null
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        @Suppress("DEPRECATION")
        val wifiNetwork = cm.allNetworks.firstOrNull { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        val target = wifiNetwork ?: cm.activeNetwork ?: return null
        val props = cm.getLinkProperties(target) ?: return null
        val ip = props.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?: return null
        return "http://${ip.hostAddress}:$port"
    }

    private fun handle(client: Socket) = client.use { s ->
        s.soTimeout = 5_000
        val head = try {
            PcHttp.readHead(s.getInputStream())
        } catch (_: SocketTimeoutException) {
            null
        } ?: return
        val r = PcHttp.route(head, port, PcCode.current, guard, PAGE, System.currentTimeMillis())
        if (r.polled) {
            lastPollMs = SystemClock.elapsedRealtime()
            lastUseMs = lastPollMs
        }
        respond(s.getOutputStream(), r.status, r.type, r.body)
    }

    private fun respond(out: OutputStream, status: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when (status) {
            200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 404 -> "Not Found"
            405 -> "Method Not Allowed"; 429 -> "Too Many Requests"; else -> "Error"
        }
        val head = "HTTP/1.1 $status $reason\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n" +
            "Referrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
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
button.done{background:#2e9d5b}input{font-size:22px;letter-spacing:4px;width:200px;text-transform:uppercase;text-align:center;padding:8px;border-radius:10px;border:1px solid #ccc}
.new{outline:2px solid #2f6bff}
</style></head><body>
<h1>스냅텍스트</h1><div class="sub" id="status">폰에서 "PC로"를 누르면 여기에 바로 나타나요.</div>
<div id="login" style="display:none" class="card">폰 설정 화면에 보이는 8자리 코드를 넣어 주세요. (예: ABCD-EFGH)<br><br>
<input id="code" maxlength="12" autocomplete="off" autocapitalize="characters" spellcheck="false"> <button onclick="save()">연결</button></div>
<div id="list"></div>
<script>
let code=localStorage.getItem('snaptext-code')||'',last=0,first=true;
function save(){code=document.getElementById('code').value.trim();localStorage.setItem('snaptext-code',code);poll();}
function copyDone(b){b.textContent='복사됨';b.className='done';setTimeout(()=>{b.textContent='복사';b.className=''},1500);}
function copy(t,b){if(navigator.clipboard&&navigator.clipboard.writeText){navigator.clipboard.writeText(t).then(()=>copyDone(b)).catch(()=>copyFallback(t,b));}else{copyFallback(t,b);}}
function copyFallback(t,b){const a=document.createElement('textarea');a.value=t;document.body.appendChild(a);a.select();document.execCommand('copy');a.remove();copyDone(b);}
function add(it){const c=document.createElement('div');c.className='card'+(first?'':' new');
const m=document.createElement('div');m.className='meta';m.textContent=new Date(it.time).toLocaleTimeString();
const b=document.createElement('button');b.textContent='복사';b.onclick=()=>copy(it.text,b);m.appendChild(b);
const p=document.createElement('pre');p.textContent=it.text;c.appendChild(m);c.appendChild(p);
const l=document.getElementById('list');l.insertBefore(c,l.firstChild);
if(!first){setTimeout(()=>c.classList.remove('new'),4000);}}
async function poll(){try{const r=await fetch('/api/items?after='+last,{headers:{'X-SnapText-Code':code}});
if(r.status==401){localStorage.removeItem('snaptext-code');document.getElementById('login').style.display='block';document.getElementById('status').textContent='코드를 넣어 주세요.';return;}
if(r.status==429){document.getElementById('status').textContent='코드가 여러 번 틀려서 잠시 잠겼어요. 조금 뒤에 다시 시도할게요.';setTimeout(poll,10000);return;}
document.getElementById('login').style.display='none';document.getElementById('status').textContent='연결됨 · 폰에서 "PC로"를 누르면 여기에 나타나요. 복사 버튼을 누르세요.';
const items=await r.json();items.reverse().forEach(it=>{add(it);last=Math.max(last,it.id);});first=false;}
catch(e){document.getElementById('status').textContent='폰을 찾을 수 없어요. 폰에서 스냅텍스트를 켜 두고, 같은 Wi-Fi인지 확인해 주세요.';}
setTimeout(poll,1000);}
poll();
</script></body></html>
""".trimIndent()
}

/** The pairing code the PC page must send; made once per install, or again on request. */
object PcCode {
    @Volatile var current: String = ""
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences("pc_link", Context.MODE_PRIVATE)
        val saved = prefs.getString("code", null)
        // Installs from before kept a 4-digit code; those get a new, longer one.
        current = if (PcToken.isValid(saved)) saved!! else regenerate(context)
    }

    fun regenerate(context: Context): String {
        val code = PcToken.generate()
        context.getSharedPreferences("pc_link", Context.MODE_PRIVATE).edit().putString("code", code).apply()
        current = code
        return code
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
