import SwiftUI

struct DetailScreen: View {
    let symbol: String

    var body: some View {
        // Nothing to show for a moment after the asset is deleted.
        if let asset = Repo.shared.state.assets.first(where: { $0.symbol == symbol }) { Detail(a: asset).id(symbol) }
    }
}

private struct Detail: View {
    let a: Asset
    @Environment(\.dismiss) private var dismiss
    @State private var range = ChartRange.day
    @State private var loaded: (range: ChartRange, quote: Quote)?
    @State private var failed = false
    @State private var selected: Int?
    @State private var asking = false
    @State private var editing = false
    @State private var deleting = false
    private let repo = Repo.shared

    private var state: AppState { repo.state }
    private var rate: Double? { state.convert(1, from: a.currency) }
    /// Without an exchange rate the original price still helps.
    private var currency: String { rate == nil ? a.currency : state.display }
    private func own(_ amount: Double) -> Double { amount * (rate ?? 1) }
    private func show(_ amount: Double) -> String { money(amount, currency) }
    private var chart: (range: ChartRange, quote: Quote)? {
        guard let loaded, loaded.quote.candles.count > 1, !(failed && loaded.range != range) else { return nil }
        return loaded
    }
    /// Without a chart only the change of the day is known.
    private var shown: ChartRange { chart?.range ?? .day }
    private func period(_ r: ChartRange) -> String { t(r == .day && a.crypto ? "last_24h" : r.label) }

    // shortcut: past prices use today's exchange rate, load a rate history if exact past values matter
    private var data: [Candle]? {
        guard let candles = chart?.quote.candles else { return nil }
        return (state.candles ? candles.merged(shown.step) : candles).ending(at: a.price)
            .map { Candle(time: $0.time, open: own($0.open), high: own($0.high), low: own($0.low), close: own($0.close)) }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 12) {
                HStack {
                    Text(a.name).font(.title3.bold()).lineLimit(2)
                    Spacer()
                    CurrencySwitch()
                }
                .padding(.horizontal, 8)
                board
                if let quote = chart?.quote { ranges(quote) }
                Panel(title: t("news"), action: { Link(Yahoo.name, destination: Yahoo.newsURL(a.symbol)) }) {}
                alerts
                holding
            }
            .padding(.horizontal, 12).padding(.bottom, 32)
        }
        .foregroundStyle(Look.text)
        .background(Look.page)
        .navigationTitle(a.ticker)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .toolbar { ToolbarItem(placement: .primaryAction) { Button(t("delete"), systemImage: "trash") { deleting = true } } }
        .task(id: "\(range.rawValue) \(state.updatedAt)") { // follows every price refresh, the old chart stays until the new one is here
            failed = false
            let wanted = range
            do {
                let quote = try await PriceFeed.chart(a.symbol, crypto: a.crypto, wanted)
                if !Task.isCancelled { loaded = (wanted, quote) }
            } catch {
                if !Task.isCancelled { failed = true }
            }
        }
        .onChange(of: shown) { selected = nil }
        .onChange(of: state.candles) { selected = nil }
        .alert(t("remove_title", a.name), isPresented: $deleting) {
            Button(t("delete"), role: .destructive) {
                dismiss()
                repo.remove(a.symbol)
            }
            Button(t("cancel"), role: .cancel) {}
        } message: { Text(t("remove_text")) }
        .sheet(isPresented: $asking) { AlertSheet(asset: a) }
        .sheet(isPresented: $editing) {
            QuantitySheet(asset: a) {
                repo.put($0)
                editing = false
            }
        }
    }

    private var board: some View {
        let data = self.data
        let price = own(a.price)
        let at = selected.flatMap { i in data.flatMap { i < $0.count ? $0[i] : nil } }
        let base = shown == .day ? own(a.before) : data?.first?.open ?? own(a.before)
        let seen = at?.close ?? price
        let change = (seen / base - 1) * 100
        return Board {
            HStack {
                Group {
                    if at == nil { Text(show(seen)).moving(a.price) } else { Text(show(seen)) }
                }
                .font(.system(.largeTitle, weight: .bold)).lineLimit(1).minimumScaleFactor(0.5)
                Spacer(minLength: 8)
                Segments(options: [
                    Option(value: false, label: t("chart_line"), symbol: "chart.line.uptrend.xyaxis"),
                    Option(value: true, label: t("chart_candles"), symbol: "chart.bar.xaxis"),
                ], selected: state.candles) { candles in repo.update { $0.candles = candles } }
            }
            HStack(spacing: 8) {
                ChangePill(change: change, font: .subheadline)
                Text(signedMoney(seen - base, currency, size: seen)).monospacedDigit()
                Spacer(minLength: 4)
                Text(at.map { time($0.time, long: true) } ?? period(shown)).foregroundStyle(Look.soft)
            }
            .font(.subheadline).lineLimit(1).minimumScaleFactor(0.6)
            .padding(.top, 2).padding(.bottom, 12)
            if state.candles {
                let c = at ?? data?.last
                HStack(spacing: 8) {
                    ForEach([("price_open", c?.open), ("price_high", c?.high), ("price_low", c?.low), ("price_close", c?.close)], id: \.0) { label, value in
                        VStack(alignment: .leading) {
                            Text(t(label)).font(.caption2).foregroundStyle(Look.soft)
                            Text(value.map(show) ?? "–").font(.caption.monospacedDigit().weight(.medium))
                        }
                        .lineLimit(1).minimumScaleFactor(0.6)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(.bottom, 8)
            }
            Group {
                if let data {
                    PriceChart(
                        data: data, asCandles: state.candles, base: base,
                        targets: state.alerts.filter { $0.symbol == a.symbol && !$0.triggered && !$0.daily }.compactMap { state.convert($0.target, from: $0.currency, to: currency) },
                        time: { time($0, long: false) }, selected: Binding(get: { at == nil ? nil : selected }, set: { selected = $0 })
                    )
                    .opacity(shown == range ? 1 : 0.4)
                    .accessibilityElement()
                    .accessibilityLabel(t("chart_desc", show(data.map(\.low).min() ?? price), show(data.map(\.high).max() ?? price)))
                } else if failed || loaded?.range == range {
                    Text(t("chart_failed")).multilineTextAlignment(.center)
                } else {
                    ProgressView()
                }
            }
            .frame(maxWidth: .infinity).frame(height: 260)
            VStack(spacing: 6) {
                ForEach([ChartRange.allCases.prefix(5), ChartRange.allCases.dropFirst(5)], id: \.first) { row in
                    Segments(options: row.map { Option(value: $0, label: t($0.label)) }, selected: range, stretch: true) { range = $0 }
                }
            }
            .padding(.top, 16)
            Credit(source: chart.map { $0.quote.source == a.source ? a.source : "\(a.source), \($0.quote.source)" } ?? a.source, updatedAt: a.updatedAt > 0 ? a.updatedAt : state.updatedAt).padding(.top, 12)
        }
    }

    private func ranges(_ quote: Quote) -> some View {
        Panel(title: t("price_range")) {
            if shown != .year {
                RangeMeter(label: period(shown), low: own(min(a.price, quote.candles.map(\.low).min() ?? a.price)), high: own(max(a.price, quote.candles.map(\.high).max() ?? a.price)), now: own(a.price), show: show)
            }
            RangeMeter(label: t("year_range"), low: own(min(a.price, quote.yearLow ?? a.price)), high: own(max(a.price, quote.yearHigh ?? a.price)), now: own(a.price), show: show)
        }
    }

    private var alerts: some View {
        let mine = state.alerts.filter { $0.symbol == a.symbol }
        return Panel(title: t("alerts"), action: { Button(t("add_alert")) { asking = true } }) {
            ForEach(mine) { al in
                HStack(spacing: 12) {
                    Image(systemName: "bell.fill").foregroundStyle(Look.accent).accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(al.meaning)
                        if al.daily {
                            Text(t("now_at", percent(a.changePct))).note()
                        } else if al.triggered {
                            Text(t("reached")).font(.footnote).foregroundStyle(Look.accent)
                        } else if let now = state.price(a, in: al.currency) {
                            Text(t("to_target", percent((al.target / now - 1) * 100, digits: 1))).note()
                        }
                    }
                    Spacer()
                    Button { repo.update { $0.alerts.removeAll { $0.id == al.id } } } label: { Image(systemName: "trash").frame(width: 44, height: 44) }
                        .foregroundStyle(Look.soft).accessibilityLabel(t("delete"))
                }
            }
            if !mine.isEmpty { NotificationsOff() }
            Text(t("alert_info")).note()
        }
    }

    private var holding: some View {
        Panel(title: t("wallet"), action: { Button(t(a.qty > 0 ? "edit_quantity" : "add_quantity")) { editing = true } }) {
            if a.qty > 0 {
                VStack(alignment: .leading, spacing: 4) {
                    Text(state.hideAmounts ? hiddenAmount : "≈ " + show(own(a.price) * a.qty)).font(.title2.weight(.semibold))
                    if !state.hideAmounts { Text(quantity(a.qty) + " " + a.ticker + (a.cost > 0 ? " · " + t("cost_at", money(a.cost, a.costCurrency)) : "")).note() }
                    if let gain = state.profit(a), let paid = state.paid(a) { Gain(amount: gain, from: paid, currency: state.display, label: t("since_buy"), hidden: state.hideAmounts) }
                }
            }
        }
    }

    private func time(_ seconds: Int, long: Bool) -> String {
        let f = DateFormatter()
        let template = switch shown {
        case .hours, .day: "jmm"
        case .week: long ? "EEEdjmm" : "EEE"
        case .month, .quarter, .ytd: long ? "EEEdMMM" : "dMMM"
        case .year, .years: long ? "dMMMyyyy" : "MMMyy"
        case .all: long ? "MMMyyyy" : "MMMyy"
        }
        f.setLocalizedDateFormatFromTemplate(template)
        return f.string(from: Date(timeIntervalSince1970: Double(seconds)))
    }
}

private extension Alert {
    var meaning: String {
        daily ? t("move_by", "±" + quantity(target) + " %") : t(above ? "rises_to" : "falls_to", money(target, currency))
    }
}

private struct AlertSheet: View {
    let asset: Asset
    @Environment(\.dismiss) private var dismiss
    @State private var daily = false
    @State private var text = ""

    /// The alert that would be saved, nil while the number makes none.
    private var result: Alert? {
        let s = Repo.shared.state
        guard let n = parseNumber(text), n > 0 else { return nil }
        if daily { return Alert(id: 0, symbol: asset.symbol, above: false, target: n, currency: s.display, daily: true) }
        guard let now = s.price(asset), n != now else { return nil }
        return Alert(id: 0, symbol: asset.symbol, above: n > now, target: n, currency: s.display)
    }

    private var quick: [(String, String)] {
        if daily { return ["3", "5", "10", "20"].map { ($0 + " %", $0) } }
        guard let now = Repo.shared.state.price(asset) else { return [] }
        return [-10.0, -5, 5, 10].map { (percent($0, digits: 0), plain(now * (1 + $0 / 100), significant: 5)) }
    }

    var body: some View {
        AskSheet(title: t("add_alert"), canSave: result != nil, onSave: save) {
            Segments(options: [Option(value: false, label: t("target")), Option(value: true, label: t("daily_move"))], selected: daily, stretch: true) {
                daily = $0
                text = ""
            }
            NumberField(label: t(daily ? "daily_move" : "target"), suffix: daily ? "%" : Repo.shared.state.display, text: $text)
            HStack(spacing: 6) {
                ForEach(quick, id: \.0) { label, value in
                    Button { text = value } label: {
                        Text(label).font(.subheadline).lineLimit(1).frame(maxWidth: .infinity, minHeight: 44).background(Look.fill, in: .rect(cornerRadius: 10))
                    }
                    .buttonStyle(.plain)
                }
            }
            if let result { Text(result.meaning).foregroundStyle(Look.soft) }
        }
    }

    private func save() {
        guard let result else { return }
        Repo.shared.addAlert(result.symbol, above: result.above, target: result.target, daily: result.daily)
        dismiss()
    }
}
