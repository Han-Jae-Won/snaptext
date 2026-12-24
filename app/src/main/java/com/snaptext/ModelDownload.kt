package com.snaptext

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One file to download, with the size and SHA-256 it must have. */
class ModelFile(val name: String, val url: String, val bytes: Long, val sha256: String)

/**
 * Downloads a set of files into [dir]. A file only gets its real name after its size and checksum match,
 * so a broken or half download is never used. Files that already arrived are kept when a later one fails.
 */
class ModelDownload(
    private val dir: File,
    private val files: List<ModelFile>,
    private val freeBytes: () -> Long = { dir.usableSpace },
) {
    class LowStorage : IOException("not enough storage")
    class Corrupt(name: String) : IOException("$name does not match its checksum")

    fun file(f: ModelFile) = File(dir, f.name)

    /** Quick check by size only. */
    fun isComplete() = files.all { file(it).length() == it.bytes }

    fun isIntact() = files.all { file(it).length() == it.bytes && sha256(file(it)) == it.sha256 }

    fun delete() {
        dir.listFiles()?.forEach { it.delete() }
    }

    /** Blocks until every file is here. [onProgress] gets the bytes done so far. Interrupt the thread to stop. */
    fun run(onProgress: (Long) -> Unit) {
        dir.mkdirs()
        dir.listFiles { f -> f.name.endsWith(PART) }?.forEach { it.delete() }
        val missing = files.filter { file(it).length() != it.bytes }
        val needed = missing.sumOf { it.bytes }
        if (freeBytes() < needed + SPARE_BYTES) throw LowStorage()
        var done = files.sumOf { it.bytes } - needed
        onProgress(done)
        for (f in missing) {
            val part = File(dir, f.name + PART)
            try {
                fetch(f, part) { onProgress(done + it) }
                if (!part.renameTo(file(f))) throw IOException("could not store ${f.name}")
            } finally {
                part.delete()
            }
            done += f.bytes
        }
        // Everything new is here, so files of an older version can go.
        val names = files.map { it.name }
        dir.listFiles { f -> f.name !in names }?.forEach { it.delete() }
    }

    private fun fetch(f: ModelFile, part: File, onProgress: (Long) -> Unit) {
        val connection = URL(f.url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode} for ${f.name}")
            val digest = MessageDigest.getInstance("SHA-256")
            var got = 0L
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                        val n = input.read(buffer)
                        if (n < 0) break
                        got += n
                        // Longer than expected is the wrong file; don't fill the phone with it.
                        if (got > f.bytes) throw Corrupt(f.name)
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                        onProgress(got)
                    }
                }
            }
            if (got < f.bytes) throw IOException("${f.name} stopped at $got of ${f.bytes} bytes")
            if (hex(digest) != f.sha256) throw Corrupt(f.name)
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return hex(digest)
    }

    private fun hex(digest: MessageDigest) = digest.digest().joinToString("") { "%02x".format(it) }

    private companion object {
        const val PART = ".part"
        const val TIMEOUT_MS = 20_000
        /** Left free after the download, so the phone doesn't run full. */
        const val SPARE_BYTES = 50L * 1024 * 1024
    }
}
