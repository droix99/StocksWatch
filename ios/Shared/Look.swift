import SwiftUI

/// Green and red are kept for price movement; everything else in the interface is blue.
enum Look {
    static let page = pair(0xF2F4F9, 0x0A0E1C)
    static let panel = pair(0xFFFFFF, 0x131933)
    static let fill = pair(0xE6E9F3, 0x232B52)
    static let line = pair(0xE3E6F0, 0x29325F)
    static let text = pair(0x121833, 0xECEFFA)
    static let soft = pair(0x59617F, 0xAEB7DC)
    static let accent = pair(0x3346C8, 0xB3BEFF)
    static let onAccent = pair(0xFFFFFF, 0x17246F)
    static let gain = pair(0x0A7548, 0x4ADE9C)
    static let loss = pair(0xC22B3C, 0xFF8088)
    /// The dark blue panel for the main figure and chart, the same in both themes.
    static let board = Color(hex: 0x151C42)
    /// Marks alert targets on the chart.
    static let target = Color(hex: 0xFFC857)

    static func trend(_ change: Double) -> Color { abs(change) < 0.005 ? soft : change < 0 ? loss : gain }

    private static func pair(_ light: UInt32, _ dark: UInt32) -> Color {
        Color(uiColor: UIColor { UIColor(Color(hex: $0.userInterfaceStyle == .dark ? dark : light)) })
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(red: Double(hex >> 16 & 255) / 255, green: Double(hex >> 8 & 255) / 255, blue: Double(hex & 255) / 255)
    }
}

/// A line that is green above the starting price and red below it, with a soft area in between.
func splitLine(_ context: GraphicsContext, _ points: [CGPoint], base: CGFloat, size: CGSize, width: CGFloat) {
    guard let first = points.first, let last = points.last else { return }
    var line = Path()
    line.addLines(points)
    var area = line
    area.addLine(to: CGPoint(x: last.x, y: base))
    area.addLine(to: CGPoint(x: first.x, y: base))
    area.closeSubpath()
    let above = CGRect(x: -width, y: -width, width: size.width + 2 * width, height: base + width)
    let below = CGRect(x: -width, y: base, width: size.width + 2 * width, height: max(0, size.height + width - base))
    for (part, color) in [(above, Look.gain), (below, Look.loss)] {
        var c = context
        c.clip(to: Path(part))
        c.fill(area, with: .color(color.opacity(0.18)))
        c.stroke(line, with: .color(color), style: StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round))
    }
}

func dashes(_ context: GraphicsContext, y: CGFloat, width: CGFloat, color: Color) {
    context.stroke(Path { $0.move(to: CGPoint(x: 0, y: y)); $0.addLine(to: CGPoint(x: width, y: y)) }, with: .color(color), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
}

/// The day's line of an asset around the price it started from.
struct Spark: View {
    let asset: Asset

    var body: some View {
        Canvas { context, size in
            guard asset.spark.count > 1 else { return }
            let low = min(asset.spark.min()!, asset.before)
            let span = max(asset.spark.max()!, asset.before) - low
            func y(_ v: Double) -> CGFloat { size.height * (1 - (span > 0 ? (v - low) / span : 0)) }
            let step = size.width / CGFloat(asset.spark.count - 1)
            dashes(context, y: y(asset.before), width: size.width, color: Look.soft.opacity(0.6))
            splitLine(context, asset.spark.enumerated().map { CGPoint(x: CGFloat($0.offset) * step, y: y($0.element)) }, base: y(asset.before), size: size, width: 1.75)
        }
        .accessibilityHidden(true)
    }
}
