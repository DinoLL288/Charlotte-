import Foundation

// Games logic — pure helpers ported from the website's game scripts, so
// XCTest can check them without a UI. The site files are the source of
// truth; each section names the one it follows.
//
//   Save the heart  assets/js/hangman.js
//   Our Word       assets/js/our-word.js
//   Four in a Row  assets/js/four-in-a-row.js
//   Bubble Pop     bubble-pop.html
//   Color Tap      color-tap.html
//   Ball course    assets/js/ball-course.js
//   Date spinner   assets/js/date-spinner.js
//   Would you rather  assets/js/would-you-rather.js
//   Fidget balls   assets/js/ui-bouncy-balls.js
//
// All dates are Perth days (Australia/Perth), like the website: a "day"
// is a Perth day. See perthCalendar() / perthDateKey() in MoodLogic.swift.

// MARK: - Save the heart (hangman.js)

/// The site's 30 five-letter love words, verbatim (assets/js/hangman.js).
let saveTheHeartWords: [String] = [
    "HEART", "SWEET", "ANGEL", "ADORE", "HONEY", "CANDY", "SMILE", "LOVED",
    "DREAM", "MAGIC", "CHARM", "ROSES", "CUPID", "DATES", "PEACH", "BLISS",
    "TRUST", "CRUSH", "FLIRT", "AMOUR", "MUSHY", "LOVES", "SUGAR", "BERRY",
    "SUNNY", "TULIP", "DAISY", "WALTZ", "SONGS", "HAPPY",
]

let saveTheHeartMaxWrong = 6
let saveTheHeartWinTokens = 5

enum HangmanGuessResult { case correct, wrong, already, invalid, over }

struct HangmanState: Equatable {
    var word: String
    var guessed: Set<Character> = []
    var wrong: Int = 0
}

/// A random word from the list, like the site's pickWord().
func pickSaveTheHeartWord() -> String {
    saveTheHeartWords.randomElement() ?? "HEART"
}

/// Guess one letter. Returns the new state and what happened.
func hangmanGuess(_ state: HangmanState, letter: Character) -> (HangmanState, HangmanGuessResult) {
    if hangmanIsOver(state) { return (state, .over) }
    // Upper-casing can widen a letter (ß → SS), so check the width
    // before building a Character — Character("SS") would trap.
    let upper = String(letter).uppercased()
    guard upper.count == 1, let ch = upper.first, ("A"..."Z").contains(ch) else { return (state, .invalid) }
    if state.guessed.contains(ch) { return (state, .already) }
    var next = state
    next.guessed.insert(ch)
    if state.word.contains(ch) { return (next, .correct) }
    next.wrong += 1
    return (next, .wrong)
}

/// The word with unguessed letters as blanks, like the site's slots.
func hangmanMaskedWord(_ state: HangmanState) -> String {
    state.word.map { state.guessed.contains($0) ? String($0) : "_" }.joined(separator: " ")
}

func hangmanIsWon(_ state: HangmanState) -> Bool {
    state.word.allSatisfy { state.guessed.contains($0) }
}

func hangmanIsLost(_ state: HangmanState) -> Bool {
    state.wrong >= saveTheHeartMaxWrong
}

func hangmanIsOver(_ state: HangmanState) -> Bool {
    hangmanIsWon(state) || hangmanIsLost(state)
}

/// Wrong guesses, in the order they were made (Set iteration is not
/// ordered, so the view keeps its own guess order for display; this
/// helper is for logic/tests).
func hangmanWrongLetters(_ state: HangmanState) -> [Character] {
    state.guessed.filter { !state.word.contains($0) }
}

func hangmanLivesLeft(_ state: HangmanState) -> Int {
    max(0, saveTheHeartMaxWrong - state.wrong)
}

// MARK: - Our Word (our-word.js)

let ourWordLength = 5
let ourWordMaxGuesses = 6
let ourWordWinTokens = 5

enum OurWordMark { case correct, present, absent }

/// The valid-guess set, built once from the generated word list.
let ourWordValidWords: Set<String> = Set(ourWordValidWordList.split(separator: " ").map(String.init))

func isValidOurWordGuess(_ word: String) -> Bool {
    word.count == ourWordLength && ourWordValidWords.contains(word.lowercased())
}

/// FNV-1a hash, the same as the site: a date always maps to the same
/// word, so Luke and Charlotte get the same puzzle each day.
func ourWordHashString(_ str: String) -> UInt32 {
    var hash: UInt32 = 0x811c9dc5
    for byte in str.utf8 {
        hash ^= UInt32(byte)
        hash = hash &* 0x01000193
    }
    return hash
}

/// The day's word, from a 'YYYY-MM-DD' key.
func pickOurWordForDate(_ dateKey: String) -> String {
    ourWordAnswers[Int(ourWordHashString(dateKey) % UInt32(ourWordAnswers.count))]
}

/// Whole days since the epoch, for streak maths.
func ourWordDayNumber(_ dateKey: String) -> Int {
    let parts = dateKey.split(separator: "-").compactMap { Int($0) }
    guard parts.count == 3 else { return 0 }
    var components = DateComponents()
    components.year = parts[0]; components.month = parts[1]; components.day = parts[2]
    components.timeZone = TimeZone(secondsFromGMT: 0)
    guard let date = Calendar(identifier: .gregorian).date(from: components) else { return 0 }
    return Int(date.timeIntervalSince1970 / 86400)
}

func ourWordIsYesterday(_ prevKey: String?, _ dateKey: String) -> Bool {
    guard let prevKey, !prevKey.isEmpty, !dateKey.isEmpty else { return false }
    return ourWordDayNumber(dateKey) - ourWordDayNumber(prevKey) == 1
}

private let ourWordMonths = ["Jan", "Feb", "Mar", "Apr", "May", "Jun",
                             "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

/// '2026-11-30' -> '30 Nov 2026'.
func formatOurWordDateKey(_ dateKey: String) -> String {
    let parts = dateKey.split(separator: "-")
    guard parts.count == 3, let month = Int(parts[1]), month >= 1, month <= 12,
          let day = Int(parts[2]) else { return dateKey }
    return "\(day) \(ourWordMonths[month - 1]) \(parts[0])"
}

/// Score one guess against the answer, Wordle-style. Repeated letters
/// are capped by how many times they appear in the answer, so a guess
/// with two E's against an answer with one E scores one 'present' at
/// most (after any 'correct' E is counted first).
func evaluateOurWordGuess(_ guess: String, answer: String) -> [OurWordMark] {
    let g = Array(guess.lowercased())
    let a = Array(answer.lowercased())
    var result = Array(repeating: OurWordMark.absent, count: ourWordLength)
    var remaining: [Character: Int] = [:]
    for i in 0..<ourWordLength {
        if g[i] == a[i] {
            result[i] = .correct
        } else {
            remaining[a[i], default: 0] += 1
        }
    }
    for j in 0..<ourWordLength {
        if result[j] == .correct { continue }
        if (remaining[g[j]] ?? 0) > 0 {
            result[j] = .present
            remaining[g[j]]! -= 1
        }
    }
    return result
}

private let ourWordShareTile: [OurWordMark: String] = [.correct: "🟩", .present: "🟨", .absent: "⬜"]

/// The shareable grid, e.g. "Our Word — 30 Nov 2026\n3/6\n🟩🟨⬜⬜⬜\n…".
func buildOurWordShareGrid(guesses: [String], answer: String, dateKey: String) -> String {
    let won = !guesses.isEmpty && guesses.last!.lowercased() == answer.lowercased()
    let score = won ? "\(guesses.count)/\(ourWordMaxGuesses)" : "X/\(ourWordMaxGuesses)"
    var lines = ["Our Word — \(formatOurWordDateKey(dateKey))", score, ""]
    for guess in guesses {
        lines.append(evaluateOurWordGuess(guess, answer: answer).map { ourWordShareTile[$0]! }.joined())
    }
    lines.append("")
    lines.append("💙🩷 Charlotte & Luke")
    return lines.joined(separator: "\n")
}

struct OurWordStreak: Equatable {
    var current: Int = 0
    var best: Int = 0
    var lastWonDate: String? = nil
}

/// A win today: keep the streak going only when yesterday was also a win.
func recordOurWordWin(_ streak: OurWordStreak, dateKey: String) -> OurWordStreak {
    if streak.lastWonDate == dateKey { return streak } // already counted today
    let current = ourWordIsYesterday(streak.lastWonDate, dateKey) ? streak.current + 1 : 1
    return OurWordStreak(current: current, best: max(streak.best, current), lastWonDate: dateKey)
}

/// A loss today breaks the streak.
func recordOurWordLoss(_ streak: OurWordStreak) -> OurWordStreak {
    OurWordStreak(current: 0, best: streak.best, lastWonDate: streak.lastWonDate)
}

// MARK: - Four in a Row (four-in-a-row.js)

let fourRows = 6
let fourCols = 7
let fourWinLength = 4
let fourWinTokens = 5
let fourDrawTokens = 1

let fourDefaultColours: [String: String] = ["Luke": "#2a78a8", "Charlotte": "#e56b9d"]
let fourPlayers: [(name: String, emoji: String)] = [("Luke", "💙"), ("Charlotte", "🩷")]

/// Only a six-digit #rrggbb colour counts as a stored disc colour.
func isValidHex(_ hex: String) -> Bool {
    guard hex.hasPrefix("#"), hex.count == 7 else { return false }
    return hex.dropFirst().allSatisfy { $0.isHexDigit }
}

/// Mix a #rrggbb colour toward white by amount (0 = unchanged,
/// 1 = white), for the light top of a disc's gradient. Nil for invalid input.
func lightenHex(_ hex: String, amount: Double) -> String? {
    guard isValidHex(hex) else { return nil }
    let t = min(1, max(0, amount))
    var out = "#"
    let chars = Array(hex.dropFirst())
    for i in stride(from: 0, to: 6, by: 2) {
        let channel = Int(String(chars[i...i + 1]), radix: 16) ?? 0
        let mixed = Int((Double(channel) + (255 - Double(channel)) * t).rounded())
        out += String(format: "%02x", mixed)
    }
    return out
}

/// A board is ROWS rows of COLS cells; each cell is nil or a player name.
/// Row 0 is the top.
func createFourBoard() -> [[String?]] {
    Array(repeating: Array(repeating: nil as String?, count: fourCols), count: fourRows)
}

/// Lowest empty row in a column (row 0 is the top), or -1 when full.
func fourLowestEmptyRow(_ board: [[String?]], col: Int) -> Int {
    guard col >= 0, col < fourCols else { return -1 }
    for row in stride(from: fourRows - 1, through: 0, by: -1) {
        if board[row][col] == nil { return row }
    }
    return -1
}

/// Drop a disc; returns the row it landed on, or -1 when the column is full.
func fourDropDisc(_ board: inout [[String?]], col: Int, playerName: String) -> Int {
    let row = fourLowestEmptyRow(board, col: col)
    if row < 0 { return -1 }
    board[row][col] = playerName
    return row
}

struct FourWin: Equatable {
    let player: String
    /// (row, col) cells of the winning four.
    let cells: [(Int, Int)]

    static func == (lhs: FourWin, rhs: FourWin) -> Bool {
        lhs.player == rhs.player && lhs.cells.elementsEqual(rhs.cells, by: ==)
    }
}

private let fourDirections = [(0, 1), (1, 0), (1, 1), (1, -1)]

/// The first four-in-a-row found, or nil.
func fourFindWinner(_ board: [[String?]]) -> FourWin? {
    for row in 0..<fourRows {
        for col in 0..<fourCols {
            guard let player = board[row][col] else { continue }
            for (dr, dc) in fourDirections {
                var cells = [(row, col)]
                var ok = true
                for step in 1..<fourWinLength {
                    let r = row + dr * step
                    let c = col + dc * step
                    guard r >= 0, r < fourRows, c >= 0, c < fourCols, board[r][c] == player else {
                        ok = false
                        break
                    }
                    cells.append((r, c))
                }
                if ok { return FourWin(player: player, cells: cells) }
            }
        }
    }
    return nil
}

func fourIsBoardFull(_ board: [[String?]]) -> Bool {
    (0..<fourCols).allSatisfy { fourLowestEmptyRow(board, col: $0) < 0 }
}

/// How long a disc takes to fall, in ms, for a drop of distancePx pixels.
/// Short drops still take a beat so the motion reads; long drops cap out.
func fourFallDurationMs(_ distancePx: Double) -> Int {
    max(220, min(700, Int((distancePx * 1.4).rounded())))
}

// MARK: - Bubble Pop (bubble-pop.html)

// Bubbles rise for 60 seconds; popping one scores (2 during Frenzy,
// else 1) × (1 + combo / 5), where combo is the current pop streak.
// The combo resets when a bubble escapes off the top or the player
// taps empty space. At the end, one love token is earned per bubble popped.
let bubblePopSeconds = 60
let bubblePopFrenzyCost = 5
let bubblePopFrenzySeconds = 10
let bubblePopExtraTimeCost = 3
let bubblePopExtraTimeSeconds = 10

let bubblePopEmojis = ["🫧", "💙", "🩵", "✨", "🩷"]

/// Points for popping one bubble at the given combo and frenzy state.
func bubblePopGain(combo: Int, frenzySecondsLeft: Int) -> Int {
    let multiplier = frenzySecondsLeft > 0 ? 2 : 1
    return multiplier * (1 + combo / 5)
}

/// The site plays a fresh triangle tone at 400 + combo*30 Hz per pop
/// (combo is the streak after the pop, like popSound(combo) in
/// bubble-pop.html).
func bubblePopToneHz(combo: Int) -> Double {
    400 + Double(max(0, combo)) * 30
}

// MARK: - Color Tap (color-tap.html)

// A colour word appears in a different colour. Tap the button matching
// the WORD — not the colour it is written in. 30 seconds, as many as
// you can. Wrong taps do not score — just keep going. Best score is
// kept on this device (localStorage 'color-tap-best' on the site).
let colorTapSeconds = 30

struct TapColor {
    let name: String
    /// Hex of the button / ink colour.
    let hex: String
    /// Text colour on the button.
    let textHex: String
}

let colorTapColors: [TapColor] = [
    TapColor(name: "RED", hex: "#e74c3c", textHex: "#ffffff"),
    TapColor(name: "BLUE", hex: "#3498db", textHex: "#ffffff"),
    TapColor(name: "GREEN", hex: "#2ecc71", textHex: "#ffffff"),
    TapColor(name: "YELLOW", hex: "#f1c40f", textHex: "#123a58"),
]

/// One round: a word and the ink it is written in. The answer is the word.
func nextColorTapRound() -> (word: TapColor, ink: TapColor) {
    (colorTapColors.randomElement()!, colorTapColors.randomElement()!)
}

// MARK: - Ball course (ball-course.js)

/// The site's 12 emoji stickers, in tray order.
let ballCourseStickers: [(id: String, icon: String, name: String)] = [
    ("heart", "🩷", "Heart"),
    ("star", "⭐", "Star"),
    ("moon", "🌙", "Moon"),
    ("music", "🎵", "Music"),
    ("dice", "🎲", "Dice"),
    ("camera", "📷", "Camera"),
    ("lock", "🔐", "Lock"),
    ("trophy", "🏆", "Trophy"),
    ("wave", "🌊", "Wave"),
    ("fire", "🔥", "Fire"),
    ("rainbow", "🌈", "Rainbow"),
    ("question", "❓", "Mystery"),
]

func ballCourseStickerById(_ id: String) -> (id: String, icon: String, name: String)? {
    ballCourseStickers.first { $0.id == id }
}

let ballCourseStickerRadius: Double = 26
let ballCourseMaxBalls = 30
let ballCourseGravity: Double = 0.35
let ballCourseBounceFloor: Double = 0.72
let ballCourseBounceSticker: Double = 0.8
let ballCourseRestVy: Double = 0.7
let ballCourseRestTtlMs: Double = 4000

/// A placed sticker. Positions are normalised 0–1 so the course
/// survives any screen width (the site stores pixels; the course is
/// per device either way, so fractions are the safer native shape).
struct PlacedSticker: Equatable, Codable {
    var uid: Int
    var id: String
    /// Normalised centre, 0–1 across the course area.
    var x: Double
    var y: Double
}

struct CourseBall {
    var x: Double
    var y: Double
    var vx: Double
    var vy: Double
    var r: Double
    var hue: Double
    /// How long (ms) the ball has sat nearly still on the floor.
    var restMs: Double = 0
}

func ballCourseCollideCircle(_ ball: inout CourseBall, cx: Double, cy: Double, cr: Double, bounce: Double) {
    let dx = ball.x - cx
    let dy = ball.y - cy
    let minDist = ball.r + cr
    let distSq = dx * dx + dy * dy
    guard distSq < minDist * minDist, distSq > 0 else { return }
    let dist = distSq.squareRoot()
    let nx = dx / dist
    let ny = dy / dist
    // Push out of the overlap.
    ball.x = cx + nx * minDist
    ball.y = cy + ny * minDist
    // Reflect the velocity along the normal, with the bounce.
    let vel = ball.vx * nx + ball.vy * ny
    guard vel < 0 else { return }
    let j = -(1 + bounce) * vel
    ball.vx += j * nx
    ball.vy += j * ny
}

/// One physics step for one ball. dtMs is the frame time in ms.
func ballCourseStep(_ ball: inout CourseBall, dtMs: Double, width: Double, height: Double, stickers: [(x: Double, y: Double)]) {
    let k = dtMs / 16.666
    ball.vy += ballCourseGravity * k
    ball.vx *= pow(0.999, k)
    ball.x += ball.vx * k
    ball.y += ball.vy * k
    // Walls.
    if ball.x < ball.r { ball.x = ball.r; ball.vx = abs(ball.vx) * ballCourseBounceFloor }
    if ball.x > width - ball.r { ball.x = width - ball.r; ball.vx = -abs(ball.vx) * ballCourseBounceFloor }
    if ball.y < ball.r { ball.y = ball.r; ball.vy = abs(ball.vy) * ballCourseBounceFloor }
    // Floor.
    if ball.y > height - ball.r {
        ball.y = height - ball.r
        if abs(ball.vy) < ballCourseRestVy && abs(ball.vx) < 0.4 {
            ball.vy = 0
            ball.vx *= 0.9
            ball.restMs += dtMs
        } else {
            ball.vy = -abs(ball.vy) * ballCourseBounceFloor
            ball.restMs = 0
        }
    } else {
        ball.restMs = 0
    }
    // Stickers are circles.
    for sticker in stickers {
        ballCourseCollideCircle(&ball, cx: sticker.x, cy: sticker.y, cr: ballCourseStickerRadius, bounce: ballCourseBounceSticker)
    }
    // Ball-to-ball is handled by the caller (pairwise, same as the site).
}

/// Elastic-ish nudge between two overlapping balls, like the site.
func ballCourseCollideBalls(_ a: inout CourseBall, _ b: inout CourseBall) {
    let dx = b.x - a.x
    let dy = b.y - a.y
    let minDist = a.r + b.r
    let distSq = dx * dx + dy * dy
    guard distSq < minDist * minDist, distSq > 0 else { return }
    let dist = distSq.squareRoot()
    let nx = dx / dist
    let ny = dy / dist
    let overlap = (minDist - dist) / 2
    a.x -= nx * overlap; a.y -= ny * overlap
    b.x += nx * overlap; b.y += ny * overlap
    let vel = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny
    guard vel < 0 else { return }
    let j = -vel
    a.vx -= j * nx; a.vy -= j * ny
    b.vx += j * nx; b.vy += j * ny
}

func ballCourseIsResting(_ ball: CourseBall) -> Bool {
    ball.restMs >= ballCourseRestTtlMs
}

// MARK: - Date Night Spinner (date-spinner.js)

struct SpinnerCategory {
    let id: String
    let label: String
    let emoji: String
}

let spinnerCategories: [SpinnerCategory] = [
    SpinnerCategory(id: "all", label: "Anything", emoji: "🎡"),
    SpinnerCategory(id: "home", label: "Cosy at home", emoji: "🏠"),
    SpinnerCategory(id: "out", label: "Out & about", emoji: "🌳"),
    SpinnerCategory(id: "treats", label: "Sweet treats", emoji: "🍦"),
]

struct DateIdea: Equatable, Codable {
    var label: String
    var emoji: String
    var category: String
    var line: String
    var custom: Bool = false
}

let defaultDateIdeas: [DateIdea] = [
    DateIdea(label: "Movie night", emoji: "🍿", category: "home", line: "Popcorn, blankets, and you — perfect night in."),
    DateIdea(label: "Cook together", emoji: "🍳", category: "home", line: "Pick a recipe, make a mess, eat the results."),
    DateIdea(label: "Game night", emoji: "🎲", category: "home", line: "Loser does the dishes. Winner picks the next game."),
    DateIdea(label: "Blanket fort", emoji: "🏰", category: "home", line: "Pillows, fairy lights, and nowhere else to be."),
    DateIdea(label: "Stargazing", emoji: "✨", category: "out", line: "Find the brightest star and name it after us."),
    DateIdea(label: "Walk & talk", emoji: "🚶", category: "out", line: "No destination, just us and a good chat."),
    DateIdea(label: "Picnic", emoji: "🧺", category: "out", line: "Pack snacks, find a sunny spot, stay a while."),
    DateIdea(label: "Sunset watch", emoji: "🌅", category: "out", line: "Golden hour looks even better with you in it."),
    DateIdea(label: "Dessert run", emoji: "🍦", category: "treats", line: "Ice cream tastes better when it is shared."),
    DateIdea(label: "Bubble tea", emoji: "🧋", category: "treats", line: "Two straws, one very large cup."),
]

let maxDateIdeas = 12

func filterDateIdeas(_ ideas: [DateIdea], category: String) -> [DateIdea] {
    guard !category.isEmpty, category != "all" else { return ideas }
    return ideas.filter { $0.category == category }
}

/// Normalise an angle to [0, 360).
func normaliseAngle(_ deg: Double) -> Double {
    ((deg.truncatingRemainder(dividingBy: 360)) + 360).truncatingRemainder(dividingBy: 360)
}

/// Segment size in degrees for a wheel with `count` segments.
func spinnerSegmentSize(_ count: Int) -> Double {
    360 / Double(count)
}

/// Which segment sits under the pointer (at the top of the wheel) when
/// the wheel has been rotated `rotation` degrees clockwise. Segments
/// are drawn clockwise from the top, so segment i covers [i*size, (i+1)*size).
func spinnerSegmentForRotation(_ rotation: Double, count: Int) -> Int {
    let size = spinnerSegmentSize(count)
    let pointerAngle = normaliseAngle(-rotation)
    let index = Int(pointerAngle / size)
    return min(index, count - 1)
}

/// Final rotation (degrees, clockwise) that lands segment `index` under
/// the pointer, after `extraTurns` full spins from `currentRotation`.
func spinnerTargetRotation(currentRotation: Double, index: Int, count: Int, extraTurns: Int = 5) -> Double {
    let size = spinnerSegmentSize(count)
    let centre = (Double(index) + 0.5) * size
    let base = normaliseAngle(-centre)
    let delta = normaliseAngle(base - normaliseAngle(currentRotation))
    return currentRotation + Double(extraTurns) * 360 + delta
}

/// Split a wheel label into at most two lines, breaking at the space
/// nearest the middle, so each line stays short enough to fit inside
/// one segment. Single words come back untouched (truncated to 12 chars).
func splitSpinnerLabel(_ label: String) -> [String] {
    let text = label.trimmingCharacters(in: .whitespaces)
    guard !text.isEmpty else { return [""] }
    if text.count <= 8 { return [text] }
    let mid = Double(text.count) / 2
    var best: String.Index? = nil
    var bestDist = Double.infinity
    for idx in text.indices where text[idx] == " " {
        let d = abs(Double(text.distance(from: text.startIndex, to: idx)) - mid)
        if d < bestDist { bestDist = d; best = idx }
    }
    guard let best else {
        return [text.count > 12 ? String(text.prefix(11)) + "…" : text]
    }
    let first = String(text[..<best]).trimmingCharacters(in: .whitespaces)
    let second = String(text[text.index(after: best)...]).trimmingCharacters(in: .whitespaces)
    guard !first.isEmpty, !second.isEmpty else { return [text] }
    return [first, second].map { $0.count > 12 ? String($0.prefix(11)) + "…" : $0 }
}

func isDuplicateDateIdea(_ ideas: [DateIdea], label: String) -> Bool {
    let wanted = label.trimmingCharacters(in: .whitespaces).lowercased()
    guard !wanted.isEmpty else { return true }
    return ideas.contains { $0.label.trimmingCharacters(in: .whitespaces).lowercased() == wanted }
}

// MARK: - Would you rather (would-you-rather.js)

// One shared question a day for Luke & Charlotte. The same question
// for both of them, picked from the date, so they can compare answers.
// Each picks A or B once a day; when both have picked, the page reveals
// whether they matched. A match earns each of them 2 tokens.
//
// The day's index is the day number modulo the list length, so
// consecutive days walk through the list in order and no question
// repeats within any year.
let wouldYouRatherMatchTokens = 2
let wouldYouRatherMaxStoredDays = 120
let wouldYouRatherHistoryDays = 7

/// The day's question, from a 'YYYY-MM-DD' key.
func pickWouldYouRatherForDate(_ dateKey: String) -> (a: String, b: String) {
    let n = ourWordDayNumber(dateKey)
    let count = wouldYouRatherQuestions.count
    let index = ((n % count) + count) % count
    return wouldYouRatherQuestions[index]
}

/// 'YYYY-MM-DD' for a day number.
func wyrDateKeyForDayNumber(_ n: Int) -> String {
    let date = Date(timeIntervalSince1970: Double(n) * 86400)
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(secondsFromGMT: 0)!
    let c = calendar.dateComponents([.year, .month, .day], from: date)
    return String(format: "%04d-%02d-%02d", c.year ?? 1970, c.month ?? 1, c.day ?? 1)
}

/// One day's picks: person -> 'a' | 'b'. State is days: {dateKey: {person: choice}}.
typealias WyrState = [String: [String: String]]

/// A state read from the server may be missing fields or hold junk;
/// fill the gaps so the screen never breaks. Only the last
/// MAX_STORED_DAYS days are kept.
func normalizeWyrState(_ raw: [String: [String: String]]?, today: String) -> WyrState {
    guard let raw else { return [:] }
    let cutoff = wyrDateKeyForDayNumber(ourWordDayNumber(today) - wouldYouRatherMaxStoredDays)
    var out: WyrState = [:]
    for (key, entry) in raw {
        guard key.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression) != nil else { continue }
        guard key >= cutoff else { continue }
        var clean: [String: String] = [:]
        for person in ["Luke", "Charlotte"] {
            if let choice = entry[person], choice == "a" || choice == "b" {
                clean[person] = choice
            }
        }
        if !clean.isEmpty { out[key] = clean }
    }
    return out
}

func wyrHasPicked(_ entry: [String: String]?, person: String) -> Bool {
    entry?[person] == "a" || entry?[person] == "b"
}

func wyrBothPicked(_ entry: [String: String]?) -> Bool {
    wyrHasPicked(entry, person: "Luke") && wyrHasPicked(entry, person: "Charlotte")
}

/// True when both picked the same option.
func wyrIsMatch(_ entry: [String: String]?) -> Bool {
    wyrBothPicked(entry) && entry?["Luke"] == entry?["Charlotte"]
}

/// How many days in total ended in a match.
func wyrTotalMatches(_ state: WyrState) -> Int {
    state.values.filter { wyrIsMatch($0) }.count
}

/// Consecutive matched days, counting back from today. If today is not
/// a completed match yet, the streak starts from yesterday — today's
/// unanswered question does not break it.
func wyrMatchStreak(_ state: WyrState, todayKey: String) -> Int {
    var n = ourWordDayNumber(todayKey)
    if !wyrIsMatch(state[todayKey]) { n -= 1 }
    var streak = 0
    while wyrIsMatch(state[wyrDateKeyForDayNumber(n)]) {
        streak += 1
        n -= 1
    }
    return streak
}

/// Past days with picks, newest first, skipping today, up to `count`.
func wyrHistoryEntries(_ state: WyrState, todayKey: String, count: Int = wouldYouRatherHistoryDays) -> [(String, [String: String])] {
    state.keys.filter { $0 < todayKey }.sorted(by: >).prefix(count)
        .map { ($0, state[$0] ?? [:]) }
}

/// Friendly line for today's picks so far.
func wyrPickedLine(_ entry: [String: String]?, user: String) -> String {
    let other = user == "Luke" ? "Charlotte" : "Luke"
    guard let entry else { return "Nobody has picked yet today — be the first!" }
    if wyrHasPicked(entry, person: user) && !wyrHasPicked(entry, person: other) {
        return "You picked — now waiting for \(other)…"
    }
    if !wyrHasPicked(entry, person: user) && wyrHasPicked(entry, person: other) {
        return "\(other) already picked — your turn!"
    }
    if wyrBothPicked(entry) {
        return wyrIsMatch(entry) ? "You matched! Great minds think alike 💛"
            : "Opposites today — you picked differently!"
    }
    return "Nobody has picked yet today — be the first!"
}

// MARK: - Fidget balls (ui-bouncy-balls.js)

// Spawning is free and endless: balls keep falling forever, spawning
// never costs tokens. ballCount is just a live-physics cap so phones
// stay smooth — balls are collected at the bottom and new ones keep
// spawning in their place. The site's heap caps at 160 settled balls.
let fidgetMaxLiveBalls = 80
let fidgetMaxPile = 160
let fidgetGravity: Double = 0.22
let fidgetBounce: Double = 0.74
let fidgetWallBounce: Double = 0.72
let fidgetAirDamp: Double = 0.992
let fidgetGroundDamp: Double = 0.86
let fidgetMaxSpeed: Double = 18
let fidgetSpawnMs: Double = 180

struct FidgetBall: Equatable {
    var x: Double
    var y: Double
    var vx: Double
    var vy: Double
    var r: Double
    var hue: Double
    /// True once the ball has settled into the heap at the bottom.
    var settled: Bool = false
}

/// One physics step for a falling fidget ball. dt is the frame time in
/// seconds (the site steps in 4 substeps per frame at 60fps).
func fidgetStep(_ ball: inout FidgetBall, dt: Double, width: Double, floorY: Double) {
    guard !ball.settled else { return }
    let substeps = 4
    let h = dt / Double(substeps)
    for _ in 0..<substeps {
        ball.vy += fidgetGravity * 60 * h
        ball.vy = min(ball.vy, fidgetMaxSpeed)
        ball.vx *= pow(fidgetAirDamp, 60 * h)
        ball.x += ball.vx * 60 * h
        ball.y += ball.vy * 60 * h
        if ball.x < ball.r { ball.x = ball.r; ball.vx = abs(ball.vx) * fidgetWallBounce }
        if ball.x > width - ball.r { ball.x = width - ball.r; ball.vx = -abs(ball.vx) * fidgetWallBounce }
        if ball.y > floorY - ball.r {
            ball.y = floorY - ball.r
            if abs(ball.vy) < 0.6 && abs(ball.vx) < 0.4 {
                ball.vy = 0
                ball.vx *= fidgetGroundDamp
                ball.settled = true
            } else {
                ball.vy = -abs(ball.vy) * fidgetBounce
                ball.vx *= fidgetGroundDamp
            }
        }
    }
}

/// Where a settled ball rests in the heap: compact centred rows at the
/// bottom, at most 24 columns wide, like the site's heap (24 columns,
/// up to six rows high, up to 160 balls).
func fidgetHeapPosition(index: Int, ballRadius: Double, width: Double, floorY: Double) -> (x: Double, y: Double) {
    let columns = 24
    let col = index % columns
    let row = index / columns
    let heapWidth = Double(columns) * ballRadius * 2
    let x = (width - heapWidth) / 2 + (Double(col) + 0.5) * ballRadius * 2
    let y = floorY - ballRadius - Double(row) * ballRadius * 1.7
    return (x, y)
}
