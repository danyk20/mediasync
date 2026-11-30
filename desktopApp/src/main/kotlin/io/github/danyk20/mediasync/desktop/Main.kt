/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import dev.zacsweers.metro.createGraphFactory
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import io.github.danyk20.mediasync.core.designsystem.component.LocalDesktopLayout
import io.github.danyk20.mediasync.core.designsystem.component.LocalIsComputer
import io.github.danyk20.mediasync.core.designsystem.theme.MediaSyncTheme
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.diagnostics.logCrashes
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.feature.diagnostics.LocalResetMediaSync
import io.github.danyk20.mediasync.feature.producer.DropBanner
import io.github.danyk20.mediasync.feature.producer.MediaDropTarget
import io.github.danyk20.mediasync.navigation.MediaSyncNavigation
import java.awt.Dimension
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val WINDOW_TITLE = "MediaSync"

/**
 * The desktop app: sends or receives, as the user chose (docs/PLAN.md §9, M8 and M9), and the command line to it.
 *
 * A command line call, or a second start, first asks the running copy (see [LaunchDecision]); only when there is none
 * does this process start the app. Commands that need no app are answered here, without building the graph or
 * touching the desktop (AWT).
 */
fun main(arguments: Array<String>) {
    val command = CliParser.parse(arguments.toList())
    when (command) {
        CliCommand.Help -> exitWith(HELP_TEXT, CliExit.OK)
        CliCommand.Version -> exitWith("MediaSync ${AppVersion.current}", CliExit.OK)
        is CliCommand.Invalid -> exitWith(command.message, CliExit.FAILED, toError = true)
        else -> Unit
    }
    // A command line call never shows a Dock icon: it does not use the desktop at all.
    if (!command.startsApp) System.setProperty("java.awt.headless", "true")
    val paths = AppPaths.resolve()
    val client = ControlClient(paths.controlSocket, paths.controlToken)
    val decision = LaunchDecision(client, paths.controlLock, out = System.out::println, err = System.err::println)
    when (val launch = decision.decide(arguments.toList(), command)) {
        is Launch.Forwarded -> exitProcess(launch.exitCode)
        is Launch.Failed -> exitWith(launch.message, launch.exitCode, toError = true)
        is Launch.StartHere -> startApp(paths, arguments, launch)
    }
}

private fun exitWith(text: String, code: Int, toError: Boolean = false): Nothing {
    if (toError) System.err.println(text) else println(text)
    exitProcess(code)
}

/** Starts the app as the running copy: its graph, its command line, then the window (unless it starts hidden). */
private fun startApp(paths: AppPaths, arguments: Array<String>, start: Launch.StartHere) {
    val graph = createGraphFactory<DesktopGraph.Factory>().create(paths)
    Diagnostics.install(graph.diagnosticLog)
    Diagnostics.logCrashes(graph.diagnosticLog::flush)
    println("MediaSync ${AppVersion.current}: data in ${graph.paths.root}")
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // Keeps the diagnostic log to the size chosen in Settings, from start-up on (a smaller size drops the oldest).
    scope.launch { graph.settings.diagnosticsLogBytes.collect(graph.diagnosticLog::limitTo) }
    // Starts the part of the stored role, now or once the user chooses one.
    scope.launch { graph.roles.run(scope) }
    startBackgroundWork(graph, scope)
    val commands = AppCommands()
    commands.openedLink.value = start.initialLink
    // Links the desktop hands to the app (macOS) and a click on the Dock icon; before the window, so none is lost.
    AppUrlHandler.install(onLink = { commands.openLink(it) }, onReopen = { commands.showWindow() })
    val server = startCommandLine(paths, DesktopCommandHandler(graph, commands), scope)
    val shutdown = AppShutdown(
        listOf({ server.close() }) + graph.shutdownSteps(scope) + listOf({ start.lock.close() }),
    )
    application { MediaSyncApp(graph, scope, commands, shutdown, arguments) }
}

/** The command line's socket of this copy. When it cannot be opened the app runs without it, and says so. */
private fun startCommandLine(paths: AppPaths, handler: ControlHandler, scope: CoroutineScope): ControlServer {
    val server = ControlServer(paths.controlSocket, paths.controlToken, handler, scope)
    runCatching { server.start() }.onFailure {
        logStartProblem("Terminal commands (mediasync status, pair, quit) are unavailable: ${it.message}")
    }
    return server
}

/** The window of the app, and its tray; a pairing link opened from outside shows the window. */
@Composable
private fun ApplicationScope.MediaSyncApp(
    graph: DesktopGraph,
    scope: CoroutineScope,
    commands: AppCommands,
    shutdown: AppShutdown,
    arguments: Array<String>,
) {
    val trayAvailable = remember { trayAvailable() }
    var visible by remember { mutableStateOf(!startsHidden(arguments, trayAvailable)) }
    val openedLink by commands.openedLink.collectAsState()
    LaunchedEffect(openedLink) { if (openedLink != null) visible = true }
    val windowState = rememberWindowPlacement(graph.paths.windowState)
    // Whichever part runs reports whether it waits for the keychain.
    val state by remember {
        combine(graph.receiving.state, graph.sending.state) { receiving, sending -> receiving ?: sending }
    }.collectAsState(initial = null)
    val role by remember { graph.settings.role }.collectAsState(initial = null)
    val sends = role == DeviceRole.PRODUCER
    val status by remember(sends) { graph.trayStatusFlow(sends) }.collectAsState(initial = NOT_SYNCED)
    val quit: () -> Unit = { quitInBackground(shutdown, hide = { visible = false }, exit = { exitApplication() }) }
    LaunchedEffect(Unit) {
        // The command line may come from any thread: the window changes on the UI thread.
        commands.showWindow = { SwingUtilities.invokeLater { visible = true } }
        commands.quit = { SwingUtilities.invokeLater(quit) }
    }
    if (trayAvailable) {
        val notices = remember { graph.notifier.notices() }
        MediaSyncTray(
            tooltip = if (state == StartState.WAITING_FOR_KEYCHAIN) TRAY_WAITING_TOOLTIP else trayTooltip(status),
            status = status,
            sends = sends,
            notices = notices,
            onSyncNow = { graph.producerSync.syncNow(turbo = false) },
            onShow = { visible = true },
            onQuit = quit,
        )
    }
    Window(
        onCloseRequest = {
            when (closeAction(trayAvailable)) {
                CloseAction.HIDE_TO_TRAY -> visible = false
                CloseAction.QUIT -> quit()
            }
        },
        visible = visible,
        title = WINDOW_TITLE,
        icon = AppIcon,
        state = windowState,
    ) {
        AppWindowContent(
            graph,
            waitingForKeychain = state == StartState.WAITING_FOR_KEYCHAIN,
            // Forgets the role and the pairings, then closes: the next start asks again (as on a phone).
            onReset = {
                scope.launch {
                    graph.reset.reset()
                    SwingUtilities.invokeLater(quit)
                }
            },
            onQuit = quit,
            openedLink = openedLink,
            onLinkHandled = commands::linkHandled,
        )
    }
}

/**
 * What runs for the whole life of the app, off the UI thread: the start-at-login entry, the last receive, and the
 * `mediasync://` registration of this computer.
 */
private fun startBackgroundWork(graph: DesktopGraph, scope: CoroutineScope) {
    scope.launch(Dispatchers.IO) { runCatching { graph.startAtLogin.refreshEntry() } }
    scope.launch(Dispatchers.IO) { graph.lastReceive.keep(graph.receiver.state.map { it.lastSession }) }
    graph.launcher.path()?.let { program ->
        scope.launch(Dispatchers.IO) {
            runCatching { graph.urlScheme.register(program) }
                .onFailure { Diagnostics.log(Area.APP, "The mediasync:// links are not registered: ${it.message}") }
        }
    }
}

/** Hides the window at once, then runs the [shutdown] off the UI thread and [exit]s the application. */
private fun quitInBackground(shutdown: AppShutdown, hide: () -> Unit, exit: () -> Unit) {
    hide()
    thread(name = "mediasync-quit") {
        shutdown.run()
        SwingUtilities.invokeLater(exit)
    }
}

/** The window's content: the menu bar and [DesktopRoot], which [onReset] and [onQuit] serve. */
@Composable
private fun FrameWindowScope.AppWindowContent(
    graph: DesktopGraph,
    waitingForKeychain: Boolean,
    onReset: () -> Unit,
    onQuit: () -> Unit,
    openedLink: String?,
    onLinkHandled: () -> Unit,
) {
    val menu = remember { DesktopMenuState() }
    LaunchedEffect(Unit) { window.minimumSize = Dimension(MIN_WIDTH, MIN_HEIGHT) }
    DesktopMenuBar(menu, onSyncNow = { graph.producerSync.syncNow(turbo = false) }, onQuit = onQuit)
    DesktopRoot(
        graph,
        waitingForKeychain = waitingForKeychain,
        onReset = onReset,
        menu = menu,
        openedLink = openedLink,
        onLinkHandled = onLinkHandled,
    )
}

/** The stored role, or that it is not read yet. */
private sealed interface RoleState {
    data object Loading : RoleState

    data class Known(val role: DeviceRole?) : RoleState
}

/**
 * What the window shows: the shared navigation for the stored role (the role choice while there is none), or a wait for
 * the keychain. [onReset] is what *Reset MediaSync* does. A pairing link opened from outside ([openedLink]) is shown
 * for confirmation on a sending computer; [onLinkHandled] takes it once shown.
 */
@Composable
internal fun DesktopRoot(
    graph: DesktopGraph,
    waitingForKeychain: Boolean = false,
    onReset: () -> Unit = {},
    menu: DesktopMenuState = remember { DesktopMenuState() },
    openedLink: String? = null,
    onLinkHandled: () -> Unit = {},
) {
    CompositionLocalProvider(
        LocalMetroViewModelFactory provides graph.viewModelFactory,
        LocalIsComputer provides true,
        LocalDesktopLayout provides true,
        LocalResetMediaSync provides onReset,
    ) {
        MediaSyncTheme {
            if (waitingForKeychain) {
                // The screens read the device identity, which is locked: show them once it is not.
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(WAITING_TEXT) }
            } else {
                val roleState by remember(graph) {
                    graph.settings.role.map<DeviceRole?, RoleState> { RoleState.Known(it) }
                }.collectAsState(initial = RoleState.Loading)
                when (val shown = roleState) {
                    RoleState.Loading -> Box(Modifier.fillMaxSize())

                    // A new role starts a fresh back stack, as on a phone.
                    is RoleState.Known -> key(shown.role) {
                        SideEffect { menu.role = shown.role }
                        // Photos and videos dropped on the window are sent by a sending computer only
                        // (docs/desktop.md).
                        val scope = rememberCoroutineScope()
                        MediaDropTarget(
                            enabled = shown.role == DeviceRole.PRODUCER,
                            results = remember(graph) { graph.dropSender.results.map { it.toBanner() } },
                            onDrop = { paths -> scope.launch { graph.dropSender.drop(paths) } },
                        ) {
                            MediaSyncNavigation(
                                role = shown.role,
                                openedLink = openedLink,
                                onLinkHandled = onLinkHandled,
                                shell = { current, navigateTo, content ->
                                    // The menu bar's requests (and its shortcuts) open screens through the shell.
                                    val latestNavigateTo = rememberUpdatedState(navigateTo)
                                    LaunchedEffect(menu) {
                                        for (destination in menu.navigation) latestNavigateTo.value(destination)
                                    }
                                    DesktopScaffold(shown.role, current, navigateTo, content)
                                },
                            )
                        }
                    }
                }
                if (menu.showAbout) AboutDialog(onClose = { menu.showAbout = false })
            }
        }
    }
}

/** What the window's banner says about a drop. */
private fun DropResult.toBanner(): DropBanner = when (this) {
    is DropResult.Queued -> DropBanner.Queued(added + alreadyQueued, ignored)
    is DropResult.NothingToSend -> DropBanner.NothingToSend
    DropResult.NotPaired -> DropBanner.NotPaired
}

/** The text shown while the keychain is locked, named after the OS store of this computer. */
internal val WAITING_TEXT: String
    get() = keychainWaitingText(System.getProperty("os.name").orEmpty())

/**
 * The keychain wording for the OS named [osName] (`os.name`): the macOS Keychain, Windows Credential Manager,
 * or the Linux keyring.
 */
internal fun keychainWaitingText(osName: String): String {
    val os = osName.lowercase()
    return when {
        "mac" in os || "darwin" in os -> "Waiting for the Keychain to unlock…"
        "windows" in os -> "Waiting for Windows Credential Manager…"
        else -> "Waiting for the system keyring to unlock…"
    }
}

internal fun logStartProblem(message: String) {
    println("MediaSync: $message")
    Diagnostics.log(Area.APP, message)
}
