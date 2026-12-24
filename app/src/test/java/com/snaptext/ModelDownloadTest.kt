package com.snaptext

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class ModelDownloadTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: ServerSocket
    private val served = ConcurrentHashMap<String, ByteArray>()
    private val requests = CopyOnWriteArrayList<String>()

    private val a = ByteArray(200_000) { (it % 251).toByte() }
    private val b = ByteArray(1_000) { (it % 13).toByte() }
    private val dir get() = File(tmp.root, "model")

    @Before
    fun start() {
        served["/a"] = a
        served["/b"] = b
        server = ServerSocket(0, 10, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (true) runCatching { server.accept().use(::answer) }.onFailure { if (server.isClosed) return@thread }
        }
    }

    private fun answer(socket: Socket) {
        val input = socket.getInputStream().bufferedReader()
        val path = input.readLine().split(' ')[1]
        while (!input.readLine().isNullOrEmpty()) Unit
        requests += path
        val body = served[path]
        val status = if (body == null) "404 Not Found" else "200 OK"
        val out = socket.getOutputStream()
        out.write("HTTP/1.1 $status\r\nContent-Length: ${body?.size ?: 0}\r\nConnection: close\r\n\r\n".toByteArray())
        if (body != null) out.write(body)
        out.flush()
    }

    @After
    fun stop() = server.close()

    private fun model(name: String, body: ByteArray) = ModelFile(
        name, "http://127.0.0.1:${server.localPort}/$name", body.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it) },
    )

    private fun download(free: Long = Long.MAX_VALUE) = ModelDownload(dir, listOf(model("a", a), model("b", b))) { free }

    @Test
    fun downloadsAndReportsProgress() {
        val d = download()
        assertFalse(d.isComplete())
        val seen = ArrayList<Long>()
        d.run { seen += it }
        assertTrue(d.isComplete() && d.isIntact())
        assertEquals(seen.sorted(), seen)
        assertEquals((a.size + b.size).toLong(), seen.last())
        d.delete()
        assertFalse(d.isComplete())
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test
    fun aDamagedDownloadIsNotKept() {
        served["/a"] = a.copyOf().also { it[5] = 99 }
        assertThrows(ModelDownload.Corrupt::class.java) { download().run {} }
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test
    fun aRetryOnlyFetchesWhatIsMissing() {
        served.remove("/b")
        assertThrows(IOException::class.java) { download().run {} }
        served["/b"] = b
        requests.clear()
        val d = download()
        d.run {}
        assertTrue(d.isIntact())
        assertEquals(listOf("/b"), requests.toList())
    }

    @Test
    fun aNewVersionReplacesTheOldFile() {
        val first = ModelDownload(dir, listOf(model("a", a), model("b", b))) { Long.MAX_VALUE }
        first.run {}
        requests.clear()
        val newer = b.copyOf().also { it[0] = 42 }
        served["/b2"] = newer
        val second = ModelDownload(dir, listOf(model("a", a), model("b2", newer))) { Long.MAX_VALUE }
        assertFalse(second.isComplete())
        second.run {}
        assertTrue(second.isIntact())
        assertEquals(listOf("/b2"), requests.toList())
        assertEquals(setOf("a", "b2"), dir.list()!!.toSet())
    }

    @Test
    fun aFileChangedOnThePhoneIsNoticed() {
        val d = download()
        d.run {}
        File(dir, "b").writeBytes(b.copyOf().also { it[0] = 42 })
        assertTrue(d.isComplete())
        assertFalse(d.isIntact())
    }

    @Test
    fun aFullPhoneIsToldBeforeDownloading() {
        assertThrows(ModelDownload.LowStorage::class.java) { download(free = 1_000_000).run {} }
        assertEquals(0, requests.size)
    }
}
