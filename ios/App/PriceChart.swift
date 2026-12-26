import SwiftUI

/// The price chart with round axis values, the starting price, alert targets and a crosshair for the selected point.
struct PriceChart: View {
    let data: [Candle]
    let asCandles: Bool
    let base: Double
    let targets: [Double]
    let time: (Int) -> String
    @Binding var selected: Int?

    private var font: UIFont { .monospacedDigitSystemFont(ofSize: min(UIFontMetrics.default.scaledValue(for: 11), 15), weight: .regular) }
    private func width(_ text: String) -> CGFloat { (text as NSString).size(withAttributes: [.font: font]).width }

    var body: some View {
        let price = data.last!.close
        let low = min((asCandles ? data.map(\.low) : data.map(\.close)).min()!, base)
        let top = max((asCandles ? data.map(\.high) : data.map(\.close)).max()!, base)
        let high = top > low ? top : low + abs(low) * 0.01 + 1e-9
        let step = tickStep(low, high)
        let digits = max(0, -Int(floor(log10(step) + 1e-9)))
        let ticks = Array(stride(from: ceil(low / step), through: floor(high / step), by: 1)).map { $0 * step }
        let tag = fixed(price, max(digits, price >= 1000 ? 0 : max(2, 2 - Int(floor(log10(price))))))
        let gap: CGFloat = 6
        let widths: [CGFloat] = ticks.map { width(fixed($0, digits)) }
        let axis: CGFloat = max(widths.max() ?? 0, width(tag) + 4) + 2 * gap
        let line = font.lineHeight

        Canvas { context, size in
            let pad: CGFloat = 8
            let bottom = size.height - line - pad
            let plot = size.width - axis
            let pitch = plot / CGFloat(data.count)
            func x(_ i: Int) -> CGFloat { asCandles ? (CGFloat(i) + 0.5) * pitch : CGFloat(i) * plot / CGFloat(data.count - 1) }
            func y(_ v: Double) -> CGFloat {
                let part = CGFloat((v - low) / (high - low))
                return pad + (bottom - 2 * pad) * (1 - part)
            }
            func rule(_ from: CGPoint, _ to: CGPoint, _ color: Color, _ width: CGFloat) {
                context.stroke(Path { $0.move(to: from); $0.addLine(to: to) }, with: .color(color), lineWidth: width)
            }
            func write(_ text: String, _ at: CGPoint, _ anchor: UnitPoint, _ color: Color, bold: Bool = false) {
                context.draw(Text(text).font(Font(font)).fontWeight(bold ? .bold : .regular).foregroundColor(color), at: at, anchor: anchor)
            }
            func dot(_ at: CGPoint, _ color: Color) {
                for (r, c) in [(CGFloat(6), Look.board), (CGFloat(4), color)] { context.fill(Path(ellipseIn: CGRect(x: at.x - r, y: at.y - r, width: 2 * r, height: 2 * r)), with: .color(c)) }
            }
            let priceY = y(price)
            let trend = price < base ? Look.loss : Look.gain

            for v in ticks {
                rule(CGPoint(x: 0, y: y(v)), CGPoint(x: plot, y: y(v)), Look.line, 1)
                if abs(y(v) - priceY) > line * 1.2 { write(fixed(v, digits), CGPoint(x: plot + gap, y: y(v)), .leading, Look.soft) }
            }
            let shown = min(4, data.count)
            let hours = data.indices.filter { data[$0].time % 3600 == 0 }
            for n in 0..<shown {
                let near = Int((Double(n) + 0.5) * Double(data.count) / Double(shown))
                let i = hours.min { abs($0 - near) < abs($1 - near) } ?? near
                let text = time(data[i].time)
                let half = width(text) / 2
                write(text, CGPoint(x: min(max(x(i), half), plot - half), y: size.height), .bottom, Look.soft)
            }

            dashes(context, y: y(base), width: plot, color: Look.soft)
            for v in targets where v >= low && v <= high { rule(CGPoint(x: 0, y: y(v)), CGPoint(x: plot, y: y(v)), Look.target, 1.5) }
            if let selected { rule(CGPoint(x: x(selected), y: 0), CGPoint(x: x(selected), y: bottom), Look.soft, 1) }
            if asCandles {
                let body = min(pitch * 0.68, 12)
                for (i, c) in data.enumerated() {
                    let color = (c.close >= c.open ? Look.gain : Look.loss).opacity(selected == nil || selected == i ? 1 : 0.45)
                    rule(CGPoint(x: x(i), y: y(c.high)), CGPoint(x: x(i), y: y(c.low)), color, 1.25)
                    let top = y(max(c.open, c.close))
                    let box = CGRect(x: x(i) - body / 2, y: top, width: body, height: max(y(min(c.open, c.close)) - top, 1.5))
                    context.fill(Path(roundedRect: box, cornerRadius: 1), with: .color(color))
                }
            } else {
                splitLine(context, data.enumerated().map { CGPoint(x: x($0.offset), y: y($0.element.close)) }, base: y(base), size: CGSize(width: plot, height: bottom), width: 2)
                if let selected { dot(CGPoint(x: x(selected), y: y(data[selected].close)), Look.text) } else { dot(CGPoint(x: plot, y: priceY), trend) }
            }
            context.fill(Path(roundedRect: CGRect(x: plot + gap / 2, y: priceY - line / 2 - 2, width: axis - gap / 2, height: line + 4), cornerRadius: 4), with: .color(trend))
            write(tag, CGPoint(x: plot + gap, y: priceY), .leading, Look.board, bold: true)
        }
        .overlay {
            ChartTouch { x, width, tap in
                guard let x, !(tap && selected != nil) else { return selected = nil }
                let part = x / (width - axis)
                let i = asCandles ? floor(part * CGFloat(data.count)) : (part * CGFloat(data.count - 1)).rounded()
                selected = Int(min(max(i, 0), CGFloat(data.count - 1)))
            }
        }
    }
}

/// Follows a finger that moves sideways and leaves the vertical movement to the page, which SwiftUI's own drag gesture does not.
private struct ChartTouch: UIViewRepresentable {
    /// The place of the finger or nil when it is lifted, the width of the chart, and whether it was only a tap.
    let at: (CGFloat?, CGFloat, Bool) -> Void

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        let pan = UIPanGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.pan))
        pan.delegate = context.coordinator
        view.addGestureRecognizer(pan)
        view.addGestureRecognizer(UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.tap)))
        return view
    }

    func updateUIView(_ view: UIView, context: Context) { context.coordinator.at = at }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var at: (CGFloat?, CGFloat, Bool) -> Void = { _, _, _ in }

        @objc func pan(_ g: UIPanGestureRecognizer) {
            let moving = g.state == .began || g.state == .changed
            at(moving ? g.location(in: g.view).x : nil, g.view!.bounds.width, false)
        }

        @objc func tap(_ g: UITapGestureRecognizer) { at(g.location(in: g.view).x, g.view!.bounds.width, true) }

        func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
            guard let v = (g as? UIPanGestureRecognizer)?.velocity(in: g.view) else { return true }
            return abs(v.x) > abs(v.y)
        }
    }
}
