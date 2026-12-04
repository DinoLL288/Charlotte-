import SwiftUI

// Advent calendar — advent.html: twenty-five doors, one for each day
// of December 2026. A door opens on its day and stays open after
// that. Opened doors are saved on this device only, exactly like the
// website's localStorage. Token doors award their tokens to the
// shared playful state (capped at 50 per award, like the site).

@MainActor
final class AdventViewModel: ObservableObject {
    @Published var opened: [Int] = []
    @Published var selectedDay: Int? = nil
    @Published var status: String? = nil

    private let api = ApiClient.shared
    private let user: String
    private let openedKey = "charlotte-advent-opened-2026"

    init(user: String) {
        self.user = user
        let saved = UserDefaults.standard.string(forKey: openedKey) ?? ""
        opened = normalizeAdventOpened(saved.split(separator: ",").compactMap { Int($0) })
    }

    private func saveOpened() {
        UserDefaults.standard.set(opened.map(String.init).joined(separator: ","), forKey: openedKey)
    }

    /// Open a door. Token surprises award their tokens to the shared
    /// playful state — once only; re-opening an opened door never
    /// awards twice.
    func open(day: Int) async {
        guard isAdventDoorUnlocked(day: day) else { return }
        guard let surprise = adventSurpriseForDay(day) else { return }
        let alreadyOpened = opened.contains(day)
        opened = adventOpenDoor(opened: opened, day: day)
        saveOpened()
        guard !alreadyOpened else { return }
        if surprise.kind == "tokens", surprise.tokens > 0 {
            do {
                _ = try await api.awardTokens(user: user, amount: min(surprise.tokens, adventTokenCap))
                status = "+\(surprise.tokens) tokens! 🪙"
            } catch {
                status = "Door opened — the tokens will catch up next time."
            }
        }
    }
}

@MainActor
struct AdventView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: AdventViewModel

    init(user: String) {
        _model = StateObject(wrappedValue: AdventViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    private var todayDoor: Int? {
        let parts = adventComponents(of: Date())
        guard parts.year == adventYear, parts.month == 12, let day = parts.day else { return nil }
        return isValidAdventDay(day) ? day : nil
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Counting down",
                    title: "Advent calendar",
                    subtitle: "One little surprise a day until Christmas — \(model.opened.count) of 25 doors opened."
                )

                VStack(alignment: .leading, spacing: 16) {
                    if let today = todayDoor {
                        SiteCard {
                            HStack {
                                Text("🎄")
                                    .font(.largeTitle)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Today is door \(today)")
                                        .font(.headline)
                                        .foregroundColor(Site.navyHeading)
                                    Text(adventDoorState(day: today, opened: model.opened) == .opened
                                         ? "Already opened — enjoy it!"
                                         : "Tap it to open today's surprise.")
                                        .font(.subheadline)
                                        .foregroundColor(Site.muted)
                                }
                            }
                        }
                    } else {
                        SiteCard {
                            Text("The countdown runs 1–25 December 2026. Come back then — or peek at what's behind each door once its day arrives.")
                                .foregroundColor(Site.muted)
                        }
                    }

                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 5), spacing: 10) {
                        ForEach(adventGridOrder, id: \.self) { day in
                            doorButton(day)
                        }
                    }

                    StatusText(text: model.status)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .sheet(item: Binding(
            get: { model.selectedDay.map { AdventDoorSelection(day: $0) } },
            set: { model.selectedDay = $0?.day }
        )) { selection in
            let state = adventDoorState(day: selection.day, opened: model.opened)
            if state == .locked {
                NavigationStack {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("🔒").font(.system(size: 56))
                        Text("Door \(selection.day)")
                            .font(.siteTitle2)
                            .foregroundColor(Site.navyHeading)
                        Text(adventDoorOpensLabel(day: selection.day))
                            .foregroundColor(Site.navyHeading)
                        Text("Doors open on their day in December — no peeking early.")
                            .font(.subheadline)
                            .foregroundColor(Site.muted)
                        Spacer()
                    }
                    .padding(20)
                    .background(Site.cream.ignoresSafeArea())
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Close") { model.selectedDay = nil }
                        }
                    }
                }
            } else if let surprise = adventSurpriseForDay(selection.day) {
                AdventDoorSheet(
                    surprise: surprise,
                    isToday: isAdventToday(day: selection.day),
                    alreadyOpened: state == .opened
                ) {
                    Task {
                        await model.open(day: selection.day)
                        model.selectedDay = nil
                    }
                }
            }
        }
    }

    private func doorButton(_ day: Int) -> some View {
        let state = adventDoorState(day: day, opened: model.opened)
        return Button {
            model.selectedDay = day
        } label: {
            VStack(spacing: 2) {
                Text(state == .locked ? "🔒" : (state == .opened ? (adventSurpriseForDay(day)?.kind == "tokens" ? "🪙" : "🎁") : "🎁"))
                    .font(.title2)
                Text("\(day)")
                    .font(.headline)
                    .foregroundColor(Site.navyHeading)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 12)
            .background(state == .locked ? Color.white.opacity(0.55) : Site.cardBg)
            .cornerRadius(14)
            .overlay(
                RoundedRectangle(cornerRadius: 14)
                    .stroke(isAdventToday(day: day) ? Site.gold : Color.black.opacity(0.06), lineWidth: isAdventToday(day: day) ? 2 : 1)
            )
        }
        .buttonStyle(.plain)
    }
}

private struct AdventDoorSelection: Identifiable {
    let day: Int
    var id: Int { day }
}

private struct AdventDoorSheet: View {
    let surprise: AdventSurprise
    let isToday: Bool
    let alreadyOpened: Bool
    let onOpen: () -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 12) {
                Text(adventKindEmoji(surprise.kind))
                    .font(.system(size: 56))
                Text(surprise.title)
                    .font(.siteTitle2)
                    .foregroundColor(Site.navyHeading)
                Text(surprise.text)
                    .foregroundColor(Site.navyHeading)
                if surprise.kind == "tokens" && !alreadyOpened {
                    Text("+\(surprise.tokens) tokens go to your Love store stash when you open this door.")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                }
                Spacer()
                if alreadyOpened {
                    SiteButton(title: "Already opened ✓") { dismiss() }
                } else {
                    SiteButton(title: "Open door \(surprise.day) 🎄") {
                        onOpen()
                    }
                    Button("Not yet") { dismiss() }
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                        .frame(maxWidth: .infinity)
                }
            }
            .padding(20)
            .background(Site.cream.ignoresSafeArea())
            .navigationTitle("Door \(surprise.day)")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }
}
