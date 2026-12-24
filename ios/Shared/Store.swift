import Foundation

/// The file with everything the app knows. The app writes it, the widget only reads it.
enum Store {
    /// Sideloading tools give the app group a new name when they sign the app, so the real one is read from the signature.
    private static let group: String = {
        if let url = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"),
           let data = try? Data(contentsOf: url),
           let start = data.range(of: Data("<?xml".utf8)), let end = data.range(of: Data("</plist>".utf8)),
           let profile = try? PropertyListSerialization.propertyList(from: data[start.lowerBound..<end.upperBound], format: nil) as? [String: Any],
           let rights = profile["Entitlements"] as? [String: Any],
           let groups = rights["com.apple.security.application-groups"] as? [String],
           let own = groups.first(where: { $0.contains("stockswatch") }) ?? groups.first { // AltStore can add a group of its own
            return own
        }
        return "group.com.stockswatch.app"
    }()

    private static let shared = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)
    /// False when the app was signed without its app group: the app still works, but the widget cannot see the list.
    static var isShared: Bool { shared != nil }
    private static let local = URL.documentsDirectory.appending(path: "state.json")
    private static let file = shared?.appending(path: "state.json") ?? local

    private static func exists(_ url: URL) -> Bool { FileManager.default.fileExists(atPath: url.path(percentEncoded: false)) }

    /// Nil when nothing was saved yet.
    static func load() -> AppState? {
        // The app can first be signed without its group and later with it: the list then moves along.
        if isShared, !exists(file), exists(local) { try? FileManager.default.copyItem(at: local, to: file) }
        guard exists(file) else { return nil }
        // Before the first unlock after a restart the file is locked. Going on with an empty list would overwrite it later.
        guard let data = try? Data(contentsOf: file) else { fatalError("The saved data is not readable yet") }
        if let state = try? JSONDecoder().decode(AppState.self, from: data) { return state }
        try? FileManager.default.moveItem(at: file, to: file.deletingLastPathComponent().appending(path: "damaged-\(Int(Date.now.timeIntervalSince1970)).json"))
        return nil
    }

    /// For the widget: never moves or creates anything.
    static func peek() -> AppState? { (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode(AppState.self, from: $0) } }

    static func save(_ state: AppState) throws { try JSONEncoder().encode(state).write(to: file, options: .atomic) }
}
