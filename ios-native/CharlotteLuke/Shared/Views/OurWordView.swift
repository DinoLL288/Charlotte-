import SwiftUI

// Our Word — one shared five-letter word a day for Luke & Charlotte
// (our-word.html, our-word.js). Same word for both of them, picked from
// the date, so they can compare notes. Six guesses, Wordle-style tiles.
// A win earns 5 tokens; the streak is saved on this device, like the
// website (localStorage 'our-word-state' / 'our-word-streak').

private let ourWordStateKey = "our-word-state"
private let ourWordStreakKey = "our-word-streak"

private struct OurWordSavedState: Codable {
    var date: String
    var guesses: [String]
    var status: String // playing | won | lost
}

private struct OurWordSavedStreak: Codable {
    var current: Int
    var best: Int
    var lastWonDate: String?
}

@MainActor
final class OurWordModel: ObservableObject {
    let user: String
    private let defaults = UserDefaults.standard

    let dateKey: String
    let answer: String
    @Published private(set) var guesses: [String] = []
    @Published private(set) var status: String = "playing" // playing | won | lost
    @Published var current: String = ""
    @Published var message: String = ""
    @Published private(set) var streak = OurWordStreak()
    @Published private(set) var tokens: Int? = nil
    private var awardedForDate: String? = nil

    init(user: String) {
        self.user = user
        dateKey = perthDateKey(Date())
        answer = pickOurWordForDate(dateKey)
        load()
    }

    private func load() {
        if let raw = defaults.data(forKey: ourWordStateKey),
           let saved = try? JSONDecoder().decode(OurWordSavedState.self, from: raw),
           saved.date == dateKey {
            guesses = saved.guesses.filter { $0.count == ourWordLength }.prefix(ourWordMaxGuesses).map { $0 }
            status = saved.status == "won" || saved.status == "lost" ? saved.status : "playing"
            if status == "playing" && guesses.count >= ourWordMaxGuesses { status = "lost" }
        }
        if let raw = defaults.data(forKey: ourWordStreakKey),
           let saved = try? JSONDecoder().decode(OurWordSavedStreak.self, from: raw) {
            streak = OurWordStreak(current: saved.current, best: saved.best, lastWonDate: saved.lastWonDate)
        }
        if status == "won" {
            message = "You got it — same word for both of you today, so go compare."
        } else if status == "lost" {
            message = "The word was \(answer.uppercased()). A new one tomorrow."
        }
    }

    private func save() {
        let state = OurWordSavedState(date: dateKey, guesses: guesses, status: status)
        defaults.set(try? JSONEncoder().encode(state), forKey: ourWordStateKey)
        let saved = OurWordSavedStreak(current: streak.current, best: streak.best, lastWonDate: streak.lastWonDate)
        defaults.set(try? JSONEncoder().encode(saved), forKey: ourWordStreakKey)
    }

    func typeLetter(_ letter: Character) {
        guard status == "playing", current.count < ourWordLength else { return }
        let upper = String(letter).uppercased()
        guard upper.count == 1, let ch = upper.first else { return }
        current.append(ch)
    }

    func deleteLetter() {
        guard status == "playing", !current.isEmpty else { return }
        current.removeLast()
    }

    func submit() {
        guard status == "playing" else { return }
        guard current.count == ourWordLength else {
            message = "Not enough letters."
            return
        }
        guard isValidOurWordGuess(current) else {
            message = "Not in the word list."
            return
        }
        let guess = current.lowercased()
        guesses.append(guess)
        current = ""
        if guess == answer {
            status = "won"
            streak = recordOurWordWin(streak, dateKey: dateKey)
            message = "You got it in \(guesses.count) — +\(ourWordWinTokens) tokens! 🎉 Same word for both of you today, so go compare."
            save()
            awardWinTokens()
        } else if guesses.count >= ourWordMaxGuesses {
            status = "lost"
            streak = recordOurWordLoss(streak)
            message = "The word was \(answer.uppercased()). A new one tomorrow."
            save()
        } else {
            message = ""
            save()
        }
    }

    func shareGrid() -> String {
        buildOurWordShareGrid(guesses: guesses, answer: answer, dateKey: dateKey)
    }

    func loadTokens() async {
        do {
            tokens = try await ApiClient.shared.playfulTokens(user: user)
        } catch {
            // The balance is a nice-to-have.
        }
    }

    private func awardWinTokens() {
        guard awardedForDate != dateKey else { return }
        awardedForDate = dateKey
        tokens = (tokens ?? 0) + ourWordWinTokens
        Task {
            do {
                tokens = try await ApiClient.shared.awardTokens(user: user, amount: ourWordWinTokens)
            } catch {
                tokens = (tokens ?? 0) - ourWordWinTokens
            }
        }
    }
}

struct OurWordView: View {
    let user: String
    @StateObject private var model: OurWordModel
    @State private var copied = false

    init(user: String) {
        self.user = user
        _model = StateObject(wrappedValue: OurWordModel(user: user))
    }

    // Tile colours, like the Android app (which matches the site):
    // correct green, present gold, absent grey-blue.
    private static let correctColor = Color(red: 0x2E / 255, green: 0x9E / 255, blue: 0x5B / 255)
    private static let presentColor = Color(red: 0xC9 / 255, green: 0xA2 / 255, blue: 0x27 / 255)
    private static let absentColor = Color(red: 0x8A / 255, green: 0x9A / 255, blue: 0xA5 / 255)

    private func keyMark(_ letter: Character) -> OurWordMark? {
        var best: OurWordMark? = nil
        for guess in model.guesses {
            for (i, ch) in guess.enumerated() where Character(String(ch).uppercased()) == letter {
                let mark = evaluateOurWordGuess(guess, answer: model.answer)[i]
                if mark == .correct { return .correct }
                if mark == .present { best = .present }
                else if best == nil { best = .absent }
            }
        }
        return best
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                SiteHero(
                    eyebrow: "Games",
                    title: "Our Word",
                    subtitle: "One shared five-letter word a day — same word for both of you. \(formatOurWordDateKey(model.dateKey))"
                )
                VStack(spacing: 16) {
                    HStack(spacing: 16) {
                        stat(value: "\(model.streak.current)", label: "Streak")
                        stat(value: "\(model.streak.best)", label: "Best")
                        stat(value: model.tokens.map(String.init) ?? "…", label: "🪙 Tokens")
                    }

                    // The 6x5 board.
                    VStack(spacing: 6) {
                        ForEach(0..<ourWordMaxGuesses, id: \.self) { row in
                            HStack(spacing: 6) {
                                ForEach(0..<ourWordLength, id: \.self) { col in
                                    tile(row: row, col: col)
                                }
                            }
                        }
                    }

                    if !model.message.isEmpty {
                        Text(model.message)
                            .font(.subheadline)
                            .fontWeight(.semibold)
                            .foregroundColor(Site.sectionGold)
                            .multilineTextAlignment(.center)
                    }

                    if model.status != "playing" {
                        SiteButton(title: copied ? "Copied!" : "Share my grid") {
                            copyToClipboard(model.shareGrid())
                            copied = true
                        }
                    }

                    keyboard
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.loadTokens() }
        // On macOS a physical keyboard only reaches a focused view, so
        // the game view is focusable — on iOS this is a no-op.
        .focusable()
        .onKeyPress { press in
            guard model.status == "playing" else { return .ignored }
            let ch = press.key.character
            if ch.isLetter {
                model.typeLetter(ch)
                return .handled
            }
            if press.key == .return {
                model.submit()
                return .handled
            }
            if press.key == .delete {
                model.deleteLetter()
                return .handled
            }
            return .ignored
        }
    }

    private func tile(row: Int, col: Int) -> some View {
        let guess = row < model.guesses.count ? model.guesses[row] : nil
        let isCurrentRow = row == model.guesses.count && model.status == "playing"
        let letter: String
        if let guess {
            letter = String(Array(guess)[col]).uppercased()
        } else if isCurrentRow, col < model.current.count {
            letter = String(Array(model.current)[col])
        } else {
            letter = ""
        }
        let mark = guess.map { evaluateOurWordGuess($0, answer: model.answer)[col] }
        let background: Color
        switch mark {
        case .correct: background = Self.correctColor
        case .present: background = Self.presentColor
        case .absent: background = Self.absentColor
        case .none: background = isCurrentRow ? Site.wash : Color.white
        }
        return Text(letter)
            .font(.title2)
            .fontWeight(.bold)
            .foregroundColor(mark == nil ? Site.navyHeading : .white)
            .frame(width: 52, height: 52)
            .background(background)
            .cornerRadius(8)
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(Site.muted.opacity(0.3)))
    }

    private var keyboard: some View {
        VStack(spacing: 8) {
            ForEach(["QWERTYUIOP", "ASDFGHJKL"], id: \.self) { row in
                HStack(spacing: 6) {
                    ForEach(Array(row), id: \.self) { ch in
                        wordKey(String(ch)) { model.typeLetter(ch) }
                    }
                }
            }
            HStack(spacing: 6) {
                wordKey("ENTER") { model.submit() }
                ForEach(Array("ZXCVBNM"), id: \.self) { ch in
                    wordKey(String(ch)) { model.typeLetter(ch) }
                }
                wordKey("⌫") { model.deleteLetter() }
            }
        }
    }

    private func wordKey(_ label: String, action: @escaping () -> Void) -> some View {
        let mark = label.count == 1 ? keyMark(Character(label)) : nil
        let background: Color
        switch mark {
        case .correct: background = Self.correctColor
        case .present: background = Self.presentColor
        case .absent: background = Self.absentColor
        case .none: background = Site.cardBg
        }
        return Button(label, action: action)
            .font(.subheadline)
            .fontWeight(.bold)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(background)
            .foregroundColor(mark == nil ? Site.navyHeading : .white)
            .cornerRadius(8)
            .disabled(model.status != "playing")
    }

    private func stat(value: String, label: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.title2).fontWeight(.bold).foregroundColor(Site.navyHeading)
            Text(label).font(.caption).foregroundColor(Site.muted)
        }
        .frame(maxWidth: .infinity)
    }
}
