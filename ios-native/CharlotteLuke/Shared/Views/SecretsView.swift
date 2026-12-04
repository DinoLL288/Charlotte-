import SwiftUI

// Secrets journey — secrets.html: three stages, same as the site.
// Stage 1: find the three hidden whispers. Stage 2: solve the riddle
// (the whispers are its lines). Stage 3: catch the five glimmers of
// starlight. Complete: every whisper + every star.
//
// On the website the whispers and glimmers are faint shimmering spots
// placed over a picture; here they are tiles in a grid instead — same
// three whispers, same riddle lines, same five glimmers, same stages.
// Progress is saved on this device and mirrored to the server
// best-effort via the question-room 'discover' action, so it stays
// shared between both phones when online.
//
// The Grand Journey lives here too (journey.js): five key words hide
// on five pages; solve each riddle, collect the word, and the five
// words spell the final message. The website shows one clue at a time
// as a little gold key on each of those pages; the app has no floating
// key on other screens, so all five clues sit here in one place —
// same riddles, same answers, same words, same final message.

@MainActor
final class SecretsViewModel: ObservableObject {
    @Published var found: Set<String> = []
    @Published var journeySolved: Set<String> = []
    @Published var status: String? = nil

    private let api = ApiClient.shared
    private let user: String
    private let foundKey = "charlotte-secrets-found"
    private let journeyKey = "charlotte-journey-solved"

    init(user: String) {
        self.user = user
        found = Set((UserDefaults.standard.string(forKey: foundKey) ?? "").split(separator: ",").map(String.init))
        journeySolved = Set((UserDefaults.standard.string(forKey: journeyKey) ?? "").split(separator: ",").map(String.init))
    }

    var progress: SecretsProgress { secretsProgress(found: found) }

    func load() async {
        // Merge the server's record in — finds from the other phone.
        if let serverFound = try? await api.discoveries(user: user) {
            let merged = secretsMergeFound(found, ids: serverFound)
            if merged != found {
                found = merged
                saveFound()
            }
        }
    }

    private func saveFound() {
        UserDefaults.standard.set(found.sorted().joined(separator: ","), forKey: foundKey)
    }

    private func saveJourney() {
        UserDefaults.standard.set(journeySolved.sorted().joined(separator: ","), forKey: journeyKey)
    }

    func find(_ id: String) {
        guard !found.contains(id) else { return }
        found.insert(id)
        saveFound()
        Task { await api.reportDiscovery(user: user, id: id) }
        if progress.complete {
            status = "All secrets found! 🎉"
        }
    }

    func solveRiddle(_ guess: String) -> Bool {
        guard isSecretsRiddleAnswer(guess) else { return false }
        find("riddle")
        status = "The riddle is solved — the starlight is out now. ✨"
        return true
    }

    func solveJourney(_ stop: JourneyStop, guess: String) -> Bool {
        guard isJourneyCorrectAnswer(stop, guess: guess) else { return false }
        journeySolved.insert(stop.id)
        saveJourney()
        Task { await api.reportDiscovery(user: user, id: stop.id) }
        if isJourneyComplete(journeySolved) {
            Task { await api.reportDiscovery(user: user, id: journeyRewardId) }
            status = "The journey is complete — \(journeyFinalMessage)"
        } else {
            status = "“\(stop.word)” — one more word for the sentence."
        }
        return true
    }
}

@MainActor
struct SecretsView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: SecretsViewModel

    @State private var riddleGuess = ""
    @State private var riddleWrong = false
    @State private var journeyGuesses: [String: String] = [:]
    @State private var journeyHintsShown: Set<String> = []
    @State private var journeyWrong: Set<String> = []

    init(user: String) {
        _model = StateObject(wrappedValue: SecretsViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }
    private var progress: SecretsProgress { model.progress }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Hidden things",
                    title: "Secrets journey",
                    subtitle: secretsStageLabel(progress)
                )

                VStack(alignment: .leading, spacing: 16) {
                    if progress.complete {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 6) {
                                Text("All secrets found! 🎉")
                                    .font(.siteTitle2)
                                    .foregroundColor(Site.navyHeading)
                                Text("Every whisper, every glimmer — you found them all.")
                                    .foregroundColor(Site.muted)
                            }
                        }
                    }

                    SiteSectionTitle(text: "Stage 1 · The three whispers (\(progress.whispers)/3)")
                    Text("Three little whispers are hiding here. Tap each one you spot.")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        ForEach(secretsWhispers, id: \.self) { id in
                            whisperTile(id: id)
                        }
                    }

                    if progress.whispers >= 3 {
                        SiteSectionTitle(text: "Stage 2 · The riddle")
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                ForEach(secretsWhispers, id: \.self) { id in
                                    Text("“\(secretsRiddleLines[id] ?? "")”")
                                        .foregroundColor(Site.navyHeading)
                                }
                                if progress.riddleSolved {
                                    Text("Solved ✓ — the answer was “memory”.")
                                        .fontWeight(.bold)
                                        .foregroundColor(Site.blue)
                                } else {
                                    HStack(spacing: 8) {
                                        TextField("One word…", text: $riddleGuess)
                                            .textFieldStyle(.roundedBorder)
                                        SiteButton(title: "Solve") {
                                            if model.solveRiddle(riddleGuess) {
                                                riddleGuess = ""
                                                riddleWrong = false
                                            } else {
                                                riddleWrong = true
                                            }
                                        }
                                    }
                                    if riddleWrong {
                                        Text("Not quite — read the three lines again.")
                                            .font(.caption)
                                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                    }
                                }
                            }
                        }
                    }

                    if progress.riddleSolved {
                        SiteSectionTitle(text: "Stage 3 · Starlight (\(progress.stars)/5)")
                        Text("Five glimmers of starlight are hiding here. Catch them all.")
                            .font(.subheadline)
                            .foregroundColor(Site.muted)
                        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 5), spacing: 10) {
                            ForEach(secretsStars, id: \.self) { id in
                                Button {
                                    model.find(id)
                                } label: {
                                    Text(model.found.contains(id) ? "⭐" : "✨")
                                        .font(.title)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 10)
                                        .background(model.found.contains(id) ? Site.gold.opacity(0.35) : Site.cardBg)
                                        .cornerRadius(14)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }

                    SiteSectionTitle(text: "The Grand Journey (\(journeySolvedCount(model.journeySolved))/5 words)")
                    Text("Five key words hide across our little universe. Solve each riddle, collect the word, and the five words spell a message.")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                    if isJourneyComplete(model.journeySolved) {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 6) {
                                Text(journeyFinalMessage)
                                    .font(.siteTitle2)
                                    .foregroundColor(Site.navyHeading)
                                Text("You are my favourite adventure. 💛")
                                    .foregroundColor(Site.muted)
                            }
                        }
                    }
                    ForEach(journeyStops, id: \.id) { stop in
                        journeyCard(stop)
                    }

                    StatusText(text: model.status)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.load() }
    }

    private func whisperTile(id: String) -> some View {
        let found = model.found.contains(id)
        return Button {
            model.find(id)
        } label: {
            VStack(spacing: 4) {
                Text(found ? "💬" : "·")
                    .font(.title)
                Text(found ? "Whisper found" : "A whisper…")
                    .font(.caption)
                    .foregroundColor(Site.muted)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 14)
            .background(found ? Site.gold.opacity(0.35) : Site.cardBg)
            .cornerRadius(14)
        }
        .buttonStyle(.plain)
    }

    private func journeyCard(_ stop: JourneyStop) -> some View {
        let solved = model.journeySolved.contains(stop.id)
        let guess = Binding(
            get: { journeyGuesses[stop.id] ?? "" },
            set: { journeyGuesses[stop.id] = $0 }
        )
        return SiteCard {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text(stop.title)
                        .font(.headline)
                        .foregroundColor(Site.navyHeading)
                    Spacer()
                    if solved {
                        Text(stop.word)
                            .font(.headline)
                            .foregroundColor(Site.sectionGold)
                    }
                }
                Text("From: \(stop.pageName)")
                    .font(.caption)
                    .foregroundColor(Site.muted)
                Text(stop.riddle)
                    .foregroundColor(Site.navyHeading)
                if solved {
                    Text(stop.next)
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                } else {
                    if journeyHintsShown.contains(stop.id) {
                        ForEach(stop.hints, id: \.self) { hint in
                            Text("💡 \(hint)")
                                .font(.subheadline)
                                .foregroundColor(Site.muted)
                        }
                    } else {
                        Button("Need a hint?") { journeyHintsShown.insert(stop.id) }
                            .font(.caption)
                    }
                    HStack(spacing: 8) {
                        TextField("Your answer…", text: guess)
                            .textFieldStyle(.roundedBorder)
                        SiteButton(title: "Check") {
                            if model.solveJourney(stop, guess: guess.wrappedValue) {
                                journeyGuesses[stop.id] = ""
                                journeyWrong.remove(stop.id)
                            } else {
                                journeyWrong.insert(stop.id)
                            }
                        }
                    }
                    if journeyWrong.contains(stop.id) {
                        Text("Not quite — try again, or take a hint.")
                            .font(.caption)
                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                    }
                }
            }
        }
    }
}
