package io.github.romantsisyk.safehar

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Desktop
import java.awt.Dimension
import javax.swing.SwingUtilities
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.StandardOpenOption

fun main(args: Array<String>) {
    Paths.moveOldAppData() // before the self-test too: it unpacks the engine into the app-data folder
    if ("--self-test" in args) kotlin.system.exitProcess(SelfTest.run())
    val settings = Settings.load()
    if (!takeInstanceLock()) {
        I18n.apply(settings.language)
        javax.swing.JOptionPane.showMessageDialog(null, t("window.alreadyRunning"), "SafeHAR", javax.swing.JOptionPane.INFORMATION_MESSAGE)
        kotlin.system.exitProcess(0)
    }
    // The macOS title bar follows the app theme (read once at start).
    val appearance = when (settings.theme) { "dark" -> "NSAppearanceNameDarkAqua"; "light" -> "NSAppearanceNameAqua"; else -> "system" }
    System.setProperty("apple.awt.application.appearance", appearance)
    app()
}

/** Held for the whole life of the process (never released by hand; the OS frees it when the process ends). */
private var instanceLock: FileLock? = null

/**
 * One app per user. A second copy would run the crash cleanup of the first one at its start:
 * it would turn the phone proxy off and delete the session folder of a recording in progress.
 * If the lock cannot be made at all (odd file system), the app still starts.
 */
private fun takeInstanceLock(): Boolean = runCatching {
    Paths.privateDir(Paths.appData)
    val channel = FileChannel.open(Paths.appData.resolve("app.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
    instanceLock = channel.tryLock()
    instanceLock != null
}.getOrDefault(true)

/**
 * macOS Quit (⌘Q, the Dock menu, log out) skips the window's close request: by default AWT ends the process,
 * and only the shutdown hook runs (proxy off, no HAR saved). Stop and save first, as a window close does,
 * then let the quit go on. Other systems have no app-level Quit; there the window close does this.
 */
private var quitting = false

private fun installQuitHandler(recorder: Recorder) {
    if (!Desktop.isDesktopSupported()) return
    val desktop = Desktop.getDesktop()
    if (!desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) return
    desktop.setQuitHandler { _, response ->
        SwingUtilities.invokeLater {
            if (quitting) return@invokeLater
            quitting = true
            recorder.shutdown { response.performQuit() }
        }
    }
}

private fun shortcut(key: Key) = if (Keys.mac) KeyShortcut(key, meta = true) else KeyShortcut(key, ctrl = true)


private fun app() = application {
    val recorder = remember { Recorder() }
    val ui = remember { UiState() }
    val state = rememberWindowState(size = DpSize(1280.dp, 820.dp))
    val st = recorder.state
    Window(
        onCloseRequest = { recorder.shutdown { exitApplication() } },
        state = state,
        title = if (st is RecState.Recording) t("window.recording") else "SafeHAR",
        icon = AppLogo.painter,
        onPreviewKeyEvent = { e ->
            // Plain ↑/↓ move through the list from anywhere; with a modifier (Shift-select text) they keep their usual job.
            if (e.type != KeyEventType.KeyDown || e.isShiftPressed || e.isMetaPressed || e.isCtrlPressed || e.isAltPressed) false
            else when (e.key) {
                Key.Escape -> if (ui.query.isNotEmpty()) { ui.query = ""; true } else false
                Key.DirectionDown -> ui.moveSelection(1)
                Key.DirectionUp -> ui.moveSelection(-1)
                else -> false
            }
        },
    ) {
        LaunchedEffect(Unit) {
            window.minimumSize = Dimension(960, 600)
            installQuitHandler(recorder)
        }
        MenuBar {
            Menu(t("menu.recording"), mnemonic = 'R') {
                Item(
                    if (st is RecState.Recording) t("menu.stop") else t("menu.start"),
                    shortcut = shortcut(Key.R),
                    enabled = st == RecState.Idle || st is RecState.Recording,
                    onClick = { if (recorder.state is RecState.Recording) recorder.stop() else recorder.start() },
                )
                Item(
                    t("menu.clear"), shortcut = shortcut(Key.K),
                    enabled = st !is RecState.Recording && recorder.rows.isNotEmpty(),
                    onClick = { recorder.clearList(); ui.selected = null },
                )
                Separator()
                Item(t("menu.showSaved"), enabled = recorder.lastSaved != null, onClick = { recorder.lastSaved?.let(::reveal) })
            }
            Menu(t("menu.edit"), mnemonic = 'E') {
                Item(t("menu.find"), shortcut = shortcut(Key.F), onClick = { ui.focusFilter() })
            }
            Menu(t("menu.tools"), mnemonic = 'T') {
                Item(t("menu.cert"), onClick = { ui.showCert = true })
                Item(t("menu.settings"), shortcut = shortcut(Key.Comma), onClick = { ui.showSettings = true })
            }
        }
        AppTheme(recorder.settings.theme, recorder.settings.textScale) { AppScreen(recorder, ui) }
    }
}
