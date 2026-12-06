import Foundation

// Batch 4 logic — pure helpers ported from the Android app's
// logic/*.kt, which ported them from the website's assets/js/*.js.
// No network here; the screens own the fetching. All dates are Perth
// (Australia/Perth), like the website: a "day" is a Perth day.

let togetherSinceKey = "2026-10-26"

/// Together since 26 October 2026, 5:46 pm (milestones.js).
func togetherSinceDate() -> Date {
    dateFromKey(togetherSinceKey) ?? Date()
}

/// Full days from `since` to `now`; before `since` clamps to 0.
func daysTogether(since: Date = togetherSinceDate(), now: Date = Date()) -> Int {
    let calendar = perthCalendar()
    let start = calendar.startOfDay(for: since)
    let end = calendar.startOfDay(for: now)
    return max(0, calendar.dateComponents([.day], from: start, to: end).day ?? 0)
}

func daysTogetherOn(_ dateKey: String) -> Int {
    guard let date = dateFromKey(dateKey) else { return 0 }
    return daysTogether(now: date)
}

// MARK: - Milestones (assets/js/milestones.js)

struct NextMilestone {
    let target: Int
    let inDays: Int
    let date: Date
}

private func milestoneTargets() -> [Int] {
    var targets = [7, 14, 30]
    var d = 50
    while d <= 1000 { targets.append(d); d += 50 }
    var e = 1100
    while e <= 10000 { targets.append(e); e += 100 }
    for y in 1...10 { targets.append(365 * y) }
    return Array(Set(targets)).sorted()
}

/// The next round-number milestone after `days` days together.
func nextMilestone(days: Int, since: Date = togetherSinceDate()) -> NextMilestone? {
    for target in milestoneTargets() where target > days {
        guard let date = perthCalendar().date(byAdding: .day, value: target, to: since) else { continue }
        return NextMilestone(target: target, inDays: target - days, date: date)
    }
    return nil
}

struct MoodStreaks: Equatable {
    let current: Int
    let longest: Int
}

/// Current and longest mood streaks from the days with at least one
/// entry. Current walks back from `today` the way mood.html does:
/// today may still be unlogged, but the streak breaks at the first
/// empty day before today.
func moodStreaks(dateKeys: Set<String>, today: Date = Date()) -> MoodStreaks {
    let calendar = perthCalendar()
    let days = Set(dateKeys.compactMap { dateFromKey($0) }.map { calendar.startOfDay(for: $0) })
    var current = 0
    for i in 0..<400 {
        guard let date = calendar.date(byAdding: .day, value: -i, to: calendar.startOfDay(for: today)) else { break }
        if days.contains(date) {
            current += 1
        } else if i == 0 {
            continue
        } else {
            break
        }
    }
    let sorted = days.sorted()
    var longest = 0
    var run = 0
    var prev: Date? = nil
    for date in sorted {
        if let prev, calendar.dateComponents([.day], from: prev, to: date).day == 1 {
            run += 1
        } else {
            run = 1
        }
        longest = max(longest, run)
        prev = date
    }
    return MoodStreaks(current: current, longest: longest)
}

/// Total mood entries across both people, from the normalised mood map.
func totalMoods(_ moods: [String: [String: [MoodEntry]]]) -> Int {
    moods.values.reduce(0) { $0 + $1.values.reduce(0) { $0 + $1.count } }
}

/// Total calendar events. `events` is { "YYYY-MM-DD": [event, ...] }.
func totalEvents(_ events: [String: [CalendarEvent]]) -> Int {
    events.values.reduce(0) { $0 + $1.count }
}

// MARK: - Achievements (achievements.html)

struct AchievementStats {
    var notes: Int = 0
    var photos: Int = 0
    var games: Int = 0 // discoveries, like the site's top row
    var tokens: Int = 0
    var checkins: Int = 0
    var hasVault: Bool = false
    var days: Int = 0
    var journal: Int = 0
    var moods: Int = 0
}

struct AchievementCheck: Equatable {
    let unlocked: Bool
    let progress: Int
    let total: Int
}

struct AchievementBadge {
    let id: String
    let icon: String
    let name: String
    let desc: String
    let check: (AchievementStats) -> AchievementCheck
}

private func achievementThreshold(_ value: Int, total: Int) -> AchievementCheck {
    AchievementCheck(unlocked: value >= total, progress: min(value, total), total: total)
}

/// The eighteen badges and their conditions are the site's own list,
/// verbatim — same icons, names, descriptions and thresholds. Stats
/// come from the same live sources the site reads: notes, gallery
/// photos, playful-state tokens and finds, bathroom events, the vault,
/// journal entries, and this person's mood days.
let achievementBadges: [AchievementBadge] = [
    AchievementBadge(id: "first-note", icon: "✉️", name: "First words", desc: "Leave your first note") { s in achievementThreshold(s.notes, total: 1) },
    AchievementBadge(id: "note-10", icon: "📝", name: "Chatterbox", desc: "Leave 10 notes") { s in achievementThreshold(s.notes, total: 10) },
    AchievementBadge(id: "note-50", icon: "📖", name: "Novelist", desc: "Leave 50 notes") { s in achievementThreshold(s.notes, total: 50) },
    AchievementBadge(id: "first-photo", icon: "📷", name: "Memory keeper", desc: "Save your first photo") { s in achievementThreshold(s.photos, total: 1) },
    AchievementBadge(id: "photo-10", icon: "🖼️", name: "Album builder", desc: "Save 10 photos") { s in achievementThreshold(s.photos, total: 10) },
    AchievementBadge(id: "first-game", icon: "🎮", name: "Player one", desc: "Play your first game") { s in achievementThreshold(s.games, total: 1) },
    AchievementBadge(id: "game-5", icon: "🏆", name: "Gamer", desc: "Play 5 games") { s in achievementThreshold(s.games, total: 5) },
    AchievementBadge(id: "game-25", icon: "🎯", name: "Champion", desc: "Play 25 games") { s in achievementThreshold(s.games, total: 25) },
    AchievementBadge(id: "token-50", icon: "🪙", name: "Token collector", desc: "Earn 50 tokens") { s in achievementThreshold(s.tokens, total: 50) },
    AchievementBadge(id: "token-200", icon: "💰", name: "Treasure hunter", desc: "Earn 200 tokens") { s in achievementThreshold(s.tokens, total: 200) },
    AchievementBadge(id: "first-checkin", icon: "🚻", name: "Checked in", desc: "Log your first bathroom check-in") { s in achievementThreshold(s.checkins, total: 1) },
    AchievementBadge(id: "safe-created", icon: "🔐", name: "Safe keeper", desc: "Create our safe") { s in
        AchievementCheck(unlocked: s.hasVault, progress: s.hasVault ? 1 : 0, total: 1)
    },
    AchievementBadge(id: "days-7", icon: "📅", name: "One week", desc: "Together for 7 days") { s in achievementThreshold(s.days, total: 7) },
    AchievementBadge(id: "days-30", icon: "🗓️", name: "One month", desc: "Together for 30 days") { s in achievementThreshold(s.days, total: 30) },
    AchievementBadge(id: "days-100", icon: "🌟", name: "Centurion", desc: "Together for 100 days") { s in achievementThreshold(s.days, total: 100) },
    AchievementBadge(id: "first-journal", icon: "📖", name: "Dear diary", desc: "Write your first journal entry") { s in achievementThreshold(s.journal, total: 1) },
    AchievementBadge(id: "first-mood", icon: "💛", name: "Mood logger", desc: "Log your first mood") { s in achievementThreshold(s.moods, total: 1) },
    AchievementBadge(id: "mood-7", icon: "📊", name: "Mood master", desc: "Log moods for 7 days") { s in achievementThreshold(s.moods, total: 7) },
]

func splitAchievements(_ stats: AchievementStats) -> (earned: [AchievementBadge], locked: [AchievementBadge]) {
    var earned: [AchievementBadge] = []
    var locked: [AchievementBadge] = []
    for badge in achievementBadges {
        if badge.check(stats).unlocked { earned.append(badge) } else { locked.append(badge) }
    }
    return (earned, locked)
}

// MARK: - Advent (assets/js/advent.js)

let adventYear = 2026
let adventDoorCount = 25
let adventTokenCap = 50

struct AdventSurprise {
    let day: Int
    let kind: String // tokens | note | do | game
    let tokens: Int
    let title: String
    let text: String
    let link: String
}

/// The 25 surprises, exactly as on the website (SURPRISES).
let adventSurprises: [AdventSurprise] = [
    AdventSurprise(day: 1, kind: "tokens", tokens: 5, title: "Day one! 🎄", text: "The countdown begins — +5 tokens for opening the very first door.", link: ""),
    AdventSurprise(day: 2, kind: "do", tokens: 0, title: "Song swap 🎵", text: "Send each other your favourite song today — the one you would play on repeat.", link: ""),
    AdventSurprise(day: 3, kind: "note", tokens: 0, title: "A little reminder 💛", text: "Ordinary days feel special when you are spending them with your favourite person.", link: ""),
    AdventSurprise(day: 4, kind: "game", tokens: 0, title: "Four in a row 🔴", text: "Play a round of Four in a row together — winner takes the bragging rights.", link: "four-in-a-row.html"),
    AdventSurprise(day: 5, kind: "tokens", tokens: 5, title: "+5 tokens! 🪙", text: "Five days in — +5 tokens for your Love store stash.", link: ""),
    AdventSurprise(day: 6, kind: "do", tokens: 0, title: "Silly selfie 📸", text: "Take a silly selfie together today. Bonus points for the worst face.", link: ""),
    AdventSurprise(day: 7, kind: "note", tokens: 0, title: "Cosy thought ☕", text: "Hot chocolate weather is better when you are sharing it with your favourite person.", link: ""),
    AdventSurprise(day: 8, kind: "game", tokens: 0, title: "Date spinner 🎡", text: "Spin the Date spinner and let it pick your next date.", link: "date-spinner.html"),
    AdventSurprise(day: 9, kind: "do", tokens: 0, title: "Best bit of today 💛", text: "Tell each other your favourite thing about today.", link: ""),
    AdventSurprise(day: 10, kind: "tokens", tokens: 10, title: "+10 tokens! 🪙", text: "Ten days in — +10 tokens. You are doing great at this countdown thing.", link: ""),
    AdventSurprise(day: 11, kind: "note", tokens: 0, title: "Quiet days 💛", text: "You do not need a big occasion. A quiet day together is a good day.", link: ""),
    AdventSurprise(day: 12, kind: "game", tokens: 0, title: "Our Word 🔤", text: "Play today’s Our Word together and compare your guesses.", link: "our-word.html"),
    AdventSurprise(day: 13, kind: "do", tokens: 0, title: "Photo of the day 📷", text: "Pick a photo from today and add it to the gallery, so future-you can find it.", link: ""),
    AdventSurprise(day: 14, kind: "note", tokens: 0, title: "Collectors 💛", text: "Some people collect stamps. You two collect little moments — and this site is full of them.", link: ""),
    AdventSurprise(day: 15, kind: "tokens", tokens: 5, title: "+5 tokens! 🪙", text: "Halfway through the countdown — +5 tokens, just because.", link: ""),
    AdventSurprise(day: 16, kind: "game", tokens: 0, title: "Would you rather 🤔", text: "Answer today’s Would you rather — do you match?", link: "would-you-rather.html"),
    AdventSurprise(day: 17, kind: "do", tokens: 0, title: "Tiny note ✉️", text: "Leave each other a tiny note in Notes — just a line or two.", link: ""),
    AdventSurprise(day: 18, kind: "note", tokens: 0, title: "The best part 🎄", text: "The best part of December is not the presents. It is who you are counting down with.", link: ""),
    AdventSurprise(day: 19, kind: "tokens", tokens: 5, title: "+5 tokens! 🪙", text: "Nearly there now — +5 tokens for the home stretch.", link: ""),
    AdventSurprise(day: 20, kind: "game", tokens: 0, title: "Bubble Pop 🫧", text: "Pop some bubbles together and see who gets the high score.", link: "bubble-pop.html"),
    AdventSurprise(day: 21, kind: "do", tokens: 0, title: "Bucket list 🪣", text: "Pick one thing from the bucket list to do together over the holidays.", link: ""),
    AdventSurprise(day: 22, kind: "note", tokens: 0, title: "Three sleeps 🎄", text: "Three sleeps to go. The countdown is nearly done — but the fun is not.", link: ""),
    AdventSurprise(day: 23, kind: "game", tokens: 0, title: "Ball course 🎢", text: "Build a ball course and race some balls down it.", link: "ball-course.html"),
    AdventSurprise(day: 24, kind: "do", tokens: 0, title: "Next year ✨", text: "Tell each other one thing you are looking forward to next year.", link: ""),
    AdventSurprise(day: 25, kind: "tokens", tokens: 10, title: "Merry Christmas! 🎄", text: "Christmas Day! +10 tokens. Merry Christmas, you two — go enjoy it together.", link: ""),
]

/// The shuffled grid order on the website (GRID_ORDER).
let adventGridOrder: [Int] = [14, 3, 21, 8, 25, 1, 17, 6, 11, 23, 4, 19, 9, 2, 15, 24, 7, 12, 20, 5, 16, 10, 22, 13, 18]

func adventSurpriseForDay(_ day: Int) -> AdventSurprise? {
    adventSurprises.first { $0.day == day }
}

func isValidAdventDay(_ day: Int) -> Bool {
    (1...adventDoorCount).contains(day)
}

func adventComponents(of date: Date) -> DateComponents {
    perthCalendar().dateComponents([.year, .month, .day], from: date)
}

/// A door opens on its day in December and stays open after that.
/// Before December it is locked; after Christmas every door is open.
func isAdventDoorUnlocked(day: Int, now: Date = Date()) -> Bool {
    guard isValidAdventDay(day) else { return false }
    let parts = adventComponents(of: now)
    guard let year = parts.year, let month = parts.month, let dayOfMonth = parts.day else { return false }
    if year > adventYear { return true }
    if year < adventYear { return false }
    if month != 12 { return false }
    return dayOfMonth >= day
}

func isAdventToday(day: Int, now: Date = Date()) -> Bool {
    let parts = adventComponents(of: now)
    return parts.year == adventYear && parts.month == 12 && parts.day == day
}

/// What a locked door says: how long until it opens.
func adventDoorOpensLabel(day: Int, now: Date = Date()) -> String {
    guard isValidAdventDay(day) else { return "Opens \(day) December" }
    let parts = adventComponents(of: now)
    if parts.year == adventYear, parts.month == 12, let dayOfMonth = parts.day, dayOfMonth < day {
        let remaining = day - dayOfMonth
        return remaining == 1 ? "Opens tomorrow" : "Opens in \(remaining) days"
    }
    return "Opens \(day) December"
}

enum AdventDoorState {
    case locked, ready, opened
}

func adventDoorState(day: Int, now: Date = Date(), opened: [Int]) -> AdventDoorState {
    if !isAdventDoorUnlocked(day: day, now: now) { return .locked }
    if opened.contains(day) { return .opened }
    return .ready
}

/// Clean a saved opens list: only real day numbers, sorted, no repeats.
func normalizeAdventOpened(_ raw: [Int]?) -> [Int] {
    guard let raw else { return [] }
    return Array(Set(raw.filter { isValidAdventDay($0) })).sorted()
}

func adventOpenDoor(opened: [Int], day: Int, now: Date = Date()) -> [Int] {
    var clean = normalizeAdventOpened(opened)
    guard isAdventDoorUnlocked(day: day, now: now) else { return clean }
    if !clean.contains(day) { clean.append(day) }
    return clean.sorted()
}

func adventTotalTokens() -> Int {
    adventSurprises.reduce(0) { $0 + ($1.kind == "tokens" ? $1.tokens : 0) }
}

func adventKindEmoji(_ kind: String) -> String {
    switch kind {
    case "tokens": return "🪙"
    case "note": return "💌"
    case "do": return "✨"
    case "game": return "🎮"
    default: return "🎁"
    }
}

// MARK: - Love store (love-store.html)

struct LoveStoreItem: Identifiable {
    let id: String
    let title: String
    let cost: Int
    let desc: String
}

/// Items, costs and descriptions are the site's own list, verbatim.
let loveStoreItems: [LoveStoreItem] = [
    LoveStoreItem(id: "wakeupcall", title: "Wake-up call", cost: 5, desc: "They call to wake you up."),
    LoveStoreItem(id: "goodnightcall", title: "Goodnight call", cost: 5, desc: "They stay on the phone until you sleep."),
    LoveStoreItem(id: "hug", title: "Hug at school", cost: 6, desc: "A real hug next time you see each other."),
    LoveStoreItem(id: "holdhands", title: "Hold hands", cost: 6, desc: "Hold hands while walking at school."),
    LoveStoreItem(id: "walk", title: "Walk together", cost: 7, desc: "Walk together between classes."),
    LoveStoreItem(id: "lunch", title: "Sit together at lunch", cost: 8, desc: "Sit together for the whole lunch."),
    LoveStoreItem(id: "fullday", title: "Full day together", cost: 15, desc: "Hang out together for the whole school day."),
    LoveStoreItem(id: "compliment", title: "Compliment of the day", cost: 5, desc: "One genuine compliment, no take-backs."),
    LoveStoreItem(id: "voice", title: "Voice note", cost: 4, desc: "A short voice note just for you."),
    LoveStoreItem(id: "song", title: "Song of the day", cost: 4, desc: "They send a song that reminds them of you."),
]

func findLoveStoreItem(_ id: String) -> LoveStoreItem? {
    loveStoreItems.first { $0.id == id }
}

/// The store hides morning/goodnight kiss promises from the pending
/// list (love-store.html filters them out: they live on the kiss
/// calendar entries, not here). Same pattern as the site:
/// /(^|\b)(morning|goodnight)\s*kiss(\b|$)/i on the item title.
func isHiddenKissTask(_ itemTitle: String) -> Bool {
    let pattern = "(^|\\b)(morning|goodnight)\\s*kiss(\\b|$)"
    guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else { return false }
    let range = NSRange(itemTitle.startIndex..., in: itemTitle)
    return regex.firstMatch(in: itemTitle, range: range) != nil
}

/// The other person: buying a promise means they owe it.
func lovePromiseAssignee(buyer: String) -> String {
    buyer == "Charlotte" ? "Luke" : "Charlotte"
}

/// Calendar title the site writes when a promise is bought.
func lovePromiseCalendarTitle(itemTitle: String, other: String) -> String {
    "Love promise: \(itemTitle) (for \(other))"
}

// MARK: - Secrets (assets/js/secrets.js)

// Stage 1: finding whispers. Stage 2: solving the riddle.
// Stage 3: catching the starlight. Complete: every whisper + every star.
//
// On the website the whispers and glimmers are faint shimmering spots
// placed over a picture; natively they are tiles in a grid instead —
// same three whispers, same riddle lines, same five glimmers, same
// stages. Progress is saved on this device and mirrored to the server
// best-effort via the question-room 'discover' action, so it stays
// shared between both phones when online.
let secretsWhispers = ["w1", "w2", "w3"]
let secretsStars = ["1", "2", "3", "4", "5"]

let secretsRiddleLines: [String: String] = [
    "w1": "I have no voice, yet I keep every “I love you” ever whispered here.",
    "w2": "I grow each time you look back.",
    "w3": "You cannot hold me, but you carry me everywhere.",
]

let secretsRiddleAnswers = ["memory", "memories"]

func normalizeSecretsGuess(_ value: String) -> String {
    value.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        .filter { $0 >= "a" && $0 <= "z" }
}

func isSecretsRiddleAnswer(_ guess: String) -> Bool {
    let normalized = normalizeSecretsGuess(guess)
    return !normalized.isEmpty && secretsRiddleAnswers.contains { normalizeSecretsGuess($0) == normalized }
}

struct SecretsProgress: Equatable {
    let whispers: Int
    let stars: Int
    let riddleSolved: Bool
    let stage: Int
    let complete: Bool
}

func secretsProgress(found: Set<String>) -> SecretsProgress {
    let whispers = secretsWhispers.filter { found.contains($0) }.count
    let stars = secretsStars.filter { found.contains($0) }.count
    let riddleSolved = found.contains("riddle")
    let stage = whispers < 3 ? 1 : (!riddleSolved ? 2 : 3)
    return SecretsProgress(
        whispers: whispers,
        stars: stars,
        riddleSolved: riddleSolved,
        stage: stage,
        complete: whispers >= 3 && stars >= 5
    )
}

func secretsStageLabel(_ progress: SecretsProgress) -> String {
    if progress.complete { return "All secrets found! 🎉" }
    if progress.stage == 1 { return "Stage 1 of 3 · Find the three hidden whispers" }
    if progress.stage == 2 { return "Stage 2 of 3 · Solve the riddle" }
    return "Stage 3 of 3 · Catch the five glimmers of starlight"
}

func secretsMergeFound(_ found: Set<String>, ids: [String]) -> Set<String> {
    var next = found
    for id in ids where !id.isEmpty { next.insert(id) }
    return next
}

// MARK: - The Grand Journey (assets/js/journey.js)

// Five key words hide on five pages (Hub, Games, Our Story, Calendar,
// Milestones). Solve each page's riddle, collect the word, and the five
// words spell the final message on the Secrets page.
//
// The website shows one clue at a time as a little gold key on each of
// those pages. The native app has no floating key on other screens, so
// the Secrets screen carries all five clues in one place instead —
// same riddles, same answers, same words, same final message.
struct JourneyStop {
    let id: String
    let page: String
    let pageName: String
    let title: String
    let riddle: String
    let hints: [String]
    let answers: [String]
    let word: String
    let next: String
}

let journeyStops: [JourneyStop] = [
    JourneyStop(
        id: "journey-1", page: "index.html", pageName: "Hub",
        title: "Clue 1 of 5 · The Hub",
        riddle: "I tick once a second and count the days since two became \"us\". This trail spells a sentence — and it starts with the person I count those days for. One word: who?",
        hints: [
            "The sentence starts with the person this whole site is about — well, one of the two of you.",
            "One word, three letters, starts with Y.",
        ],
        answers: ["you"], word: "YOU",
        next: "Next clue: where we play games."
    ),
    JourneyStop(
        id: "journey-2", page: "games.html", pageName: "Games",
        title: "Clue 2 of 5 · Games",
        riddle: "Four in a row, a whiteboard full of sums, a ball course built from stickers — ___ you glad we play together?",
        hints: [
            "Say the sentence out loud — the missing word turns it into a question.",
            "Three letters, starts with A.",
        ],
        answers: ["are"], word: "ARE",
        next: "Next clue: where our story lives."
    ),
    JourneyStop(
        id: "journey-3", page: "story.html", pageName: "Our Story",
        title: "Clue 3 of 5 · Our Story",
        riddle: "Every chapter here belongs to two people — and to one heart. Whose heart is it? The one writing this trail.",
        hints: [
            "A little word that means 'belonging to me'.",
            "Two letters, starts with M.",
        ],
        answers: ["my"], word: "MY",
        next: "Next clue: where our plans and dates live."
    ),
    JourneyStop(
        id: "journey-4", page: "calendar.html", pageName: "Calendar",
        title: "Clue 4 of 5 · Calendar",
        riddle: "Shifts and quiet days, plans and dates — of everything on this calendar, which word describes the one I would pick first, every single time?",
        hints: [
            "It's the word for the thing you'd choose above all the others.",
            "Nine letters, starts with F — spelled the Australian way, like the rest of the site.",
        ],
        answers: ["favourite", "favorite"], word: "FAVOURITE",
        next: "Last clue: where our big numbers live."
    ),
    JourneyStop(
        id: "journey-5", page: "milestones.html", pageName: "Milestones",
        title: "Clue 5 of 5 · Milestones",
        riddle: "Days together, streaks and firsts — the best one is still ahead of us. What do you call a big, exciting trip into the unknown?",
        hints: [
            "It starts with A and ends with E.",
            "Nine letters — think treasure maps and uncharted places.",
        ],
        answers: ["adventure"], word: "ADVENTURE",
        next: "That's the last key word — head back to the Secrets page to see what they spell."
    ),
]

let journeyRewardId = "journey"
let journeyFinalMessage: String = journeyStops.map { $0.word }.joined(separator: " ")

func normalizeJourneyAnswer(_ value: String) -> String {
    value.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        .filter { $0 >= "a" && $0 <= "z" }
}

func isJourneyCorrectAnswer(_ stop: JourneyStop, guess: String) -> Bool {
    let normalized = normalizeJourneyAnswer(guess)
    guard !normalized.isEmpty else { return false }
    return stop.answers.contains { normalizeJourneyAnswer($0) == normalized }
}

func journeySolvedCount(_ solved: Set<String>) -> Int {
    journeyStops.filter { solved.contains($0.id) }.count
}

func isJourneyComplete(_ solved: Set<String>) -> Bool {
    journeyStops.allSatisfy { solved.contains($0.id) }
}

/// Key words in trail order; nil where the word hasn't been found yet.
func journeyCollectedWords(_ solved: Set<String>) -> [String?] {
    journeyStops.map { solved.contains($0.id) ? $0.word : nil }
}

func journeyNextUnsolvedStop(_ solved: Set<String>) -> JourneyStop? {
    journeyStops.first { !solved.contains($0.id) }
}

// MARK: - On this day (assets/js/on-this-day.js)

// A look back at real memories from past years: moods from
// /api/question-room?view=mood and photos from /api/gallery. It never
// invents a memory. Same month-day in a past year wins; otherwise the
// most recent past memory, labelled honestly.

struct OnThisDayMood {
    let person: String
    let emoji: String
    let label: String
    let note: String
    let whenText: String
}

struct OnThisDayPhoto {
    let url: String
    let name: String
    let uploadedBy: String
    let whenText: String
}

struct OnThisDay {
    let kind: String // "same-day" | "recent" | "none"
    let heading: String
    let moods: [OnThisDayMood]
    let photo: OnThisDayPhoto?
}

/// Honest, human label for when a past date was, relative to today.
/// Same port as describeWhen in on-this-day.js.
func describeWhen(date: Date, today: Date = Date()) -> String {
    let calendar = perthCalendar()
    let dateDay = calendar.startOfDay(for: date)
    let todayDay = calendar.startOfDay(for: today)
    if dateDay == todayDay { return "today" }
    let dateParts = calendar.dateComponents([.year, .month, .day], from: dateDay)
    let todayParts = calendar.dateComponents([.year, .month, .day], from: todayDay)
    if dateParts.month == todayParts.month, dateParts.day == todayParts.day,
       let dateYear = dateParts.year, let todayYear = todayParts.year, dateYear < todayYear {
        let years = todayYear - dateYear
        return years == 1 ? "a year ago today" : "\(years) years ago today"
    }
    guard let diffDays = calendar.dateComponents([.day], from: dateDay, to: todayDay).day else { return "" }
    if diffDays == 1 { return "yesterday" }
    if (2...6).contains(diffDays) { return "\(diffDays) days ago" }
    if (7...13).contains(diffDays) { return "last week" }
    if (14...59).contains(diffDays) { return "\((diffDays + 3) / 7) weeks ago" }
    if (60...364).contains(diffDays) {
        let months = (diffDays + 15) / 30
        return months <= 1 ? "last month" : "\(months) months ago"
    }
    let years = diffDays / 365
    if years == 1 { return "last year" }
    if years == 2 { return "\(years) years ago" }
    let monthNames = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
    guard let month = dateParts.month, let day = dateParts.day, let year = dateParts.year else { return "" }
    return "on \(day) \(monthNames[month - 1]) \(year)"
}

private struct OnThisDayMoodFlat {
    let person: String
    let date: Date
    let dateKey: String
    let entry: MoodEntry
}

private struct OnThisDayPhotoFlat {
    let date: Date
    let url: String
    let name: String
    let uploadedBy: String
}

func pickOnThisDay(
    moods: [String: [String: [MoodEntry]]],
    photos: [ResolvedPhoto],
    today: Date = Date()
) -> OnThisDay {
    let calendar = perthCalendar()
    let todayDay = calendar.startOfDay(for: today)
    let todayParts = calendar.dateComponents([.month, .day], from: todayDay)
    let monthDay = String(format: "%02d-%02d", todayParts.month ?? 0, todayParts.day ?? 0)

    let moodList: [OnThisDayMoodFlat] = moods.flatMap { (person, byDate) in
        byDate.flatMap { (dateKey, entries) in
            guard let date = dateFromKey(dateKey) else { return [] as [OnThisDayMoodFlat] }
            return entries.filter { !$0.mood.isEmpty }
                .map { OnThisDayMoodFlat(person: person, date: date, dateKey: dateKey, entry: $0) }
        }
    }
    .filter { $0.date < todayDay }
    .sorted { $0.date > $1.date }

    let photoList: [OnThisDayPhotoFlat] = photos.compactMap { resolved in
        guard !resolved.thumbUrl.isEmpty else { return nil }
        let photo = resolved.photo
        guard let date = parseISODate(photo.uploadedAt) else { return nil }
        return OnThisDayPhotoFlat(date: date, url: resolved.thumbUrl, name: photo.name, uploadedBy: photo.uploadedByName)
    }
    .filter { $0.date < todayDay }
    .sorted { $0.date > $1.date }

    func monthDayOf(_ date: Date) -> String {
        let parts = calendar.dateComponents([.month, .day], from: date)
        return String(format: "%02d-%02d", parts.month ?? 0, parts.day ?? 0)
    }

    let sameDayMoods = moodList.filter { $0.dateKey.dropFirst(5) == monthDay }
    let sameDayPhotos = photoList.filter { monthDayOf($0.date) == monthDay }

    if !sameDayMoods.isEmpty || !sameDayPhotos.isEmpty {
        let chosenDate = !sameDayMoods.isEmpty ? sameDayMoods[0].date : sameDayPhotos[0].date
        let heading = describeWhen(date: chosenDate, today: today)
        var byPerson: [String: OnThisDayMood] = [:]
        var order: [String] = []
        for item in sameDayMoods where item.date == chosenDate {
            guard byPerson[item.person] == nil else { continue }
            byPerson[item.person] = OnThisDayMood(
                person: item.person,
                emoji: item.entry.mood,
                label: moodLabel(item.entry.mood),
                note: item.entry.note,
                whenText: heading
            )
            order.append(item.person)
        }
        let photo = sameDayPhotos.first.map {
            OnThisDayPhoto(url: $0.url, name: $0.name, uploadedBy: $0.uploadedBy, whenText: describeWhen(date: $0.date, today: today))
        }
        return OnThisDay(kind: "same-day", heading: heading, moods: order.compactMap { byPerson[$0] }, photo: photo)
    }

    if moodList.isEmpty && photoList.isEmpty {
        return OnThisDay(kind: "none", heading: "", moods: [], photo: nil)
    }

    var recentMoods: [OnThisDayMood] = []
    if let first = moodList.first {
        let latestDate = first.date
        var seen: Set<String> = []
        for item in moodList {
            guard item.date == latestDate else { break }
            guard seen.insert(item.person).inserted else { continue }
            recentMoods.append(OnThisDayMood(
                person: item.person,
                emoji: item.entry.mood,
                label: moodLabel(item.entry.mood),
                note: item.entry.note,
                whenText: describeWhen(date: item.date, today: today)
            ))
        }
    }
    let photo = photoList.first.map {
        OnThisDayPhoto(url: $0.url, name: $0.name, uploadedBy: $0.uploadedBy, whenText: describeWhen(date: $0.date, today: today))
    }
    return OnThisDay(kind: "recent", heading: "A look back", moods: recentMoods, photo: photo)
}

/// Parse an ISO-8601 timestamp (with or without fractional seconds).
func parseISODate(_ value: String) -> Date? {
    let parser = ISO8601DateFormatter()
    parser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    if let date = parser.date(from: value) { return date }
    return ISO8601DateFormatter().date(from: value)
}

// MARK: - Photo of the day (assets/js/photo-of-the-day.js)

// One gallery photo per day, picked deterministically from the date so
// both devices see the SAME photo on the same day. The pick hashes the
// local date key ("YYYY-MM-DD") — never random, so it cannot drift.

private func hashDateKey(_ key: String) -> UInt32 {
    // FNV-1a, 32-bit.
    var hash: UInt32 = 0x811c9dc5
    for byte in key.utf8 {
        hash ^= UInt32(byte)
        hash = hash &* 0x01000193
    }
    return hash
}

func pickPhotoOfTheDay(photos: [ResolvedPhoto], dateKey: String) -> ResolvedPhoto? {
    var seen: Set<String> = []
    let list = photos
        .filter { !$0.fullUrl.isEmpty && !$0.photo.id.isEmpty && seen.insert($0.photo.id).inserted }
        .sorted { $0.photo.id < $1.photo.id }
    guard !list.isEmpty else { return nil }
    return list[Int(hashDateKey(dateKey) % UInt32(list.count))]
}

/// When a photo was taken/uploaded: uploadedAt, else the 13-digit stamp
/// in its name.
func photoOfTheDayDate(_ photo: ResolvedPhoto) -> Date? {
    let uploadedAt = photo.photo.uploadedAt
    if !uploadedAt.isEmpty, let date = parseISODate(uploadedAt) {
        return perthCalendar().startOfDay(for: date)
    }
    let name = photo.photo.name
    if let range = name.range(of: #"^(\d{13})-"#, options: .regularExpression),
       let stamp = Double(name[range].dropLast()) {
        return Date(timeIntervalSince1970: stamp / 1000)
    }
    return nil
}

func formatPhotoDayDate(_ date: Date?) -> String {
    guard let date else { return "" }
    let formatter = DateFormatter()
    formatter.calendar = perthCalendar()
    formatter.timeZone = perthTimeZone
    formatter.locale = Locale(identifier: "en_AU")
    formatter.dateFormat = "d MMM yyyy"
    return formatter.string(from: date)
}

func photoDayAlbumLabel(_ album: String) -> String {
    switch album {
    case "Old Photos": return "Older photos"
    case "General": return "Our memories"
    default: return album
    }
}

/// Caption the site shows under the photo of the day.
func photoDayCaption(_ photo: ResolvedPhoto) -> String {
    if !photo.photo.caption.isEmpty { return photo.photo.caption }
    let album = photo.photo.album
    return album.isEmpty ? "Our photo of the day" : "From \(photoDayAlbumLabel(album))"
}

// MARK: - Our Story (assets/js/story.js)

// Our Story is a timeline built live from real data — timeline
// moments, calendar events, one mood marker per month, gallery photos,
// and fixed milestones. Nothing is invented: a source with no data
// simply contributes no entries.

struct StoryEntry: Equatable {
    let id: String
    let kind: String // milestone | moment | event | photo | mood
    let date: Date
    let dateKey: String
    let time: String?
    let title: String
    let body: String
    let photo: String?
    let emoji: String
    let author: String
    let comingUp: Bool
}

struct StoryMonth {
    let key: String
    let label: String
    let entries: [StoryEntry]
}

// The story shows moments we shared — not calls, quiet days, work
// shifts, test events, chores or admin (story.js SKIP_TITLE_PATTERNS).
private let storySkipTitlePatterns = ["job", "^test", "wash hair", "eu\\.org"]

func isStoryCalendarEvent(_ event: CalendarEvent) -> Bool {
    let title = event.title.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !title.isEmpty else { return false }
    if event.kind == "whatsapp-call" { return false }
    if event.quietDay { return false }
    if event.specialDate { return false }
    for pattern in storySkipTitlePatterns {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: .caseInsensitive) else { continue }
        if regex.firstMatch(in: title, range: NSRange(title.startIndex..., in: title)) != nil {
            return false
        }
    }
    return true
}

private func storyValidTime(_ value: String) -> String? {
    let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
    let parts = trimmed.split(separator: ":")
    guard parts.count >= 2,
          let hours = Int(parts[0]), let minutes = Int(parts[1].prefix(2)),
          (0...23).contains(hours), (0...59).contains(minutes) else { return nil }
    return String(format: "%02d:%02d", hours, minutes)
}

/// Next occurrence of a yearly "MM-DD" date. If it is today, that is
/// the occurrence.
func storyNextOccurrence(monthDay: String, now: Date = Date()) -> Date? {
    let parts = monthDay.split(separator: "-")
    guard parts.count == 2, let month = Int(parts[0]), let day = Int(parts[1]) else { return nil }
    let calendar = perthCalendar()
    let nowParts = calendar.dateComponents([.year], from: now)
    guard let year = nowParts.year else { return nil }
    var components = DateComponents(year: year, month: month, day: day)
    guard var at = calendar.date(from: components) else { return nil }
    if at < calendar.startOfDay(for: now) {
        components.year = year + 1
        guard let next = calendar.date(from: components) else { return nil }
        at = next
    }
    return at
}

struct StoryMoodMarker {
    let dateKey: String
    let date: Date
    let person: String
    let entry: MoodEntry
}

/// One marker per month: the earliest mood entry that month, from
/// either person.
func firstMoodPerMonth(_ moodsByPerson: [String: [String: [MoodEntry]]]) -> [StoryMoodMarker] {
    var byMonth: [String: StoryMoodMarker] = [:]
    for (person, byDate) in moodsByPerson {
        for (dateKey, list) in byDate {
            guard let date = dateFromKey(dateKey), let first = list.first else { continue }
            let monthKey = String(dateKey.prefix(7))
            let candidate = StoryMoodMarker(dateKey: dateKey, date: date, person: person, entry: first)
            if let current = byMonth[monthKey] {
                if date < current.date { byMonth[monthKey] = candidate }
            } else {
                byMonth[monthKey] = candidate
            }
        }
    }
    return byMonth.keys.sorted().compactMap { byMonth[$0] }
}

struct StoryInput {
    var moments: [TimelineMoment] = []
    var calendarEvents: [String: [CalendarEvent]] = [:]
    var moodsByPerson: [String: [String: [MoodEntry]]] = [:]
    var photos: [GalleryPhoto] = []
    var now: Date = Date()
}

/// Merge every source into one dated list, oldest first.
func buildStoryEntries(_ input: StoryInput) -> [StoryEntry] {
    let now = input.now
    let todayDay = perthCalendar().startOfDay(for: now)
    var entries: [StoryEntry] = []
    var photosById: [String: GalleryPhoto] = [:]
    for photo in input.photos where photosById[photo.id] == nil {
        photosById[photo.id] = photo
    }

    for moment in input.moments {
        guard let date = dateFromKey(moment.date), !moment.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { continue }
        var photoUrl = moment.photo.trimmingCharacters(in: .whitespacesAndNewlines)
        if photoUrl.isEmpty, let ref = moment.photoRef, let galleryPhoto = photosById[ref.id] {
            photoUrl = galleryPhoto.fullUrl.isEmpty ? galleryPhoto.url : galleryPhoto.fullUrl
        }
        entries.append(StoryEntry(
            id: "moment-\(moment.id.isEmpty ? moment.title : moment.id)",
            kind: "moment", date: date, dateKey: perthDateKey(date), time: nil,
            title: moment.title.trimmingCharacters(in: .whitespacesAndNewlines),
            body: moment.body.trimmingCharacters(in: .whitespacesAndNewlines),
            photo: photoUrl.isEmpty ? nil : photoUrl, emoji: "🌅",
            author: moment.author, comingUp: false
        ))
    }

    for (dateKey, events) in input.calendarEvents {
        guard let date = dateFromKey(dateKey) else { continue }
        for event in events where isStoryCalendarEvent(event) {
            entries.append(StoryEntry(
                id: "event-\(event.id ?? "\(dateKey)-\(event.title)")",
                kind: "event", date: date, dateKey: dateKey,
                time: storyValidTime(event.startTime.isEmpty ? event.time : event.startTime),
                title: event.title.trimmingCharacters(in: .whitespacesAndNewlines),
                body: "", photo: nil, emoji: "📅",
                author: event.author, comingUp: date > todayDay
            ))
        }
    }

    for marker in firstMoodPerMonth(input.moodsByPerson) {
        let label = moodLabel(marker.entry.mood)
        entries.append(StoryEntry(
            id: "mood-\(marker.dateKey)",
            kind: "mood", date: marker.date, dateKey: marker.dateKey, time: nil,
            title: marker.person + " felt " + marker.entry.mood + (label.isEmpty ? "" : " · \(label)"),
            body: marker.entry.note.trimmingCharacters(in: .whitespacesAndNewlines),
            photo: nil, emoji: marker.entry.mood,
            author: marker.person, comingUp: false
        ))
    }

    for photo in input.photos {
        guard let uploaded = parseISODate(photo.uploadedAt) else { continue }
        let date = perthCalendar().startOfDay(for: uploaded)
        let url = photo.url.isEmpty ? photo.fullUrl : photo.url
        entries.append(StoryEntry(
            id: "photo-\(photo.id.isEmpty ? (photo.name.isEmpty ? perthDateKey(date) : photo.name) : photo.id)",
            kind: "photo", date: date, dateKey: perthDateKey(date), time: nil,
            title: (photo.caption.isEmpty ? photo.name : photo.caption).trimmingCharacters(in: .whitespacesAndNewlines).ifEmpty("A photo"),
            body: "", photo: url.isEmpty ? nil : url, emoji: "📷",
            author: photo.uploadedByName, comingUp: false
        ))
    }

    // Fixed milestones. "Together since" is only added when no entry
    // already marks that day (the "We started Dating" moment does).
    if !entries.contains(where: { $0.dateKey == togetherSinceKey }) {
        entries.append(StoryEntry(
            id: "milestone-together", kind: "milestone",
            date: togetherSinceDate(), dateKey: togetherSinceKey, time: nil,
            title: "We started dating", body: "Together since 26 October 2026.",
            photo: nil, emoji: "💛", author: "", comingUp: false
        ))
    }
    for (id, monthDay, title, emoji) in [
        ("milestone-birthday", "03-09", "Charlotte’s birthday", "🎂"),
        ("milestone-anniversary", "10-26", "Our anniversary", "💛"),
    ] {
        guard let at = storyNextOccurrence(monthDay: monthDay, now: now) else { continue }
        entries.append(StoryEntry(
            id: id, kind: "milestone", date: at, dateKey: perthDateKey(at), time: nil,
            title: title, body: "", photo: nil, emoji: emoji,
            author: "", comingUp: at > todayDay
        ))
    }

    let kindRank = ["milestone": 0, "moment": 1, "event": 2, "photo": 3, "mood": 4]
    return entries.sorted {
        if $0.date != $1.date { return $0.date < $1.date }
        if ($0.time ?? "") != ($1.time ?? "") { return ($0.time ?? "") < ($1.time ?? "") }
        if (kindRank[$0.kind] ?? 9) != (kindRank[$1.kind] ?? 9) { return (kindRank[$0.kind] ?? 9) < (kindRank[$1.kind] ?? 9) }
        return $0.title < $1.title
    }
}

/// Group entries under month headings, oldest month first.
func groupStoryEntriesByMonth(_ entries: [StoryEntry]) -> [StoryMonth] {
    var groups: [String: [StoryEntry]] = [:]
    var order: [String] = []
    for entry in entries {
        let key = String(entry.dateKey.prefix(7))
        if groups[key] == nil { order.append(key) }
        groups[key, default: []].append(entry)
    }
    return order.map { key in
        StoryMonth(key: key, label: formatMonthYear(key), entries: groups[key] ?? [])
    }
}

private func formatMonthYear(_ key: String) -> String {
    let parts = key.split(separator: "-")
    guard parts.count == 2, let year = Int(parts[0]), let month = Int(parts[1]),
          (1...12).contains(month) else { return key }
    let monthNames = ["January", "February", "March", "April", "May", "June",
                      "July", "August", "September", "October", "November", "December"]
    return "\(monthNames[month - 1]) \(year)"
}

/// "Luke & Charlotte — together since 26 Oct 2026, 32 days and counting 💛"
func buildStoryShareText(now: Date = Date(), momentCount: Int = 0) -> String {
    let days = daysTogether(now: now)
    var text = "Luke & Charlotte — together since 26 Oct 2026, \(days) day\(days == 1 ? "" : "s") and counting 💛"
    if momentCount > 0 {
        text += " · \(momentCount) moment\(momentCount == 1 ? "" : "s") in our story"
    }
    return text
}

// MARK: - Watch together (assets/js/watch-together.js)

// The shared queue and now-playing state live behind
// /api/watch-together. Sync is approximate: each side polls the shared
// state and nudges its own player towards it.

/// Pull a YouTube video id out of a watch, short, shorts, embed or live
/// URL, or a bare id.
func parseYouTubeId(_ input: String) -> String? {
    let raw = input.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !raw.isEmpty else { return nil }
    let idPattern = "^[A-Za-z0-9_-]{11}$"
    func isId(_ value: String) -> Bool {
        value.range(of: idPattern, options: .regularExpression) != nil
    }
    if isId(raw) { return raw }
    guard let url = URL(string: raw),
          let host = url.host?.lowercased().replacingOccurrences(of: "www.", with: "") else { return nil }
    let pathParts = url.pathComponents.filter { $0 != "/" }
    if host == "youtu.be" {
        let first = pathParts.first ?? ""
        return isId(first) ? first : nil
    }
    if host == "youtube.com" || host == "m.youtube.com" || host.hasSuffix(".youtube.com") {
        if let components = URLComponents(string: raw),
           let queryId = components.queryItems?.first(where: { $0.name == "v" })?.value,
           isId(queryId) {
            return queryId
        }
        let first = pathParts.first ?? ""
        let second = pathParts.dropFirst().first ?? ""
        if (first == "shorts" || first == "embed" || first == "live") && isId(second) {
            return second
        }
    }
    return nil
}

func watchThumbnailUrl(_ videoId: String) -> String {
    "https://i.ytimg.com/vi/\(videoId)/hqdefault.jpg"
}

func watchUrl(_ videoId: String) -> String {
    "https://www.youtube.com/watch?v=\(videoId)"
}

/// A watch URL that starts at `positionSeconds` (`t=Ns`), so opening
/// a video we are already part-way through lands near the shared spot
/// instead of at 0:00. The YouTube app honours the `t` parameter on a
/// watch URL. No `t` is added at 0 or below — that is just [watchUrl].
func watchUrlAt(videoId: String, positionSeconds: Double) -> String {
    let seconds = max(0, Int(positionSeconds))
    return seconds <= 0 ? watchUrl(videoId) : "https://www.youtube.com/watch?v=\(videoId)&t=\(seconds)s"
}

/// The `youtube://` deep link that opens the YouTube app at the same
/// spot. Nil when the app is not installed (checked with canOpenURL).
func watchAppUrl(videoId: String, positionSeconds: Double) -> URL? {
    let seconds = max(0, Int(positionSeconds))
    let suffix = seconds <= 0 ? "" : "&t=\(seconds)s"
    return URL(string: "youtube://watch?v=\(videoId)\(suffix)")
}

let watchPollActiveMs = 5_000
let watchPollPausedMs = 15_000
let watchPollIdleMs = 30_000

/// How long to wait before the next queue/sync poll, in ms. Playing on
/// either side stays fast; a loaded but paused video polls slower;
/// nothing playing polls slowest.
func watchPollDelayMs(isPlaying: Bool, hasVideo: Bool) -> Int {
    if isPlaying { return watchPollActiveMs }
    if hasVideo { return watchPollPausedMs }
    return watchPollIdleMs
}

struct NowPlayingState {
    let videoId: String
    let state: String
    let position: Double
    let updatedAt: String
}

/// Where a follower's player should be, given the shared now-playing
/// state and the current time. Playing: the stored position plus the
/// time since the state was written. Paused: the stored position.
/// Returns nil when there is nothing playing.
func watchSyncPosition(nowPlaying: NowPlayingState?, now: Date = Date()) -> Double? {
    guard let nowPlaying, !nowPlaying.videoId.isEmpty else { return nil }
    let position = max(0, nowPlaying.position)
    guard nowPlaying.state == "playing" else { return position }
    guard let updatedAt = parseISODate(nowPlaying.updatedAt) else { return position }
    return max(0, position + now.timeIntervalSince(updatedAt))
}

/// Split an array into chunks of `size`, for the 50-at-a-time
/// Google Photos batchGet calls.
func chunked<T>(_ array: [T], into size: Int) -> [[T]] {
    stride(from: 0, to: array.count, by: size).map {
        Array(array[$0..<Swift.min($0 + size, array.count)])
    }
}

private extension String {
    func ifEmpty(_ fallback: String) -> String {
        isEmpty ? fallback : self
    }
}
