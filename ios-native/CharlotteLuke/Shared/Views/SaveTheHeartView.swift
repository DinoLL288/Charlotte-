import SwiftUI

// Save the heart — the site's hangman game (hangman.html, hangman.js).
// Guess the word one letter at a time. Six wrong guesses and the heart
// breaks; save it and you earn 5 tokens. No timer, no rush — just the
// word, the keyboard, and the heart.
//
// Wins and streak are saved on this device, like the website
// (localStorage 'hangman-wins' / 'hangman-streak' / 'hangman-best-streak').

@MainActor
final class SaveTheHeartModel: ObservableObject {
    let user: String
    private let defaults = UserDefaults.standard

    @Published private(set) var state: HangmanState
    /// Guessed letters in the order they were tapped (for the wrong list).
    @Published private(set) var guessOrder: [Character] = []
    @Published private(set) var wins: Int
    @Published private(set) var streak: Int
    @Published private(set) var bestStreak: Int
    @Published private(set) var tokens: Int? = nil
    @Published var status: String = "Guess a letter to start saving the heart."
    /// True once this win's tokens have been awarded (so a win only pays once).
    private var awardedForWord: String? = nil

    init(user: String) {
        self.user = user
        wins = defaults.integer(forKey: "hangman-wins")
        streak = defaults.integer(forKey: "hangman-streak")
        bestStreak = defaults.integer(forKey: "hangman-best-streak")
        var word = pickSaveTheHeartWord()
        // Never start on the word the last game used (the site avoids repeats).
        if let last = defaults.string(forKey: "hangman-last-word"), last == word {
            word = pickSaveTheHeartWord()
        }
        state = HangmanState(word: word)
        defaults.set(word, forKey: "hangman-last-word")
    }

    func startNewGame() {
        var next = pickSaveTheHeartWord()
        while next == state.word { next = pickSaveTheHeartWord() }
        state = HangmanState(word: next)
        guessOrder = []
        awardedForWord = nil
        defaults.set(next, forKey: "hangman-last-word")
        status = "Guess a letter to start saving the heart."
    }

    func guess(_ letter: Character) {
        guard !hangmanIsOver(state) else { return }
        let upper = String(letter).uppercased()
        guard upper.count == 1, let ch = upper.first else { return }
        let (next, result) = hangmanGuess(state, letter: ch)
        guard result != .already, result != .invalid else { return }
        state = next
        guessOrder.append(ch)
        if hangmanIsWon(state) {
            wins += 1
            streak += 1
            bestStreak = max(bestStreak, streak)
            defaults.set(wins, forKey: "hangman-wins")
            defaults.set(streak, forKey: "hangman-streak")
            defaults.set(bestStreak, forKey: "hangman-best-streak")
            status = "You saved the heart! The word was \(state.word). +\(saveTheHeartWinTokens) tokens 💖"
            awardWinTokens()
        } else if hangmanIsLost(state) {
            streak = 0
            defaults.set(streak, forKey: "hangman-streak")
            status = "The heart broke… the word was \(state.word). Tap “New word” to try again."
        } else if result == .wrong {
            let left = hangmanLivesLeft(state)
            status = "No \(ch) in there — \(left) \(left == 1 ? "chance" : "chances") left."
        } else {
            status = "Nice — \(ch) is in the word!"
        }
    }

    func loadTokens() async {
        do {
            tokens = try await ApiClient.shared.playfulTokens(user: user)
        } catch {
            // The balance is a nice-to-have.
        }
    }

    private func awardWinTokens() {
        guard awardedForWord != state.word else { return }
        awardedForWord = state.word
        tokens = (tokens ?? 0) + saveTheHeartWinTokens
        Task {
            do {
                tokens = try await ApiClient.shared.awardTokens(user: user, amount: saveTheHeartWinTokens)
            } catch {
                // The site re-queues a failed award; here the win is still
                // counted on-device and the tokens catch up next win.
                tokens = (tokens ?? 0) - saveTheHeartWinTokens
            }
        }
    }
}

struct SaveTheHeartView: View {
    let user: String
    @StateObject private var model: SaveTheHeartModel

    init(user: String) {
        self.user = user
        _model = StateObject(wrappedValue: SaveTheHeartModel(user: user))
    }

    private var lives: Int { hangmanLivesLeft(model.state) }
    private var wrongLetters: [Character] {
        model.guessOrder.filter { !model.state.word.contains($0) }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                SiteHero(
                    eyebrow: "Games",
                    title: "Save the heart",
                    subtitle: "Guess the love word one letter at a time. Six wrong guesses and the heart breaks."
                )
                VStack(spacing: 16) {
                    HStack(spacing: 16) {
                        stat(value: "\(model.wins)", label: "Words saved")
                        stat(value: "\(model.streak)", label: "Streak")
                        stat(value: "\(model.bestStreak)", label: "Best streak")
                        stat(value: model.tokens.map(String.init) ?? "…", label: "🪙 Tokens")
                    }

                    SiteCard {
                        VStack(spacing: 12) {
                            Text(hangmanIsWon(model.state) ? "💖" : hangmanIsLost(model.state) ? "💔" : "💗")
                                .font(.system(size: 72))
                            HStack(spacing: 4) {
                                ForEach(0..<saveTheHeartMaxWrong, id: \.self) { i in
                                    Text(i < lives ? "🩷" : "🤍").font(.title3)
                                }
                            }
                            .accessibilityLabel("\(lives) chances left")
                            HStack(spacing: 8) {
                                ForEach(Array(model.state.word.enumerated()), id: \.offset) { _, ch in
                                    Text(model.state.guessed.contains(ch) ? String(ch) : "")
                                        .font(.title2)
                                        .fontWeight(.bold)
                                        .foregroundColor(Site.navyHeading)
                                        .frame(width: 34, height: 44)
                                        .background(Site.wash)
                                        .cornerRadius(8)
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 8)
                                                .stroke(model.state.guessed.contains(ch) ? Site.blue : Site.muted.opacity(0.4))
                                        )
                                }
                            }
                            Text(wrongLetters.isEmpty
                                 ? "No wrong guesses yet — good luck!"
                                 : "Wrong guesses: \(wrongLetters.map(String.init).joined(separator: " · "))")
                                .font(.subheadline)
                                .foregroundColor(Site.muted)
                            Text(model.status)
                                .font(.subheadline)
                                .fontWeight(.semibold)
                                .foregroundColor(Site.sectionGold)
                                .multilineTextAlignment(.center)
                        }
                        .frame(maxWidth: .infinity)
                    }

                    keyboard

                    SiteButton(title: "New word") { model.startNewGame() }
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
            guard !hangmanIsOver(model.state) else { return .ignored }
            let ch = press.key.character
            if ch.isLetter {
                model.guess(ch)
                return .handled
            }
            return .ignored
        }
    }

    private var keyboard: some View {
        VStack(spacing: 8) {
            ForEach(["QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"], id: \.self) { row in
                HStack(spacing: 6) {
                    ForEach(Array(row), id: \.self) { ch in
                        let guessed = model.state.guessed.contains(ch)
                        let correct = guessed && model.state.word.contains(ch)
                        Button(String(ch)) { model.guess(ch) }
                            .font(.headline)
                            .fontWeight(.bold)
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(guessed ? (correct ? Color(red: 0x2E / 255, green: 0x9E / 255, blue: 0x5B / 255) : Color.gray.opacity(0.45)) : Site.cardBg)
                            .foregroundColor(guessed ? .white : Site.navyHeading)
                            .cornerRadius(8)
                            .disabled(guessed || hangmanIsOver(model.state))
                    }
                }
            }
        }
    }

    private func stat(value: String, label: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.title2).fontWeight(.bold).foregroundColor(Site.navyHeading)
            Text(label).font(.caption).foregroundColor(Site.muted)
        }
        .frame(maxWidth: .infinity)
    }
}
