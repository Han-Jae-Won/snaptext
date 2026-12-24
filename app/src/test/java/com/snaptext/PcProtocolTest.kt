package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

class PcProtocolTest {
    private var now = 1_000_000L
    private val guard = PcGuard { now }
    private val code = "ABCD2345"

    @Before
    fun clearInbox() = PcInbox.clear()

    private fun get(path: String, code: String? = null, host: String = "192.168.0.7:8765") = PcHttp.Head(
        "GET", path, buildMap { put("host", host); if (code != null) put("x-snaptext-code", code) },
    )

    private fun route(head: PcHttp.Head) = PcHttp.route(head, 8765, code, guard, "<page>", now)

    @Test
    fun tokensAreLongAndUnambiguous() {
        val t = PcToken.generate()
        assertEquals(8, t.length)
        assertTrue(PcToken.isValid(t))
        assertFalse(t.any { it in "01ILO" })
        assertFalse(PcToken.isValid("1234"))
        assertEquals("ABCD-2345", PcToken.display(code))
        assertEquals(code, PcToken.normalize(" abcd-2345 "))
    }

    @Test
    fun rightCodeReadsTheInbox() {
        PcInbox.push("hello", now)
        val r = route(get("/api/items?after=0", "abcd-2345"))
        assertEquals(200, r.status)
        assertTrue(r.polled)
        assertTrue(r.body.contains("\"text\":\"hello\""))
    }

    @Test
    fun wrongCodesLockEveryoneOut() {
        PcInbox.push("secret", now)
        repeat(PcGuard.MAX_FAILURES) { assertEquals(401, route(get("/api/items", "WRONG$it")).status) }
        // Locked: even the right code is refused, and nothing is shown.
        val locked = route(get("/api/items", code))
        assertEquals(429, locked.status)
        assertFalse(locked.body.contains("secret"))
        now += PcGuard.FIRST_LOCK_MS
        assertEquals(200, route(get("/api/items", code)).status)
    }

    @Test
    fun locksGetLongerEachTime() {
        repeat(PcGuard.MAX_FAILURES) { guard.check("x", code) }
        now += PcGuard.FIRST_LOCK_MS
        repeat(PcGuard.MAX_FAILURES) { guard.check("x", code) }
        now += PcGuard.FIRST_LOCK_MS
        assertEquals(PcGuard.Verdict.LOCKED, guard.check(code, code))
        now += PcGuard.FIRST_LOCK_MS
        assertEquals(PcGuard.Verdict.OK, guard.check(code, code))
    }

    @Test
    fun missingOrEmptyCodeNeverMatches() {
        assertEquals(PcGuard.Verdict.WRONG, guard.check(null, code))
        assertEquals(PcGuard.Verdict.WRONG, PcGuard { now }.check("", ""))
    }

    @Test
    fun hostMustBeThePhonesIp() {
        assertTrue(PcHttp.isAllowedHost("192.168.0.7:8765", 8765))
        assertTrue(PcHttp.isAllowedHost("192.168.0.7", 8765))
        assertFalse(PcHttp.isAllowedHost("evil.example:8765", 8765))
        assertFalse(PcHttp.isAllowedHost("192.168.0.7:9999", 8765))
        assertFalse(PcHttp.isAllowedHost("999.1.1.1:8765", 8765))
        assertFalse(PcHttp.isAllowedHost(null, 8765))
        assertEquals(400, route(get("/", host = "rebind.evil.example:8765")).status)
    }

    @Test
    fun onlyLocalNetworkPeers() {
        assertTrue(PcHttp.isLocalPeer(InetAddress.getByName("192.168.1.20")))
        assertTrue(PcHttp.isLocalPeer(InetAddress.getByName("10.0.0.5")))
        assertTrue(PcHttp.isLocalPeer(InetAddress.getByName("172.20.1.1")))
        assertTrue(PcHttp.isLocalPeer(InetAddress.getByName("fe80::1")))
        assertTrue(PcHttp.isLocalPeer(InetAddress.getByName("fd12:3456::1")))
        assertFalse(PcHttp.isLocalPeer(InetAddress.getByName("8.8.8.8")))
        assertFalse(PcHttp.isLocalPeer(InetAddress.getByName("2001:4860:4860::8888")))
        assertFalse(PcHttp.isLocalPeer(null))
    }

    @Test
    fun oldTextsExpire() {
        PcInbox.push("old", now)
        assertEquals(1, PcInbox.snapshot(now).size)
        assertEquals(0, PcInbox.snapshot(now + PcInbox.KEEP_MS + 1).size)
    }

    @Test
    fun readsHeadAndRefusesHugeOnes() {
        val ok = PcHttp.readHead("GET /api/items HTTP/1.1\r\nHost: 10.0.0.2:8765\r\nX-SnapText-Code: AB\r\n\r\n".byteInputStream())!!
        assertEquals("GET", ok.method)
        assertEquals("/api/items", ok.path)
        assertEquals("10.0.0.2:8765", ok.headers["host"])
        assertNull(PcHttp.readHead(("GET / HTTP/1.1\r\nX: " + "a".repeat(PcHttp.MAX_HEAD_BYTES) + "\r\n\r\n").byteInputStream()))
        val many = (1..PcHttp.MAX_HEADERS + 5).joinToString("") { "H$it: v\r\n" }
        assertNull(PcHttp.readHead("GET / HTTP/1.1\r\n$many\r\n".byteInputStream()))
        assertNull(PcHttp.readHead("GET / HTTP/1.1\r\nHost: x".byteInputStream()))
    }

    @Test
    fun onlyGetIsAllowed() {
        assertEquals(405, route(PcHttp.Head("POST", "/api/items", mapOf("host" to "192.168.0.7"))).status)
        assertEquals(404, route(get("/api/itemsx")).status)
    }

    @Test
    fun jsonEscapesControlCharacters() {
        assertEquals("\"a\\\"b\\n\\u0001\\u2028\"", PcHttp.jsonString("a\"b\n\u0001\u2028"))
    }

    private fun ip(text: String) = InetAddress.getByName(text)
    private fun urls(networks: List<PcNetwork>, interfaces: List<Pair<String, List<InetAddress>>> = emptyList()) =
        PcAddresses.pick(networks, interfaces, 8765).map { it.url }

    @Test
    fun vpnAddressIsNeverShown() {
        val vpn = PcNetwork("tun0", listOf(ip("10.8.0.2")), wifi = true, vpn = true, active = true)
        val wifi = PcNetwork("wlan0", listOf(ip("fe80::1"), ip("192.168.0.7")), wifi = true)
        assertEquals(listOf("http://192.168.0.7:8765"), urls(listOf(vpn, wifi)))
    }

    @Test
    fun networkInUseComesFirst() {
        val old = PcNetwork("wlan0", listOf(ip("192.168.0.7")), wifi = true)
        val current = PcNetwork("wlan1", listOf(ip("192.168.35.20")), wifi = true, active = true)
        assertEquals(listOf("http://192.168.35.20:8765", "http://192.168.0.7:8765"), urls(listOf(old, current)))
    }

    @Test
    fun hotspotIsShownButMobileDataIsNot() {
        val mobile = PcNetwork("rmnet_data0", listOf(ip("10.120.3.4")), active = true)
        val interfaces = listOf(
            "lo" to listOf(ip("127.0.0.1")),
            "rmnet_data0" to listOf(ip("10.120.3.4")),
            "rmnet_data1" to listOf(ip("10.121.3.4")),
            "tun0" to listOf(ip("10.8.0.2")),
            "swlan0" to listOf(ip("192.168.43.1")),
        )
        assertEquals(listOf("http://192.168.43.1:8765"), urls(listOf(mobile), interfaces))
        assertEquals(emptyList<String>(), urls(listOf(mobile)))
    }

    @Test
    fun countsEachOpenPcOnceUntilItGoesQuiet() {
        val clients = PcClients { now }
        assertEquals(0, clients.count())
        clients.seen("192.168.0.10")
        clients.seen("192.168.0.10")
        clients.seen("192.168.0.11")
        assertEquals(2, clients.count())
        now += 3_000
        clients.seen("192.168.0.11")
        now += 3_000
        assertEquals(1, clients.count())
    }
}
