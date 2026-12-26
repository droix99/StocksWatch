import Foundation

struct Hit: Equatable, Identifiable {
    var symbol: String
    var name: String
    var crypto: Bool
    var exchange: String
    var id: String { symbol }
}

/// `time` is in seconds.
struct Candle: Equatable {
    var time: Int
    var open, high, low, close: Double
}

struct Quote: Equatable {
    var currency: String
    var price: Double
    var changePct: Double
    var candles: [Candle]
    var yearLow: Double?
    var yearHigh: Double?
    /// When the price was set, in seconds of the exchange's own clock, so that dividing by a day gives the trading day.
    var time = 0
    var source = Yahoo.name
    /// The last price before the first candle.
    var before: Double?

    /// Starts the chart at the last price of the old year. Crypto never closes, so there it is the first price of the new one.
    func sinceNewYear(crypto: Bool) -> Quote {
        guard let start = crypto ? candles.first?.open : before else { return self }
        func flat(_ time: Int, _ price: Double) -> Candle { Candle(time: time, open: price, high: price, low: price, close: price) }
        let first = candles.first ?? flat(time, price) // no trading yet in the new year
        var all = self
        all.candles = [flat(first.time - 86_400, start), first] + candles.dropFirst()
        return all
    }
}

enum ChartRange: String, CaseIterable, Identifiable {
    case hours, day, week, month, quarter, ytd, year, years, all
    var id: String { rawValue }
    var label: String { "range_" + rawValue }
    var query: String {
        switch self {
        case .hours: "range=1d&interval=1m"
        case .day: "range=1d&interval=5m"
        case .week: "range=5d&interval=30m"
        case .month: "range=1mo&interval=1d"
        case .quarter: "range=3mo&interval=1d"
        case .ytd: "range=ytd&interval=1d"
        case .year: "range=1y&interval=1wk"
        case .years: "range=5y&interval=1wk"
        case .all: "range=max&interval=1mo"
        }
    }
    /// The time between two candles in seconds.
    var step: Int {
        switch self {
        case .hours: 60
        case .day: 300
        case .week: 1800
        case .month, .quarter, .ytd: 86_400
        case .year, .years: 604_800
        case .all: 2_592_000
        }
    }
}

// shortcut: unofficial Yahoo Finance endpoint without a key or guarantee, move to a licensed feed before a commercial release
enum Yahoo {
    static let name = "Yahoo Finance"
    static let home = "https://finance.yahoo.com/"

    static func latest(_ symbol: String, crypto: Bool) async throws -> Quote { try await load(symbol, crypto, last: crypto ? 86_400 : nil, "range=1d&interval=15m") }
    static func chart(_ symbol: String, crypto: Bool, _ range: ChartRange) async throws -> Quote {
        let quote = try await load(symbol, crypto, last: range == .hours ? 14_400 : crypto && range == .day ? 86_400 : nil, range.query)
        return range == .ytd ? quote.sinceNewYear(crypto: crypto) : quote
    }

    /// Keeps the `last` seconds.
    private static func load(_ symbol: String, _ crypto: Bool, last: Int?, _ query: String) async throws -> Quote {
        // The day of crypto starts at UTC midnight, so the last hours need 2 days.
        let query = last != nil && crypto ? query.replacingOccurrences(of: "range=1d", with: "range=2d") : query
        return try parseChart(await get("/v8/finance/chart/\(encode(symbol))?\(query)"), lastSeconds: last)
    }

    static func search(_ text: String) async throws -> [Hit] {
        try parseSearch(await get("/v1/finance/search?q=\(encode(text))&quotesCount=15&newsCount=0"))
    }

    static func newsURL(_ symbol: String) -> URL { URL(string: "\(home)quote/\(encode(symbol))/news/") ?? URL(string: home)! }

    private static func encode(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._")) ?? ""
    }

    private static func get(_ path: String) async throws -> Data {
        var last: Error = URLError(.badServerResponse)
        for host in ["query1", "query2"] {
            do { return try await httpGet("https://\(host).finance.yahoo.com\(path)") } catch {
                try Task.checkCancellation()
                last = error
            }
        }
        throw last
    }
}

private struct ChartReply: Decodable {
    struct Chart: Decodable { var result: [Item] }
    struct Item: Decodable { var meta: Meta; var timestamp: [Int]?; var indicators: Indicators? }
    struct Indicators: Decodable { var quote: [Prices]? }
    struct Prices: Decodable { var open, high, low, close: [Double?]? }
    struct Meta: Decodable {
        var currency: String
        var regularMarketPrice: Double
        var regularMarketTime, gmtoffset: Int?
        var regularMarketChangePercent, chartPreviousClose, fiftyTwoWeekLow, fiftyTwoWeekHigh: Double?
    }
    var chart: Chart
}

/// Yahoo quotes some exchanges in hundredths of the currency.
private let hundredths = ["GBp": "GBP", "GBX": "GBP", "ILA": "ILS", "ZAc": "ZAR"]

func parseChart(_ data: Data, lastSeconds: Int? = nil) throws -> Quote {
    guard let r = try JSONDecoder().decode(ChartReply.self, from: data).chart.result.first else { throw URLError(.cannotParseResponse) }
    let meta = r.meta
    let unit = hundredths[meta.currency] == nil ? 1.0 : 0.01
    let times = r.timestamp ?? []
    let prices = r.indicators?.quote?.first
    let closes = prices?.close ?? []
    let from = lastSeconds.map { (meta.regularMarketTime ?? 0) - $0 } ?? Int.min // times before 1970 are negative
    let points: [Candle] = zip(times, closes).enumerated().compactMap { i, point in
        guard let close = point.1, close > 0, point.0 >= from else { return nil } // very cheap coins start with zeros
        func at(_ list: [Double?]?) -> Double {
            let value = list.flatMap { i < $0.count ? $0[i] : nil } ?? close
            return (value > 0 ? value : close) * unit
        }
        return Candle(time: point.0, open: at(prices?.open), high: at(prices?.high), low: at(prices?.low), close: close * unit)
    }
    let pct = meta.regularMarketChangePercent ?? meta.chartPreviousClose.map { (meta.regularMarketPrice / $0 - 1) * 100 } ?? 0
    return Quote(
        currency: hundredths[meta.currency] ?? meta.currency, price: meta.regularMarketPrice * unit, changePct: pct.isFinite ? pct : 0, candles: points,
        yearLow: meta.fiftyTwoWeekLow.map { $0 * unit }, yearHigh: meta.fiftyTwoWeekHigh.map { $0 * unit },
        time: (meta.regularMarketTime ?? 0) + (meta.gmtoffset ?? 0), before: meta.chartPreviousClose.map { $0 * unit }
    )
}

extension [Candle] {
    /// Joins short candles into longer ones until no more than `most` are left, so each stays readable.
    func merged(_ step: Int, most: Int = 60) -> [Candle] {
        guard let first, let end = last else { return self }
        if step >= 86_400 { // days without trading leave gaps, so by count and not by time
            let size = (count + most - 1) / most
            return stride(from: 0, to: count, by: size).map { self[$0..<Swift.min($0 + size, count)].oneCandle }
        }
        // At the close Yahoo repeats the last price as a point of its own, which would be an empty candle.
        // A single minute can well be empty.
        if step >= 300 && count > 1 && end.high == end.low { return dropLast().ending(at: end.close).merged(step, most: most) }
        if count <= most { return self }
        let start = first.time / 900 * 900 // whole quarter hours, so candles start at 14:30 and not 14:37
        func groups(_ n: Int) -> [[Candle]] {
            Dictionary(grouping: self) { ($0.time - start) / (step * n) }.sorted { $0.key < $1.key }.map(\.value)
        }
        let sizes = step == 60 ? [5] : [2, 3, 6, 12, 24]
        let joined = sizes.lazy.map(groups).first { $0.count <= most } ?? groups(sizes[sizes.count - 1])
        return joined.map { $0[...].oneCandle }
    }
}

private extension ArraySlice<Candle> {
    /// One candle for all of them. Needs at least one.
    var oneCandle: Candle { Candle(time: first!.time, open: first!.open, high: map(\.high).max()!, low: map(\.low).min()!, close: last!.close) }
}

extension Collection where Element == Candle {
    /// Ends the chart exactly at the price shown above it.
    func ending(at price: Double) -> [Candle] {
        var all = Array(self)
        guard var end = all.popLast() else { return [] }
        end.high = Swift.max(end.high, price)
        end.low = Swift.min(end.low, price)
        end.close = price
        return all + [end]
    }
}

func parseSearch(_ data: Data) throws -> [Hit] {
    struct Reply: Decodable {
        struct Item: Decodable { var symbol, quoteType, longname, shortname, exchDisp: String? }
        var quotes: [Item]
    }
    return try JSONDecoder().decode(Reply.self, from: data).quotes.compactMap { q in
        guard let symbol = q.symbol, let type = q.quoteType, ["EQUITY", "ETF", "CRYPTOCURRENCY", "MUTUALFUND"].contains(type) else { return nil }
        let crypto = type == "CRYPTOCURRENCY"
        var name = [q.longname, q.shortname].compactMap { $0 }.first { !$0.isEmpty } ?? symbol
        if crypto && name.hasSuffix(" USD") { name.removeLast(4) }
        return Hit(symbol: symbol, name: name, crypto: crypto, exchange: q.exchDisp ?? "")
    }
}
