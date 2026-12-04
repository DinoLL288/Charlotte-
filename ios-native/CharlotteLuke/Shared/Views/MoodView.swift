import SwiftUI
import Combine

// Mood tracker — mood.html, ported the way the Android app did it
// (MoodScreen.kt): month calendar with both people's moods, today's
// entries with delete, the log form (all 13 moods, intensity 1–5, note),
// this-month stats, the 30-day trend, and the partner card.
//
// Live sync: the screen opens a socket to the mood room
// (2000-01-07) and reloads on {type: "refresh"} — the worker broadcasts
// that to every socket whenever a mood is saved or deleted, so the other
// person's new mood arrives without a manual refresh. Adding or removing
// a custom mood does not broadcast, on the site or here — customs are
// reloaded with the next refresh instead.
@MainActor
final class MoodViewModel: ObservableObject {
    @Published var entries: [String: [String: [MoodEntry]]] = [:]
    @Published var customs: [CustomMood] = []
    @Published var loading = true
    @Published var status: String? = nil
    @Published var liveStatus = "Connecting to live moods…"
    /// Writes waiting in the offline outbox (see OfflineSync).
    @Published var pendingCount = 0

    private let api = ApiClient.shared
    private let offline = OfflineSync.shared
    private var socket: QuestionRoomSocket?
    private var cancellables: Set<AnyCancellable> = []
    private let user: String

    init(user: String) {
        self.user = user
    }

    var other: String { user == "Luke" ? "Charlotte" : "Luke" }

    func start() async {
        offline.start()
        offline.$pendingCount
            .sink { [weak self] count in
                Task { @MainActor in self?.pendingCount = count }
            }
            .store(in: &cancellables)
        offline.$lastFlushAt
            .compactMap { $0 }
            .sink { [weak self] _ in
                // The flush sent something: reload from the server,
                // which is the source of truth.
                Task { @MainActor in await self?.load(quiet: true) }
            }
            .store(in: &cancellables)
        // Flush anything queued while offline first, then fetch.
        _ = await offline.flush()
        await load()
        let socket = QuestionRoomSocket(
            onRefresh: { [weak self] in
                Task { @MainActor in await self?.load(quiet: true) }
            }
        )
        self.socket = socket
        socket.$status
            .sink { [weak self] status in
                Task { @MainActor in self?.liveStatus = status }
            }
            .store(in: &cancellables)
        socket.connect(user: user, sessionDate: moodRoomSessionDate)
    }

    func stop() {
        socket?.close()
        socket = nil
        cancellables.removeAll()
    }

    func load(quiet: Bool = false) async {
        if !quiet { loading = true }
        defer { loading = false }
        do {
            entries = try await api.moodEntries(user: user)
            customs = try await api.customMoods()
            OfflineStore.shared.saveCachedMood(entries)
            status = nil
        } catch {
            // Offline: show the last saved moods, read-only, like
            // the Android app — never a blank screen for no connection.
            if isOfflineError(error), let cached = OfflineStore.shared.loadCachedMood() {
                entries = cached
                status = "You're offline — showing the last saved moods."
            } else {
                status = "Could not load moods."
            }
        }
    }

    func saveMood(date: String, mood: String, intensity: Int, note: String) async {
        do {
            entries = try await api.saveMood(user: user, date: date, mood: mood, intensity: intensity, note: note)
            OfflineStore.shared.saveCachedMood(entries)
            status = "Mood saved."
        } catch {
            if isOfflineError(error) {
                // Queue it and show it straight away: the entry is
                // keyed by a temp id until the server assigns a real one.
                let tempId = UUID().uuidString
                let op = QueuedOp(kind: queueKindMoodLog, user: user, date: date, mood: mood, intensity: intensity, note: note, entryId: tempId)
                offline.enqueue(op)
                entries = applyMoodLogToCache(entries, op: op, nowIso: ISO8601DateFormatter().string(from: Date()))
                OfflineStore.shared.saveCachedMood(entries)
                status = "Saved — will sync when you're back online."
            } else {
                status = "Could not save that mood."
            }
        }
    }

    func deleteMood(date: String, id: String) async {
        do {
            entries = try await api.deleteMood(user: user, date: date, id: id)
            OfflineStore.shared.saveCachedMood(entries)
            status = "Mood deleted."
        } catch {
            if isOfflineError(error) {
                // Deleting an entry that only exists as a queued log
                // cancels that log instead (enqueueOp handles it).
                offline.enqueue(QueuedOp(kind: queueKindMoodDelete, user: user, date: date, entryId: id))
                entries = applyMoodDeleteToCache(entries, user: user, date: date, entryId: id)
                OfflineStore.shared.saveCachedMood(entries)
                status = "Deleted — will sync when you're back online."
            } else {
                status = "Could not delete that mood."
            }
        }
    }

    /// Add a custom emotion (name + emoji) — saved forever via
    /// /api/custom-moods, then it appears in the mood grid.
    func addCustomMood(emoji: String, name: String) async -> Bool {
        do {
            customs = try await api.addCustomMood(emoji: emoji, name: name, user: user)
            status = "Added “\(name)” \(emoji)."
            return true
        } catch let error as ApiError {
            status = error.localizedDescription
            return false
        } catch {
            status = "Could not add that emotion."
            return false
        }
    }

    /// Delete one of my own custom emotions (only the author may).
    func deleteCustomMood(id: String) async {
        do {
            customs = try await api.deleteCustomMood(id: id, user: user)
            status = "Emotion removed."
        } catch {
            status = "Could not remove that emotion."
        }
    }
}

struct MoodView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: MoodViewModel

    @State private var viewing: String
    @State private var selectedDate: String
    @State private var calendarMonth: Date
    @State private var selectedMood: String? = nil
    @State private var intensity = 3.0
    @State private var note = ""
    @State private var saving = false
    @State private var showingCustomMoodForm = false

    init(user: String) {
        _model = StateObject(wrappedValue: MoodViewModel(user: user))
        _viewing = State(initialValue: user)
        _selectedDate = State(initialValue: perthDateKey())
        _calendarMonth = State(initialValue: Date())
    }

    private var user: String { appState.user ?? "Luke" }
    private var dateKey: String { selectedDate }
    private var myEntries: [String: [MoodEntry]] { model.entries[viewing] ?? [:] }
    private var todayEntries: [MoodEntry] { myEntries[selectedDate] ?? [] }
    private var stats: MoodStats { moodStats(myEntries) }
    private var trend: [MoodTrendRow] { moodTrend(myEntries) }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "How are we feeling?",
                    title: "Mood tracker",
                    subtitle: "A calmer way to notice how we are, without trying to fix anything straight away."
                )

                VStack(alignment: .leading, spacing: 16) {
                    // Whose moods are we looking at?
                    Picker("Whose moods?", selection: $viewing) {
                        Text("Mine").tag(user)
                        Text(model.other).tag(model.other)
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: viewing) { _ in Task { await model.load(quiet: true) } }

                    PendingSyncChip(count: model.pendingCount)

                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    }

                    // Today's entries for the selected day.
                    SiteCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(dayTitle(selectedDate))
                                .font(.siteTitle3)
                                .foregroundColor(Site.navyHeading)
                            if todayEntries.isEmpty {
                                Text("No moods logged this day.")
                                    .foregroundColor(Site.muted)
                            } else {
                                ForEach(todayEntries, id: \.stableId) { entry in
                                    HStack {
                                        Text(entry.mood).font(.title2)
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text("\(moodLabel(entry.mood, customs: model.customs)) · intensity \(entry.intensity)")
                                                .foregroundColor(Site.navyHeading)
                                            if !entry.note.isEmpty {
                                                Text(entry.note).font(.subheadline).foregroundColor(Site.muted)
                                            }
                                            if !entry.time.isEmpty {
                                                Text(entry.time).font(.caption).foregroundColor(Site.muted)
                                            }
                                        }
                                        Spacer()
                                        if viewing == user {
                                            Button("Delete") {
                                                Task { await model.deleteMood(date: selectedDate, id: entry.id) }
                                            }
                                            .font(.caption)
                                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Log a mood (only for our own day).
                    if viewing == user {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 12) {
                                Text("Log a mood").font(.siteTitle3).foregroundColor(Site.navyHeading)
                                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                                    ForEach(builtInMoods, id: \.emoji) { mood in
                                        MoodButton(emoji: mood.emoji, label: mood.label, selected: selectedMood == mood.emoji) {
                                            selectedMood = mood.emoji
                                        }
                                    }
                                    ForEach(model.customs) { custom in
                                        MoodButton(emoji: custom.emoji, label: custom.name, selected: selectedMood == custom.emoji) {
                                            selectedMood = custom.emoji
                                        }
                                    }
                                }
                                HStack {
                                    Text("Intensity").foregroundColor(Site.navyHeading)
                                    Slider(value: $intensity, in: 1...5, step: 1)
                                    Text("\(Int(intensity))").fontWeight(.bold).foregroundColor(Site.navyHeading)
                                }
                                TextField("A note, if you like…", text: $note, axis: .vertical)
                                    .textFieldStyle(.roundedBorder)
                                    .lineLimit(3...)
                                SiteButton(title: saving ? "Saving…" : "Save today", isEnabled: !saving && selectedMood != nil) {
                                    Task {
                                        guard let mood = selectedMood else { return }
                                        saving = true
                                        defer { saving = false }
                                        await model.saveMood(date: selectedDate, mood: mood, intensity: Int(intensity), note: note.trimmingCharacters(in: .whitespaces))
                                        note = ""
                                    }
                                }
                                Button("Add your own emotion…") {
                                    showingCustomMoodForm = true
                                }
                                .font(.subheadline)
                                .foregroundColor(Site.blue)
                                StatusText(text: model.status)
                                Text(model.liveStatus)
                                    .font(.caption)
                                    .foregroundColor(Site.muted)
                            }
                        }
                    }

                    // Stats — "This month" is the last 30 days, like the site.
                    SiteSectionTitle(text: "This month")
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 2), spacing: 8) {
                        StatCell(value: "\(stats.loggedDays)", label: "logged this month")
                        StatCell(value: "\(stats.streak)", label: "day streak")
                        StatCell(value: stats.topMood ?? "—", label: "most common")
                        StatCell(value: stats.avgIntensity, label: "avg. intensity")
                    }

                    // 30-day trend.
                    SiteSectionTitle(text: "30-day trend")
                    SiteCard {
                        if trend.isEmpty {
                            Text("Your 30-day trend will appear after a few check-ins.")
                                .foregroundColor(Site.muted)
                        } else {
                            VStack(spacing: 8) {
                                ForEach(trend, id: \.mood) { row in
                                    HStack {
                                        Text("\(row.mood) \(moodLabel(row.mood, customs: model.customs))")
                                            .frame(width: 110, alignment: .leading)
                                            .font(.subheadline)
                                        GeometryReader { proxy in
                                            ZStack(alignment: .leading) {
                                                RoundedRectangle(cornerRadius: 4)
                                                    .fill(Color(red: 0xDF / 255, green: 0xED / 255, blue: 0xF5 / 255))
                                                    .frame(height: 8)
                                                RoundedRectangle(cornerRadius: 4)
                                                    .fill(Site.blue)
                                                    .frame(width: proxy.size.width * CGFloat(row.count) / CGFloat(max(1, trend.map { $0.count }.max() ?? 1)), height: 8)
                                            }
                                        }
                                        .frame(height: 8)
                                        Text("\(row.count)").fontWeight(.bold).foregroundColor(Site.navyHeading)
                                    }
                                }
                            }
                        }
                    }

                    // Partner card.
                    SiteSectionTitle(text: "Each other")
                    SiteCard {
                        HStack(spacing: 16) {
                            partnerCell(title: "You today", person: user)
                            Divider()
                            partnerCell(title: model.other, person: model.other)
                        }
                    }

                    // Month calendar.
                    SiteSectionTitle(text: "Month")
                    SiteCard {
                        MonthCalendarView(
                            month: $calendarMonth,
                            entries: model.entries,
                            todayKey: perthDateKey(),
                            onSelect: { key in
                                selectedDate = key
                                viewing = user
                            }
                        )
                    }
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.start() }
        .onDisappear { model.stop() }
        .sheet(isPresented: $showingCustomMoodForm) {
            CustomMoodFormView(
                user: user,
                customs: model.customs,
                onAdd: { emoji, name in await model.addCustomMood(emoji: emoji, name: name) },
                onDelete: { custom in await model.deleteCustomMood(id: custom.id) },
                onDone: { showingCustomMoodForm = false }
            )
        }
    }

    private func dayTitle(_ key: String) -> String {
        guard let date = dateFromKey(key) else { return "Mood for \(key)" }
        let formatter = DateFormatter()
        formatter.calendar = perthCalendar()
        formatter.timeZone = perthTimeZone
        formatter.locale = Locale(identifier: "en_AU")
        formatter.dateFormat = "EEEE, d MMMM"
        return "Mood for \(formatter.string(from: date))"
    }

    private func partnerCell(title: String, person: String) -> some View {
        let personEntries = model.entries[person] ?? [:]
        let latest = latestMoodEntry(personEntries)
        return VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.headline).foregroundColor(Site.navyHeading)
            if let latest {
                Text("\(latest.entry.mood) · \(moodLabel(latest.entry.mood, customs: model.customs)) · intensity \(latest.entry.intensity)")
                    .font(.subheadline)
                    .foregroundColor(Site.muted)
                Text(latest.date).font(.caption).foregroundColor(Site.muted)
            } else {
                Text("Not logged yet").font(.subheadline).foregroundColor(Site.muted)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct MoodButton: View {
    let emoji: String
    let label: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 2) {
                Text(emoji).font(.title2)
                Text(label).font(.caption2).foregroundColor(Site.muted)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(selected ? Color(red: 0xFF / 255, green: 0xF4 / 255, blue: 0xD8 / 255) : .white)
            .cornerRadius(16)
            .overlay(
                RoundedRectangle(cornerRadius: 16)
                    .stroke(selected ? Color(red: 0xC9 / 255, green: 0xA2 / 255, blue: 0x4A / 255) : Color(red: 0xD5 / 255, green: 0xE3 / 255, blue: 0xEC / 255), lineWidth: selected ? 2 : 1)
            )
        }
        .buttonStyle(.plain)
    }
}

private struct StatCell: View {
    let value: String
    let label: String

    var body: some View {
        VStack(spacing: 2) {
            Text(value).font(.title3).fontWeight(.bold).foregroundColor(Site.navyHeading)
            Text(label).font(.caption).foregroundColor(Site.muted)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .background(Site.wash)
        .cornerRadius(14)
    }
}

/// The month calendar (mood.html renderCalendar): one cell per day, with
/// both people's moods on it. Tapping a day opens it in the log form.
private struct MonthCalendarView: View {
    @Binding var month: Date
    let entries: [String: [String: [MoodEntry]]]
    let todayKey: String
    let onSelect: (String) -> Void

    private var calendar: Calendar { perthCalendar() }

    var body: some View {
        VStack(spacing: 8) {
            HStack {
                Text(monthTitle)
                    .font(.headline)
                    .foregroundColor(Site.navyHeading)
                Spacer()
                Button("‹") { shiftMonth(by: -1) }.font(.title2).foregroundColor(Site.navyHeading)
                Button("›") { shiftMonth(by: 1) }.font(.title2).foregroundColor(Site.navyHeading)
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 5), count: 7), spacing: 5) {
                ForEach(Array(["S", "M", "T", "W", "T", "F", "S"].enumerated()), id: \.offset) { _, day in
                    Text(day).font(.caption2).fontWeight(.bold).foregroundColor(Site.muted)
                }
                ForEach(cells, id: \.id) { cell in
                    if let day = cell.day {
                        Button { onSelect(cell.key) } label: {
                            VStack(spacing: 2) {
                                Text("\(day)").font(.caption2).foregroundColor(Site.muted)
                                Text(cell.emoji).font(.body)
                            }
                            .frame(maxWidth: .infinity, minHeight: 56)
                            .background(Color(red: 0xEF / 255, green: 0xF5 / 255, blue: 0xF8 / 255))
                            .cornerRadius(12)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(cell.key == todayKey ? Color(red: 0xC9 / 255, green: 0xA2 / 255, blue: 0x4A / 255) : .clear, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                    } else {
                        Color.clear.frame(minHeight: 56)
                    }
                }
            }
        }
    }

    private var monthTitle: String {
        let formatter = DateFormatter()
        formatter.calendar = calendar
        formatter.timeZone = perthTimeZone
        formatter.locale = Locale(identifier: "en_AU")
        formatter.dateFormat = "MMMM yyyy"
        return formatter.string(from: month)
    }

    private struct Cell: Identifiable {
        let id: String
        let day: Int?
        let key: String
        let emoji: String
    }

    private var cells: [Cell] {
        let components = calendar.dateComponents([.year, .month], from: month)
        guard let firstOfMonth = calendar.date(from: components),
              let range = calendar.range(of: .day, in: .month, for: firstOfMonth) else { return [] }
        let leadingBlanks = calendar.component(.weekday, from: firstOfMonth) - 1
        var cells: [Cell] = (0..<leadingBlanks).map { Cell(id: "blank-\($0)", day: nil, key: "", emoji: "") }
        for day in range {
            var dateComponents = components
            dateComponents.day = day
            guard let date = calendar.date(from: dateComponents) else { continue }
            let key = perthDateKey(date)
            let mine = (entries["Luke"]?[key] ?? []).map { $0.mood }.joined()
            let theirs = (entries["Charlotte"]?[key] ?? []).map { $0.mood }.joined()
            let emoji = [mine, theirs].filter { !$0.isEmpty }.joined(separator: " ")
            cells.append(Cell(id: key, day: day, key: key, emoji: emoji.isEmpty ? "·" : emoji))
        }
        return cells
    }

    private func shiftMonth(by months: Int) {
        if let shifted = calendar.date(byAdding: .month, value: months, to: month) {
            month = shifted
        }
    }
}
