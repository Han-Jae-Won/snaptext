package com.snaptext

import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.security.MessageDigest
import java.security.SecureRandom

/*
 * The parts of "컴퓨터 브라우저로 받기" that don't need Android: the pairing code, the guard against
 * guessing it, the request checks and the routing. Kept apart from PcLink.kt so they run in plain
 * JVM unit tests.
 */

/** Texts waiting for the PC page. Newest first; kept only in memory and only for a while. */
object PcInbox {
    data class Entry(val id: Long, val time: Long, val text: String)

    /** How long a text stays fetchable. */
    const val KEEP_MS = 10 * 60 * 1000L
    private const val MAX_ENTRIES = 20

    private val lock = Any()
    private val entries = ArrayDeque<Entry>()
    private var nextId = 1L

    fun push(text: String, now: Long = System.currentTimeMillis()) {
        if (text.isBlank()) return
        synchronized(lock) {
            entries.addFirst(Entry(nextId++, now, text))
            while (entries.size > MAX_ENTRIES) entries.removeLast()
        }
    }

    fun snapshot(now: Long = System.currentTimeMillis()): List<Entry> = synchronized(lock) {
        entries.removeAll { now - it.time > KEEP_MS }
        entries.toList()
    }

    fun clear() = synchronized(lock) { entries.clear() }
}

/** One network the phone is on, as the system reports it. */
data class PcNetwork(
    val iface: String,
    val ips: List<InetAddress>,
    val wifi: Boolean = false,
    val ethernet: Boolean = false,
    val vpn: Boolean = false,
    val active: Boolean = false,
)

/** An address to type on the PC, and which of the phone's networks it belongs to. */
data class PcAddress(val url: String, val network: String)

object PcAddresses {
    /** Interfaces for the phone's own hotspot, USB and Bluetooth tethering. Mobile data (rmnet, ccmni) is left out. */
    private val tetherName = Regex("(swlan|wlan|ap|softap|rndis|usb|ncm|bt-pan)[_-]?\\w*")

    /**
     * Picks what a PC can reach: Wi-Fi and wired networks (the one in use first), then tethering.
     * A VPN also counts as Wi-Fi when it runs over Wi-Fi, but a PC can't reach the phone through its
     * address, and that address stays the same on every network; so VPNs are skipped. So is mobile data.
     */
    fun pick(networks: List<PcNetwork>, interfaces: List<Pair<String, List<InetAddress>>>, port: Int): List<PcAddress> {
        val joined = networks.filter { !it.vpn && (it.wifi || it.ethernet) }
            .sortedWith(compareByDescending<PcNetwork> { it.active }.thenByDescending { it.wifi })
            .flatMap { net -> net.ips.map { it to if (net.wifi) "Wi-Fi" else "유선" } }
        val known = networks.map { it.iface }.toSet()
        val tethered = interfaces.filter { (name, _) -> name !in known && tetherName.matches(name) }
            .flatMap { (_, ips) -> ips.map { it to "핫스팟·테더링" } }
        return (joined + tethered)
            .filter { (ip, _) -> ip is Inet4Address && !ip.isLoopbackAddress && !ip.isLinkLocalAddress }
            .map { (ip, network) -> PcAddress("http://${ip.hostAddress}:$port", network) }
            .distinctBy { it.url }
    }
}

/** Which PCs have the page open, told apart by address. */
class PcClients(private val nowMs: () -> Long) {
    private val lastSeen = HashMap<String, Long>()

    @Synchronized
    fun seen(address: String) { lastSeen[address] = nowMs() }

    @Synchronized
    fun count(): Int {
        val now = nowMs()
        lastSeen.values.removeAll { now - it >= CONNECTED_MS }
        return lastSeen.size
    }

    @Synchronized
    fun clear() = lastSeen.clear()

    companion object {
        /** The page asks every second; silent for this long means it was closed. */
        const val CONNECTED_MS = 5_000L
    }
}

/** The pairing code: 8 characters from a set without lookalikes (no 0/O, 1/I/L), shown as ABCD-EFGH. */
object PcToken {
    const val LENGTH = 8
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    fun generate(): String = buildString { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    /** True for a code this version made (older installs kept a 4-digit one). */
    fun isValid(code: String?): Boolean = code != null && code.length == LENGTH && code.all { it in ALPHABET }

    /** What the user typed, made comparable: dashes and spaces dropped, upper case. */
    fun normalize(input: String?): String = input.orEmpty().filter { it.isLetterOrDigit() }.uppercase()

    fun display(code: String): String = if (code.length == LENGTH) code.substring(0, 4) + "-" + code.substring(4) else code
}

/**
 * Stops anyone from guessing the code: after [MAX_FAILURES] wrong codes in a row, every request is
 * refused for a while, and each new lock lasts twice as long (up to [MAX_LOCK_MS]). The count is
 * shared by all clients, so changing address doesn't help a guesser. A right code resets it.
 */
class PcGuard(private val nowMs: () -> Long) {
    enum class Verdict { OK, WRONG, LOCKED }

    private var failures = 0
    private var locks = 0
    private var lockedUntil = 0L

    @Synchronized
    fun check(given: String?, expected: String): Verdict {
        val now = nowMs()
        if (now < lockedUntil) return Verdict.LOCKED
        val ok = expected.isNotEmpty() && MessageDigest.isEqual(
            PcToken.normalize(given).toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
        if (ok) {
            failures = 0
            locks = 0
            return Verdict.OK
        }
        failures++
        if (failures >= MAX_FAILURES) {
            failures = 0
            lockedUntil = now + minOf(FIRST_LOCK_MS shl minOf(locks, 10), MAX_LOCK_MS)
            locks++
        }
        return Verdict.WRONG
    }

    @Synchronized
    fun reset() {
        failures = 0
        locks = 0
        lockedUntil = 0L
    }

    companion object {
        const val MAX_FAILURES = 5
        const val FIRST_LOCK_MS = 30_000L
        const val MAX_LOCK_MS = 15 * 60_000L
    }
}

object PcHttp {
    /** Request line plus headers may not exceed this; more is refused. */
    const val MAX_HEAD_BYTES = 8 * 1024
    const val MAX_HEADERS = 50

    data class Head(val method: String, val path: String, val headers: Map<String, String>)

    data class Response(val status: Int, val type: String, val body: String, val polled: Boolean = false)

    /**
     * Reads the request line and headers, or null when they are malformed, too long or too many.
     * Reads byte by byte up to [MAX_HEAD_BYTES] so a client can't make the phone buffer a huge line.
     */
    fun readHead(input: InputStream): Head? {
        val buffered = if (input is java.io.BufferedInputStream) input else input.buffered()
        val lines = ArrayList<String>()
        val line = java.io.ByteArrayOutputStream()
        var total = 0
        while (true) {
            val b = buffered.read()
            if (b < 0) return null
            if (++total > MAX_HEAD_BYTES) return null
            if (b == '\n'.code) {
                val text = line.toString(Charsets.UTF_8.name()).removeSuffix("\r")
                line.reset()
                if (text.isEmpty()) break
                lines += text
                if (lines.size > MAX_HEADERS + 1) return null
            } else {
                line.write(b)
            }
        }
        val parts = lines.firstOrNull()?.split(" ") ?: return null
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        for (h in lines.drop(1)) {
            val i = h.indexOf(':')
            if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
        }
        return Head(parts[0], parts[1], headers)
    }

    private val ipv4Host = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?::(\d{1,5}))?""")

    /**
     * The Host header must be the phone's own IP address (with our port, if a port is given). A name
     * such as evil.example is refused, which stops a web page from rebinding its name to the phone
     * (DNS rebinding) and talking to this server from the PC's browser.
     */
    fun isAllowedHost(host: String?, port: Int): Boolean {
        val m = ipv4Host.matchEntire(host?.trim().orEmpty()) ?: return false
        if ((1..4).any { (m.groupValues[it].toIntOrNull() ?: 256) > 255 }) return false
        val p = m.groupValues[5]
        return p.isEmpty() || p.toIntOrNull() == port
    }

    /**
     * Only devices on the same local network may connect: private IPv4 (10/8, 172.16/12, 192.168/16),
     * link-local, loopback, or private IPv6 (fc00::/7). A public address, which can reach the phone
     * over mobile data IPv6, is refused.
     */
    fun isLocalPeer(address: InetAddress?): Boolean = when (address) {
        null -> false
        is Inet4Address -> address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress
        is Inet6Address -> {
            val first = address.address[0].toInt() and 0xff
            address.isLinkLocalAddress || address.isLoopbackAddress || address.isSiteLocalAddress ||
                (first and 0xfe) == 0xfc || isLocalPeer(address.mappedIpv4())
        }
        else -> false
    }

    private fun Inet6Address.mappedIpv4(): InetAddress? {
        val b = address
        val mapped = (0 until 10).all { b[it].toInt() == 0 } && b[10].toInt() == -1 && b[11].toInt() == -1
        return if (mapped) InetAddress.getByAddress(b.copyOfRange(12, 16)) else null
    }

    /** Decides the answer to one request. [page] is the HTML page; the inbox is read when the code is right. */
    fun route(head: Head, port: Int, code: String, guard: PcGuard, page: String, now: Long): Response {
        if (!isAllowedHost(head.headers["host"], port)) return Response(400, "text/plain", "Bad Request")
        if (head.method != "GET") return Response(405, "text/plain", "Method Not Allowed")
        val path = head.path
        return when {
            path == "/" || path.startsWith("/?") -> Response(200, "text/html; charset=utf-8", page)
            path == "/api/items" || path.startsWith("/api/items?") -> when (guard.check(head.headers["x-snaptext-code"], code)) {
                PcGuard.Verdict.LOCKED -> Response(429, "application/json", """{"error":"locked"}""")
                PcGuard.Verdict.WRONG -> Response(401, "application/json", """{"error":"code"}""")
                PcGuard.Verdict.OK -> {
                    val after = queryParam(path, "after")?.toLongOrNull() ?: 0L
                    val json = PcInbox.snapshot(now).filter { it.id > after }.joinToString(",", "[", "]") {
                        """{"id":${it.id},"time":${it.time},"text":${jsonString(it.text)}}"""
                    }
                    Response(200, "application/json; charset=utf-8", json, polled = true)
                }
            }
            else -> Response(404, "text/plain", "Not Found")
        }
    }

    private fun queryParam(path: String, name: String): String? =
        path.substringAfter('?', "").split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=')

    fun jsonString(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' || c == '\u2028' || c == '\u2029' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }
}
