import SwiftUI
import XCTest
@testable import StocksWatch

private typealias Alert = StocksWatch.Alert // SwiftUI has one too

/// The same checks as on Android, so both apps count the same way.
final class LogicTests: XCTestCase {
    private let us = Locale(identifier: "en_US")
    private let aapl = Asset(symbol: "AAPL", name: "Apple", crypto: false, currency: "USD", price: 200, changePct: 25, spark: [1, 2], qty: 2)
    private let sap = Asset(symbol: "SAP.DE", name: "SAP", crypto: false, currency: "EUR", price: 100, changePct: 0, spark: [], qty: 1)
    private var state: AppState { AppState(assets: [aapl, sap], usdRates: ["USD": 1, "EUR": 1.25], display: "EUR") }

    private func with<T>(_ value: T, _ change: (inout T) -> Void) -> T {
        var copy = value
        change(&copy)
        return copy
    }

    func testConvertsAndSumsInTheDisplayCurrency() {
        XCTAssertEqual(state.price(aapl)!, 160, accuracy: 1e-9)
        XCTAssertEqual(state.total, 420, accuracy: 1e-9)
        XCTAssertEqual(with(state) { $0.display = "USD" }.total, 525, accuracy: 1e-9)
        XCTAssertEqual(state.totalBefore, 356, accuracy: 1e-9)
        XCTAssertNil(state.convert(1, from: "JPY"))
    }

    func testAlertsFireOnlyWhenReachedFreshAndArmed() {
        func due(_ above: Bool, _ target: Double, _ currency: String = "USD", triggered: Bool = false, fresh: [String: Int] = ["AAPL": 0]) -> Int {
            with(state) { $0.alerts = [Alert(id: 1, symbol: "AAPL", above: above, target: target, currency: currency, triggered: triggered)] }.dueAlerts(fresh).count
        }
        XCTAssertEqual(due(true, 200), 1)
        XCTAssertEqual(due(true, 200.01), 0)
        XCTAssertEqual(due(false, 200), 1)
        XCTAssertEqual(due(false, 199.99), 0)
        XCTAssertEqual(due(true, 160, "EUR"), 1)
        XCTAssertEqual(due(true, 160.01, "EUR"), 0)
        XCTAssertEqual(due(true, 1, "JPY"), 0)
        XCTAssertEqual(due(true, 1, triggered: true), 0)
        XCTAssertEqual(due(true, 1, fresh: [:]), 0)
    }

    func testDailyMoveFiresOncePerTradingDay() {
        let day = 86_400
        let crash = with(aapl) { $0.changePct = -5 }
        func due(_ a: Asset, _ firedAt: Int, _ time: Int, pct: Double = 5) -> Int {
            AppState(assets: [a], alerts: [Alert(id: 1, symbol: "AAPL", above: false, target: pct, currency: "USD", daily: true, firedAt: firedAt)]).dueAlerts(["AAPL": time]).count
        }
        XCTAssertEqual(due(crash, 0, 10 * day), 1)
        XCTAssertEqual(due(with(crash) { $0.changePct = 5 }, 0, 10 * day), 1)
        XCTAssertEqual(due(crash, 0, 10 * day, pct: 5.1), 0)
        XCTAssertEqual(due(crash, 10 * day + 100, 10 * day + 900), 0) // the same session, also all weekend
        XCTAssertEqual(due(crash, 11 * day - 1, 11 * day), 1)
        let coin = with(crash) { $0.crypto = true }
        XCTAssertEqual(due(coin, 11 * day - 1, 11 * day), 0) // midnight is not a new day for a 24 h change
        XCTAssertEqual(due(coin, 10 * day, 11 * day), 1)
    }

    func testProfitUsesTheCurrencyOfThePurchase() {
        let a = with(aapl) { $0.cost = 100; $0.costCurrency = "EUR" } // 2 pieces, now worth 160 EUR each
        XCTAssertEqual(state.profit(a)!, 120, accuracy: 1e-9)
        XCTAssertEqual(with(state) { $0.display = "USD" }.profit(a)!, 150, accuracy: 1e-9)
        XCTAssertNil(state.profit(aapl))
        XCTAssertNil(state.profit(with(a) { $0.costCurrency = "JPY" }))
    }

    func testSharedWalletHasNoAmounts() {
        let s = with(state) { $0.assets = [sap, with(aapl) { $0.cost = 100; $0.costCurrency = "EUR" }] }
        XCTAssertEqual(walletSummary(s, today: "today", sinceBuy: "since", locale: us), "+17.98 % today, +60.00 % since\nAAPL 76%, SAP.DE 24%")
        let many = with(state) { $0.assets = (0..<7).map { i in with(sap) { $0.symbol = "S\(i)" } } }
        XCTAssertTrue(walletSummary(many, today: "today", sinceBuy: "since", locale: us).hasSuffix("14%, +2"))
    }

    func testImportRefusesWhatWouldCrashLater() throws {
        func json(_ s: AppState) -> Data { try! JSONEncoder().encode(s) }
        let good = with(state) {
            $0.alerts = [Alert(id: 1, symbol: "AAPL", above: true, target: 5, currency: "USD")]
            $0.appSeconds = 300
            $0.appTheme = 2
        }
        XCTAssertEqual(try AppState.fromFile(json(good)), good)
        let odd = with(good) {
            $0.assets = [aapl, aapl]
            $0.alerts += good.alerts + [Alert(id: 2, symbol: "GONE", above: true, target: 5, currency: "USD")]
            $0.appSeconds = 1
            $0.backgroundMinutes = 0
            $0.appTheme = 9
        }
        XCTAssertEqual(try AppState.fromFile(json(odd)), with(good) { $0.assets = [aapl]; $0.appSeconds = 60 })
        let bad = [
            Data(), Data("photo".utf8), Data("{}".utf8), json(good).dropLast(20), json(with(good) { $0.display = "XYZ" }),
            json(with(good) { $0.assets[0].currency = "??" }), json(with(good) { $0.assets[0].price = 0 }), json(with(good) { $0.assets[0].qty = -1 }),
        ]
        for data in bad { XCTAssertThrowsError(try AppState.fromFile(data)) }
    }

    /// A file written by the Android app, and one by its first version, which knew fewer fields.
    func testReadsFilesFromAndroid() throws {
        let file = #"{"display":"EUR","updatedAt":1766563620000,"disclaimerSeen":true,"appSeconds":30,"backgroundMinutes":60,"candles":true,"appTheme":2,"widgetTheme":1,"usdRates":{"USD":1,"EUR":1.17},"assets":[{"symbol":"BTC-USD","name":"Bitcoin","crypto":true,"currency":"USD","price":47757.39,"changePct":0.8,"spark":[47000,47757.39],"qty":0.5,"cost":40000,"costCurrency":"USD"}],"alerts":[{"id":1766563620001,"symbol":"BTC-USD","above":false,"target":5,"currency":"EUR","triggered":false,"daily":true,"firedAt":1766563600}]}"#
        let s = try AppState.fromFile(Data(file.utf8))
        XCTAssertEqual(s.assets, [Asset(symbol: "BTC-USD", name: "Bitcoin", crypto: true, currency: "USD", price: 47757.39, changePct: 0.8, spark: [47000, 47757.39], qty: 0.5, cost: 40000)])
        XCTAssertEqual(s.alerts, [Alert(id: 1_766_563_620_001, symbol: "BTC-USD", above: false, target: 5, currency: "EUR", daily: true, firedAt: 1_766_563_600)])
        XCTAssertEqual([s.appSeconds, s.backgroundMinutes, s.appTheme, s.widgetTheme], [60, 60, 2, 1])
        XCTAssertEqual(s.assets[0].ticker, "BTC")
        let first = #"{"display":"USD","updatedAt":5,"disclaimerSeen":true,"usdRates":{"USD":1},"assets":[{"symbol":"AAPL","name":"Apple","crypto":false,"currency":"USD","price":200,"changePct":25,"spark":[1,2],"qty":2}],"alerts":[]}"#
        XCTAssertEqual(try AppState.fromFile(Data(first.utf8)), AppState(assets: [aapl], display: "USD", updatedAt: 5, disclaimerSeen: true))
    }

    private func chart(_ meta: String) -> Data {
        Data(#"{"chart":{"result":[{"meta":{\#(meta)},"timestamp":[0,50,100],"indicators":{"quote":[{"close":[1000,null,1200]}]}}]}}"#.utf8)
    }
    private func flat(_ time: Int, _ price: Double) -> Candle { Candle(time: time, open: price, high: price, low: price, close: price) }

    func testParsesChart() throws {
        let pence = try parseChart(chart(#""currency":"GBp","regularMarketPrice":1200,"regularMarketTime":100,"chartPreviousClose":1000"#))
        XCTAssertEqual(pence.currency, "GBP")
        XCTAssertEqual(pence.price, 12, accuracy: 1e-9)
        XCTAssertEqual(pence.changePct, 20, accuracy: 1e-9)
        XCTAssertEqual(pence.candles, [flat(0, 10), flat(100, 12)])
        let cut = try parseChart(chart(#""currency":"USD","regularMarketPrice":1200,"regularMarketTime":100,"regularMarketChangePercent":3.9,"chartPreviousClose":1"#), lastSeconds: 60)
        XCTAssertEqual(cut, Quote(currency: "USD", price: 1200, changePct: 3.9, candles: [flat(100, 1200)], time: 100, before: 1))
        XCTAssertThrowsError(try parseChart(Data(#"{"chart":{"result":null,"error":{"code":"Not Found"}}}"#.utf8)))
    }

    func testMergesCandlesWithoutLosingTheExtremes() {
        let day: [Candle] = (0..<288).map { (i: Int) -> Candle in
            let v = Double(i)
            return Candle(time: 36_120 + i * 300, open: v, high: v + 2, low: v - 2, close: v + 1)
        }
        let merged = day.merged(300)
        XCTAssertTrue((30...60).contains(merged.count))
        XCTAssertEqual(merged.first?.open, day.first?.open)
        XCTAssertEqual(merged.last?.close, day.last?.close)
        XCTAssertEqual(merged.map(\.high).max(), day.map(\.high).max())
        XCTAssertEqual(merged.map(\.low).min(), day.map(\.low).min())
        let few = Array(day.prefix(50))
        XCTAssertEqual(few.merged(300), few)
        XCTAssertEqual((few + [flat(99_999, 60)]).merged(300), few.ending(at: 60))
        XCTAssertEqual(day.ending(at: 290).last?.high, 290)
        let hours: [Candle] = (0..<240).map { (i: Int) -> Candle in flat(36_000 + i * 60, i < 200 ? Double(i) : 200) } // a quiet last hour stays
        XCTAssertEqual(hours.merged(60).map(\.time), (0..<48).map { 36_000 + $0 * 300 })
    }

    func testJoinsLongHistoriesByCount() {
        let years: [Candle] = (0..<345).map { (i: Int) -> Candle in
            let v = Double(i)
            return Candle(time: i * 2_592_000, open: v + 1, high: v + 3, low: v + 0.5, close: v + 2)
        }
        let merged = years.merged(ChartRange.all.step)
        XCTAssertEqual(merged.count, 58)
        XCTAssertEqual(merged.first, Candle(time: 0, open: 1, high: 8, low: 0.5, close: 7))
        XCTAssertEqual(merged.last?.close, years.last?.close)
        XCTAssertEqual(Array(years.prefix(53)).merged(ChartRange.year.step), Array(years.prefix(53)))
    }

    func testYearStartsAtTheLastPriceOfTheOldOne() {
        let day = 86_400
        let days = [Candle(time: 10 * day, open: 11, high: 13, low: 10, close: 12), Candle(time: 11 * day, open: 12, high: 14, low: 11, close: 13)]
        var quote = Quote(currency: "EUR", price: 13, changePct: 0, candles: days, time: 12 * day, before: 10)
        XCTAssertEqual(quote.sinceNewYear(crypto: false).candles, [flat(9 * day, 10)] + days)
        XCTAssertEqual(quote.sinceNewYear(crypto: true).candles, [flat(9 * day, 11)] + days)
        quote.candles = []
        XCTAssertEqual(quote.sinceNewYear(crypto: false).candles.map(\.close), [10, 13]) // the first of January
    }

    func testSkipsPricesOfZeroButNotTheSixties() throws {
        let json = #"{"chart":{"result":[{"meta":{"currency":"USD","regularMarketPrice":3},"timestamp":[-100,-50,2],"indicators":{"quote":[{"open":[0,0,2],"high":[0,2,4],"low":[0,0,1],"close":[0,2,3]}]}}]}}"#
        XCTAssertEqual(try parseChart(Data(json.utf8)).candles, [flat(-50, 2), Candle(time: 2, open: 2, high: 4, low: 1, close: 3)])
    }

    func testAxisStepsAreRound() {
        XCTAssertEqual(tickStep(46_000, 49_000), 1000, accuracy: 1e-9)
        XCTAssertEqual(tickStep(188.2, 190), 0.5, accuracy: 1e-9)
        XCTAssertEqual(tickStep(1e-6, 8e-6), 2e-6, accuracy: 1e-12)
    }

    func testParsesSearchAndDropsOtherTypes() throws {
        let hits = try parseSearch(Data(#"{"quotes":[{"symbol":"BTC-USD","quoteType":"CRYPTOCURRENCY","longname":"Bitcoin USD","exchDisp":"CCC"},{"symbol":"ES=F","quoteType":"FUTURE"},{"symbol":"X","quoteType":"EQUITY"}]}"#.utf8))
        XCTAssertEqual(hits, [Hit(symbol: "BTC-USD", name: "Bitcoin", crypto: true, exchange: "CCC"), Hit(symbol: "X", name: "X", crypto: false, exchange: "")])
    }

    func testOnlyKnownCoinsComeFromBinance() throws {
        XCTAssertEqual(Binance.pair("BTC-USD"), "BTCUSDT")
        XCTAssertEqual(Binance.pair("SUI20947-USD"), "SUIUSDT")
        for other in ["SUI-USD", "BTC-EUR", "BTC"] { XCTAssertNil(Binance.pair(other), other) } // SUI-USD is another coin with the same ticker
        let q = try parseKlines(Data(#"[[1000000,"100.0","130.0","90.0","120.0","5",1299999],[1300000,"120.0","126.0","110.0","125.0","5",1599999]]"#.utf8))
        XCTAssertEqual(q.price, 125, accuracy: 1e-9)
        XCTAssertEqual(q.changePct, 25, accuracy: 1e-9)
        XCTAssertEqual(q.candles, [Candle(time: 1000, open: 100, high: 130, low: 90, close: 120), Candle(time: 1300, open: 120, high: 126, low: 110, close: 125)])
        XCTAssertEqual(q.source, "Binance")
        XCTAssertThrowsError(try parseKlines(Data(#"{"code":-1121,"msg":"Invalid symbol."}"#.utf8)))
    }

    func testComparesVersionsAsNumbers() {
        for (tag, own) in [("v1.10", "1.9"), ("v2.0", "1.7"), ("v1.7.1", "1.7")] { XCTAssertTrue(isNewer(tag, than: own), tag) }
        for tag in ["v1.7", "v1.7.0", "v1.6", "latest", ""] { XCTAssertFalse(isNewer(tag, than: "1.7"), tag) }
    }

    func testParsesNumbersFromAnyKeyboard() {
        for (text, value) in ["0,5": 0.5, "0.5": 0.5, "1.234,56": 1234.56, "1,234.56": 1234.56, "1,234,567": 1_234_567, "1 000": 1000, "5.": 5, ",5": 0.5] {
            XCTAssertEqual(parseNumber(text) ?? .nan, value, accuracy: 1e-9, text)
        }
        for text in ["", ".", "-1", "abc", "1e5"] { XCTAssertNil(parseNumber(text), text) }
    }

    func testFormatsSmallAndNegativeAmounts() {
        XCTAssertEqual(money(1234.5, "USD", locale: us), "$1,234.50")
        XCTAssertEqual(money(0.00001234, "USD", locale: us), "$0.00001234")
        XCTAssertEqual(signedMoney(0.8914, "USD", size: 342, locale: us), "+$0.89")
        XCTAssertEqual(percent(-1.5, locale: us), "−1.50 %")
        XCTAssertTrue(money(12_345.5, "EUR", locale: Locale(identifier: "sl_SI")).hasPrefix("12.345,50")) // iOS groups Slovenian numbers from five digits on
        XCTAssertEqual(plain(1e-8), "0.00000001")
        XCTAssertEqual(plain(47_757.39 * 1.05, significant: 5), "50145")
    }

    /// The only test that uses the network. A server on GitHub can be refused, which says nothing about the app.
    func testRealSourceStillAnswersAsExpected() async throws {
        do {
            for q in [try await Yahoo.latest("BTC-USD", crypto: true), try await Binance.chart("BTCUSDT", .week)] {
                XCTAssertEqual(q.currency, "USD")
                XCTAssertGreaterThan(q.price, 0)
                XCTAssertGreaterThan(q.candles.count, 10)
            }
        } catch is URLError { throw XCTSkip("A source did not answer") }
    }

    /// Pictures of the widget to look at; every theme choice against both looks of the phone.
    @MainActor func testDrawsTheWidget() throws {
        var s = AppState(usdRates: ["USD": 1, "EUR": 1.17], display: "EUR", updatedAt: Int64(Date.now.timeIntervalSince1970 * 1000))
        for (symbol, name, crypto) in [("BTC-USD", "Bitcoin", true), ("AAPL", "Apple Inc.", false), ("SAP.DE", "SAP SE", false), ("ETH-USD", "Ethereum", true)] {
            let q = try parseChart(Sample.reply("/v8/finance/chart/\(symbol)?range=1d&interval=15m"))
            s.assets.append(Asset(symbol: symbol, name: name, crypto: crypto, currency: q.currency, price: q.price, changePct: q.changePct, spark: q.candles.map(\.close)))
        }
        let sizes: [(String, CGFloat, CGFloat, Int, Bool)] = [("small", 126, 126, 3, false), ("medium", 306, 126, 3, true), ("large", 306, 322, 8, true)]
        let page = HStack(alignment: .top, spacing: 16) {
            ForEach([ColorScheme.light, .dark], id: \.self) { scheme in
                VStack(spacing: 16) {
                    ForEach(sizes, id: \.0) { _, width, height, rows, wide in
                        PricesView(state: s, rows: rows, wide: wide).frame(width: width, height: height).padding(16).background(Look.panel, in: .rect(cornerRadius: 24))
                    }
                }
                .environment(\.colorScheme, scheme)
            }
        }
        let renderer = ImageRenderer(content: page.padding(24).background(Color.gray))
        renderer.scale = 2
        let picture = XCTAttachment(image: try XCTUnwrap(renderer.uiImage))
        picture.name = "widget"
        picture.lifetime = .keepAlways
        add(picture)
    }
}
