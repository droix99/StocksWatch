import SwiftUI
import UserNotifications

@main
struct StocksWatchApp: App {
    @UIApplicationDelegateAdaptor private var delegate: AppDelegate

    var body: some Scene {
        WindowGroup { RootView() }
            .backgroundTask(.appRefresh(pricesTask)) {
                schedulePrices()
                await Repo.shared.refresh()
            }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    /// Shows an alert also while the app is open.
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let symbol = response.notification.request.content.userInfo["symbol"] as? String
        await MainActor.run { Repo.shared.opened = symbol }
    }
}

struct RootView: View {
    private let repo = Repo.shared
    @Environment(\.scenePhase) private var phase
    @State private var tab = 0
    @State private var watchPath: [String] = []
    @State private var walletPath: [String] = []

    var body: some View {
        TabView(selection: $tab) {
            stack($watchPath) { WatchScreen(path: $watchPath) }
                .tabItem { Label(t("watchlist"), systemImage: "chart.line.uptrend.xyaxis") }.tag(0)
            stack($walletPath) { WalletScreen(path: $walletPath) }
                .tabItem { Label(t("wallet"), systemImage: "wallet.pass") }.tag(1)
            SettingsScreen()
                .tabItem { Label(t("settings"), systemImage: "gearshape") }.tag(2)
        }
        .tint(Look.accent)
        .sheet(isPresented: .constant(!repo.state.disclaimerSeen)) { Disclaimer() }
        .task(id: [phase == .active ? 1 : 0, repo.state.appSeconds]) {
            while phase == .active && !Task.isCancelled {
                await repo.refresh()
                try? await Task.sleep(for: .seconds(repo.state.appSeconds))
            }
        }
        .task(id: phase) { if phase == .active { await repo.checkVersion() } }
        .onAppear { applyTheme(repo.state.appTheme) }
        .onChange(of: repo.state.appTheme) { applyTheme(repo.state.appTheme) }
        .onChange(of: phase) { if phase == .background { schedulePrices() } }
        .onChange(of: repo.opened, initial: true) { // from a notification or the widget
            guard let symbol = repo.opened else { return }
            repo.opened = nil
            guard repo.state.assets.contains(where: { $0.symbol == symbol }) else { return }
            tab = 0
            watchPath = [symbol]
        }
        .onOpenURL { url in
            repo.opened = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "symbol" }?.value
        }
    }

    private func stack<Root: View>(_ path: Binding<[String]>, @ViewBuilder root: () -> Root) -> some View {
        NavigationStack(path: path) {
            root()
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: String.self) { DetailScreen(symbol: $0) }
        }
    }

    /// 0, 1 and 2 are also UIKit's values for system, light and dark. Set on the window, so that sheets follow it too.
    private func applyTheme(_ theme: Int) {
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
            for window in scene.windows { window.overrideUserInterfaceStyle = UIUserInterfaceStyle(rawValue: theme) ?? .unspecified }
        }
    }
}

/// Has to be accepted once, before the app is used.
private struct Disclaimer: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text(t("disclaimer_title")).font(.title.bold()).accessibilityAddTraits(.isHeader)
                    Text(t("disclaimer"))
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            Button { Repo.shared.update { $0.disclaimerSeen = true } } label: { Text(t("understood")).frame(maxWidth: .infinity) }
                .buttonStyle(.borderedProminent).controlSize(.large).foregroundStyle(Look.onAccent)
        }
        .padding(24)
        .foregroundStyle(Look.text)
        .background(Look.page)
        .tint(Look.accent)
        .interactiveDismissDisabled()
    }
}
