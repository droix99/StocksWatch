import SwiftUI
import UserNotifications

/// The dark blue panel for the main figure and chart, the same in both themes.
struct Board<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(20)
            .frame(maxWidth: .infinity, alignment: .leading)
            .foregroundStyle(Look.text)
            .background(Look.board, in: .rect(cornerRadius: 28))
            .environment(\.colorScheme, .dark)
    }
}

/// A plain section with a title and an optional action beside it.
struct Panel<Action: View, Content: View>: View {
    let title: String
    @ViewBuilder var action: Action
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(title).font(.headline).accessibilityAddTraits(.isHeader)
                Spacer()
                action.font(.subheadline.weight(.semibold)).foregroundStyle(Look.accent)
            }
            content
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .foregroundStyle(Look.text)
        .background(Look.panel, in: .rect(cornerRadius: 20))
    }
}

/// Names the source of the prices and their age.
struct Credit: View {
    let source: String
    let updatedAt: Int64

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(t("prices_from", source))
            if updatedAt > 0 { Text(t("updated", Date(timeIntervalSince1970: Double(updatedAt) / 1000).formatted(date: .abbreviated, time: .shortened))) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .note()
    }
}

extension Panel where Action == EmptyView {
    init(title: String, @ViewBuilder content: () -> Content) { self.init(title: title, action: { EmptyView() }, content: content) }
}

/// A signed change on a soft tint of its color.
struct ChangePill: View {
    let change: Double
    var font = Font.caption

    var body: some View {
        Text(percent(change, digits: change >= 1000 ? 0 : 2)).font(font.weight(.semibold).monospacedDigit()).lineLimit(1).fixedSize()
            .padding(.horizontal, 6).padding(.vertical, 2)
            .foregroundStyle(Look.trend(change))
            .background(Look.trend(change).opacity(0.13), in: .rect(cornerRadius: 6))
    }
}

/// A change in money and percent, with what it is measured from at the end.
struct Gain: View {
    let amount: Double
    let from: Double
    let currency: String
    let label: String
    var hidden = false

    var body: some View {
        HStack(spacing: 8) {
            ChangePill(change: amount / from * 100, font: .subheadline)
            if !hidden { Text(signedMoney(amount, currency, size: from)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6) }
            Spacer(minLength: 4)
            Text(label).foregroundStyle(Look.soft).lineLimit(1).minimumScaleFactor(0.6)
        }
        .font(.subheadline)
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}

/// The price flashes green or red when it moves, then fades back.
private struct Moving: ViewModifier {
    let price: Double
    @State private var flash: Color?

    func body(content: Content) -> some View {
        content.foregroundStyle(flash ?? Look.text).onChange(of: price) { old, new in
            flash = Look.trend(new > old ? 1 : -1)
            Task { withAnimation(.easeOut(duration: 1.8)) { flash = nil } }
        }
    }
}

extension View {
    func moving(_ price: Double) -> some View { modifier(Moving(price: price)) }
    func note() -> some View { font(.footnote).foregroundStyle(Look.soft) }
}

/// One choice out of a few. With a symbol the label is only read aloud.
struct Option<Value: Hashable> {
    let value: Value
    let label: String
    var symbol: String?
}

struct Segments<Value: Hashable>: View {
    let options: [Option<Value>]
    let selected: Value
    var stretch = false
    let onSelect: (Value) -> Void

    var body: some View {
        HStack(spacing: 0) {
            ForEach(options, id: \.value) { o in
                let on = o.value == selected
                Button { onSelect(o.value) } label: {
                    Group {
                        if let symbol = o.symbol { Image(systemName: symbol) } else { Text(o.label).lineLimit(1).minimumScaleFactor(0.6) }
                    }
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 8)
                    .frame(minWidth: 44, maxWidth: stretch ? .infinity : nil, minHeight: 40)
                    .foregroundStyle(on ? Look.onAccent : Look.soft)
                    .background(on ? Look.accent : .clear, in: .rect(cornerRadius: 11))
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(o.label)
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .padding(3)
        .background(Look.fill, in: .rect(cornerRadius: 14))
    }
}

struct CurrencySwitch: View {
    var body: some View {
        Segments(options: ["USD", "EUR"].map { Option(value: $0, label: $0) }, selected: Repo.shared.state.display) { code in
            Repo.shared.update { $0.display = code }
        }
        .fixedSize()
    }
}

/// Where `now` stands between the lowest and the highest price.
struct RangeMeter: View {
    let label: String
    let low: Double
    let high: Double
    let now: Double
    let show: (Double) -> String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).foregroundStyle(Look.soft)
            GeometryReader { box in
                let part = high > low ? min(max((now - low) / (high - low), 0), 1) : 0.5
                let x = (box.size.width - 12) * CGFloat(part)
                ZStack(alignment: .leading) {
                    Capsule().fill(Look.fill).frame(height: 6)
                    Capsule().fill(Look.accent.opacity(0.35)).frame(width: x + 6, height: 6)
                    Circle().fill(Look.accent).frame(width: 12, height: 12).padding(2).background(Look.panel, in: .circle).offset(x: x - 2)
                }
                .frame(maxHeight: .infinity)
            }
            .frame(height: 16)
            HStack {
                Text(show(low))
                Spacer()
                Text(show(high))
            }
            .monospacedDigit()
        }
        .font(.subheadline)
        .accessibilityElement(children: .combine)
    }
}

struct NumberField: View {
    let label: String
    let suffix: String
    @Binding var text: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.footnote).foregroundStyle(Look.soft)
            HStack {
                TextField("0", text: $text).keyboardType(.decimalPad).font(.title3).accessibilityLabel(label)
                Text(suffix).foregroundStyle(Look.soft)
            }
            .padding(12)
            .background(Look.fill, in: .rect(cornerRadius: 12))
            .overlay { if !text.isEmpty && parseNumber(text) == nil { RoundedRectangle(cornerRadius: 12).stroke(Look.loss, lineWidth: 1.5) } }
        }
    }
}

/// A sheet that asks for something and can be saved or left.
struct AskSheet<Content: View>: View {
    let title: String
    let canSave: Bool
    let onSave: () -> Void
    @ViewBuilder var content: Content
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView { VStack(alignment: .leading, spacing: 16) { content }.padding(20) }
                .foregroundStyle(Look.text)
                .background(Look.page)
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button(t("cancel")) { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) { Button(t("save"), action: onSave).disabled(!canSave) }
                }
        }
        .tint(Look.accent)
        .presentationDetents([.medium, .large])
    }
}

/// Shows a warning with a way to fix it, only while notifications are blocked.
struct NotificationsOff: View {
    @Environment(\.scenePhase) private var phase
    @State private var blocked = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if blocked {
                Text(t("notif_off"))
                Link(t("turn_on"), destination: URL(string: UIApplication.openNotificationSettingsURLString)!).fontWeight(.semibold)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(blocked ? 16 : 0)
        .background(Look.fill, in: .rect(cornerRadius: 16))
        .task(id: phase) { blocked = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus == .denied }
    }
}
