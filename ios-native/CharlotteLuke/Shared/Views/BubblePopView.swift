import SwiftUI

// Bubble Pop — bubble-pop.html. Bubbles rise for 60 seconds; pop them
// for points. A pop scores (2 during Frenzy, else 1) × (1 + combo / 5);
// the combo resets when a bubble escapes off the top or you tap empty
// space. At the end, one love token is earned per bubble popped,
// awarded through /api/question-room like the site. Power-ups spend
// tokens: Frenzy (5 tokens, 2× for 10s) and +10s (3 tokens). Every pop
// plays the site's little triangle tone, pitched up with the combo
// (400 + combo*30 Hz); power-ups play the site's two-note jingle and
// time running out plays its two-note ending — all generated, no
// bundled audio files.

private struct PopBubble: Identifiable, Equatable {
    let id: Int
    var x: Double // fraction of the field width, 0–1
    var y: Double // points from the top of the field
    var size: Double
    var speed: Double // points per second, rising
    var drift: Double // points per second, sideways
    var emoji: String
    var popping: Bool = false
}

@MainActor
final class BubblePopModel: ObservableObject {
    let user: String
    private let sounds = TonePlayer()

    @Published var score = 0
    @Published var combo = 0
    @Published var timeLeft = bubblePopSeconds
    @Published var frenzy = 0
    @Published var running = true
    @Published var tokens: Int? = nil
    @Published var popped = 0
    @Published var message: String? = nil
    @Published var earned: Int? = nil
    @Published var bubbles: [PopBubble] = []
    @Published var soundOn = true
    @Published var fieldHeight: Double = 500
    @Published var fieldWidth: Double = 350

    private var nextId = 0
    private var lastTick = Date()
    private var spawnAccumulator: Double = 0

    init(user: String) {
        self.user = user
    }

    func loadTokens() async {
        do {
            tokens = try await ApiClient.shared.playfulTokens(user: user)
        } catch {
            // The balance is a nice-to-have.
        }
    }

    /// One animation frame: move the bubbles, spawn new ones, drop the
    /// ones that escaped (which resets the combo, like the site).
    func tick(now: Date) {
        guard running else { return }
        let dt = min(0.05, now.timeIntervalSince(lastTick))
        lastTick = now
        // Spawn roughly every 0.9s on a phone, faster on a wide field.
        spawnAccumulator += dt
        let interval = fieldWidth > 700 ? 0.65 : 0.9
        while spawnAccumulator >= interval {
            spawnAccumulator -= interval
            spawnBubble()
            if fieldWidth > 700, Bool.random() { spawnBubble() }
        }
        var escaped = false
        for i in bubbles.indices where !bubbles[i].popping {
            bubbles[i].y -= bubbles[i].speed * dt
            bubbles[i].x += bubbles[i].drift * dt / fieldWidth
            bubbles[i].x = min(max(bubbles[i].x, 0), 1)
            if bubbles[i].y < -80 {
                bubbles[i].popping = true
                escaped = true
            }
        }
        bubbles.removeAll { $0.popping && $0.y < -80 }
        if escaped, combo > 0 {
            combo = 0
        }
    }

    private func spawnBubble() {
        let wide = fieldWidth > 700
        let size = (wide ? 56 : 44) + Double.random(in: 0...(wide ? 56 : 40))
        let speed = (wide ? 2.4 : 1.6) * 60 + Double.random(in: 0...(wide ? 2.6 : 2.0) * 60)
        nextId += 1
        bubbles.append(PopBubble(
            id: nextId,
            x: Double.random(in: 0.05...0.95),
            y: fieldHeight + 20,
            size: size,
            speed: speed,
            drift: Double.random(in: -0.4...0.4) * 60,
            emoji: bubblePopEmojis.randomElement() ?? "🫧"
        ))
    }

    func pop(_ bubble: PopBubble) {
        guard running, let index = bubbles.firstIndex(of: bubble), !bubbles[index].popping else { return }
        bubbles[index].popping = true
        let gain = bubblePopGain(combo: combo, frenzySecondsLeft: frenzy)
        score += gain
        combo += 1
        popped += 1
        if soundOn { sounds.pop(combo: combo) }
        // The pop animation clears the bubble shortly after.
        let id = bubble.id
        Task {
            try? await Task.sleep(nanoseconds: 260_000_000)
            await MainActor.run { bubbles.removeAll { $0.id == id } }
        }
    }

    /// A tap that hits no bubble resets the combo, like the site.
    func tapEmpty() {
        guard running else { return }
        if combo > 0 { combo = 0 }
    }

    func secondPassed() {
        guard running else { return }
        timeLeft -= 1
        if frenzy > 0 { frenzy -= 1 }
        if timeLeft <= 0 { endGame() }
    }

    func buyFrenzy() async {
        guard running, let balance = tokens, balance >= bubblePopFrenzyCost else {
            message = "Need \(bubblePopFrenzyCost) tokens"
            return
        }
        do {
            tokens = try await ApiClient.shared.spendTokens(user: user, amount: bubblePopFrenzyCost)
            frenzy = bubblePopFrenzySeconds
            if soundOn { sounds.powerUp() }
        } catch {
            message = "Could not spend tokens."
        }
    }

    func buyExtraTime() async {
        guard running, let balance = tokens, balance >= bubblePopExtraTimeCost else {
            message = "Need \(bubblePopExtraTimeCost) tokens"
            return
        }
        do {
            tokens = try await ApiClient.shared.spendTokens(user: user, amount: bubblePopExtraTimeCost)
            timeLeft += bubblePopExtraTimeSeconds
            if soundOn { sounds.powerUp() }
        } catch {
            message = "Could not spend tokens."
        }
    }

    func playAgain() {
        score = 0
        combo = 0
        timeLeft = bubblePopSeconds
        frenzy = 0
        running = true
        popped = 0
        message = nil
        earned = nil
        bubbles = []
        lastTick = Date()
        spawnAccumulator = 0
    }

    private func endGame() {
        running = false
        earned = popped
        if soundOn { sounds.gameOver() }
        guard popped > 0 else { return }
        // One token per bubble popped; the award endpoint caps each call
        // at 50, so a big round is awarded in chunks.
        Task {
            var remaining = popped
            var balance = tokens
            while remaining > 0 {
                let chunk = min(remaining, 50)
                do {
                    balance = try await ApiClient.shared.awardTokens(user: user, amount: chunk)
                    remaining -= chunk
                } catch {
                    break
                }
            }
            tokens = balance
        }
    }

    deinit {
        sounds.release()
    }
}

struct BubblePopView: View {
    let user: String
    @StateObject private var model: BubblePopModel

    /// The 60fps frame clock that drives the rising bubbles.
    private let frameTimer = Timer.publish(every: 1 / 60, on: .main, in: .common).autoconnect()

    init(user: String) {
        self.user = user
        _model = StateObject(wrappedValue: BubblePopModel(user: user))
    }

    var body: some View {
        VStack(spacing: 0) {
            SiteHero(
                eyebrow: "Games",
                title: "Bubble Pop",
                subtitle: "Pop the bubbles as they rise — 60 seconds, combos pay off."
            )
            HStack(spacing: 8) {
                hudPill("⏱ \(model.timeLeft)s")
                hudPill("⭐ \(model.score)")
                hudPill("🔥 ×\(model.combo)")
                hudPill("🫧 \(model.popped)")
                Spacer()
                Button(model.soundOn ? "🔊" : "🔇") { model.soundOn.toggle() }
                    .font(.title3)
                    .accessibilityLabel(model.soundOn ? "Mute sounds" : "Unmute sounds")
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)

            // The field: bubbles rise here; a tap on empty space resets the combo.
            GeometryReader { proxy in
                ZStack {
                    Color.white.opacity(0.35)
                    ForEach(model.bubbles) { bubble in
                        Text(bubble.emoji)
                            .font(.system(size: bubble.size * 0.8))
                            .scaleEffect(bubble.popping ? 1.6 : 1)
                            .opacity(bubble.popping ? 0 : 1)
                            .position(x: bubble.x * proxy.size.width, y: bubble.y)
                            .onTapGesture { model.pop(bubble) }
                    }
                }
                .contentShape(Rectangle())
                .onTapGesture { model.tapEmpty() }
                .onAppear {
                    model.fieldWidth = proxy.size.width
                    model.fieldHeight = proxy.size.height
                }
                .onChange(of: proxy.size) { size in
                    model.fieldWidth = size.width
                    model.fieldHeight = size.height
                }
            }
            .frame(maxHeight: .infinity)
            .onReceive(frameTimer) { now in
                model.tick(now: now)
            }
            .background(
                LinearGradient(colors: [Color(red: 0xEA / 255, green: 0xF7 / 255, blue: 0xFF / 255),
                                        Color(red: 0xC3 / 255, green: 0xE6 / 255, blue: 0xFB / 255)],
                               startPoint: .top, endPoint: .bottom)
            )

            VStack(spacing: 8) {
                if let message = model.message {
                    Text(message).font(.subheadline).fontWeight(.semibold).foregroundColor(Site.sectionGold)
                }
                HStack(spacing: 10) {
                    SiteButton(title: "\(bubblePopFrenzyCost) tokens: Frenzy (2×, 10s)") {
                        Task { await model.buyFrenzy() }
                    }
                    .disabled(!model.running || (model.tokens ?? 0) < bubblePopFrenzyCost)
                    SiteButton(title: "\(bubblePopExtraTimeCost) tokens: +10s", isSecondary: true) {
                        Task { await model.buyExtraTime() }
                    }
                    .disabled(!model.running || (model.tokens ?? 0) < bubblePopExtraTimeCost)
                }
                Text("🪙 Tokens: \(model.tokens.map(String.init) ?? "…")")
                    .font(.subheadline)
                    .foregroundColor(Site.muted)
            }
            .padding(12)
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.loadTokens() }
        .task(id: model.running) {
            guard model.running else { return }
            while model.running {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                guard model.running else { break }
                model.secondPassed()
            }
        }
        .overlay {
            if !model.running, let earned = model.earned {
                ZStack {
                    Color.black.opacity(0.4).ignoresSafeArea()
                    SiteCard {
                        VStack(spacing: 10) {
                            Text("Time's up!").font(.siteTitle2).foregroundColor(Site.navyHeading)
                            Text("Score: \(model.score)").font(.headline).foregroundColor(Site.navyHeading)
                            Text("Bubbles popped: \(model.popped)").font(.subheadline).foregroundColor(Site.muted)
                            Text("Love tokens earned: \(earned)").font(.subheadline).foregroundColor(Site.muted)
                            SiteButton(title: "Play again") { model.playAgain() }
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(32)
                }
            }
        }
    }

    private func hudPill(_ text: String) -> some View {
        Text(text)
            .font(.subheadline)
            .fontWeight(.bold)
            .foregroundColor(Site.navyHeading)
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(Color.white.opacity(0.9))
            .cornerRadius(999)
    }
}
