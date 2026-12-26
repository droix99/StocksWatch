#if DEBUG
import Foundation

/// Made-up prices in the form of the real sources, so that the tests of the screens do not depend on the network.
enum Sample {
    private static let start = ["BTC-USD": 47_500.0, "ETH-USD": 2_450, "AAPL": 342, "SAP.DE": 214, "EURUSD=X": 1.17]

    static func reply(_ path: String) -> Data {
        let url = URLComponents(string: path)!
        func query(_ name: String) -> String { url.queryItems?.first { $0.name == name }?.value ?? "" }
        if url.path.contains("search") {
            return json(["quotes": [["symbol": "AAPL", "quoteType": "EQUITY", "longname": "Apple Inc.", "exchDisp": "NASDAQ"], ["symbol": "SAP.DE", "quoteType": "EQUITY", "longname": "SAP SE", "exchDisp": "XETRA"]]])
        }
        if url.path.contains("releases") { return json(["tag_name": "v9.9"]) }
        let day = 86_400
        let steps = ["1m": 60, "5m": 300, "15m": 900, "30m": 1800, "1d": day, "1wk": 7 * day, "1w": 7 * day, "1mo": 30 * day]
        let step = steps[query("interval")] ?? 300
        let now = Int(Date.now.timeIntervalSince1970) / 300 * 300
        if url.path.contains("klines") { // the form of Binance
            let symbol = query("symbol").replacingOccurrences(of: "USDT", with: "-USD")
            let count = Int(query("limit")) ?? 1
            let rows = (0..<count).map { i -> [Any] in
                let time = now - (count - 1 - i) * step
                let open = price(symbol, time - step), close = price(symbol, time)
                let wide = abs(close - open) * 0.4
                let prices: [Double] = [open, max(open, close) + wide, min(open, close) - wide, close]
                var row: [Any] = [time * 1000]
                for price in prices { row.append("\(price)") }
                return row
            }
            return json(rows)
        }
        let symbol = url.path.split(separator: "/").last.map(String.init) ?? ""
        let span = ["1d": day, "2d": 2 * day, "5d": 5 * day, "1mo": 30 * day, "3mo": 91 * day, "ytd": 300 * day, "1y": 365 * day, "5y": 1826 * day, "max": 9000 * day][query("range")] ?? day
        let times = Array(stride(from: now - span, through: now, by: step))
        let closes = times.map { price(symbol, $0) }
        let opens = times.map { price(symbol, $0 - step) }
        let wide = closes.indices.map { abs(closes[$0] - opens[$0]) * 0.4 }
        return json(["chart": ["result": [[
            "meta": [
                "currency": symbol.hasSuffix(".DE") ? "EUR" : "USD", "regularMarketPrice": price(symbol, now), "regularMarketTime": now, "gmtoffset": 0,
                "chartPreviousClose": price(symbol, now - day), "regularMarketChangePercent": (price(symbol, now) / price(symbol, now - day) - 1) * 100,
                "fiftyTwoWeekLow": price(symbol, now) * 0.8, "fiftyTwoWeekHigh": price(symbol, now) * 1.15,
            ] as [String: Any],
            "timestamp": times,
            "indicators": ["quote": [[
                "open": opens, "close": closes,
                "high": closes.indices.map { max(closes[$0], opens[$0]) + wide[$0] }, "low": closes.indices.map { min(closes[$0], opens[$0]) - wide[$0] },
            ]]],
        ] as [String: Any]]]])
    }

    private static func price(_ symbol: String, _ time: Int) -> Double {
        let seed = Double(symbol.unicodeScalars.reduce(0) { $0 + Int($1.value) })
        let t = Double(time)
        let slow: Double = 0.1 * sin(t / 5_000_000 + seed)
        let middle: Double = 0.02 * sin(t / 15_000 + seed)
        let fast: Double = 0.006 * sin(t / 1_900 + seed)
        return (start[symbol] ?? 100) * (1 + slow + middle + fast)
    }

    private static func json(_ value: Any) -> Data { try! JSONSerialization.data(withJSONObject: value) }
}
#endif
