import SwiftUI

// Color Tap — color-tap.html. A colour word appears in a different
// colour. Tap the button matching the WORD — not the colour it is
// written in. 30 seconds, as many as you can. Wrong taps do not score
// — just keep going. Best score is kept on this device, like the
// site's localStorage 'color-tap-best'.

struct ColorTapView: View {
    @State private var score = 0
    @State private var timeLeft = colorTapSeconds
    @State private var playing = false
    @State private var started = false
    @State private var word: TapColor = colorTapColors[0]
    @State private var ink: TapColor = colorTapColors[0]
    @State private var status = "Tap Start to play."
    @State private var best = UserDefaults.standard.integer(forKey: "color-tap-best")
    @State private var wrongKey: String? = nil
    @State private var round = 0

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                SiteHero(
                    eyebrow: "Games",
                    title: "Color Tap",
                    subtitle: "A colour word appears in a different colour. Tap the button matching the word — not the colour it is written in."
                )
                VStack(spacing: 16) {
                    HStack(spacing: 16) {
                        stat(value: "\(score)", label: "Score")
                        stat(value: "\(timeLeft)s", label: "Time left")
                        stat(value: "\(best)", label: "Best")
                    }

                    SiteCard {
                        VStack(spacing: 12) {
                            if started {
                                // The word, written in the ink colour.
                                Text(word.name)
                                    .font(.system(size: 44, weight: .heavy, design: .rounded))
                                    .foregroundColor(Color(hex: ink.hex) ?? Site.navyHeading)
                                    .frame(maxWidth: .infinity, minHeight: 80)
                            } else {
                                Text("Ready?")
                                    .font(.siteTitle2)
                                    .foregroundColor(Site.navyHeading)
                                    .frame(maxWidth: .infinity, minHeight: 80)
                            }
                            Text(status)
                                .font(.subheadline)
                                .fontWeight(.semibold)
                                .foregroundColor(Site.sectionGold)
                                .multilineTextAlignment(.center)
                        }
                        .frame(maxWidth: .infinity)
                    }

                    // The four colour buttons, each in its own colour.
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        ForEach(colorTapColors, id: \.name) { color in
                            Button(color.name) { onTap(color.name) }
                                .font(.headline)
                                .fontWeight(.bold)
                                .foregroundColor(Color(hex: color.textHex) ?? .white)
                                .frame(maxWidth: .infinity, minHeight: 56)
                                .background(Color(hex: color.hex) ?? Site.navyHeading)
                                .cornerRadius(14)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 14)
                                        .stroke(wrongKey == color.name ? Color.red : Color.clear, lineWidth: 3)
                                )
                                .disabled(!playing)
                                .opacity(playing ? 1 : 0.6)
                        }
                    }

                    SiteButton(title: playing ? "Playing…" : (started ? "Play again" : "Start")) {
                        start()
                    }
                    .disabled(playing)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task(id: round) {
            guard playing else { return }
            while playing {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                guard playing else { break }
                timeLeft -= 1
                if timeLeft <= 0 {
                    playing = false
                    if score > best {
                        best = score
                        UserDefaults.standard.set(best, forKey: "color-tap-best")
                        status = "New best! \(score) correct in 30 seconds. 🎉"
                    } else {
                        status = "Done! \(score) correct in 30 seconds. Tap Play again to beat it."
                    }
                    break
                }
            }
        }
    }

    private func nextWord() {
        let next = nextColorTapRound()
        word = next.word
        ink = next.ink
    }

    private func start() {
        score = 0
        timeLeft = colorTapSeconds
        status = "Go! Tap the button matching the WORD."
        wrongKey = nil
        playing = true
        started = true
        round += 1
        nextWord()
    }

    private func onTap(_ name: String) {
        guard playing else { return }
        if name == word.name {
            score += 1
            status = "Nice! Score: \(score)"
            wrongKey = nil
            nextWord()
        } else {
            status = "Not quite — tap the WORD, not the ink colour."
            wrongKey = name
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
