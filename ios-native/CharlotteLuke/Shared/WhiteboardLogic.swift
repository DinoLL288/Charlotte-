import Foundation

// Whiteboard logic — port of functions/api/whiteboard.js (the pure
// normalisers) and logic/WhiteboardColor.kt in the Android app.
// Points are normalised 0–1, size is a fraction of the board width,
// colours are "#rrggbb" hex. The server re-normalises on its side too,
// so a slightly-off value never breaks the board.

let whiteboardMaxStrokes = 500
let whiteboardMaxPointsPerStroke = 2000
let whiteboardDefaultColor = "#143f5f"
let whiteboardDefaultSize = 0.009
let whiteboardMinSize = 0.002
let whiteboardMaxSize = 0.03

/// The site's brush sizes (whiteboard.js SIZES): small / medium / large.
let whiteboardBrushSizes: [(label: String, size: Double)] = [
    ("Fine", 0.004),
    ("Medium", 0.009),
    ("Thick", 0.016),
]

/// Clamp one normalised coordinate into 0–1, rounded so the stored
/// data stays short. Non-numbers become 0.
func normalizeWhiteboardCoordinate(_ value: Double) -> Double {
    guard value.isFinite else { return 0 }
    let clamped = min(1, max(0, value))
    return (clamped * 10000).rounded() / 10000
}

/// Normalise a list of points to [[x, y], ...] with both coordinates
/// in 0–1, capped so one wild stroke cannot blow up the store.
func normalizeWhiteboardPoints(_ points: [[Double]]) -> [[Double]] {
    var out: [[Double]] = []
    for point in points {
        guard out.count < whiteboardMaxPointsPerStroke, point.count >= 2 else { continue }
        out.append([normalizeWhiteboardCoordinate(point[0]), normalizeWhiteboardCoordinate(point[1])])
    }
    return out
}

/// Only a #rrggbb colour is stored; anything else falls back to the
/// default navy so a bad value never breaks rendering.
func normalizeWhiteboardColor(_ value: String) -> String {
    let raw = value.trimmingCharacters(in: .whitespaces)
    let pattern = "^#[0-9a-fA-F]{6}$"
    guard raw.range(of: pattern, options: .regularExpression) != nil else {
        return whiteboardDefaultColor
    }
    return raw.lowercased()
}

/// Size is a fraction of the board width, clamped to a sane range.
func normalizeWhiteboardSize(_ value: Double) -> Double {
    guard value.isFinite else { return whiteboardDefaultSize }
    return min(whiteboardMaxSize, max(whiteboardMinSize, value))
}

/// Keep only the newest strokes, oldest dropped first.
func capWhiteboardStrokes(_ strokes: [WhiteboardStroke], max: Int = whiteboardMaxStrokes) -> [WhiteboardStroke] {
    strokes.count > max ? Array(strokes.suffix(max)) : strokes
}

// MARK: - Free colour picker (logic/WhiteboardColor.kt)

// Free-form HSV <-> hex, ported from the site's <input type="color">
// (whiteboard.html). Hue is 0–360, saturation and value are 0–1;
// hex is always lowercase "#rrggbb".

/// "#rrggbb" for a hue/saturation/value colour.
func whiteboardHsvToHex(hue: Double, saturation: Double, value: Double) -> String {
    let h = ((hue.truncatingRemainder(dividingBy: 360)) + 360).truncatingRemainder(dividingBy: 360)
    let s = min(1, max(0, saturation))
    let v = min(1, max(0, value))
    let c = v * s
    let x = c * (1 - abs((h / 60).truncatingRemainder(dividingBy: 2) - 1))
    let m = v - c
    let (r, g, b): (Double, Double, Double)
    switch h {
    case ..<60: (r, g, b) = (c, x, 0)
    case ..<120: (r, g, b) = (x, c, 0)
    case ..<180: (r, g, b) = (0, c, x)
    case ..<240: (r, g, b) = (0, x, c)
    case ..<300: (r, g, b) = (x, 0, c)
    default: (r, g, b) = (c, 0, x)
    }
    func byte(_ f: Double) -> Int { min(255, max(0, Int(((f + m) * 255).rounded()))) }
    return String(format: "#%02x%02x%02x", byte(r), byte(g), byte(b))
}

/// Hue (0–360), saturation (0–1) and value (0–1) for a "#rrggbb" colour.
func whiteboardHexToHsv(_ hex: String) -> (hue: Double, saturation: Double, value: Double) {
    let clean = hex.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "#", with: "")
    guard clean.count == 6,
          let r = Int(clean.prefix(2), radix: 16),
          let g = Int(clean.dropFirst(2).prefix(2), radix: 16),
          let b = Int(clean.dropFirst(4).prefix(2), radix: 16) else {
        return (0, 0, 0)
    }
    let rf = Double(r) / 255, gf = Double(g) / 255, bf = Double(b) / 255
    let maxC = max(rf, gf, bf)
    let minC = min(rf, gf, bf)
    let delta = maxC - minC
    let hue: Double
    if delta == 0 {
        hue = 0
    } else if maxC == rf {
        hue = (60 * ((gf - bf) / delta) + 360).truncatingRemainder(dividingBy: 360)
    } else if maxC == gf {
        hue = 60 * ((bf - rf) / delta) + 120
    } else {
        hue = 60 * ((rf - gf) / delta) + 240
    }
    let saturation = maxC == 0 ? 0 : delta / maxC
    return (hue, saturation, maxC)
}
