package io.github.romantsisyk.safehar

import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** Where the app keeps its files and where it finds its tools, per OS. */
object Paths {
    private val osName = System.getProperty("os.name").lowercase()
    val isMac = osName.contains("mac")
    val isWindows = osName.contains("win")
    private val home: Path = Path.of(System.getProperty("user.home"))

    val appData: Path = when {
        isMac -> home.resolve("Library/Application Support/SafeHAR")
        isWindows -> Path.of(System.getenv("APPDATA") ?: home.resolve("AppData/Roaming").toString()).resolve("SafeHAR")
        else -> Path.of(System.getenv("XDG_DATA_HOME") ?: home.resolve(".local/share").toString()).resolve("safehar")
    }

    /**
     * Early builds used the name "Traffic Reader". Moves that app-data folder once, so the settings and the
     * proxy CA that a phone already trusts are kept. Does nothing when the new folder exists.
     */
    fun moveOldAppData() {
        val old = appData.resolveSibling(if (!isMac && !isWindows) "traffic-reader" else "Traffic Reader")
        if (Files.isDirectory(old) && !Files.exists(appData)) runCatching { Files.move(old, appData) }
    }

    /** mitmproxy's folder: its CA key lives here, so it stays in the user's own profile. */
    val confDir: Path = appData.resolve("mitmproxy")
    val settingsFile: Path = appData.resolve("settings.json")
    val phoneStateFile: Path = appData.resolve("phone-state.json")
    val caCert: Path = confDir.resolve("mitmproxy-ca-cert.cer")

    /**
     * Not in Documents or Desktop: iCloud Drive (macOS) and OneDrive (Windows) often sync those folders,
     * and recordings must not go to a cloud by accident.
     */
    val defaultRecordings: Path = home.resolve("SafeHAR Recordings")

    /** True when files in [p] are probably copied to a cloud (iCloud, OneDrive, Dropbox, Google Drive, Box). */
    fun looksSynced(p: Path): Boolean {
        val s = p.toAbsolutePath().normalize().toString().replace('\\', '/')
        val lower = s.lowercase()
        if (listOf("/library/mobile documents/", "/library/cloudstorage/", "onedrive", "dropbox", "google drive", "googledrive", "/box/")
                .any { lower.contains(it) }) return true
        // macOS "Desktop & Documents Folders" in iCloud: those two folders are synced.
        val icloudDocs = Files.isDirectory(home.resolve("Library/Mobile Documents/com~apple~CloudDocs/Documents"))
        return icloudDocs && (p.startsWith(home.resolve("Documents")) || p.startsWith(home.resolve("Desktop")))
    }

    /** Creates a folder only the current user can open (0700 where the file system supports it). */
    fun privateDir(p: Path): Path {
        Files.createDirectories(p)
        ownerOnly(p, "rwx------")
        return p
    }

    /** 0600 / 0700 on POSIX file systems; a no-op elsewhere (Windows profiles are private already). */
    fun ownerOnly(p: Path, perms: String = "rw-------") {
        runCatching { Files.setPosixFilePermissions(p, java.nio.file.attribute.PosixFilePermissions.fromString(perms)) }
    }

    val resourcesDir: Path? = System.getProperty("compose.application.resources.dir")?.let { Path.of(it) }
    private val devRoot: Path? = System.getProperty("tr.root")?.let { Path.of(it) }

    fun engineScript(): Path? = listOfNotNull(
        resourcesDir?.resolve("engine/addon.py"),
        devRoot?.resolve("engine/addon.py"),
    ).firstOrNull { Files.isRegularFile(it) }

    fun mitmdump(custom: String): Path? {
        val exe = if (isWindows) "mitmdump.exe" else "mitmdump"
        val candidates = buildList {
            if (custom.isNotBlank()) add(Path.of(custom))
            runCatching { Bundled.mitmdump(resourcesDir) }.getOrNull()?.let { add(it) }
            devRoot?.let { add(it.resolve(if (isWindows) ".venv/Scripts/$exe" else ".venv/bin/$exe")) }
            addAll(onPath(exe))
            if (isMac) { add(Path.of("/opt/homebrew/bin/mitmdump")); add(Path.of("/usr/local/bin/mitmdump")) }
        }
        return candidates.firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }
    }

    fun adb(custom: String): Path? {
        val exe = if (isWindows) "adb.exe" else "adb"
        val sdkDirs = buildList {
            System.getenv("ANDROID_HOME")?.let { add(Path.of(it)) }
            System.getenv("ANDROID_SDK_ROOT")?.let { add(Path.of(it)) }
            when {
                isMac -> add(home.resolve("Library/Android/sdk"))
                isWindows -> System.getenv("LOCALAPPDATA")?.let { add(Path.of(it).resolve("Android/Sdk")) }
                else -> add(home.resolve("Android/Sdk"))
            }
        }
        val candidates = buildList {
            if (custom.isNotBlank()) add(Path.of(custom))
            resourcesDir?.let { add(it.resolve("platform-tools").resolve(exe)) }
            sdkDirs.forEach { add(it.resolve("platform-tools").resolve(exe)) }
            addAll(onPath(exe))
            // An app started from Finder does not get the shell's PATH: look where Homebrew puts adb.
            if (isMac) { add(Path.of("/opt/homebrew/bin/adb")); add(Path.of("/usr/local/bin/adb")) }
        }
        return candidates.firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }
    }

    private fun onPath(exe: String): List<Path> =
        (System.getenv("PATH") ?: "").split(File.pathSeparatorChar).filter { it.isNotBlank() }.map { Path.of(it, exe) }
}
