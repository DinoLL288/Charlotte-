import SwiftUI

// Games — the Play section's games list (games.html). Each row opens a
// full native screen. Our Word lives here too — the site links it from
// the hub under Us, but it is a game all the same.

/// The shared love-token balance pill (🪙 n), like the token bar on
/// games.html. Loads from /api/question-room?view=playful-state.
struct TokenPill: View {
    let user: String
    @State private var tokens: Int? = nil

    var body: some View {
        HStack(spacing: 6) {
            Text("🪙")
            Text(tokens.map(String.init) ?? "…")
                .fontWeight(.bold)
            Text("tokens")
                .foregroundColor(Site.muted)
        }
        .font(.subheadline)
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .background(Color.white.opacity(0.85))
        .cornerRadius(999)
        .task { await load() }
    }

    /// Refresh the balance from the server (call after an award).
    func refresh() async {
        await load()
    }

    private func load() async {
        do {
            tokens = try await ApiClient.shared.playfulTokens(user: user)
        } catch {
            // The balance is a nice-to-have; the games still play.
        }
    }
}

struct GamesView: View {
    let user: String

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                SiteHero(
                    eyebrow: "Play",
                    title: "Games",
                    subtitle: "Play together, on one phone — and earn a few love tokens along the way."
                )
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        TokenPill(user: user)
                        Spacer()
                    }
                    .padding(.horizontal, 4)

                    SiteSectionTitle(text: "Play")
                    NavigationLink(value: AppRoute.saveTheHeart) {
                        GameRow(emoji: "💌", title: "Save the heart",
                                detail: "Guess the love word one letter at a time — six wrong guesses and the heart breaks")
                    }
                    .buttonStyle(.plain)
                    NavigationLink(value: AppRoute.ourWord) {
                        GameRow(emoji: "💬", title: "Our Word",
                                detail: "One shared five-letter word a day — same word for both of you")
                    }
                    .buttonStyle(.plain)
                    NavigationLink(value: AppRoute.fourInARow) {
                        GameRow(emoji: "🔴", title: "Four in a Row",
                                detail: "Drop discs, first to four wins — pick your own disc colours")
                    }
                    .buttonStyle(.plain)
                    NavigationLink(value: AppRoute.bubblePop) {
                        GameRow(emoji: "🫧", title: "Bubble Pop",
                                detail: "Pop the bubbles as they rise — 60 seconds, combos pay off")
                    }
                    .buttonStyle(.plain)
                    NavigationLink(value: AppRoute.colorTap) {
                        GameRow(emoji: "🎨", title: "Color Tap",
                                detail: "Tap the button matching the WORD, not the ink — 30 seconds")
                    }
                    .buttonStyle(.plain)
                    NavigationLink(value: AppRoute.ballCourse) {
                        GameRow(emoji: "🎢", title: "Ball course",
                                detail: "Build a course from stickers, then drop balls and watch them bounce")
                    }
                    .buttonStyle(.plain)

                    SiteSectionTitle(text: "Together")
                    NavigationLink(value: AppRoute.dateSpinner) {
                        GameRow(emoji: "🎡", title: "Date Night Spinner",
                                detail: "Spin the wheel and let it pick what we do together")
                    }
                    .buttonStyle(.plain)
                    NavigationLink(value: AppRoute.wouldYouRather) {
                        GameRow(emoji: "🤔", title: "Would you rather",
                                detail: "One shared question a day — pick, then see if we matched")
                    }
                    .buttonStyle(.plain)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
    }
}

private struct GameRow: View {
    let emoji: String
    let title: String
    let detail: String

    var body: some View {
        HStack(spacing: 12) {
            Text(emoji).font(.largeTitle)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.headline).foregroundColor(Site.navyHeading)
                Text(detail).font(.subheadline).foregroundColor(Site.muted)
            }
            Spacer()
            Image(systemName: "chevron.right").foregroundColor(Site.muted)
        }
        .padding(16)
        .background(Site.cardBg)
        .cornerRadius(20)
        .shadow(color: Color(red: 0x1D / 255, green: 0x5A / 255, blue: 0x80 / 255, opacity: 0.12),
                radius: 10, x: 0, y: 4)
    }
}
