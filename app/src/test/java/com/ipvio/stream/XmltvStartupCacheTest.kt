package com.ipvio.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CancellationException

class XmltvStartupCacheTest {
    @get:Rule val folder = TemporaryFolder()

    private val channel = EpgMatchLogic.Channel("channel", "TV One", "one", "en")
    private val urls = listOf("https://example.test/guide?password=example")
    private val key = XmltvStartupCache.key(0, urls, listOf(channel))
    private fun show(title: String, start: Long, end: Long) = EpgEntry(title, "Description", start, end)

    @Test fun savesTheCurrentAndTwoNextShowsWithoutDescriptions() {
        XmltvStartupCache(folder.root).write(key, mapOf("one" to listOf(
            show("Past", 80, 90), show("Current", 90, 110), show("Next", 110, 120),
            show("Next duplicate", 110, 120), show("Later", 120, 130), show("Omitted", 130, 140),
        )), emptyMap(), emptyMap(), 100)

        val preview = XmltvStartupCache(folder.root).read(key, 100)!!
        assertEquals(listOf("Current", "Next", "Later"), preview.programmes.getValue("one").map(EpgEntry::title))
        assertTrue(preview.programmes.getValue("one").all { it.desc.isEmpty() && it.longDescription == null })
    }

    @Test fun expiresProgrammesAndRetainsOnlyLiveChannelMappings() {
        val cache = XmltvStartupCache(folder.root)
        cache.write(key, mapOf("one" to listOf(show("Ending", 90, 110), show("New", 110, 120)),
            "two" to listOf(show("Short", 95, 110))), mapOf("alias" to "one", "expired" to "two"),
            mapOf("item" to "one", "missing" to "three"), 100)

        val preview = cache.read(key, 110)!!
        assertEquals(listOf("New"), preview.programmes.getValue("one").map(EpgEntry::title))
        assertEquals(setOf("one"), preview.programmes.keys)
        assertEquals(mapOf("alias" to "one"), preview.redirects)
        assertEquals(mapOf("item" to "one"), preview.matchedItems)
        assertNull(cache.read(key, 120))
    }

    @Test fun separatesGuideSourcesProfilesAndChannelMatches() {
        val cache = XmltvStartupCache(folder.root)
        val rows = mapOf("one" to listOf(show("First", 90, 110), show("Second", 110, 120), show("Third", 120, 130)))
        cache.write(key, rows, emptyMap(), emptyMap(), 80)
        val preview = cache.read(key, 80)!!
        assertEquals(listOf("First", "Second"), preview.programmes.getValue("one").map(EpgEntry::title))
        val changed = EpgMatchLogic.Channel("channel", "Renamed TV", "one", "en")
        assertNotEquals(key, XmltvStartupCache.key(0, urls, listOf(changed)))
        assertNull(cache.read(XmltvStartupCache.key(1, urls, listOf(channel)), 80))
        val otherKey = XmltvStartupCache.key(0, listOf("https://example.test/other"), listOf(channel))
        assertNull(cache.read(otherKey, 80))
        cache.write(otherKey, rows, emptyMap(), emptyMap(), 80)
        assertTrue(cache.read(key, 80) != null)
        val files = folder.root.walk().filter { it.isFile }.toList()
        assertTrue(files.all { "example" !in it.name && "password" !in it.readBytes().toString(Charsets.ISO_8859_1) })
    }

    @Test fun ignoresAnIncompleteCacheAndPreservesTheLastSuccessfulWriteOnCancellation() {
        val cache = XmltvStartupCache(folder.root)
        cache.write(key, mapOf("one" to listOf(show("Saved", 90, 110))), emptyMap(), emptyMap(), 100)
        var checks = 0
        try {
            cache.write(key, mapOf("one" to listOf(show("Aborted", 90, 110))), emptyMap(), emptyMap(), 100) {
                if (++checks == 3) throw CancellationException()
            }
        } catch (_: CancellationException) {
            // The worker can be replaced by a newer guide load before publishing this file.
        }
        assertEquals("Saved", cache.read(key, 100)?.programmes?.getValue("one")?.single()?.title)
        val file = folder.root.walk().single { it.isFile }
        file.writeBytes(file.readBytes().dropLast(1).toByteArray())
        assertNull(cache.read(key, 100))
    }
}
