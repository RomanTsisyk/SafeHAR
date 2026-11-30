import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.material3)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.swing) // Dispatchers.Main on desktop
    testImplementation(kotlin("test"))
}

// ---------- app resources: the Python engine (all OSes) + mitmproxy for the OS that builds ----------

val appResources = layout.buildDirectory.dir("appResources")

val engineResources = tasks.register<Sync>("engineResources") {
    from(rootProject.layout.projectDirectory.dir("engine")) { include("*.py") }
    into(appResources.map { it.dir("common/engine") })
}

/*
 * The official standalone mitmproxy build, unchanged, as an archive. The app unpacks it on first use
 * (system tar keeps the symlinks and the notarized signature of mitmproxy.app on macOS).
 * jpackage builds only for the OS it runs on, so each OS bundles its own archive.
 */
val mitmVersion = "12.3.1"
val hostOs = System.getProperty("os.name").lowercase().let {
    when {
        it.contains("mac") -> "macos"
        it.contains("win") -> "windows"
        else -> "linux"
    }
}
val hostArm = System.getProperty("os.arch").let { it == "aarch64" || it == "arm64" }
val mitmArchive = when (hostOs) {
    "macos" -> "mitmproxy-$mitmVersion-macos-${if (hostArm) "arm64" else "x86_64"}.tar.gz"
    "windows" -> "mitmproxy-$mitmVersion-windows-x86_64.zip"
    else -> "mitmproxy-$mitmVersion-linux-${if (hostArm) "aarch64" else "x86_64"}.tar.gz"
}
// sha256 of the archives. mitmproxy publishes no checksums: each hash was taken from two independent downloads
// (a local machine and GitHub CI) that matched. An archive missing here is accepted and its hash printed: pin it here.
val mitmSha256 = mapOf(
    "mitmproxy-12.3.1-macos-arm64.tar.gz" to "9b7f7a8e3fd1b1544089c937c579ef1f0f503f0ea598c25bda9eab077c735b93",
    "mitmproxy-12.3.1-macos-x86_64.tar.gz" to "f4cf5e563e7068af297a27be97686f58917760d3c0dcc6a997ca83f6f5ffb3db",
    "mitmproxy-12.3.1-windows-x86_64.zip" to "336c03e7215876af329f57c44b1b738cfb22cd29dc7cd4c0714f15c7648af829",
    "mitmproxy-12.3.1-linux-x86_64.tar.gz" to "f7b4237f5702f6cd21357fe6e4680a7e905f8f9b816b872230d018ea696c34d5",
)
val composeOsDir = "$hostOs-${if (hostArm) "arm64" else "x64"}"

val bundleMitmproxy = tasks.register("bundleMitmproxy") {
    description = "Downloads the official mitmproxy build for this OS and puts it into the app resources."
    val cacheFile = rootProject.layout.projectDirectory.file(".cache/mitmproxy/$mitmArchive").asFile
    val outDir = appResources.map { it.dir("$composeOsDir/mitmproxy") }
    val archive = mitmArchive
    val expected = mitmSha256[mitmArchive]
    val url = "https://downloads.mitmproxy.org/$mitmVersion/$mitmArchive"
    inputs.property("archive", archive)
    outputs.dir(outDir)
    doLast {
        if (!cacheFile.exists()) {
            cacheFile.parentFile.mkdirs()
            val part = File(cacheFile.path + ".part")
            logger.lifecycle("Downloading $url")
            URI(url).toURL().openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            part.renameTo(cacheFile)
        }
        val sha = MessageDigest.getInstance("SHA-256").digest(cacheFile.readBytes()).joinToString("") { "%02x".format(it) }
        if (expected != null && sha != expected) {
            cacheFile.delete()
            throw GradleException("$archive: sha256 $sha does not match the pinned $expected")
        }
        if (expected == null) logger.warn("$archive is not pinned. sha256 = $sha (add it to mitmSha256 after checking).")
        val dir = outDir.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        cacheFile.copyTo(File(dir, archive))
        File(dir, "bundle.txt").writeText("$archive\n$sha\n")
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(engineResources, bundleMitmproxy) }

// Development runs use <repo>/.venv (or the bundled build if prepareAppResources ran).
tasks.withType<JavaExec>().configureEach {
    systemProperty("tr.root", rootProject.projectDir.absolutePath)
}

tasks.test {
    useJUnitPlatform()
    systemProperty("tr.root", rootProject.projectDir.absolutePath)
    // Full stack traces in the console, so a CI failure can be read from the log.
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// A full JDK with jpackage (Android Studio's JBR has none). Gradle downloads it once into ~/.gradle/jdks.
val packagingJdk = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(21))
    vendor.set(JvmVendorSpec.ADOPTIUM)
}

compose.desktop {
    application {
        mainClass = "io.github.romantsisyk.safehar.MainKt"
        javaHome = packagingJdk.get().metadata.installationPath.asFile.absolutePath
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "SafeHAR"
            packageVersion = "0.2.2"
            description = "Records an Android phone's network traffic to a sanitized HAR file."
            vendor = "Roman Tsisyk"
            modules("java.desktop", "java.naming", "jdk.unsupported")
            appResourcesRootDir.set(appResources)
            macOS {
                // macOS refuses a 0.x bundle version; the app itself reports Har.VERSION.
                packageVersion = "1.0.4"
                bundleID = "io.github.romantsisyk.safehar"
                dockName = "SafeHAR"
                iconFile.set(project.file("icons/icon.icns"))
            }
            windows {
                // A Start-menu entry and a desktop shortcut: without them people cannot find the app after the MSI.
                menu = true
                shortcut = true
                menuGroup = "SafeHAR"
                upgradeUuid = "4f0f2a0e-6a51-4d1c-9b3e-2b1f6f1d7a11"
                iconFile.set(project.file("icons/icon.ico"))
            }
            linux {
                packageName = "safehar"
                // An application-menu entry (.desktop file) for the .deb.
                shortcut = true
                menuGroup = "Development"
                appCategory = "Development"
                iconFile.set(project.file("icons/icon.png"))
            }
        }
    }
}

/*
 * jpackage's .dmg gets no "Applications" shortcut when its Finder script cannot run (no automation permission,
 * CI). People then do not know where to drag the app. Add the shortcut to the finished image.
 */
val addApplicationsLink = tasks.register<Exec>("addApplicationsLinkToDmg") {
    enabled = hostOs == "macos"
    val dmgDir = layout.buildDirectory.dir("compose/binaries/main/dmg").get().asFile
    // A finalizer also runs when packageDmg failed: then there is nothing to do, and no error must hide the real one.
    onlyIf { dmgDir.listFiles()?.any { it.name.endsWith(".dmg") } == true }
    commandLine(
        "sh", "-c",
        """
        set -e
        for D in "$1"/*.dmg; do
          [ -e "${'$'}D" ] || continue
          T=$(mktemp -d)
          M=""
          trap '[ -n "${'$'}M" ] && hdiutil detach "${'$'}M" -quiet -force; rm -rf "${'$'}T"' EXIT
          hdiutil convert "${'$'}D" -format UDRW -o "${'$'}T/rw.dmg" -quiet
          M=$(hdiutil attach -nobrowse -noverify -noautoopen "${'$'}T/rw.dmg" | awk -F'\t' '/\/Volumes\//{print ${'$'}NF}' | tail -1)
          [ -e "${'$'}M/Applications" ] || ln -s /Applications "${'$'}M/Applications"
          hdiutil detach "${'$'}M" -quiet
          M=""
          # Write next to the old image first; replace it only when the new one is complete.
          hdiutil convert "${'$'}T/rw.dmg" -format UDZO -imagekey zlib-level=9 -o "${'$'}T/out.dmg" -quiet
          mv -f "${'$'}T/out.dmg" "${'$'}D"
        done
        """.trimIndent(),
        "sh", dmgDir.absolutePath,
    )
}
tasks.matching { it.name == "packageDmg" || it.name == "packageReleaseDmg" }.configureEach { finalizedBy(addApplicationsLink) }
