import Foundation

private let session: URLSession = {
    let c = URLSessionConfiguration.ephemeral
    c.httpMaximumConnectionsPerHost = 6
    c.timeoutIntervalForRequest = 10
    c.timeoutIntervalForResource = 20
    c.httpAdditionalHeaders = ["User-Agent": "StocksWatch"]
    return URLSession(configuration: c)
}()

func httpGet(_ url: String) async throws -> Data {
    #if DEBUG
    if ProcessInfo.processInfo.environment["STOCKS_SAMPLE"] != nil { return Sample.reply(url) }
    #endif
    guard let address = URL(string: url) else { throw URLError(.badURL) }
    let (data, reply) = try await session.data(from: address)
    guard (reply as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
    return data
}

/// Crypto comes from Binance, everything else and coins that Binance does not have from Yahoo.
enum PriceFeed {
    /// The latest price with a coarse day of prices, light enough to ask for often.
    static func latest(_ symbol: String, crypto: Bool) async throws -> Quote {
        if crypto, let pair = Binance.pair(symbol), let quote = try? await Binance.latest(pair) { return quote }
        try Task.checkCancellation()
        return try await Yahoo.latest(symbol, crypto: crypto) // also when Binance is closed to the country
    }

    static func chart(_ symbol: String, crypto: Bool, _ range: ChartRange) async throws -> Quote {
        if crypto, range != .all, let pair = Binance.pair(symbol), let quote = try? await Binance.chart(pair, range) { return quote }
        try Task.checkCancellation()
        return try await Yahoo.chart(symbol, crypto: crypto, range)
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
}

enum Binance {
    static let name = "Binance"

    /// Yahoo's names of coins whose price was the same on both sides in December 2026: one ticker can mean two coins.
    private static let coins = Set("""
        BTC ETH SOL ZEC XRP HYPE32196 BNB ENA NEAR DOGE TRX STRK DIA WLD PUMP36507 UNI7083 PEPE24478 ADA LTC SUI20947
        XAUT ARB11841 ONDO LINK AVAX RVN BMT AAVE INJ XPL SKY33038 HBAR TLM MEME MON ZIL ASTER36341 FET NOT PAXG
        TRUMP35336 QNT GRAM ALGO XLM BCH OPG SOMI TOWNS CYBER24781 ICP DASH PROM BLUR FIL WBETH MIRA38495 RENDER
        MEGA38770 AERO29270 PLUME ALLO WBTC OP ETHFI VIRTUAL DOT APT21794 SENT38868 PENGU34466 JTO LDO RESOLV TIA CHZ
        SAGA30372 MORPHO34104 MUBARAK NIGHT MAV BONK JOE XEC SHIB KITE JST JUP29210 CKB ARK PORTAL29555 ETC PHA LISTA
        FLUX MANTRA SEI USUAL GALA RAY WIF CFG ATOM CAKE SLP EGLD PREDICT CFX
        """.split(whereSeparator: \.isWhitespace).map(String.init))

    /// "SUI20947-USD" is SUIUSDT. Nil for a coin that is not known to be the same.
    static func pair(_ symbol: String) -> String? {
        guard symbol.hasSuffix("-USD") else { return nil }
        let coin = String(symbol.dropLast(4))
        return coins.contains(coin) ? coin.replacingOccurrences(of: "\\d{4,}$", with: "", options: .regularExpression) + "USDT" : nil
    }

    static func latest(_ pair: String) async throws -> Quote { try parseKlines(await candles(pair, "15m", 96)) }

    static func chart(_ pair: String, _ range: ChartRange) async throws -> Quote {
        let year = try parseKlines(await candles(pair, "1w", 53))
        var quote = switch range {
        case .hours: try parseKlines(await candles(pair, "1m", 240))
        case .day: try parseKlines(await candles(pair, "5m", 288))
        case .week: try parseKlines(await candles(pair, "30m", 336))
        case .month: try parseKlines(await candles(pair, "1d", 30))
        case .quarter: try parseKlines(await whole(pair, "1d", 92))
        case .ytd: try parseKlines(await whole(pair, "1d", utcDayOfYear())).sinceNewYear(crypto: true)
        case .year: year
        case .years: try parseKlines(await whole(pair, "1w", 262))
        case .all: throw URLError(.unsupportedURL) // Yahoo goes further back
        }
        quote.yearLow = year.candles.map(\.low).min()
        quote.yearHigh = year.candles.map(\.high).max()
        return quote
    }

    private static func utcDayOfYear() -> Int {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .gmt
        return calendar.ordinality(of: .day, in: .year, for: .now) ?? 1
    }

    /// Fails for a coin that Binance has not had for that long, so that Yahoo's longer history is used.
    private static func whole(_ pair: String, _ interval: String, _ count: Int) async throws -> Data {
        let data = try await candles(pair, interval, count)
        guard let rows = try JSONSerialization.jsonObject(with: data) as? [Any], rows.count >= count else { throw URLError(.resourceUnavailable) }
        return data
    }

    private static func candles(_ pair: String, _ interval: String, _ count: Int) async throws -> Data {
        try await httpGet("https://data-api.binance.vision/api/v3/klines?symbol=\(pair)&interval=\(interval)&limit=\(count)")
    }
}

// shortcut: a USDT counts as a dollar, which is off by about 0.1 %, convert it if it ever loses its peg
func parseKlines(_ data: Data) throws -> Quote {
    let rows = try JSONSerialization.jsonObject(with: data) as? [[Any]] ?? []
    let candles: [Candle] = try rows.map { row in
        let prices = row.dropFirst().prefix(4).compactMap { ($0 as? String).flatMap(Double.init) }
        guard let time = row.first as? Int, prices.count == 4 else { throw URLError(.cannotParseResponse) }
        return Candle(time: time / 1000, open: prices[0], high: prices[1], low: prices[2], close: prices[3])
    }
    guard let first = candles.first, let last = candles.last else { throw URLError(.cannotParseResponse) }
    return Quote(currency: "USD", price: last.close, changePct: (last.close / first.open - 1) * 100, candles: candles, time: last.time, source: Binance.name)
}
