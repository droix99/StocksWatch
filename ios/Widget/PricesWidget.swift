import SwiftUI
import WidgetKit

@main
struct PricesWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "prices", provider: Prices()) { WidgetScreen(state: $0.state) }
            .configurationDisplayName("StocksWatch")
            .description(t("widget_desc"))
            .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
    }
}

struct Moment: TimelineEntry {
    let date: Date
    let state: AppState
}

/// Shows the list saved by the app with prices it loads itself. It never writes, so it cannot undo a change made in the app.
struct Prices: TimelineProvider {
    func placeholder(in context: Context) -> Moment { Moment(date: .now, state: AppState()) }
    func getSnapshot(in context: Context, completion: @escaping (Moment) -> Void) { completion(Moment(date: .now, state: Store.peek() ?? AppState())) }

    func getTimeline(in context: Context, completion: @escaping (Timeline<Moment>) -> Void) {
        Task {
            var state = Store.peek() ?? AppState()
            state.assets = Array(state.assets.prefix(8))
            if Date.now.timeIntervalSince1970 - Double(state.updatedAt) / 1000 > 30 { // the app has just saved newer prices otherwise
                let quotes = await PriceFeed.latest(Dictionary(state.assets.map { ($0.symbol, $0.crypto) }) { a, _ in a })
                let rates = await PriceFeed.rates(Set(state.assets.map(\.currency) + quotes.values.map(\.currency) + ["EUR"]))
                state.apply(quotes, rates)
            }
            completion(Timeline(entries: [Moment(date: .now, state: state)], policy: .after(.now + 15 * 60))) // iOS can wait longer
        }
    }
}

private struct WidgetScreen: View {
    let state: AppState
    @Environment(\.widgetFamily) private var family
    @Environment(\.colorScheme) private var phone

    var body: some View {
        let scheme = state.widgetTheme == 0 ? phone : state.widgetTheme == 1 ? .light : .dark
        PricesView(state: state, rows: family == .systemLarge ? 8 : 3, wide: family != .systemSmall)
            .environment(\.colorScheme, scheme)
            .containerBackground(for: .widget) { Look.panel.environment(\.colorScheme, scheme) }
    }
}
