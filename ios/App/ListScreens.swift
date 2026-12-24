import SwiftUI

struct Header: View {
    let title: String

    var body: some View {
        HStack(spacing: 12) {
            Text(title).font(.largeTitle.bold()).lineLimit(1).minimumScaleFactor(0.6).accessibilityAddTraits(.isHeader)
            Spacer(minLength: 0)
            CurrencySwitch()
        }
        .foregroundStyle(Look.text)
        .padding(.horizontal, 20).padding(.vertical, 8)
    }
}

/// The frame of the watchlist and the wallet: the header, the list with pull to refresh, and the button that adds an asset.
private struct AssetList<Content: View>: View {
    let title: String
    let symbol: String
    let empty: String?
    let forWallet: Bool
    @ViewBuilder var content: Content
    @State private var adding = false
    private let repo = Repo.shared

    var body: some View {
        VStack(spacing: 0) {
            Header(title: title)
            if let empty {
                VStack(spacing: 24) {
                    Image(systemName: symbol).font(.system(size: 40)).foregroundStyle(Look.accent)
                        .frame(width: 88, height: 88).background(Look.fill, in: .rect(cornerRadius: 28)).accessibilityHidden(true)
                    Text(empty).multilineTextAlignment(.center)
                    addButton
                }
                .padding(40)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List {
                    content
                    Section {
                        VStack(alignment: .leading, spacing: 12) {
                            if !forWallet && repo.state.assets.count > 1 { Text(t("order_hint")) }
                            if repo.failed { Text(t("refresh_failed")).foregroundStyle(Look.loss) }
                            Credit(source: Set(repo.state.assets.map(\.source)).sorted().joined(separator: ", "), updatedAt: repo.state.updatedAt)
                        }
                        .note()
                    }
                    .bare()
                }
                .listStyle(.insetGrouped)
                .listSectionSpacing(12)
                .scrollContentBackground(.hidden)
                .contentMargins(.top, 4, for: .scrollContent)
                .contentMargins(.bottom, 80, for: .scrollContent)
                .refreshable { await repo.refresh() }
                .overlay(alignment: .bottomTrailing) { addButton.shadow(color: .black.opacity(0.2), radius: 8, y: 3).padding(16) }
            }
        }
        .foregroundStyle(Look.text)
        .background(Look.page)
        .sheet(isPresented: $adding) { SearchScreen(forWallet: forWallet) }
    }

    private var addButton: some View {
        Button { adding = true } label: {
            Label(t("add"), systemImage: "plus").font(.headline).padding(.horizontal, 20).frame(minHeight: 52)
                .foregroundStyle(Look.onAccent).background(Look.accent, in: .capsule)
        }
        .buttonStyle(.plain)
    }
}

private extension View {
    /// A list section without the panel around it. The list still cuts its round corners, so the text stays away from them.
    func bare() -> some View { listRowBackground(Color.clear).listRowSeparator(.hidden).listRowInsets(EdgeInsets(top: 12, leading: 16, bottom: 12, trailing: 16)) }
}

private struct AssetRow<Left: View, Middle: View>: View {
    let asset: Asset
    let main: String
    var bell = false
    var key: Color?
    let open: () -> Void
    @ViewBuilder var left: Left
    @ViewBuilder var middle: Middle

    var body: some View {
        Button(action: open) {
            HStack(spacing: 12) {
                if let key { Capsule().fill(key).frame(width: 6, height: 32) }
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(asset.ticker).fontWeight(.bold)
                        if bell { Image(systemName: "bell.fill").font(.caption2).foregroundStyle(Look.accent).accessibilityLabel(t("alerts")) }
                    }
                    left.font(.footnote)
                }
                .lineLimit(1)
                Spacer(minLength: 0)
                middle
                VStack(alignment: .trailing, spacing: 3) {
                    Text(main).fontWeight(.semibold).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7).moving(asset.price)
                    ChangePill(change: asset.changePct)
                }
                .frame(minWidth: 88, alignment: .trailing)
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .listRowBackground(Look.panel)
        .listRowSeparatorTint(Look.line)
    }
}

struct WatchScreen: View {
    @Binding var path: [String]
    private let repo = Repo.shared

    var body: some View {
        let s = repo.state
        AssetList(title: t("watchlist"), symbol: "chart.line.uptrend.xyaxis", empty: s.assets.isEmpty ? t("empty_watch") : nil, forWallet: false) {
            if let version = repo.newVersion {
                Section { Panel(title: t("new_version", version), action: { Link(t("download"), destination: URL(string: downloadURL)!) }) {} }
                    .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            }
            if s.assets.count > 1 {
                Section { Movers(assets: s.assets) { path.append($0) } }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            }
            Section {
                ForEach(s.assets) { a in
                    AssetRow(
                        asset: a, main: s.price(a).map { money($0, s.display) } ?? "–",
                        bell: s.alerts.contains { $0.symbol == a.symbol && !$0.triggered }, open: { path.append(a.symbol) }
                    ) { Text(a.name).foregroundStyle(Look.soft) } middle: { Spark(asset: a).frame(width: 76, height: 34) }
                    // The same reordering for VoiceOver, where dragging is not practical.
                    .accessibilityAction(named: t("move_up")) { move(a, by: -1) }
                    .accessibilityAction(named: t("move_down")) { move(a, by: 1) }
                }
                .onMove { from, to in repo.update { $0.assets.move(fromOffsets: from, toOffset: to) } }
            }
        }
    }

    private func move(_ a: Asset, by step: Int) {
        repo.update { s in
            guard let i = s.assets.firstIndex(where: { $0.symbol == a.symbol }), s.assets.indices.contains(i + step) else { return }
            s.assets.swapAt(i, i + step)
        }
    }
}

/// Up to six assets that moved the most, from the best to the worst, around a common zero line.
private struct Movers: View {
    let assets: [Asset]
    let open: (String) -> Void

    var body: some View {
        let top = Array(assets.sorted { abs($0.changePct) > abs($1.changePct) }.prefix(6)).sorted { $0.changePct > $1.changePct }
        let most = max(top.map { abs($0.changePct) }.max() ?? 0, 0.01)
        let up = CGFloat(44 * max(top.first?.changePct ?? 0, 0) / most)
        let down = CGFloat(44 * max(-(top.last?.changePct ?? 0), 0) / most)
        let rises = top.contains { $0.changePct >= 0 }
        let falls = top.contains { $0.changePct < 0 }
        Board {
            Text(t("movers")).font(.subheadline.weight(.semibold)).padding(.bottom, 12).accessibilityAddTraits(.isHeader)
            HStack(alignment: .top, spacing: 0) {
                ForEach(top) { a in
                    let size = CGFloat(max(44 * abs(a.changePct) / most, 2))
                    let value = Text(percent(a.changePct, digits: 1)).font(.caption2.monospacedDigit())
                    Button { open(a.symbol) } label: {
                        VStack(spacing: 0) {
                            if rises {
                                VStack(spacing: 3) {
                                    if a.changePct >= 0 {
                                        value
                                        UnevenRoundedRectangle(topLeadingRadius: 4, topTrailingRadius: 4).fill(Look.trend(a.changePct)).frame(width: 22, height: size)
                                    }
                                }
                                .frame(height: up + 20, alignment: .bottom)
                            }
                            Rectangle().fill(Look.soft.opacity(0.6)).frame(height: 1)
                            if falls {
                                VStack(spacing: 3) {
                                    if a.changePct < 0 {
                                        UnevenRoundedRectangle(bottomLeadingRadius: 4, bottomTrailingRadius: 4).fill(Look.trend(a.changePct)).frame(width: 22, height: size)
                                        value
                                    }
                                }
                                .frame(height: down + 20, alignment: .top)
                            }
                            Text(String(a.ticker.prefix { $0 != "." })).font(.caption.bold()).padding(.top, 6)
                        }
                        .lineLimit(1).minimumScaleFactor(0.6)
                        .frame(maxWidth: .infinity)
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

/// Colors for the five largest holdings, readable next to each other with color blindness too; the rest share gray.
private let shares: [Color] = [0x4F86F0, 0xC98500, 0x9085E9, 0x1FA6B8, 0xD55181].map { Color(hex: $0) }

struct WalletScreen: View {
    @Binding var path: [String]
    private let repo = Repo.shared

    var body: some View {
        let s = repo.state
        let total = s.total
        let sorted = s.holdings.sorted { (s.value($0) ?? 0) > (s.value($1) ?? 0) }
        let largest = sorted.prefix(shares.count).map(\.symbol)
        // By list order, so a price move does not swap colors.
        let keys = Dictionary(uniqueKeysWithValues: zip(s.assets.map(\.symbol).filter(largest.contains), shares))
        let part = { (a: Asset) in total > 0 ? (s.value(a) ?? 0) / total : 0 }

        AssetList(title: t("wallet"), symbol: "wallet.pass", empty: sorted.isEmpty ? t("empty_wallet") : nil, forWallet: true) {
            Section { WalletBoard(state: s, parts: sorted.map { (part($0), keys[$0.symbol] ?? .gray) }) }
                .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            Section {
                ForEach(sorted) { a in
                    AssetRow(asset: a, main: s.hideAmounts ? hiddenAmount : s.value(a).map { money($0, s.display) } ?? "–", key: keys[a.symbol] ?? .gray, open: { path.append(a.symbol) }) {
                        Text((s.hideAmounts ? "" : quantity(a.qty) + " × ") + (s.price(a).map { money($0, s.display) } ?? "–")).foregroundStyle(Look.soft)
                        if let gain = s.profit(a), let paid = s.paid(a) {
                            let change = percent(gain / paid * 100, digits: 1)
                            Text(s.hideAmounts ? change : signedMoney(gain, s.display, size: s.value(a) ?? gain) + " (" + change + ")")
                                .fontWeight(.medium).foregroundStyle(Look.trend(gain / paid * 100)).minimumScaleFactor(0.6)
                        }
                    } middle: {
                        Text(part(a).formatted(.percent.precision(.fractionLength(0)))).font(.subheadline).foregroundStyle(Look.soft)
                    }
                }
            }
        }
    }
}

private struct WalletBoard: View {
    let state: AppState
    let parts: [(Double, Color)]

    var body: some View {
        let held = state.holdings
        let bought = held.filter { state.profit($0) != nil }
        let shown = parts.filter { $0.0 > 0.004 }
        Board {
            HStack(spacing: 0) {
                Text(t("total")).font(.subheadline).foregroundStyle(Look.soft)
                Spacer(minLength: 0)
                Button { Repo.shared.update { $0.hideAmounts.toggle() } } label: { Image(systemName: state.hideAmounts ? "eye.slash" : "eye").frame(width: 44, height: 44) }
                    .accessibilityLabel(t(state.hideAmounts ? "show_amounts" : "hide_amounts"))
                if state.total > 0 {
                    ShareLink(item: t("wallet") + ": " + walletSummary(state, today: t("today"), sinceBuy: t("since_buy")) + "\n\n" + t("share_text", downloadURL)) {
                        Image(systemName: "square.and.arrow.up").frame(width: 44, height: 44)
                    }
                    .accessibilityLabel(t("share_wallet"))
                }
            }
            .buttonStyle(.borderless).tint(Look.text) // borderless, or a tap anywhere in the list row presses both
            .padding(.top, -12).padding(.trailing, -12)
            Text(state.hideAmounts ? hiddenAmount : "≈ " + money(state.total, state.display)).font(.system(.largeTitle, weight: .bold)).lineLimit(1).minimumScaleFactor(0.5).padding(.vertical, 4)
            if state.total > 0 {
                Gain(amount: state.total - state.totalBefore, from: state.totalBefore, currency: state.display, label: t("today"), hidden: state.hideAmounts)
                if !bought.isEmpty {
                    Gain(amount: bought.reduce(0) { $0 + (state.profit($1) ?? 0) }, from: bought.reduce(0) { $0 + (state.paid($1) ?? 0) }, currency: state.display, label: t("since_buy"), hidden: state.hideAmounts)
                }
                GeometryReader { box in
                    let room = box.size.width - 2 * CGFloat(shown.count - 1)
                    let sum = shown.reduce(0) { $0 + $1.0 }
                    HStack(spacing: 2) {
                        ForEach(shown.indices, id: \.self) { i in shown[i].1.frame(width: max(room * CGFloat(shown[i].0 / sum), 0)) }
                    }
                }
                .frame(height: 10).clipShape(.capsule).padding(.top, 14).accessibilityHidden(true)
            }
            if !bought.isEmpty && bought.count < held.count { Text(t("cost_missing", bought.count, held.count)).note().padding(.top, 12) }
            if held.contains(where: { state.value($0) == nil }) { Text(t("rate_missing")).font(.footnote).padding(.top, 12) }
        }
    }
}

private let popular = [
    Hit(symbol: "BTC-USD", name: "Bitcoin", crypto: true, exchange: ""), Hit(symbol: "ETH-USD", name: "Ethereum", crypto: true, exchange: ""),
    Hit(symbol: "SOL-USD", name: "Solana", crypto: true, exchange: ""), Hit(symbol: "AAPL", name: "Apple Inc.", crypto: false, exchange: "NASDAQ"),
    Hit(symbol: "NVDA", name: "NVIDIA Corporation", crypto: false, exchange: "NASDAQ"), Hit(symbol: "TSLA", name: "Tesla, Inc.", crypto: false, exchange: "NASDAQ"),
    Hit(symbol: "SAP.DE", name: "SAP SE", crypto: false, exchange: "XETRA"), Hit(symbol: "VOO", name: "Vanguard S&P 500 ETF", crypto: false, exchange: "NYSEArca"),
]

private struct SearchScreen: View {
    let forWallet: Bool
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var hits: [Hit]?
    @State private var failed = false
    @State private var loading: String?
    @State private var addFailed = false
    @State private var pending: Asset?
    private let repo = Repo.shared

    var body: some View {
        let query = text.trimmingCharacters(in: .whitespaces)
        let mine = forWallet ? repo.state.assets.map { Hit(symbol: $0.symbol, name: $0.name, crypto: $0.crypto, exchange: "") } : []
        let suggested = mine + popular.filter { hit in !mine.contains { $0.symbol == hit.symbol } }
        NavigationStack {
            List {
                if failed {
                    Text(t("search_failed")).foregroundStyle(Look.loss).listRowBackground(Look.panel)
                } else if let shown = query.isEmpty ? suggested : hits {
                    Section {
                        if shown.isEmpty { Text(t("no_results")).listRowBackground(Look.panel) }
                        ForEach(shown) { row($0) }
                    } header: {
                        if query.isEmpty { Text(t(mine.isEmpty ? "popular" : "suggestions")) }
                    }
                } else {
                    ProgressView().frame(maxWidth: .infinity).listRowBackground(Color.clear)
                }
            }
            .scrollContentBackground(.hidden)
            .background(Look.page)
            .searchable(text: $text, placement: .navigationBarDrawer(displayMode: .always), prompt: t("search_hint"))
            .autocorrectionDisabled()
            .navigationTitle(t("add"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(t("cancel")) { dismiss() } } }
        }
        .foregroundStyle(Look.text)
        .tint(Look.accent)
        .task(id: query) {
            failed = false
            hits = nil
            if query.isEmpty { return }
            do {
                try await Task.sleep(for: .milliseconds(350))
                let found = try await Yahoo.search(query)
                if !Task.isCancelled { hits = found }
            } catch {
                if !Task.isCancelled { failed = true }
            }
        }
        .alert(t("add_failed"), isPresented: $addFailed) {}
        .sheet(item: $pending) { a in
            QuantitySheet(asset: a) {
                if $0.qty > 0 || known(a.symbol) != nil { repo.put($0) }
                dismiss()
            }
        }
    }

    private func known(_ symbol: String) -> Asset? { repo.state.assets.first { $0.symbol == symbol } }

    private func row(_ hit: Hit) -> some View {
        let onList = known(hit.symbol) != nil && !forWallet
        return Button { pick(hit) } label: {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(hit.name).fontWeight(.semibold)
                    Text([hit.symbol, hit.crypto ? t("crypto") : hit.exchange].filter { !$0.isEmpty }.joined(separator: " · ")).note()
                }
                .lineLimit(1)
                Spacer(minLength: 0)
                if loading == hit.symbol { ProgressView() } else if onList { Text(t("on_list")).note() } else { Image(systemName: "plus").foregroundStyle(Look.accent) }
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .disabled(loading != nil || onList)
        .listRowBackground(Look.panel)
    }

    private func pick(_ hit: Hit) {
        if let asset = known(hit.symbol) { return pending = asset }
        loading = hit.symbol
        Task {
            defer { loading = nil }
            do {
                let asset = try await repo.load(hit)
                if forWallet { pending = asset } else {
                    repo.put(asset)
                    dismiss()
                }
            } catch { addFailed = true }
        }
    }
}

/// Asks how much is owned and, if known, what was paid.
struct QuantitySheet: View {
    let asset: Asset
    let onSave: (Asset) -> Void
    @State private var qty: String
    @State private var cost: String

    init(asset: Asset, onSave: @escaping (Asset) -> Void) {
        self.asset = asset
        self.onSave = onSave
        _qty = State(initialValue: asset.qty > 0 ? plain(asset.qty) : "")
        _cost = State(initialValue: asset.cost > 0 ? plain(asset.cost) : "")
    }

    /// Nil while something typed is not a number.
    private var result: Asset? {
        guard let owned = parseNumber(qty), let paid = cost.isEmpty ? 0 : parseNumber(cost) else { return nil }
        var a = asset
        a.qty = owned
        a.cost = owned > 0 ? paid : 0
        a.costCurrency = currency
        return a
    }
    /// A saved price is never converted behind the user's back.
    private var currency: String { asset.cost > 0 ? asset.costCurrency : Repo.shared.state.display }

    var body: some View {
        let s = Repo.shared.state
        AskSheet(title: asset.name, canSave: result != nil, onSave: { if let result { onSave(result) } }) {
            NumberField(label: t("quantity"), suffix: asset.ticker, text: $qty)
            NumberField(label: t("cost"), suffix: currency, text: $cost)
            if let result {
                Text(quantity(result.qty) + " " + asset.ticker + (s.value(result).map { " ≈ " + money($0, s.display) } ?? "")).foregroundStyle(Look.soft)
                if result.qty > 0, let gain = s.profit(result), let paid = s.paid(result) { Gain(amount: gain, from: paid, currency: s.display, label: t("since_buy")) }
            }
        }
    }
}
