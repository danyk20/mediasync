import MediaSyncShared
import SwiftUI

/// The iPhone app's shell: it makes the sender in the Kotlin framework and shows the Compose UI over it.
@main
struct MediaSyncApp: App {
    /// The sender, or the reason it could not be made (the database cannot open). Made once, at launch.
    private let start: Result<IosSender, Error>

    init() {
        do {
            start = .success(try AppHostKt.createAppSender(internetBridge: InternetBridge()))
        } catch {
            start = .failure(error)
        }
        // iOS needs the background task handlers registered before the app finishes launching: this is that point.
        BackgroundTasksKt.registerBackgroundTasks()
    }

    var body: some Scene {
        WindowGroup {
            RootView(start: start)
        }
    }
}

/// Shows the app once the sender is made, and tells the Kotlin side when the app comes to the foreground or leaves it.
struct RootView: View {
    let start: Result<IosSender, Error>

    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        switch start {
        case .success(let sender):
            ComposeView(sender: sender)
                .ignoresSafeArea()
                .handlesPairingLinks()
                .onAppear {
                    // onChange does not fire for the phase the app starts in, so the launch sync is asked for here.
                    if scenePhase == .active { AppHost.shared.onForeground() }
                }
                .onChange(of: scenePhase) { phase in
                    switch phase {
                    case .active: AppHost.shared.onForeground()
                    case .background: AppHost.shared.onBackground()
                    default: break
                    }
                }
        case .failure(let error):
            StartFailureView(message: error.localizedDescription)
        }
    }
}

/// Hosts the Compose UI of the Kotlin framework.
struct ComposeView: UIViewControllerRepresentable {
    let sender: IosSender

    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(sender: sender)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

extension View {
    /// Hands a `mediasync://` link (for example from the Camera app's QR scan) to the pairing screen.
    func handlesPairingLinks() -> some View {
        onOpenURL { url in
            LinkInbox.shared.offer(url: url.absoluteString)
        }
    }
}

/// Shown instead of the app when the sender cannot be made, so the user sees why rather than a crash.
struct StartFailureView: View {
    let message: String

    var body: some View {
        VStack(spacing: 12) {
            Text("MediaSync could not start")
                .font(.headline)
            Text(message)
                .font(.footnote)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
        }
        .padding(16)
    }
}
