import SwiftUI

// Shared site-styled pieces, mirroring the website's panels and the
// Android app's SiteComponents.kt.

extension View {
    /// iOS keyboard hints that do not exist on macOS.
    @ViewBuilder func noAutocapitalization() -> some View {
        #if os(iOS)
        textInputAutocapitalization(.never)
        #else
        self
        #endif
    }

    @ViewBuilder func urlKeyboard() -> some View {
        #if os(iOS)
        keyboardType(.URL).textInputAutocapitalization(.never)
        #else
        self
        #endif
    }

    @ViewBuilder func decimalKeyboard() -> some View {
        #if os(iOS)
        keyboardType(.decimalPad)
        #else
        self
        #endif
    }
}

/// The navy → blue hero band every page opens with, like the site.
struct SiteHero: View {
    let eyebrow: String
    let title: String
    let subtitle: String

    var body: some View {
        VStack(spacing: 6) {
            Text(eyebrow.uppercased())
                .font(.caption)
                .fontWeight(.bold)
                .tracking(1.5)
                .foregroundColor(.white.opacity(0.85))
            Text(title)
                .font(.siteDisplay)
                .foregroundColor(.white)
                .multilineTextAlignment(.center)
            Text(subtitle)
                .font(.subheadline)
                .foregroundColor(.white.opacity(0.9))
                .multilineTextAlignment(.center)
                .frame(maxWidth: 480)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 36)
        .frame(maxWidth: .infinity)
        .background(Site.heroGradient)
    }
}

/// A white rounded panel, like the site's .panel.
struct SiteCard<Content: View>: View {
    let content: Content

    init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    var body: some View {
        content
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Site.cardBg)
            .cornerRadius(20)
            .shadow(color: Color(red: 0x1D / 255, green: 0x5A / 255, blue: 0x80 / 255, opacity: 0.12),
                    radius: 10, x: 0, y: 4)
    }
}

/// A gold small-caps section heading, like the site's section titles.
struct SiteSectionTitle: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.headline)
            .foregroundColor(Site.sectionGold)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 4)
    }
}

/// The navy pill button the site uses everywhere.
struct SiteButton: View {
    let title: String
    var isSecondary: Bool = false
    var isEnabled: Bool = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .fontWeight(.bold)
                .padding(.horizontal, 18)
                .padding(.vertical, 10)
                .background(isSecondary ? Site.wash : Site.navyHeading)
                .foregroundColor(isSecondary ? Site.navyHeading : .white)
                .cornerRadius(999)
        }
        .disabled(!isEnabled)
        .opacity(isEnabled ? 1 : 0.5)
    }
}

/// A small status line under a form, like the site's .status.
struct StatusText: View {
    let text: String?

    var body: some View {
        if let text, !text.isEmpty {
            Text(text)
                .font(.footnote)
                .fontWeight(.semibold)
                .foregroundColor(Site.sectionGold)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

/// The "N changes waiting to sync" chip for the offline outbox
/// (Mood + Bathroom). Shown only while the queue is non-empty.
struct PendingSyncChip: View {
    let count: Int

    var body: some View {
        if count > 0 {
            Text("\(count) change\(count == 1 ? "" : "s") waiting to sync")
                .font(.caption)
                .fontWeight(.semibold)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(Color(red: 0xFD / 255, green: 0xF0 / 255, blue: 0xD5 / 255))
                .foregroundColor(Site.navyHeading)
                .cornerRadius(999)
        }
    }
}

/// A hub tile for a section that is not built yet. Shown greyed out so
/// the hub already maps the whole site, without promising what it can't do.
struct ComingSoonTile: View {
    let emoji: String
    let title: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(emoji).font(.title2)
            Text(title).font(.headline).foregroundColor(Site.navyHeading)
            Text("Coming in a later update")
                .font(.caption)
                .foregroundColor(Site.muted)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.white.opacity(0.55))
        .cornerRadius(16)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.black.opacity(0.06)))
    }
}

/// Copy text to the clipboard on either platform.
func copyToClipboard(_ text: String) {
#if os(iOS)
    UIPasteboard.general.string = text
#elseif os(macOS)
    NSPasteboard.general.clearContents()
    NSPasteboard.general.setString(text, forType: .string)
#endif
}
