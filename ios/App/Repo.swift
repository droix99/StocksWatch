import BackgroundTasks
import SwiftUI
import UserNotifications
import WidgetKit
import os

let pricesTask = "com.stockswatch.app.prices"

/// The single source of truth for the screens and the background check.
@MainActor @Observable
final class Repo {
    static let shared = Repo()

    private(set) var state: AppState
    /// The last refresh could not load everything, so some prices are older.
    private(set) var failed = false
    /// A later version that can be downloaded, such as "1.8".
    private(set) var newVersion: String?
    /// The asset to show, set by a tapped notification or widget row.
    var opened: String?
    private var running: Task<Bool, Never>?
    private var redraw: Task<Void, Never>?

    private init() {
        var fresh = AppState()
        if Locale.current.currency?.identifier != "EUR" { fresh.display = "USD" }
        state = Store.load() ?? fresh
    }

    func update(_ change: (inout AppState) -> Void) {
        change(&state)
        do { try Store.save(state) } catch { Logger().error("Saving failed: \(error)") }
        redraw?.cancel()
        redraw = Task {
            try? await Task.sleep(for: .milliseconds(300))
            if !Task.isCancelled { WidgetCenter.shared.reloadAllTimelines() }
        }
    }

    /// Loads the price and exchange rate, without saving the asset.
    func load(_ hit: Hit) async throws -> Asset {
        let q = try await PriceFeed.latest(hit.symbol, crypto: hit.crypto)
        let rates = await PriceFeed.rates(Set([q.currency, "EUR"]).subtracting(state.usdRates.keys))
        update { $0.usdRates.merge(rates) { $1 } }
        return Asset(symbol: hit.symbol, name: hit.name, crypto: hit.crypto, currency: q.currency, price: q.price, changePct: q.changePct, spark: q.candles.map(\.close), source: q.source, updatedAt: Int64(Date.now.timeIntervalSince1970 * 1000))
    }

    /// Adds the asset, or saves only the amount and price paid when it is already on the list.
    func put(_ a: Asset) {
        update { s in
            guard let i = s.assets.firstIndex(where: { $0.symbol == a.symbol }) else { return s.assets.append(a) }
            s.assets[i].qty = a.qty
            s.assets[i].cost = a.cost
            s.assets[i].costCurrency = a.costCurrency
        }
    }

    func remove(_ symbol: String) {
        update { s in
            s.assets.removeAll { $0.symbol == symbol }
            s.alerts.removeAll { $0.symbol == symbol }
        }
    }

    func addAlert(_ symbol: String, above: Bool, target: Double, daily: Bool) {
        update { $0.alerts.append(Alert(id: Int64(Date.now.timeIntervalSince1970 * 1000), symbol: symbol, above: above, target: target, currency: $0.display, daily: daily)) }
        askToNotify()
    }

    func restore(_ saved: AppState) {
        update { s in
            let seen = s.disclaimerSeen
            s = saved
            s.disclaimerSeen = seen
        }
        if !saved.alerts.isEmpty { askToNotify() }
        Task {
            _ = await running?.value // it asks only for the old symbols
            await refresh()
        }
    }

    /// Fetches all prices and sends due alerts. False if anything could not be loaded.
    @discardableResult
    func refresh() async -> Bool {
        if let running { return await running.value }
        let task = Task { await fetch() } // a task of its own, so a view that goes away does not stop it halfway
        running = task
        defer { running = nil }
        return await task.value
    }

    private func fetch() async -> Bool {
        if state.assets.isEmpty {
            failed = false
            return true
        }
        // shortcut: one request per asset, switch to a batch endpoint if lists grow past ~50
        let symbols = Dictionary(uniqueKeysWithValues: state.assets.map { ($0.symbol, $0.crypto) })
        let quotes = await PriceFeed.latest(symbols)
        let wanted = Set(state.assets.map(\.currency) + quotes.values.map(\.currency) + state.alerts.map(\.currency) + ["EUR"]).subtracting(["USD"])
        let rates = await PriceFeed.rates(wanted)
        update { $0.apply(quotes, rates) }
        for al in state.dueAlerts(quotes.mapValues(\.time)) {
            guard await notify(al) else { continue }
            update { s in
                guard let i = s.alerts.firstIndex(where: { $0.id == al.id }) else { return }
                if al.daily { s.alerts[i].firedAt = max(quotes[al.symbol]?.time ?? 0, 1) } else { s.alerts[i].triggered = true }
            }
        }
        failed = quotes.count < symbols.count || rates.count < wanted.count
        return !failed
    }

    /// Nobody updates an app from GitHub, so it asks itself, at most once a day.
    func checkVersion() async {
        struct Release: Decodable { var tag_name: String }
        let saved = UserDefaults.standard
        if Date.now.timeIntervalSince1970 - saved.double(forKey: "versionAt") > 86_400 {
            do {
                let tag = try JSONDecoder().decode(Release.self, from: await httpGet("https://api.github.com/repos/droix99/StocksWatch/releases/latest")).tag_name
                saved.set(tag, forKey: "version")
                saved.set(Date.now.timeIntervalSince1970, forKey: "versionAt")
            } catch { Logger().info("No version found: \(error)") } // no network or no public release: ask again when the app opens
        }
        let own = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""
        newVersion = saved.string(forKey: "version").flatMap { isNewer($0, than: own) ? String($0.drop { $0 == "v" }) : nil }
    }

    private func askToNotify() {
        Task { try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) }
    }

    /// False when notifications are off, so that the alert stays armed.
    private func notify(_ al: Alert) async -> Bool {
        let center = UNUserNotificationCenter.current()
        guard await center.notificationSettings().authorizationStatus == .authorized, let a = state.assets.first(where: { $0.symbol == al.symbol }) else { return false }
        let content = UNMutableNotificationContent()
        content.title = a.name
        content.sound = .default
        content.userInfo = ["symbol": a.symbol]
        if al.daily {
            let now = state.price(a).map { money($0, state.display) } ?? money(a.price, a.currency)
            content.body = t("notif_move", percent(a.changePct), t(a.crypto ? "last_24h" : "today"), now)
        } else {
            content.body = t(al.above ? "notif_rose" : "notif_fell", money(al.target, al.currency), money(state.price(a, in: al.currency) ?? a.price, al.currency))
        }
        do { try await center.add(UNNotificationRequest(identifier: "\(al.id)", content: content, trigger: nil)) } catch { return false }
        return true
    }
}

/// Asks iOS for the next check in the background. When it really runs is up to iOS.
func schedulePrices() {
    let request = BGAppRefreshTaskRequest(identifier: pricesTask)
    request.earliestBeginDate = .now + 15 * 60
    do { try BGTaskScheduler.shared.submit(request) } catch { Logger().error("Background check not scheduled: \(error)") }
}
