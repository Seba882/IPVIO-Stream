package com.ipvio.stream

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** A small, disposable copy of the guide for cold starts. The full schedule is fetched separately. */
internal class XmltvStartupCache(cacheDir: File) {
    private val directory = File(cacheDir, "xmltv-startup")

    class Preview(
        val programmes: Map<String, List<EpgEntry>>,
        val redirects: Map<String, String>,
        val matchedItems: Map<String, String>,
    )

    fun read(key: String, now: Long): Preview? {
        val file = File(directory, key + SUFFIX)
        if (file.length() !in 1..MAX_BYTES.toLong()) return null
        return try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                if (input.readInt() != VERSION || input.readLong() <= now) return null
                val programmes = HashMap<String, List<EpgEntry>>()
                repeat(input.count(MAX_CHANNELS)) {
                    val channel = input.readUTF()
                    val rows = ArrayList<EpgEntry>(MAX_SHOWS)
                    val showCount = input.readUnsignedByte()
                    if (showCount !in 1..MAX_SHOWS) return null
                    repeat(showCount) {
                        val start = input.readLong()
                        val end = input.readLong()
                        val title = input.readUTF()
                        if (end > now && end > start) rows.add(EpgEntry(title, "", start, end))
                    }
                    if (rows.isNotEmpty()) programmes[channel] = rows
                }
                val redirects = input.readLinks(programmes)
                val matchedItems = input.readLinks(programmes)
                if (programmes.isEmpty() || input.read() != -1) null else Preview(programmes, redirects, matchedItems)
            }
        } catch (_: IOException) {
            null
        }
    }

    fun write(
        key: String, programmes: Map<String, List<EpgEntry>>, redirects: Map<String, String>,
        matchedItems: Map<String, String>, now: Long, checkpoint: () -> Unit = {},
    ) {
        if (programmes.size !in 1..MAX_CHANNELS) return
        val rows = HashMap<String, List<EpgEntry>>(programmes.size)
        for ((channel, entries) in programmes) {
            checkpoint()
            val current = entries.firstOrNull { it.start <= now && it.end > now }
            val nextStartsAt = current?.end ?: (now + 1)
            // The full schedule is sorted by start time before being published.
            var first = entries.binarySearchBy(nextStartsAt) { it.start }.let { if (it < 0) -it - 1 else it }
            while (first > 0 && entries[first - 1].start == nextStartsAt) first--
            val next = entries.subList(first, entries.size).asSequence().distinctBy { it.start }.take(2).toList()
            val upcoming = listOfNotNull(current) + next
            if (upcoming.isNotEmpty()) rows[channel] = upcoming
        }
        if (rows.isEmpty()) return
        directory.mkdirs()
        val tmp = try { File.createTempFile("guide-", ".part", directory) } catch (_: IOException) { return }
        try {
            DataOutputStream(tmp.outputStream().buffered()).use { output ->
                output.writeInt(VERSION)
                output.writeLong(rows.values.maxOf { shows -> shows.maxOf(EpgEntry::end) })
                output.writeInt(rows.size)
                for ((channel, entries) in rows) {
                    checkpoint()
                    output.writeUTF(channel)
                    output.writeByte(entries.size)
                    for (entry in entries) {
                        output.writeLong(entry.start)
                        output.writeLong(entry.end)
                        output.writeUTF(entry.title.take(MAX_TITLE))
                    }
                    if (output.size() > MAX_BYTES) return
                }
                output.writeLinks(redirects, rows)
                output.writeLinks(matchedItems, rows)
                if (output.size() > MAX_BYTES) return
            }
            checkpoint()
            val file = File(directory, key + SUFFIX)
            if (tmp.renameTo(file)) prune(file)
        } catch (_: IOException) {
            // A failed write leaves the previous guide available.
        } finally {
            tmp.delete()
        }
    }

    private fun DataInputStream.count(max: Int): Int {
        val count = readInt()
        if (count !in 0..max) throw IOException("Invalid guide cache entry count")
        return count
    }

    private fun DataInputStream.readLinks(rows: Map<String, List<EpgEntry>>): Map<String, String> {
        val links = HashMap<String, String>()
        repeat(count(MAX_CHANNELS)) {
            val from = readUTF()
            val to = readUTF()
            if (to in rows) links[from] = to
        }
        return links
    }

    private fun DataOutputStream.writeLinks(links: Map<String, String>, rows: Map<String, List<EpgEntry>>) {
        val kept = links.filterValues { it in rows }.entries.take(MAX_CHANNELS)
        writeInt(kept.size)
        for ((from, to) in kept) {
            writeUTF(from)
            writeUTF(to)
            if (size() > MAX_BYTES) throw IOException("Guide cache size exceeded")
        }
    }

    private fun prune(current: File) {
        directory.listFiles { file -> file != current && file.name.endsWith(SUFFIX) }
            ?.sortedByDescending(File::lastModified)?.drop(MAX_FILES - 1)?.forEach { it.delete() }
        val cutoff = System.currentTimeMillis() - 86_400_000L
        directory.listFiles { file -> file.extension == "part" && file.lastModified() < cutoff }?.forEach { it.delete() }
    }

    companion object {
        private const val VERSION = 1
        private const val SUFFIX = ".xmltv-startup"
        private const val MAX_BYTES = 4 * 1024 * 1024
        private const val MAX_FILES = 3
        private const val MAX_CHANNELS = 20_000
        private const val MAX_SHOWS = 3
        private const val MAX_TITLE = 512

        /** Include the matching inputs, with length prefixes to keep different inputs distinct. Never store source URLs. */
        fun key(profile: Int, urls: List<String>, channels: List<EpgMatchLogic.Channel>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            fun field(value: String) {
                val bytes = value.toByteArray(Charsets.UTF_8)
                digest.update("${bytes.size}:".toByteArray(Charsets.US_ASCII))
                digest.update(bytes)
            }
            field(profile.toString())
            field(urls.size.toString())
            for (url in urls) field(url)
            for (channel in channels) {
                field(channel.id)
                field(channel.name)
                field(channel.tvgId.orEmpty())
                field(channel.lang.orEmpty())
            }
            return UpdateLogic.hex(digest.digest())
        }
    }
}
