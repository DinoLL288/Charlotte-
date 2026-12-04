import Foundation

// Plant stages — the stage list in assets/js/plant.js, and
// logic/PlantStage.kt in the Android app. Total waters -> stage.

struct PlantStageInfo {
    let at: Int
    let emoji: String
    let name: String
    let blurb: String
}

let plantStages: [PlantStageInfo] = [
    PlantStageInfo(at: 0, emoji: "🌱", name: "A tiny seed", blurb: "Just planted, waiting for its first drink."),
    PlantStageInfo(at: 1, emoji: "🌱", name: "First sprout", blurb: "A little green shoot poking out. Hello, world!"),
    PlantStageInfo(at: 3, emoji: "🌿", name: "Little leaves", blurb: "Leaves! It is officially a plant now."),
    PlantStageInfo(at: 6, emoji: "🪴", name: "Growing strong", blurb: "Standing tall in its pot, soaking up the love."),
    PlantStageInfo(at: 10, emoji: "🌷", name: "First buds", blurb: "Something is blooming. Can you see it?"),
    PlantStageInfo(at: 15, emoji: "🌸", name: "In full bloom", blurb: "Flowers! All that watering paid off."),
    PlantStageInfo(at: 25, emoji: "🌻", name: "Tall and sunny", blurb: "A happy sunflower, taller than both of us (almost)."),
]

/// Which stage a number of waters puts the plant in, plus the next
/// stage (nil once it is fully grown) and progress toward it, 0–1.
func plantStageFor(totalWaters: Int) -> (stage: PlantStageInfo, next: PlantStageInfo?, progress: Double) {
    let total = max(0, totalWaters)
    var index = 0
    for i in plantStages.indices where total >= plantStages[i].at {
        index = i
    }
    let stage = plantStages[index]
    let next = index + 1 < plantStages.count ? plantStages[index + 1] : nil
    let progress = next.map { Double(total - stage.at) / Double($0.at - stage.at) } ?? 1
    return (stage, next, progress)
}

/// Waters still needed to reach the next stage, or nil at the top.
func watersToNextStage(totalWaters: Int) -> Int? {
    let next = plantStages.map { $0.at }.first { $0 > totalWaters }
    return next.map { $0 - totalWaters }
}

/// Has this person already watered today (Perth date)?
func plantWateredToday(_ plant: PlantResponse, user: String, today: String = perthDateKey()) -> Bool {
    plant.lastWatered[user] == today
}

/// "3 Dec 2026, 2:15 PM" (Perth) from a log entry's ISO timestamp.
func formatWaterLogTime(_ at: String) -> String {
    let parser = ISO8601DateFormatter()
    parser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    let date = parser.date(from: at) ?? ISO8601DateFormatter().date(from: at)
    guard let date else { return at }
    let formatter = DateFormatter()
    formatter.calendar = perthCalendar()
    formatter.timeZone = perthTimeZone
    formatter.locale = Locale(identifier: "en_AU")
    formatter.amSymbol = "AM"
    formatter.pmSymbol = "PM"
    formatter.dateFormat = "d MMM yyyy, h:mm a"
    return formatter.string(from: date)
}
