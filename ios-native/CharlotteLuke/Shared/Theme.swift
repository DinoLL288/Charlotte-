import SwiftUI

// Site palette, from the website (site-theme.css / mood.html / bathroom.html)
// and the Android app's Theme.kt — same numbers, so the app looks like us.
enum Site {
    static let navy = Color(red: 0x0D / 255, green: 0x2C / 255, blue: 0x44 / 255)
    static let navyHeading = Color(red: 0x12 / 255, green: 0x3A / 255, blue: 0x58 / 255)
    static let blue = Color(red: 0x2A / 255, green: 0x78 / 255, blue: 0xA8 / 255)
    static let gold = Color(red: 0xFF / 255, green: 0xC9 / 255, blue: 0x4D / 255)
    static let cream = Color(red: 0xFF / 255, green: 0xF8 / 255, blue: 0xE7 / 255)
    static let sectionGold = Color(red: 0x8A / 255, green: 0x6D / 255, blue: 0x2B / 255)
    static let muted = Color(red: 0x4A / 255, green: 0x72 / 255, blue: 0x91 / 255)
    static let cardBg = Color.white
    static let wash = Color(red: 0xEA / 255, green: 0xF4 / 255, blue: 0xFB / 255)
    static let heroTop = navy
    static let heroBottom = blue

    static let heroGradient = LinearGradient(
        colors: [heroTop, heroBottom],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )
}

extension Font {
    /// The site's display face is a serif; SwiftUI has no bundled Georgia,
    /// so the system serif is the closest match on both platforms.
    static let siteDisplay = Font.system(.largeTitle, design: .serif)
    static let siteTitle = Font.system(.title, design: .serif)
    static let siteTitle2 = Font.system(.title2, design: .serif)
    static let siteTitle3 = Font.system(.title3, design: .serif)
}
