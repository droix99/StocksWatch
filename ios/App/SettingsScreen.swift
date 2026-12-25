import SwiftUI
import UniformTypeIdentifiers

struct SettingsScreen: View {
    private let repo = Repo.shared
    @State private var open = false

    var body: some View {
        VStack(spacing: 0) {
            Header(title: t("settings"))
            ScrollViewReader { page in
                ScrollView {
                    VStack(spacing: 12) {
                        NotificationsOff()
                        // iOS keeps the language of each app in its own settings.
                        Panel(title: t("language"), action: { Link(language, destination: URL(string: UIApplication.openSettingsURLString)!) }) {}
                        Panel(title: t("theme")) {
                            choice(t("theme_app"), themes, repo.state.appTheme) { v in repo.update { $0.appTheme = v } }
                            choice("Widget", themes, repo.state.widgetTheme) { v in repo.update { $0.widgetTheme = v } }
                            if !Store.isShared { Text(t("widget_no_group")).note() }
                        }
                        Panel(title: t("refresh_title")) {
                            choice(t("refresh_app"), [(60, "1 min"), (300, "5 min"), (900, "15 min")], repo.state.appSeconds) { v in repo.update { $0.appSeconds = v } }
                            Text(t("refresh_info")).note()
                        }
                        DataPanel()
                        Panel(title: t("share_app"), action: {
                            ShareLink(item: t("share_text", downloadURL)) { Image(systemName: "square.and.arrow.up").frame(width: 44, height: 44) }
                                .accessibilityLabel(t("share_app"))
                        }) {}
                        Panel(title: t("sources")) {
                            HStack(spacing: 8) {
                                source(Yahoo.name, Yahoo.home)
                                source(Binance.name, "https://www.binance.com/")
                            }
                            Text(t("sources_info")).note()
                        }
                        Link(destination: URL(string: "https://buymeacoffee.com/zgr0sf6qzi")!) {
                            HStack(spacing: 16) {
                                Image(systemName: "cup.and.saucer.fill").font(.title2)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Buy me a coffee").fontWeight(.bold)
                                    Text(t("coffee_text")).font(.subheadline).multilineTextAlignment(.leading)
                                }
                                Spacer(minLength: 0)
                            }
                            .foregroundStyle(Look.accent).padding(16).background(Look.fill, in: .rect(cornerRadius: 20))
                        }
                        DisclosureGroup(isExpanded: $open) {
                            Text(t("disclaimer")).note().frame(maxWidth: .infinity, alignment: .leading).padding(.top, 8)
                        } label: { Text(t("disclaimer_title")).font(.headline).foregroundStyle(Look.text) }
                            .padding(16).background(Look.panel, in: .rect(cornerRadius: 20))
                        HStack(spacing: 4) {
                            Text("StocksWatch " + (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""))
                            Spacer()
                            Text(t("author"))
                            Link(destination: URL(string: "https://www.linkedin.com/in/matejbudja")!) {
                                Text("M. Budja").fontWeight(.semibold).underline().foregroundStyle(Look.accent).frame(minHeight: 44)
                            }
                        }
                        .note().padding(.horizontal, 16).id("end")
                    }
                    .padding(.horizontal, 12).padding(.bottom, 16)
                }
                // The drawer opens below the edge of the screen, so the page follows it down.
                .task(id: open) {
                    if !open { return }
                    try? await Task.sleep(for: .milliseconds(350)) // until it is open, the end is still in its old place
                    withAnimation { page.scrollTo("end", anchor: .bottom) }
                }
            }
        }
        .foregroundStyle(Look.text)
        .background(Look.page)
    }

    private var themes: [(Int, String)] { [(0, t("theme_system")), (1, t("theme_light")), (2, t("theme_dark"))] }

    private var language: String {
        let code = Bundle.main.preferredLocalizations.first ?? "en"
        return Locale(identifier: code).localizedString(forLanguageCode: code)?.localizedCapitalized ?? code
    }

    private func source(_ name: String, _ address: String) -> some View {
        Link(destination: URL(string: address)!) { Text(name).fontWeight(.semibold).foregroundStyle(Look.text).frame(maxWidth: .infinity, minHeight: 44).background(Look.fill, in: .rect(cornerRadius: 12)) }
    }

    private func choice(_ title: String, _ options: [(Int, String)], _ selected: Int, _ onSelect: @escaping (Int) -> Void) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title).font(.subheadline)
            Segments(options: options.map { Option(value: $0.0, label: $0.1) }, selected: selected, stretch: true, onSelect: onSelect)
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(title)
    }
}

/// Saves everything to a file the user picks, and reads it back. The file is the same as on Android.
private struct DataPanel: View {
    @State private var exporting = false
    @State private var importing = false
    @State private var found: AppState?
    @State private var message: String?
    private let repo = Repo.shared

    var body: some View {
        Panel(title: t("data_title")) {
            HStack(spacing: 8) {
                button("export") { exporting = true }
                    .fileExporter(isPresented: $exporting, document: StateFile(state: repo.state), contentType: .json, defaultFilename: "StocksWatch-" + Date.now.formatted(.iso8601.year().month().day())) { result in
                        if case .success = result { message = t("exported") } else { message = t("data_failed") }
                    }
                button("import_file") { importing = true }
                    .fileImporter(isPresented: $importing, allowedContentTypes: [.json, .data]) { result in // any type, because a file from Android can come without one
                        do { found = try read(result.get()) } catch { message = t("data_failed") }
                    }
            }
            Text(t("data_info")).note()
        }
        .alert(message ?? "", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {}
        .alert(t("import_title"), isPresented: Binding(get: { found != nil }, set: { if !$0 { found = nil } }), presenting: found) { file in
            Button(t("import_file"), role: .destructive) { repo.restore(file) }
            Button(t("cancel"), role: .cancel) {}
        } message: { Text(t("import_text", $0.assets.count, $0.alerts.count)) }
    }

    private func button(_ key: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Text(t(key)).fontWeight(.semibold).frame(maxWidth: .infinity, minHeight: 44).background(Look.fill, in: .rect(cornerRadius: 12)) }
            .buttonStyle(.plain)
    }

    private func read(_ url: URL) throws -> AppState {
        let guarded = url.startAccessingSecurityScopedResource()
        defer { if guarded { url.stopAccessingSecurityScopedResource() } }
        // Far more than any real list, but a wrongly picked video must not fill the memory.
        guard let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize, size < 5_000_000 else { throw AppState.BadFile() }
        return try AppState.fromFile(Data(contentsOf: url))
    }
}

private struct StateFile: FileDocument {
    static let readableContentTypes = [UTType.json]
    let state: AppState

    init(state: AppState) { self.state = state }
    init(configuration: ReadConfiguration) throws { state = try AppState.fromFile(configuration.file.regularFileContents ?? Data()) }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { try FileWrapper(regularFileWithContents: JSONEncoder().encode(state)) }
}
