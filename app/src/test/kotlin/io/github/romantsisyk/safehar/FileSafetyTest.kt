package io.github.romantsisyk.safehar

import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Saved recordings are private to the user, failed writes leave nothing behind, synced folders are spotted. */
class FileSafetyTest {

    // Windows (NTFS) has no POSIX permissions; there the user profile's ACL keeps the files private.
    private val posix = java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix")

    private fun assertPerms(expected: String, p: java.nio.file.Path) {
        if (posix) assertEquals(expected, PosixFilePermissions.toString(Files.getPosixFilePermissions(p)))
    }

    @Test
    fun savedHarIsReadableOnlyByTheOwner() {
        val dir = Files.createTempDirectory("tr-safe")
        val entries = dir.resolve("entries.jsonl")
        val line = """{"startedDateTime":"2026-11-23T07:00:00Z","request":{"url":"https://h.test/"}}"""
        Files.writeString(entries, line + "\n")
        val row = Row(1, "GET", "https://h.test/", "h.test", "/", 200, "", 0, 1.0, 1.0, 0, "", 0, 0, line.length)
        val out = dir.resolve("out/x.safe.har")
        Har.write(entries, listOf(row), out, "c", "e")
        assertPerms("rw-------", out)
        assertFalse(Files.exists(out.resolveSibling("x.safe.har.part")))
        assertTrue(Files.readString(out).contains("h.test"))

        val rec = dir.resolve("r.recovered.UNMASKED.har")
        assertEquals(1, Har.recover(entries, rec, "c"))
        assertPerms("rw-------", rec)
    }

    @Test
    fun aFailedWriteLeavesNoPartFile() {
        val dir = Files.createTempDirectory("tr-fail")
        val out = dir.resolve("x.har")
        // Row points past the end of the entries file: reading fails half way.
        val entries = dir.resolve("entries.jsonl").also { Files.writeString(it, "{}\n") }
        val bad = Row(1, "GET", "u", "h", "/", 200, "", 0, 1.0, 1.0, 0, "", 0, 100, 50)
        assertFailsWith<Exception> { Har.write(entries, listOf(bad), out, "c", "e") }
        assertFalse(Files.exists(dir.resolve("x.har.part")))
        assertFalse(Files.exists(out))
    }

    @Test
    fun privateDirIsOwnerOnly() {
        val d = Paths.privateDir(Files.createTempDirectory("tr-p").resolve("a/b"))
        assertPerms("rwx------", d)
    }

    @Test
    fun syncedFoldersAreSpotted() {
        val home = java.nio.file.Path.of(System.getProperty("user.home"))
        assertTrue(Paths.looksSynced(home.resolve("Library/Mobile Documents/com~apple~CloudDocs/Rec")))
        assertTrue(Paths.looksSynced(java.nio.file.Path.of("C:/Users/me/OneDrive/Recordings")))
        assertTrue(Paths.looksSynced(home.resolve("Dropbox/x")))
        assertFalse(Paths.looksSynced(Paths.defaultRecordings))
        assertFalse(Paths.looksSynced(java.nio.file.Path.of("/Volumes/External/recordings")))
    }
}
