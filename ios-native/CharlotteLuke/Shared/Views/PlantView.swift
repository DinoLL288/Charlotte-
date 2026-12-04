import SwiftUI

// Our plant — plant.html, ported the way the Android app did it
// (PlantScreen.kt): the shared plant's stage and growth, the Water
// button (same endpoint as the site's Water button — once per person
// per Perth day), the watering history, and renaming.
//
// The plant never wilts and never dies: if nobody waters it for a
// while it just waits patiently. No guilt, no pressure.
@MainActor
final class PlantViewModel: ObservableObject {
    @Published var plant: PlantResponse? = nil
    @Published var loading = true
    @Published var error: String? = nil
    @Published var status: String? = nil

    private let api = ApiClient.shared
    private let user: String

    init(user: String) {
        self.user = user
    }

    func load() async {
        loading = true
        defer { loading = false }
        do {
            plant = try await api.plant()
            error = nil
        } catch {
            self.error = "Could not load the plant."
        }
    }

    func water() async {
        do {
            plant = try await api.waterPlant(user: user)
            status = "Watered! The plant says thank you. 💧"
        } catch let error as ApiError {
            // The server answers 400 when they already watered today.
            status = error.localizedDescription
        } catch {
            status = "Could not water the plant."
        }
    }

    func rename(to name: String) async -> Bool {
        do {
            plant = try await api.renamePlant(name: name, user: user)
            status = "Renamed!"
            return true
        } catch {
            status = "Could not rename the plant."
            return false
        }
    }
}

@MainActor
struct PlantView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: PlantViewModel

    @State private var newName = ""
    @State private var watering = false
    @State private var renaming = false

    init(user: String) {
        _model = StateObject(wrappedValue: PlantViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }
    private var other: String { user == "Luke" ? "Charlotte" : "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Water it together",
                    title: "Our plant",
                    subtitle: "Water it together and watch it grow."
                )

                VStack(alignment: .leading, spacing: 16) {
                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else if let plant = model.plant {
                        plantCard(plant)
                        historyCard(plant)
                        renameCard
                    }

                    StatusText(text: model.status)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.load() }
        .refreshable { await model.load() }
    }

    private func plantCard(_ plant: PlantResponse) -> some View {
        let (stage, next, progress) = plantStageFor(totalWaters: plant.totalWaters)
        let wateredToday = plantWateredToday(plant, user: user)
        let otherWateredToday = plantWateredToday(plant, user: other)
        return SiteCard {
            VStack(spacing: 12) {
                Text(stage.emoji).font(.system(size: 56))
                if !plant.name.isEmpty {
                    Text(plant.name).font(.siteTitle2).foregroundColor(Site.navyHeading)
                }
                Text(stage.name).font(.headline).foregroundColor(Site.navyHeading)
                Text(stage.blurb).foregroundColor(Site.muted).multilineTextAlignment(.center)
                if let next {
                    Text("\(watersToNextStage(totalWaters: plant.totalWaters) ?? 0) more waters to \(next.name)")
                        .foregroundColor(Site.muted)
                } else {
                    Text("Fully grown — tall and sunny! 🌻").foregroundColor(Site.muted)
                }
                ProgressView(value: progress)
                    .tint(Site.blue)
                Text("\(plant.totalWaters) waters so far · Planted \(plant.plantedAt)")
                    .font(.caption)
                    .foregroundColor(Site.muted)

                Divider()

                Text(wateredToday ? "Watered today ✓" : "Ready for water")
                    .font(.headline)
                    .foregroundColor(Site.navyHeading)
                if wateredToday {
                    Text("\(user) watered today — \(other), your turn!")
                        .foregroundColor(Site.muted)
                        .multilineTextAlignment(.center)
                } else if otherWateredToday {
                    Text("\(other) watered today already — now it's your turn!")
                        .foregroundColor(Site.muted)
                        .multilineTextAlignment(.center)
                }
                SiteButton(title: wateredToday ? "Watered today ✓" : (watering ? "Watering…" : "💧 Water the plant"), isEnabled: !wateredToday && !watering) {
                    Task {
                        watering = true
                        defer { watering = false }
                        await model.water()
                    }
                }
            }
            .frame(maxWidth: .infinity)
        }
    }

    private func historyCard(_ plant: PlantResponse) -> some View {
        let log = plant.log.reversed()
        return SiteCard {
            VStack(alignment: .leading, spacing: 10) {
                Text("Watering history").font(.siteTitle3).foregroundColor(Site.navyHeading)
                if log.isEmpty {
                    Text("No waterings yet — be the first!").foregroundColor(Site.muted)
                } else {
                    Text("\(plant.totalWaters) waterings so far")
                        .font(.caption)
                        .foregroundColor(Site.muted)
                    ForEach(Array(log.prefix(30)), id: \.at) { entry in
                        HStack {
                            Text("💧 \(entry.by.isEmpty ? "Someone" : entry.by)")
                                .fontWeight(.medium)
                                .foregroundColor(Site.navyHeading)
                            Spacer()
                            Text(formatWaterLogTime(entry.at))
                                .font(.caption)
                                .foregroundColor(Site.muted)
                        }
                    }
                    if log.count > 30 {
                        Text("…and \(log.count - 30) more").foregroundColor(Site.muted)
                    }
                }
            }
        }
    }

    private var renameCard: some View {
        SiteCard {
            VStack(alignment: .leading, spacing: 10) {
                Text("Name our plant").font(.siteTitle3).foregroundColor(Site.navyHeading)
                TextField("New name (up to 30 characters)", text: $newName)
                    .textFieldStyle(.roundedBorder)
                SiteButton(title: renaming ? "Renaming…" : "Rename", isEnabled: !newName.trimmingCharacters(in: .whitespaces).isEmpty && !renaming) {
                    Task {
                        renaming = true
                        defer { renaming = false }
                        if await model.rename(to: newName.trimmingCharacters(in: .whitespaces)) {
                            newName = ""
                        }
                    }
                }
            }
        }
    }
}
