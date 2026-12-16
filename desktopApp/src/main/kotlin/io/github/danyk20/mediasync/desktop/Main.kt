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
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_keychain_linux
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_keychain_mac
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_keychain_windows
import io.github.danyk20.mediasync.feature.diagnostics.LocalResetMediaSync
import io.github.danyk20.mediasync.feature.producer.DropBanner
import io.github.danyk20.mediasync.feature.producer.MediaDropTarget
import io.github.danyk20.mediasync.navigation.MediaSyncNavigation
import java.awt.Dimension
import java.util.concurrent.CountDownLatch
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
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val WINDOW_TITLE = "MediaSync"

/**
 * The desktop app: sends or receives, as the user chose (docs/PLAN.md §9, M8 and M9), and the command line to it.
 *
 * A command line call, or a second start, first asks the running copy (see [LaunchDecision]); only when there is none
 * does this process start the app. Commands that need no app are answered here, without building the graph or
 * touching the desktop (AWT).
 */
fun main(arguments: Array<String>) {
    val command = effectiveCommand(CliParser.parse(arguments.toList()))
    answerAtOnce(command)
    // A command line call never shows a Dock icon: it does not use the desktop at all. Neither does a headless copy.
    if (!command.startsApp || command == CliCommand.Headless) System.setProperty("java.awt.headless", "true")
    if (command == CliCommand.Headless) System.setProperty(HEADLESS_PROPERTY, "true")
    val paths = AppPaths.resolve()
    val client = ControlClient(paths.controlSocket, paths.controlToken)
    // Settings change without a running copy only through `config`, which holds the instance lock for it.
    if (command is CliCommand.Config && !isRunning(client)) {
        runConfigOffline(paths, command.request)?.let { result -> exitWithConfig(result) }
    }
    val decision = LaunchDecision(
        client,
        paths.controlLock,
        out = System.out::println,
        err = System.err::println,
        input = ::readlnOrNull,
    )
    when (val launch = decision.decide(arguments.toList(), command)) {
        is Launch.Forwarded -> exitProcess(launch.exitCode)

        is Launch.Failed -> exitWith(launch.message, launch.exitCode, toError = true)

        is Launch.StartHere -> if (command == CliCommand.Headless) {
            startHeadless(paths, launch)
        } else {
            startApp(paths, arguments, launch)
        }
    }
}

private const val HEADLESS_ENVIRONMENT = "MEDIASYNC_HEADLESS"

/** `MEDIASYNC_HEADLESS=1` (a service's environment) starts the app without a window, as `--headless` does. */
private fun effectiveCommand(parsed: CliCommand): CliCommand =
    if (parsed is CliCommand.Show && System.getenv(HEADLESS_ENVIRONMENT) == "1") CliCommand.Headless else parsed

/** The commands that need neither the app nor the graph: their answer is printed here and the process ends. */
private fun answerAtOnce(command: CliCommand) {
    when (command) {
        CliCommand.Help -> exitWith(HELP_TEXT, CliExit.OK)
        CliCommand.Version -> exitWith("MediaSync ${AppVersion.current}", CliExit.OK)
        is CliCommand.Invalid -> exitWith(command.message, CliExit.FAILED, toError = true)
        else -> Unit
    }
}

private fun isRunning(client: ControlClient): Boolean = client.connect()?.also { it.close() } != null

private fun exitWithConfig(result: ConfigResult): Nothing = when (result) {
    is ConfigResult.Done -> exitWithLines(result.lines, CliExit.OK)
    is ConfigResult.Rejected -> exitWith(result.message, CliExit.FAILED, toError = true)
}

private fun exitWithLines(lines: List<String>, code: Int): Nothing {
    lines.forEach(::println)
    exitProcess(code)
}

private fun exitWith(text: String, code: Int, toError: Boolean = false): Nothing {
    if (toError) System.err.println(text) else println(text)
    exitProcess(code)
}

/** Starts the app as the running copy: its graph, its command line, then the window (unless it starts hidden). */
private fun startApp(paths: AppPaths, arguments: Array<String>, start: Launch.StartHere) {
    val graph = createGraphFactory<DesktopGraph.Factory>().create(paths)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val commands = AppCommands()
    commands.openedLink.value = start.initialLink
    val server = ControlServer(paths.controlSocket, paths.controlToken, DesktopCommandHandler(graph, commands), scope)
    val runtime = AppRuntime(graph, scope, server, start.lock, withLinks = true)
    runtime.start()
    // Links the desktop hands to the app (macOS) and a click on the Dock icon; before the window, so none is lost.
    AppUrlHandler.install(onLink = { commands.openLink(it) }, onReopen = { commands.showWindow() })
    startCommandLine(server)
    application { MediaSyncApp(graph, scope, commands, runtime.shutdown, arguments) }
}

/**
 * Starts the app without a window, for a server: the same graph, runtime and command line, no AWT and no tray. The log
 * goes to the standard output. Runs until `quit` over the command line, or a signal (SIGTERM, Ctrl-C), which finishes
 * the running copy first.
 */
private fun startHeadless(paths: AppPaths, start: Launch.StartHere) {
    val graph = createGraphFactory<DesktopGraph.Factory>().create(paths)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val commands = AppCommands()
    val stopping = CountDownLatch(1)
    commands.quit = { stopping.countDown() }
    val server =
        ControlServer(
            paths.controlSocket,
            paths.controlToken,
            DesktopCommandHandler(graph, commands, headless = true),
            scope,
        )
    val runtime = AppRuntime(graph, scope, server, start.lock, withLinks = false)
    runtime.start(echoLog = true)
    Runtime.getRuntime().addShutdownHook(Thread(runtime::stop, "mediasync-stop"))
    startCommandLine(server)
    println("MediaSync ${AppVersion.current} runs without a window (--headless)")
    stopping.await()
    runtime.stop()
    exitProcess(CliExit.OK)
}

/** The command line's socket of this copy. When it cannot be opened the app runs without it, and says so. */
private fun startCommandLine(server: ControlServer) {
    runCatching { server.start() }.onFailure {
        logStartProblem("Terminal commands (mediasync status, pair, quit) are unavailable: ${it.message}")
    }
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
    val statusLine by remember(sends) { graph.trayStatusFlow(sends) }.collectAsState(initial = TrayLine.NotSynced)
    val quit: () -> Unit = { quitInBackground(shutdown, hide = { visible = false }, exit = { exitApplication() }) }
    LaunchedEffect(Unit) {
        // The command line may come from any thread: the window changes on the UI thread.
        commands.showWindow = { SwingUtilities.invokeLater { visible = true } }
        commands.quit = { SwingUtilities.invokeLater(quit) }
        // An update quits this copy the same way, so the running copy finishes before its helper replaces the app.
        graph.appExit.quit = { SwingUtilities.invokeLater(quit) }
    }
    if (trayAvailable) {
        val notices = remember { graph.notifier.notices() }
        MediaSyncTray(
            line = statusLine,
            waitingForKeychain = state == StartState.WAITING_FOR_KEYCHAIN,
            sends = sends,
            notices = notices,
            onSyncNow = {
                graph.producerSync.syncNow(turbo = false)
                graph.dropSender.sendQueued()
            },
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
    DesktopMenuBar(
        menu,
        onSyncNow = {
            graph.producerSync.syncNow(turbo = false)
            graph.dropSender.sendQueued()
        },
        onQuit = onQuit,
    )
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
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(keychainWaitingText(osName())))
                }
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

/** This computer's OS name (`os.name`), which names its keychain. */
internal fun osName(): String = System.getProperty("os.name").orEmpty()

/**
 * The keychain wording for the OS named [osName] (`os.name`): the macOS Keychain, Windows Credential Manager,
 * or the Linux keyring. The product names stay as they are in every language.
 */
internal fun keychainWaitingText(osName: String): StringResource {
    val os = osName.lowercase()
    return when {
        "mac" in os || "darwin" in os -> Res.string.desktop_keychain_mac
        "windows" in os -> Res.string.desktop_keychain_windows
        else -> Res.string.desktop_keychain_linux
    }
}

internal fun logStartProblem(message: String) {
    println("MediaSync: $message")
    Diagnostics.log(Area.APP, message)
}
