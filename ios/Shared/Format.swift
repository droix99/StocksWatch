import Foundation

/// A translated text, with values for its places.
func t(_ key: String, _ values: CVarArg...) -> String {
    let text = NSLocalizedString(key, comment: "")
    return values.isEmpty ? text : String(format: text, locale: .current, arguments: values)
}

private func number(_ v: Double, _ low: Int, _ high: Int, _ locale: Locale, currency: String? = nil) -> String {
    let f = NumberFormatter()
    f.locale = locale
    f.numberStyle = currency == nil ? .decimal : .currency
    if let currency { f.currencyCode = currency }
    f.minimumFractionDigits = low
    f.maximumFractionDigits = high
    return f.string(from: v as NSNumber) ?? "–"
}

/// `size` decides the number of decimals, for a small change of a large price.
func money(_ amount: Double, _ currency: String, size: Double? = nil, locale: Locale = .current) -> String {
    let size = abs(size ?? amount)
    let digits = size == 0 || size >= 1 ? 2 : size >= 0.01 ? 4 : 8
    return number(amount, digits, digits, locale, currency: currency)
}

func signedMoney(_ amount: Double, _ currency: String, size: Double, locale: Locale = .current) -> String {
    (amount < 0 ? "−" : "+") + money(abs(amount), currency, size: size, locale: locale)
}

/// Always signed, so the direction never depends on color alone.
func percent(_ pct: Double, digits: Int = 2, locale: Locale = .current) -> String {
    (pct < 0 ? "−" : "+") + number(abs(pct), digits, digits, locale) + " %"
}

func quantity(_ q: Double, locale: Locale = .current) -> String { number(q, 0, 8, locale) }
func fixed(_ v: Double, _ digits: Int, locale: Locale = .current) -> String { number(v, digits, digits, locale) }

/// For text fields: no grouping, a decimal point and never an exponent.
func plain(_ v: Double, significant: Int? = nil) -> String {
    let f = NumberFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.numberStyle = .decimal
    f.usesGroupingSeparator = false
    if let significant { f.usesSignificantDigits = true; f.maximumSignificantDigits = significant } else { f.maximumFractionDigits = 12 }
    return f.string(from: v as NSNumber) ?? ""
}

/// The distance between round axis values: 1, 2 or 5 times a power of ten, giving `count` lines or fewer.
func tickStep(_ low: Double, _ high: Double, count: Int = 5) -> Double {
    let raw = (high - low) / Double(count)
    let power = pow(10, floor(log10(raw)))
    return power * ([1.0, 2, 5].first { $0 * power >= raw * 0.9999 } ?? 10)
}

/// Accepts 1234.5, 1234,5, 1,234.5 and 1.234,5. A single separator is always the decimal one; dialogs show the result.
func parseNumber(_ text: String) -> Double? {
    let s = text.filter { !$0.isWhitespace && $0 != "'" }
    guard !s.isEmpty, s.allSatisfy({ "0123456789.,".contains($0) }) else { return nil }
    let digits = { (part: Substring) in part.filter { $0.isNumber } }
    var clean = String(digits(s[...]))
    if let last = s.lastIndex(where: { $0 == "." || $0 == "," }), s.filter({ $0 == s[last] }).count == 1 {
        clean = String(digits(s[..<last])) + "." + s[s.index(after: last)...]
    }
    guard clean.contains(where: \.isNumber) else { return nil }
    return Double("0" + clean + (clean.hasSuffix(".") ? "0" : "")).flatMap { $0.isFinite ? $0 : nil }
}

let downloadURL = "https://github.com/droix99/StocksWatch/releases/latest"

/// Stands in for amounts and quantities while they are hidden.
let hiddenAmount = "•••"

/// What the wallet shares: percentages only, never an amount or a quantity.
func walletSummary(_ s: AppState, today: String, sinceBuy: String, locale: Locale = .current) -> String {
    let bought = s.holdings.filter { s.profit($0) != nil }
    var change = [percent((s.total / s.totalBefore - 1) * 100, locale: locale) + " " + today]
    if !bought.isEmpty {
        let gain = bought.reduce(0) { $0 + (s.profit($1) ?? 0) }
        let paid = bought.reduce(0) { $0 + (s.paid($1) ?? 0) }
        change.append(percent(gain / paid * 100, locale: locale) + " " + sinceBuy)
    }
    let sorted = s.holdings.filter { s.value($0) != nil }.sorted { (s.value($0) ?? 0) > (s.value($1) ?? 0) }
    var parts = sorted.prefix(5).map { a in
        a.ticker + " " + ((s.value(a) ?? 0) / s.total).formatted(.percent.precision(.fractionLength(0)).locale(locale))
    }
    if sorted.count > 5 { parts.append("+\(sorted.count - 5)") }
    return change.joined(separator: ", ") + "\n" + parts.joined(separator: ", ")
}

/// Whether the release `tag`, such as "v1.10", is later than the version `own`.
func isNewer(_ tag: String, than own: String) -> Bool {
    func parts(_ s: String) -> [Int]? {
        let all = s.drop { $0 == "v" }.split(separator: ".", omittingEmptySubsequences: false).map { Int($0) }
        return all.contains(nil) ? nil : all.compactMap { $0 }
    }
    guard var a = parts(tag), var b = parts(own) else { return false }
    while a.count < b.count { a.append(0) }
    while b.count < a.count { b.append(0) }
    return b.lexicographicallyPrecedes(a)
}
