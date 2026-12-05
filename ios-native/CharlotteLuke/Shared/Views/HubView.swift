import SwiftUI

// Hub — "Our little universe" (index.html). The hero, the latest
// moods from /api/trackers, and tiles for every site area. Nothing is
// left greyed out: native video upload, the in-app update check and
// the offline queue are all in now too.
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
                    // A newer build is ready (silent launch check):
                    // the app is sideloaded, so it can only prompt —
                    // download the new build from GitHub Releases.
                    if let outcome = appState.updateOutcome, case .available = outcome {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 6) {
                                Text("A newer version of the app is ready")
                                    .font(.headline)
                                    .foregroundColor(Site.navyHeading)
                                Text(appState.updateStatus ?? "")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                            }
                        }
                    }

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
                        NavigationLink(value: AppRoute.journal) {
                            HubTile(emoji: "📖", title: "Journal", detail: "Little entries, for future-us.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.wishlist) {
                            HubTile(emoji: "🎁", title: "Wishlist", detail: "Things we’d love.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.timeline) {
                            HubTile(emoji: "📸", title: "Timeline", detail: "Our moments, newest first.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.photoOfTheDay) {
                            HubTile(emoji: "📷", title: "Photo of the day", detail: "One photo, picked by the date.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.milestones) {
                            HubTile(emoji: "🌟", title: "Milestones", detail: "Our big numbers.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.story) {
                            HubTile(emoji: "📚", title: "Our Story", detail: "Every chapter, built from our real moments.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.bucketList) {
                            HubTile(emoji: "🪣", title: "Bucket list", detail: "Someday, together.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.onThisDay) {
                            HubTile(emoji: "🕰️", title: "On this day", detail: "What we felt on this day, past years.")
                        }
                        .buttonStyle(.plain)
                    }

                    SiteSectionTitle(text: "Words & letters")
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        NavigationLink(value: AppRoute.messages) {
                            HubTile(emoji: "✉️", title: "Messages", detail: "Tiny notes — and the eight Open-when letters.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.secrets) {
                            HubTile(emoji: "🔑", title: "Secrets journey", detail: "Whispers, a riddle, starlight — and the Grand Journey.")
                        }
                        .buttonStyle(.plain)
                    }

                    SiteSectionTitle(text: "Play")
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        NavigationLink(value: AppRoute.games) {
                            HubTile(emoji: "🎮", title: "Games", detail: "Save the heart, Our Word, Four in a Row and more — earn love tokens along the way.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.watch) {
                            HubTile(emoji: "🎬", title: "Watch together", detail: "A shared queue — press play in the YouTube app.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.loveStore) {
                            HubTile(emoji: "💛", title: "Love store", detail: "Spend love tokens on little promises.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.achievements) {
                            HubTile(emoji: "🏆", title: "Achievements", detail: "Every milestone we reach together.")
                        }
                        .buttonStyle(.plain)
                        NavigationLink(value: AppRoute.advent) {
                            HubTile(emoji: "🎄", title: "Advent calendar", detail: "One little surprise a day until Christmas.")
                        }
                        .buttonStyle(.plain)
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

                    // App updates: the app is sideloaded, so the
                    // check only detects a newer build and prompts —
                    // it can never install one itself.
                    SiteCard {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("App updates")
                                .font(.headline)
                                .foregroundColor(Site.navyHeading)
                            Text("This build: \(appState.buildShortSha). The app checks GitHub for a newer build of feature/ios-native; when one is ready, download it from GitHub Releases — CharlotteLuke.ipa for iPhone, CharlotteLukeMac.zip for Mac.")
                                .font(.subheadline)
                                .foregroundColor(Site.muted)
                            SiteButton(title: appState.updateChecking ? "Checking…" : "Check for updates", isEnabled: !appState.updateChecking) {
                                Task { await appState.checkForUpdates(manual: true) }
                            }
                            StatusText(text: appState.updateStatus)
                        }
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
        .task {
            await loadMoods()
            // Silent launch check: only an available update surfaces.
            await appState.checkForUpdates()
        }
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
