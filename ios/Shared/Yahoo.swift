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
}

enum ChartRange: String, CaseIterable, Identifiable {
    case day, week, month, year
    var id: String { rawValue }
    var label: String { "range_" + rawValue }
    var query: String {
        switch self {
        case .day: "range=1d&interval=5m"
        case .week: "range=5d&interval=30m"
        case .month: "range=1mo&interval=1d"
        case .year: "range=1y&interval=1wk"
        }
    }
    /// The time between two candles in seconds.
    var step: Int {
        switch self {
        case .day: 300
        case .week: 1800
        case .month: 86_400
        case .year: 604_800
        }
    }
}

// shortcut: unofficial Yahoo Finance endpoint without a key or guarantee, move to a licensed feed before a commercial release
enum Yahoo {
    private static let session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.httpMaximumConnectionsPerHost = 6
        c.timeoutIntervalForRequest = 10
        c.timeoutIntervalForResource = 20
        c.httpAdditionalHeaders = ["User-Agent": "Mozilla/5.0 (iPhone)"]
        return URLSession(configuration: c)
    }()

    /// The latest price with a coarse day of prices, light enough to ask for often.
    static func latest(_ symbol: String, crypto: Bool) async throws -> Quote { try await load(symbol, crypto, day: true, "range=1d&interval=15m") }
    static func chart(_ symbol: String, crypto: Bool, _ range: ChartRange) async throws -> Quote { try await load(symbol, crypto, day: range == .day, range.query) }

    private static func load(_ symbol: String, _ crypto: Bool, day: Bool, _ query: String) async throws -> Quote {
        // A crypto "day" starts at UTC midnight, but its change is over 24 h: take 2 days and cut.
        let cut = crypto && day
        let query = cut ? query.replacingOccurrences(of: "range=1d", with: "range=2d") : query
        return try parseChart(await get("/v8/finance/chart/\(encode(symbol))?\(query)"), lastSeconds: cut ? 86_400 : nil)
    }

    static func search(_ text: String) async throws -> [Hit] {
        try parseSearch(await get("/v1/finance/search?q=\(encode(text))&quotesCount=15&newsCount=0"))
    }

    /// The latest quotes of several symbols. The ones that could not be loaded are left out.
    static func latest(_ symbols: [String: Bool]) async -> [String: Quote] {
        await withTaskGroup(of: (String, Quote?).self) { group in
            for (symbol, crypto) in symbols { group.addTask { (symbol, try? await latest(symbol, crypto: crypto)) } }
            var found: [String: Quote] = [:]
            for await (symbol, quote) in group { found[symbol] = quote }
            return found
        }
    }

    /// USD values of the currencies, without the ones that could not be loaded.
    static func rates(_ currencies: Set<String>) async -> [String: Double] {
        let pairs = currencies.subtracting(["USD"]).map { ("\($0)USD=X", false) }
        let quotes = await latest(Dictionary(uniqueKeysWithValues: pairs))
        return Dictionary(uniqueKeysWithValues: quotes.map { (String($0.key.prefix(3)), $0.value.price) })
    }

    private static func encode(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._")) ?? ""
    }

    private static func get(_ path: String) async throws -> Data {
        #if DEBUG
        if ProcessInfo.processInfo.environment["STOCKS_SAMPLE"] != nil { return Sample.reply(path) }
        #endif
        var last: Error = URLError(.badServerResponse)
        for host in ["query1", "query2"] {
            do {
                let (data, reply) = try await session.data(from: URL(string: "https://\(host).finance.yahoo.com\(path)")!)
                if (reply as? HTTPURLResponse)?.statusCode == 200 { return data }
            } catch {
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
    let from = lastSeconds.map { (meta.regularMarketTime ?? 0) - $0 } ?? 0
    let points: [Candle] = zip(times, closes).enumerated().compactMap { i, point in
        guard let close = point.1, point.0 >= from else { return nil }
        func at(_ list: [Double?]?) -> Double { ((list.flatMap { i < $0.count ? $0[i] : nil }) ?? close) * unit }
        return Candle(time: point.0, open: at(prices?.open), high: at(prices?.high), low: at(prices?.low), close: close * unit)
    }
    let pct = meta.regularMarketChangePercent ?? meta.chartPreviousClose.map { (meta.regularMarketPrice / $0 - 1) * 100 } ?? 0
    return Quote(
        currency: hundredths[meta.currency] ?? meta.currency, price: meta.regularMarketPrice * unit, changePct: pct.isFinite ? pct : 0, candles: points,
        yearLow: meta.fiftyTwoWeekLow.map { $0 * unit }, yearHigh: meta.fiftyTwoWeekHigh.map { $0 * unit },
        time: (meta.regularMarketTime ?? 0) + (meta.gmtoffset ?? 0)
    )
}

extension [Candle] {
    /// Joins short candles into longer ones until no more than `most` are left, so each stays readable.
    func merged(_ step: Int, most: Int = 60) -> [Candle] {
        guard step < 86_400, let first, let end = last else { return self }
        // At the close Yahoo repeats the last price as a point of its own, which would be an empty candle.
        if count > 1 && end.high == end.low { return dropLast().ending(at: end.close).merged(step, most: most) }
        if count <= most { return self }
        let start = first.time / 900 * 900 // whole quarter hours, so candles start at 14:30 and not 14:37
        func groups(_ n: Int) -> [[Candle]] {
            Dictionary(grouping: self) { ($0.time - start) / (step * n) }.sorted { $0.key < $1.key }.map(\.value)
        }
        let sizes = [2, 3, 6, 12, 24]
        let joined = sizes.lazy.map(groups).first { $0.count <= most } ?? groups(24)
        return joined.map { g in
            Candle(time: g[0].time, open: g[0].open, high: g.map(\.high).max()!, low: g.map(\.low).min()!, close: g[g.count - 1].close)
        }
    }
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
