import SwiftUI

// Four in a Row — a pass-and-play game for Luke & Charlotte
// (four-in-a-row.html, four-in-a-row.js). Drop discs into the grid,
// first to four in a row wins. Each player picks their own disc colour;
// wins are saved on this device (localStorage 'four-in-a-row-wins' /
// 'four-in-a-row-colours' on the site). A win earns the winner 5 tokens,
// a draw earns 1 token.

@MainActor
final class FourInARowModel: ObservableObject {
    let user: String
    private let defaults = UserDefaults.standard

    @Published private(set) var board = createFourBoard()
    @Published private(set) var currentPlayer = 0 // 0 = Luke, 1 = Charlotte
    @Published private(set) var winner: FourWin? = nil
    @Published private(set) var isDraw = false
    @Published private(set) var wins: [String: Int] = ["Luke": 0, "Charlotte": 0]
    @Published var colours: [String: String] = fourDefaultColours
    @Published var status = "Tap a column to drop your disc. First to four in a row wins!"
    /// The disc currently falling, for the drop animation.
    @Published private(set) var falling: (row: Int, col: Int, player: String, id: UUID)? = nil
    private var awarded = false

    init(user: String) {
        self.user = user
        if let raw = defaults.data(forKey: "four-in-a-row-wins"),
           let saved = try? JSONDecoder().decode([String: Int].self, from: raw) {
            wins = saved
        }
        if let raw = defaults.data(forKey: "four-in-a-row-colours"),
           let saved = try? JSONDecoder().decode([String: String].self, from: raw) {
            for (name, hex) in saved where isValidHex(hex) {
                colours[name] = hex
            }
        }
    }

    var over: Bool { winner != nil || isDraw }

    func saveColours() {
        defaults.set(try? JSONEncoder().encode(colours), forKey: "four-in-a-row-colours")
    }

    func playColumn(_ col: Int) {
        guard !over, falling == nil else { return }
        var next = board
        let row = fourDropDisc(&next, col: col, playerName: fourPlayers[currentPlayer].name)
        guard row >= 0 else {
            status = "That column is full — pick another one."
            return
        }
        let player = fourPlayers[currentPlayer].name
        // Animate the disc falling from above the board, then land it.
        let distance = Double(row + 1) * 48
        let durationMs = fourFallDurationMs(distance)
        falling = (row: row, col: col, player: player, id: UUID())
        Task {
            try? await Task.sleep(nanoseconds: UInt64(durationMs) * 1_000_000)
            await MainActor.run {
                board = next
                falling = nil
                afterLanding()
            }
        }
    }

    private func afterLanding() {
        if let win = fourFindWinner(board) {
            winner = win
            wins[win.player, default: 0] += 1
            defaults.set(try? JSONEncoder().encode(wins), forKey: "four-in-a-row-wins")
            let emoji = fourPlayers.first { $0.name == win.player }?.emoji ?? ""
            status = "\(win.player) takes the game — \(fourWinTokens) tokens for \(win.player). Tap Play again for a rematch."
            awardTokensTo(win.player, amount: fourWinTokens)
            return
        }
        if fourIsBoardFull(board) {
            isDraw = true
            status = "Board full, nobody got four. \(fourDrawTokens) token for a hard-fought draw — tap Play again."
            awardTokensTo(user, amount: fourDrawTokens)
            return
        }
        currentPlayer = 1 - currentPlayer
    }

    func playAgain() {
        board = createFourBoard()
        currentPlayer = 0
        winner = nil
        isDraw = false
        falling = nil
        awarded = false
        status = "Tap a column to drop your disc. First to four in a row wins!"
    }

    private func awardTokensTo(_ player: String, amount: Int) {
        guard !awarded else { return }
        awarded = true
        Task {
            _ = try? await ApiClient.shared.awardTokens(user: player, amount: amount)
        }
    }
}

struct FourInARowView: View {
    let user: String
    @StateObject private var model: FourInARowModel
    @State private var showColours = false

    init(user: String) {
        self.user = user
        _model = StateObject(wrappedValue: FourInARowModel(user: user))
    }

    private let cell: CGFloat = 44

    /// The falling disc's animation length, matching the sleep that lands
    /// it (fourFallDurationMs for the drop distance), so the disc never
    /// vanishes before the board shows it.
    private var fallSeconds: Double {
        guard let falling = model.falling else { return 0.4 }
        return Double(fourFallDurationMs(Double(falling.row + 1) * 48)) / 1000
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                SiteHero(
                    eyebrow: "Games",
                    title: "Four in a Row",
                    subtitle: "Drop discs, first to four wins. Pass and play — Luke goes first."
                )
                VStack(spacing: 16) {
                    HStack(spacing: 16) {
                        ForEach(fourPlayers, id: \.name) { player in
                            let isTurn = !model.over && fourPlayers[model.currentPlayer].name == player.name
                            VStack(spacing: 4) {
                                Text("\(player.emoji) \(player.name)")
                                    .font(.headline)
                                    .foregroundColor(Site.navyHeading)
                                Text("\(model.wins[player.name] ?? 0) wins")
                                    .font(.caption)
                                    .foregroundColor(Site.muted)
                                Circle()
                                    .fill(discColor(hex: model.colours[player.name] ?? fourDefaultColours[player.name]!))
                                    .frame(width: 28, height: 28)
                                    .overlay(Circle().stroke(isTurn ? Site.gold : Color.clear, lineWidth: 3))
                            }
                            .frame(maxWidth: .infinity)
                            .padding(8)
                            .background(isTurn ? Site.wash : Color.clear)
                            .cornerRadius(12)
                        }
                    }

                    SiteCard {
                        VStack(spacing: 8) {
                            // Drop buttons along the top.
                            HStack(spacing: 4) {
                                ForEach(0..<fourCols, id: \.self) { col in
                                    Button("▼") { model.playColumn(col) }
                                        .font(.headline)
                                        .foregroundColor(Site.blue)
                                        .frame(width: cell, height: 28)
                                        .disabled(model.over)
                                }
                            }
                            // The board.
                            ZStack(alignment: .topLeading) {
                                VStack(spacing: 4) {
                                    ForEach(0..<fourRows, id: \.self) { row in
                                        HStack(spacing: 4) {
                                            ForEach(0..<fourCols, id: \.self) { col in
                                                cellView(row: row, col: col)
                                            }
                                        }
                                    }
                                }
                                // The falling disc, animated from above the board.
                                if let falling = model.falling {
                                    DiscView(hex: model.colours[falling.player] ?? fourDefaultColours[falling.player]!,
                                           size: cell - 6)
                                        .offset(x: CGFloat(falling.col) * (cell + 4) + 3,
                                                y: CGFloat(falling.row) * (cell + 4) + 3)
                                        .transition(.offset(y: -CGFloat(falling.row + 1) * (cell + 4)))
                                }
                            }
                            .animation(.easeIn(duration: fallSeconds), value: model.falling?.id)
                            Text(model.status)
                                .font(.subheadline)
                                .fontWeight(.semibold)
                                .foregroundColor(Site.sectionGold)
                                .multilineTextAlignment(.center)
                                .padding(.top, 4)
                            if model.over {
                                SiteButton(title: "Play again") { model.playAgain() }
                            }
                        }
                        .frame(maxWidth: .infinity)
                    }

                    SiteButton(title: "Pick disc colours", isSecondary: true) {
                        showColours.toggle()
                    }
                    if showColours {
                        SiteCard {
                            VStack(spacing: 12) {
                                ForEach(fourPlayers, id: \.name) { player in
                                    HStack {
                                        Text("\(player.emoji) \(player.name)")
                                            .font(.headline)
                                            .foregroundColor(Site.navyHeading)
                                        Spacer()
                                        ColorPicker("", selection: Binding(
                                            get: { Color(hex: model.colours[player.name] ?? fourDefaultColours[player.name]!) ?? Site.blue },
                                            set: { new in
                                                model.colours[player.name] = new.toHex() ?? fourDefaultColours[player.name]!
                                                model.saveColours()
                                            }
                                        ))
                                        .labelsHidden()
                                    }
                                }
                                Text("Pick any colour — it saves on this device.")
                                    .font(.caption)
                                    .foregroundColor(Site.muted)
                            }
                        }
                    }
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
    }

    private func cellView(row: Int, col: Int) -> some View {
        let player = model.board[row][col]
        let isFallingCell = model.falling?.row == row && model.falling?.col == col
        let isWinning = model.winner?.cells.contains { $0 == (row, col) } ?? false
        return ZStack {
            Circle()
                .fill(Color.white)
                .frame(width: cell - 6, height: cell - 6)
                .overlay(Circle().stroke(Site.muted.opacity(0.25)))
            if let player, !isFallingCell {
                DiscView(hex: model.colours[player] ?? fourDefaultColours[player]!,
                         size: cell - 6)
                    .overlay(Circle().stroke(isWinning ? Site.gold : Color.clear, lineWidth: 3))
            }
        }
        .frame(width: cell, height: cell)
        .contentShape(Rectangle())
        .onTapGesture { model.playColumn(col) }
    }

    private func discColor(hex: String) -> Color {
        Color(hex: hex) ?? Site.blue
    }
}

private struct DiscView: View {
    let hex: String
    let size: CGFloat

    var body: some View {
        Circle()
            .fill(
                RadialGradient(
                    colors: [Color(hex: lightenHex(hex, amount: 0.45) ?? hex) ?? Site.blue,
                             Color(hex: hex) ?? Site.blue],
                    center: .init(x: 0.35, y: 0.3),
                    startRadius: 2,
                    endRadius: size * 0.7
                )
            )
            .frame(width: size, height: size)
    }
}

extension Color {
    /// Build a SwiftUI Color from a #rrggbb hex string, like the site's colours.
    init?(hex: String) {
        guard isValidHex(hex) else { return nil }
        let chars = Array(hex.dropFirst())
        func channel(_ i: Int) -> Double {
            Double(Int(String(chars[i...i + 1]), radix: 16) ?? 0) / 255
        }
        self.init(red: channel(0), green: channel(2), blue: channel(4))
    }

    /// Back to #rrggbb, for saving a picked disc colour.
    func toHex() -> String? {
#if os(iOS)
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        guard UIColor(self).getRed(&r, green: &g, blue: &b, alpha: &a) else { return nil }
        return String(format: "#%02x%02x%02x", Int(r * 255), Int(g * 255), Int(b * 255))
#else
        guard let rgb = NSColor(self).usingColorSpace(.sRGB) else { return nil }
        return String(format: "#%02x%02x%02x",
                      Int(rgb.redComponent * 255), Int(rgb.greenComponent * 255), Int(rgb.blueComponent * 255))
#endif
    }
}
