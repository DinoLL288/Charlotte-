import Foundation

// Custom-mood validation — port of the pure helpers in
// functions/api/custom-moods.js. The server re-checks on its side;
// these keep the form honest before anything is sent.
//
// One emoji: a single pictograph, or several joined with zero-width
// joiners (so 😶‍🌫️ and ❤️ pass, but "ab", "12" and "😀😀" do not).
// Variation selectors and skin tones do not count as pictographs.

/// The 13 built-in moods from mood.html. A custom mood may not reuse
/// one of these emoji, so the grid never shows the same face twice.
let builtInEmojis: [String] = builtInMoods.map { $0.emoji }

func isValidCustomEmoji(_ value: String) -> Bool {
    let emoji = value.trimmingCharacters(in: .whitespaces)
    guard !emoji.isEmpty else { return false }
    // No whitespace anywhere in it.
    guard !emoji.unicodeScalars.contains(where: { CharacterSet.whitespacesAndNewlines.contains($0) }) else {
        return false
    }
    let points = Array(emoji.unicodeScalars)
    guard points.count <= 8 else { return false }
    // Split on the ZWJ scalar itself: a joined emoji is one Character,
    // so Character-based splitting would never see the joiner.
    var segments: [[Unicode.Scalar]] = [[]]
    for point in points {
        if point.value == 0x200D {
            segments.append([])
        } else {
            segments[segments.count - 1].append(point)
        }
    }
    guard segments.count <= 4 else { return false }
    for segment in segments {
        let base = segment.filter { scalar in
            scalar.value != 0xFE0F && !(0x1F3FB...0x1F3FF).contains(scalar.value)
        }
        guard base.count == 1 else { return false }
        let code = base.first!.value
        if (0x30...0x39).contains(code) || (0x41...0x5A).contains(code) || (0x61...0x7A).contains(code) {
            return false
        }
        if code <= 0x7F { return false }
    }
    return true
}

/// A short name for the emotion, one line, 1-30 characters.
func isValidCustomMoodName(_ value: String) -> Bool {
    let name = value.trimmingCharacters(in: .whitespaces)
    return name.count >= 1 && name.count <= 30 && !name.contains("\r") && !name.contains("\n")
}
