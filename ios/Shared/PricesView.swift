import AppIntents
import SwiftUI

/// The arrow on the widget. WidgetKit asks for a new timeline after every intent, and that loads the prices.
struct RefreshIntent: AppIntent {
    static var title: LocalizedStringResource = "Refresh"
    func perform() async throws -> some IntentResult { .result() }
}

/// What the widget shows. The order is the one of the watchlist.
struct PricesView: View {
    let state: AppState
    let rows: Int
    let wide: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                if state.updatedAt > 0 { Text(Date(timeIntervalSince1970: Double(state.updatedAt) / 1000), style: .time).font(.caption2).foregroundStyle(Look.soft) }
                Spacer()
                Button(intent: RefreshIntent()) { Image(systemName: "arrow.clockwise").font(.caption.weight(.semibold)).foregroundStyle(Look.soft).frame(width: 32, height: 20, alignment: .trailing) }
                    .buttonStyle(.plain).accessibilityLabel(t("refresh"))
            }
            if state.assets.isEmpty { Text(t("widget_empty")).font(.subheadline).padding(.top, 8) }
            ForEach(state.assets.prefix(rows)) { a in
                Link(destination: Self.link(a.symbol)) { row(a) }
            }
            Spacer(minLength: 0)
        }
        .foregroundStyle(Look.text)
    }

    static func link(_ symbol: String) -> URL {
        var c = URLComponents(string: "stockswatch://open")!
        c.queryItems = [URLQueryItem(name: "symbol", value: symbol)]
        return c.url!
    }

    private func row(_ a: Asset) -> some View {
        HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 0) {
                Text(a.ticker).font(.footnote.bold())
                if wide { Text(a.name).font(.caption2).foregroundStyle(Look.soft) }
            }
            Spacer(minLength: 0)
            if wide { Spark(asset: a).frame(width: 64, height: 24) }
            VStack(alignment: .trailing, spacing: 0) {
                Text(state.price(a).map { money($0, state.display) } ?? "–").font(.footnote.weight(.semibold).monospacedDigit())
                Text(percent(a.changePct)).font(.caption2.monospacedDigit()).foregroundStyle(Look.trend(a.changePct))
            }
            .frame(minWidth: wide ? 84 : 0, alignment: .trailing)
        }
        .lineLimit(1).minimumScaleFactor(0.6)
        .frame(height: 35)
        .accessibilityElement(children: .combine)
    }
}
