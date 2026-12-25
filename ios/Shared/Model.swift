import Foundation

/// The same data and file format as the Android app, so an exported file works on both.
/// Price and spark are in `currency`, always a main unit (GBP, never pence).
struct Asset: Codable, Equatable, Identifiable {
    var symbol: String
    var name: String
    var crypto: Bool
    var currency: String
    var price: Double
    var changePct: Double
    var spark: [Double]
    var qty = 0.0
    /// Average price paid for one unit, 0 when not given. It stays in the currency it was typed in.
    var cost = 0.0
    var costCurrency = "USD"
    /// Where the price came from and when, in milliseconds since 1970, 0 when not known.
    var source = Yahoo.name
    var updatedAt: Int64 = 0

    var id: String { symbol }
    /// The price the change is measured from: the previous close, or 24 h ago for crypto.
    var before: Double { price / (1 + changePct / 100) }
    /// "BTC-USD" is a Yahoo pair, people know it as BTC.
    var ticker: String { crypto ? String(symbol.prefix { $0 != "-" }) : symbol }
}

/// A price alert fires once at `target`. A `daily` one fires at a move of `target` percent, once per trading day.
struct Alert: Codable, Equatable, Identifiable {
    var id: Int64
    var symbol: String
    var above: Bool
    var target: Double
    var currency: String
    var triggered = false
    var daily = false
    /// `Quote.time` of the last daily notification.
    var firedAt = 0
}

struct AppState: Codable, Equatable {
    var assets: [Asset] = []
    var alerts: [Alert] = []
    /// How many USD one unit of the currency is worth.
    var usdRates: [String: Double] = ["USD": 1]
    var display = "EUR"
    /// Milliseconds since 1970.
    var updatedAt: Int64 = 0
    var disclaimerSeen = false
    /// How often prices refresh while the app is open.
    var appSeconds = 60
    /// Used only on Android, kept for its exported files.
    var backgroundMinutes = 15
    var candles = false
    /// 0 follows the phone, 1 is light, 2 is dark.
    var appTheme = 0
    var widgetTheme = 0
    /// The wallet shows no amounts and quantities, only percentages.
    var hideAmounts = false

    /// Nil when the exchange rate is not known yet.
    func convert(_ amount: Double, from: String, to: String? = nil) -> Double? {
        let to = to ?? display
        if from == to { return amount }
        guard let a = usdRates[from], let b = usdRates[to] else { return nil }
        return amount * a / b
    }

    func price(_ a: Asset, in currency: String? = nil) -> Double? { convert(a.price, from: a.currency, to: currency) }
    func value(_ a: Asset) -> Double? { price(a).map { $0 * a.qty } }
    /// What was paid for the holding, nil when unknown.
    func paid(_ a: Asset) -> Double? { a.cost > 0 ? convert(a.cost, from: a.costCurrency).map { $0 * a.qty } : nil }
    func profit(_ a: Asset) -> Double? {
        guard let paid = paid(a), let value = value(a) else { return nil }
        return value - paid
    }

    var holdings: [Asset] { assets.filter { $0.qty > 0 } }
    var total: Double { holdings.reduce(0) { $0 + (value($1) ?? 0) } }
    var totalBefore: Double { holdings.reduce(0) { $0 + (convert($1.before, from: $1.currency) ?? 0) * $1.qty } }

    /// Alerts whose target is reached, looking only at symbols with a fresh price, given with its `Quote.time`.
    func dueAlerts(_ fresh: [String: Int]) -> [Alert] {
        let day = 86_400
        return alerts.filter { al in
            guard let a = assets.first(where: { $0.symbol == al.symbol }), let time = fresh[al.symbol] else { return false }
            if al.daily {
                // The change of a stock stays the same over a weekend, the one of crypto always covers the last 24 hours.
                let again = al.firedAt == 0 || (a.crypto ? time - al.firedAt >= day : time / day != al.firedAt / day)
                return again && abs(a.changePct) >= al.target
            }
            guard !al.triggered, let now = price(a, in: al.currency) else { return false }
            return al.above ? now >= al.target : now <= al.target
        }
    }
}

extension KeyedDecodingContainer {
    /// Fields added by later versions are missing in older files.
    func value<T: Decodable>(_ key: Key, _ missing: T) throws -> T { try decodeIfPresent(T.self, forKey: key) ?? missing }
}

extension Asset {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        symbol = try c.decode(String.self, forKey: .symbol)
        name = try c.decode(String.self, forKey: .name)
        crypto = try c.decode(Bool.self, forKey: .crypto)
        currency = try c.decode(String.self, forKey: .currency)
        price = try c.decode(Double.self, forKey: .price)
        changePct = try c.decode(Double.self, forKey: .changePct)
        spark = try c.decode([Double].self, forKey: .spark)
        qty = try c.value(.qty, 0)
        cost = try c.value(.cost, 0)
        costCurrency = try c.value(.costCurrency, "USD")
        source = try c.value(.source, Yahoo.name)
        updatedAt = try c.value(.updatedAt, 0)
    }
}

extension Alert {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(Int64.self, forKey: .id)
        symbol = try c.decode(String.self, forKey: .symbol)
        above = try c.decode(Bool.self, forKey: .above)
        target = try c.decode(Double.self, forKey: .target)
        currency = try c.decode(String.self, forKey: .currency)
        triggered = try c.value(.triggered, false)
        daily = try c.value(.daily, false)
        firedAt = try c.value(.firedAt, 0)
    }
}

extension AppState {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        assets = try c.decode([Asset].self, forKey: .assets)
        alerts = try c.decode([Alert].self, forKey: .alerts)
        usdRates = try c.decode([String: Double].self, forKey: .usdRates)
        display = try c.decode(String.self, forKey: .display)
        updatedAt = try c.value(.updatedAt, 0)
        disclaimerSeen = try c.value(.disclaimerSeen, false)
        appSeconds = try max(60, c.value(.appSeconds, 60)) // it could be 30 until 1.7
        backgroundMinutes = try c.value(.backgroundMinutes, 15)
        candles = try c.value(.candles, false)
        appTheme = try c.value(.appTheme, 0)
        widgetTheme = try c.value(.widgetTheme, 0)
        hideAmounts = try c.value(.hideAmounts, false)
    }

    struct BadFile: Error {}

    /// Reads an exported file. It can be damaged or edited, so whatever would break the app later is refused here.
    static func fromFile(_ data: Data) throws -> AppState {
        var s = try JSONDecoder().decode(AppState.self, from: data)
        let codes = s.assets.flatMap { [$0.currency, $0.costCurrency] } + s.alerts.map(\.currency) + s.usdRates.keys
        guard ["USD", "EUR"].contains(s.display),
              codes.allSatisfy({ $0.count == 3 && $0.allSatisfy { $0.isASCII && $0.isUppercase } }),
              s.assets.allSatisfy({ !$0.symbol.isEmpty && $0.price > 0 && $0.changePct > -100 && $0.qty >= 0 && $0.cost >= 0 }),
              s.alerts.allSatisfy({ $0.target > 0 }),
              s.usdRates.values.allSatisfy({ $0 > 0 })
        else { throw BadFile() }
        var seen = Set<String>()
        s.assets = s.assets.filter { seen.insert($0.symbol).inserted }
        var ids = Set<Int64>()
        s.alerts = s.alerts.filter { seen.contains($0.symbol) && ids.insert($0.id).inserted }
        s.usdRates["USD"] = 1
        if ![60, 300, 900].contains(s.appSeconds) { s.appSeconds = 60 }
        if ![15, 30, 60].contains(s.backgroundMinutes) { s.backgroundMinutes = 15 }
        s.appTheme = min(max(s.appTheme, 0), 2)
        s.widgetTheme = min(max(s.widgetTheme, 0), 2)
        return s
    }
}

extension AppState {
    /// Takes over fresh prices and exchange rates; what could not be loaded keeps its last known value.
    mutating func apply(_ quotes: [String: Quote], _ rates: [String: Double]) {
        let now = Int64(Date.now.timeIntervalSince1970 * 1000)
        for i in assets.indices {
            guard let q = quotes[assets[i].symbol] else { continue }
            assets[i].currency = q.currency
            assets[i].price = q.price
            assets[i].changePct = q.changePct
            assets[i].spark = q.candles.map(\.close)
            assets[i].source = q.source
            assets[i].updatedAt = now
        }
        usdRates.merge(rates) { $1 }
        if !quotes.isEmpty { updatedAt = now }
    }
}
