import SwiftUI

// Hub — "Our little universe" (index.html). This batch: the hero, the
// latest moods from /api/trackers, and the tiles for Mood, Bathroom,
// Calendar, Plant, Gallery, Whiteboard and Vault. Everything else is
// a greyed-out tile until its batch lands, so the hub already maps
// the whole site without promising what it can't do yet.
struct HubView: View {
    @EnvironmentObject private var appState: AppState

    @State private var latestMoods: [String: TrackersMood] = [:]
    @State private var loadingMoods = true
    @State private var error: String? = nil
    /// Fidget balls — off by default on phone, same as the site.
    @AppStorage("charlotte-fidget-balls-enabled") private var fidgetBallsOn = false

    private var user: String { appState.user ?? "Luke" }
    private var other: String { user == "Luke" ? "Charlotte" : "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Charlotte & Luke",
                    title: "Our little universe",
                    subtitle: "Everything ours, in one place."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteSectionTitle(text: "Latest moods")
                    SiteCard {
                        if loadingMoods {
                            ProgressView().padding(.vertical, 8)
                        } else {
                            VStack(spacing: 12) {
                                moodRow(person: user, mood: latestMoods[user] ?? nil, label: "You")
                                moodRow(person: other, mood: latestMoods[other] ?? nil, label: other)
                            }
                        }
                    }

                    SiteSectionTitle(text: "Mood & wins")
                    NavigationLink(value: AppRoute.mood) {
                        HubTile(emoji: "💛", title: "Mood tracker", detail: "How are we feeling?")
                    }
                    .buttonStyle(.plain)

                    SiteSectionTitle(text: "Care & quiet")
                    NavigationLink(value: AppRoute.bathroom) {
                        HubTile(emoji: "🚻", title: "Bathroom check-ins", detail: "Let each other know when we step away and when we're back.")
                    }
                    .buttonStyle(.plain)

                    SiteSectionTitle(text: "Plans & dates")
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        NavigationLink(value: AppRoute.calendar) {
                            HubTile(emoji: "📅", title: "Calendar", detail: "Dates, plans and countdowns")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.plant) {
                            HubTile(emoji: "🌱", title: "Our plant", detail: "Water it together and watch it grow.")
                        }
                        .buttonStyle(.plain)
                    }

                    SiteSectionTitle(text: "Memories")
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        NavigationLink(value: AppRoute.gallery) {
                            HubTile(emoji: "🖼️", title: "Gallery", detail: "Our photos, in albums.")
                        }
                        .buttonStyle(.plain)
                        ComingSoonTile(emoji: "📖", title: "Journal")
                        ComingSoonTile(emoji: "🎁", title: "Wishlist")
                        ComingSoonTile(emoji: "📸", title: "Timeline")
                    }

                    SiteSectionTitle(text: "Play")
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        NavigationLink(value: AppRoute.games) {
                            HubTile(emoji: "🎮", title: "Games", detail: "Save the heart, Our Word, Four in a Row and more — earn love tokens along the way.")
                        }
                        .buttonStyle(.plain)
                        ComingSoonTile(emoji: "🎬", title: "Watch together")
                        NavigationLink(value: AppRoute.whiteboard) {
                            HubTile(emoji: "🖊️", title: "Whiteboard", detail: "A shared board to draw on together.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.vault) {
                            HubTile(emoji: "🔒", title: "Vault", detail: "Our little safe — shared logins, locked.")
                        }
                        .buttonStyle(.plain)
                    }

                    SiteCard {
                        Toggle(isOn: $fidgetBallsOn) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Fidget balls")
                                    .font(.headline)
                                    .foregroundColor(Site.navyHeading)
                                Text("Balls fall and pile up at the bottom. Off by default on phone.")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                            }
                        }
                        .toggleStyle(.switch)
                    }

                    if let error {
                        StatusText(text: error)
                    }

                    Button("Sign out") {
                        Task { await appState.signOut() }
                    }
                    .font(.footnote)
                    .foregroundColor(Site.muted)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .overlay {
            if fidgetBallsOn {
                FidgetBallsOverlay()
            }
        }
        .task { await loadMoods() }
        .refreshable { await loadMoods() }
    }

    private func moodRow(person: String, mood: TrackersMood?, label: String) -> some View {
        HStack(spacing: 12) {
            if let mood, !mood.emoji.isEmpty {
                Text(mood.emoji).font(.largeTitle)
                VStack(alignment: .leading, spacing: 2) {
                    Text(label).font(.headline).foregroundColor(Site.navyHeading)
                    Text(moodLabel(mood.emoji).isEmpty ? "Feeling" : moodLabel(mood.emoji))
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                }
                Spacer()
                if let intensity = mood.intensity {
                    Text("Intensity \(intensity)")
                        .font(.caption)
                        .foregroundColor(Site.muted)
                }
            } else {
                Text("·").font(.largeTitle).foregroundColor(Site.muted)
                VStack(alignment: .leading, spacing: 2) {
                    Text(label).font(.headline).foregroundColor(Site.navyHeading)
                    Text("Not logged yet").font(.subheadline).foregroundColor(Site.muted)
                }
                Spacer()
            }
        }
    }

    private func loadMoods() async {
        loadingMoods = true
        defer { loadingMoods = false }
        do {
            let trackers = try await ApiClient.shared.trackers()
            latestMoods = trackers.mood.compactMapValues { $0 }
            error = nil
        } catch {
            self.error = "Could not load our latest moods."
        }
    }
}

private struct HubTile: View {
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
            Image(systemName: "chevron.right")
                .foregroundColor(Site.muted)
        }
        .padding(16)
        .background(Site.cardBg)
        .cornerRadius(20)
        .shadow(color: Color(red: 0x1D / 255, green: 0x5A / 255, blue: 0x80 / 255, opacity: 0.12),
                radius: 10, x: 0, y: 4)
    }
}
