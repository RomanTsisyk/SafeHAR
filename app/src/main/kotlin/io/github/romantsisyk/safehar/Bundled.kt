package io.github.romantsisyk.safehar

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/**
 * The official mitmproxy build that ships inside the installer as an unchanged archive.
 * On first use it is unpacked into the user's app data folder (system tar keeps symlinks and, on macOS,
 * the notarized signature of mitmproxy.app). Later starts reuse it.
 */
object Bundled {
    private val lock = Any()

    fun archive(resources: Path?): Path? {
        val dir = resources?.resolve("mitmproxy") ?: return null
        if (!Files.isDirectory(dir)) return null
        return Files.list(dir).use { s -> s.toList() }.firstOrNull {
            it.name.startsWith("mitmproxy-") && (it.name.endsWith(".tar.gz") || it.name.endsWith(".zip"))
        }
    }

    /** Path to mitmdump from the bundled archive, unpacking it if needed. Blocks; call off the UI thread. */
    fun mitmdump(resources: Path?): Path? = synchronized(lock) {
        val arc = archive(resources) ?: return null
        val id = runCatching { Files.readAllLines(arc.resolveSibling("bundle.txt"))[1].take(16) }
            .getOrElse { arc.name.removeSuffix(".tar.gz").removeSuffix(".zip") }
        val root = Paths.appData.resolve("engines")
        val target = root.resolve(id)
        if (!Files.exists(target.resolve(".ok"))) {
            Files.createDirectories(root)
            val tmp = Files.createTempDirectory(root, ".unpack-")
            try {
                if (arc.name.endsWith(".zip")) unzip(arc, tmp) else untar(arc, tmp)
                target.toFile().deleteRecursively()
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE)
                Files.writeString(target.resolve(".ok"), arc.name)
            } finally {
                tmp.toFile().deleteRecursively()
            }
            // Old versions are no longer needed.
            Files.list(root).use { s -> s.toList() }.filter { it != target }.forEach { it.toFile().deleteRecursively() }
        }
        return find(target)
    }

    private fun find(dir: Path): Path? {
        val exe = if (Paths.isWindows) "mitmdump.exe" else "mitmdump"
        val mac = dir.resolve("mitmproxy.app/Contents/MacOS/mitmdump")
        if (mac.isRegularFile()) return mac
        return Files.walk(dir, 4).use { s -> s.filter { it.name == exe && it.isRegularFile() }.findFirst().orElse(null) }
            ?.also { it.toFile().setExecutable(true) }
    }

    private fun untar(arc: Path, into: Path) {
        val p = ProcessBuilder("tar", "-xzf", arc.toString(), "-C", into.toString()).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(120, TimeUnit.SECONDS) || p.exitValue() != 0) error("could not unpack mitmproxy: $out")
    }

    private fun unzip(arc: Path, into: Path) {
        ZipInputStream(Files.newInputStream(arc).buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val out = into.resolve(e.name).normalize()
                require(out.startsWith(into)) { "bad path in archive: ${e.name}" }
                if (e.isDirectory) Files.createDirectories(out)
                else {
                    Files.createDirectories(out.parent)
                    Files.copy(zip, out, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}
