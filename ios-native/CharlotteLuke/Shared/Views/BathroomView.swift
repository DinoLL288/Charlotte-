import SwiftUI
import Combine

// Bathroom check-ins — bathroom.html / assets/js/bathroom.js, ported the
// way the Android app did it (BathroomScreen.kt): where we are, the
// leaderboard, and the break history grouped by day.
//
// Live sync: the screen opens a socket to the bathroom room
// (2000-01-01) and reloads on {type: "bathroom", status, stats, event} —
// the worker sends that to every connected socket whenever a check-in
// or history entry is saved, so the other person's check-in arrives
// without a manual refresh.
@MainActor
final class BathroomViewModel: ObservableObject {
    @Published var data = BathroomResponse()
    @Published var loading = true
    @Published var status: String? = "Loading our check-ins…"
    @Published var liveStatus = "Connecting to our shared room…"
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

    var breaks: [BathroomBreak] { buildBathroomBreaks(data.events) }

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
            onBathroom: { [weak self] _ in
                // The message carries the new state, but the refetch is
                // the source of truth — same as the website's reload.
                Task { @MainActor in await self?.load(quiet: true) }
            }
        )
        self.socket = socket
        socket.$status
            .sink { [weak self] status in
                Task { @MainActor in self?.liveStatus = status }
            }
            .store(in: &cancellables)
        socket.connect(user: user, sessionDate: bathroomRoomSessionDate)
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
            data = try await api.bathroom()
            OfflineStore.shared.saveCachedBathroom(data)
            status = nil
        } catch {
            // Offline: show the last saved check-ins, read-only, like
            // the Android app — never a blank screen for no connection.
            if isOfflineError(error), let cached = OfflineStore.shared.loadCachedBathroom() {
                data = cached
                status = "You're offline — showing the last saved check-ins."
            } else {
                status = "Could not load our check-ins."
            }
        }
    }

    /// Flip our own check-in, with the website's optimistic update: show
    /// the new state straight away, roll it back if the save fails.
    /// Offline, the flip is queued instead (desired state, not a
    /// toggle — two taps offline send one final state) and the screen
    /// keeps showing the new state until the sync lands.
    func flip(active: Bool) async {
        let previous = data
        // Optimistic update, like bathroom.js saveCheckIn.
        var optimistic = data
        let at = ISO8601DateFormatter().string(from: Date())
        var statusMap = optimistic.status
        statusMap[user] = active
            ? BathroomStatus(active: true, startedAt: at, returnedAt: nil)
            : BathroomStatus(active: false, startedAt: nil, returnedAt: at)
        optimistic.status = statusMap
        optimistic.events = [BathroomEventModel(id: "pending", user: user, action: active ? "start" : "return", at: at, addedLater: false)] + optimistic.events
        data = optimistic
        status = active ? "Our bathroom check-in is saved." : "We’re back together. Return recorded."
        do {
            data = try await api.flipBathroom(user: user, active: active)
            OfflineStore.shared.saveCachedBathroom(data)
        } catch {
            if isOfflineError(error) {
                offline.enqueue(QueuedOp(kind: queueKindBathroomState, user: user, active: active))
                OfflineStore.shared.saveCachedBathroom(data)
                status = "Saved — will sync when you're back online."
            } else {
                data = previous
                status = error.localizedDescription
            }
        }
    }
}

struct BathroomView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: BathroomViewModel
    @State private var period = "month"

    init(user: String) {
        _model = StateObject(wrappedValue: BathroomViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }
    private var other: String { user == "Luke" ? "Charlotte" : "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "A tiny update for us",
                    title: "Bathroom check-ins",
                    subtitle: "We can let each other know when we step away and when we’re back. Our names, profile photos, and check-in times stay here."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteSectionTitle(text: "Where we are")
                    SiteCard {
                        VStack(spacing: 16) {
                            personCard(name: user, isMe: true)
                            Divider()
                            personCard(name: other, isMe: false)
                        }
                    }
                    StatusText(text: model.status)
                    PendingSyncChip(count: model.pendingCount)
                    Text(model.liveStatus)
                        .font(.caption)
                        .foregroundColor(Site.muted)

                    SiteSectionTitle(text: "Our little leaderboard")
                    SiteCard {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Bathroom breaks we’ve recorded. Choose a period to compare our totals.")
                                .font(.subheadline)
                                .foregroundColor(Site.muted)
                            HStack(spacing: 7) {
                                ForEach(["day", "month", "year", "all"], id: \.self) { key in
                                    Button(bathroomLeaderboardLabel(key)) { period = key }
                                        .font(.footnote)
                                        .fontWeight(.bold)
                                        .padding(.horizontal, 13)
                                        .padding(.vertical, 8)
                                        .background(period == key ? Site.navyHeading : .white)
                                        .foregroundColor(period == key ? .white : Site.navyHeading)
                                        .cornerRadius(999)
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 999)
                                                .stroke(Color(red: 0xD4 / 255, green: 0xE3 / 255, blue: 0xEB / 255), lineWidth: period == key ? 0 : 1)
                                        )
                                }
                            }
                            leaderboardRows
                            if period == "all" && model.data.stats.baselineLimited {
                                Text("All-time totals start from the events still saved in our old log. Earlier entries may have fallen outside its previous 250-event limit; new totals are saved going forward.")
                                    .font(.caption)
                                    .foregroundColor(Site.muted)
                            }
                        }
                    }

                    SiteSectionTitle(text: "Break history")
                    SiteCard {
                        VStack(alignment: .leading, spacing: 14) {
                            Text("Grouped by the day each break started. We can add both times together if we forgot to log it.")
                                .font(.subheadline)
                                .foregroundColor(Site.muted)
                            if model.breaks.isEmpty {
                                Text("Our check-in log is ready whenever we need it.")
                                    .foregroundColor(Site.muted)
                            } else {
                                ForEach(groupedBreaks, id: \.day) { group in
                                    VStack(alignment: .leading, spacing: 8) {
                                        HStack {
                                            Text(bathroomDayLabel(group.day))
                                                .font(.headline)
                                                .foregroundColor(Site.navyHeading)
                                            Spacer()
                                            Text("\(group.breaks.count) \(group.breaks.count == 1 ? "break" : "breaks")")
                                                .font(.caption)
                                                .foregroundColor(Site.muted)
                                        }
                                        ForEach(Array(group.breaks.enumerated()), id: \.offset) { _, item in
                                            breakRow(item)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.start() }
        .onDisappear { model.stop() }
    }

    // MARK: - Where we are

    private func personCard(name: String, isMe: Bool) -> some View {
        let current = model.data.status[name] ?? BathroomStatus()
        let active = current.active
        let openBreak = model.breaks.first {
            $0.user == name && $0.startAt != nil && $0.endAt == nil && $0.returnMissing
        }
        let detail: String
        if active, let startedAt = current.startedAt {
            detail = "Away since \(formatPerthDateTime(startedAt))."
        } else if let openBreak, let startAt = openBreak.startAt {
            detail = "We haven’t recorded when \(name) got back from the \(formatPerthDateTime(startAt)) break."
        } else if let returnedAt = current.returnedAt {
            detail = "Back since \(formatPerthDateTime(returnedAt))."
        } else {
            detail = "Here with us. No break in progress."
        }
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                Text(String(name.prefix(1)))
                    .font(.title2)
                    .fontWeight(.bold)
                    .foregroundColor(.white)
                    .frame(width: 42, height: 42)
                    .background(Site.blue)
                    .clipShape(Circle())
                Text(name).font(.headline).foregroundColor(Site.navyHeading)
                Spacer()
                Text(active ? "Away" : "Here")
                    .font(.caption)
                    .fontWeight(.bold)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(active ? Color(red: 0xFF / 255, green: 0xF4 / 255, blue: 0xD8 / 255) : Site.wash)
                    .foregroundColor(active ? Site.sectionGold : Site.muted)
                    .cornerRadius(999)
            }
            Text(detail)
                .font(.subheadline)
                .foregroundColor(Site.muted)
                .frame(minHeight: 40, alignment: .topLeading)
            if isMe {
                HStack(spacing: 8) {
                    if active {
                        SiteButton(title: "I’m back") {
                            Task { await model.flip(active: false) }
                        }
                    } else {
                        if openBreak != nil {
                            SiteButton(title: "I’m back now", isSecondary: true) {
                                Task { await model.flip(active: false) }
                            }
                        }
                        SiteButton(title: "I’m going now") {
                            Task { await model.flip(active: true) }
                        }
                    }
                }
            } else {
                Text("\(name) updates this check-in")
                    .font(.caption)
                    .foregroundColor(Site.muted)
            }
        }
    }

    // MARK: - Leaderboard

    private var leaderboardRows: some View {
        let counts = bathroomLeaderboardCounts(
            daily: model.data.stats.daily,
            allTime: model.data.stats.allTime,
            period: period
        )
        let ranking = ["Charlotte", "Luke"]
            .map { ($0, counts[$0] ?? 0) }
            .sorted { $0.1 > $1.1 }
        let max = max(1, counts.values.max() ?? 0)
        let tied = counts["Charlotte"] == counts["Luke"]
        let leadBy = abs((counts["Charlotte"] ?? 0) - (counts["Luke"] ?? 0))
        return VStack(alignment: .leading, spacing: 12) {
            Text(tied
                 ? "We’re tied\(max > 1 ? "" : " so far") · \(bathroomLeaderboardLabel(period))"
                 : "\(ranking[0].0) is ahead by \(leadBy) \(leadBy == 1 ? "break" : "breaks") · \(bathroomLeaderboardLabel(period))")
                .font(.subheadline)
                .foregroundColor(Site.navyHeading)
            ForEach(Array(ranking.enumerated()), id: \.offset) { index, entry in
                HStack(spacing: 12) {
                    Text(tied ? "↔" : "\(index + 1)")
                        .font(.caption)
                        .fontWeight(.bold)
                        .frame(width: 34, height: 34)
                        .background(!tied && index == 0 && entry.1 > 0 ? Color(red: 0xFF / 255, green: 0xF0 / 255, blue: 0xC8 / 255) : Site.wash)
                        .foregroundColor(Site.muted)
                        .cornerRadius(12)
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(entry.0).fontWeight(.bold).foregroundColor(Site.navyHeading)
                            Spacer()
                            Text("\(entry.1) \(entry.1 == 1 ? "break" : "breaks")")
                                .font(.subheadline)
                                .foregroundColor(Site.muted)
                        }
                        GeometryReader { proxy in
                            RoundedRectangle(cornerRadius: 4)
                                .fill(Site.blue)
                                .frame(width: proxy.size.width * CGFloat(entry.1) / CGFloat(max), height: 9)
                        }
                        .frame(height: 9)
                    }
                }
            }
        }
    }

    // MARK: - History

    private var groupedBreaks: [(day: String, breaks: [BathroomBreak])] {
        let groups = Dictionary(grouping: model.breaks) { $0.dayKey }
        return groups.keys.sorted(by: >).map { (day: $0, breaks: groups[$0] ?? []) }
    }

    private func breakRow(_ item: BathroomBreak) -> some View {
        let starting = item.startAt.map { formatPerthTime($0) } ?? ""
        let ending = item.endAt.map { formatPerthTime($0) } ?? ""
        let summary = item.startAt != nil
            ? "Stepped away at \(starting)"
            : "Return at \(ending) · start wasn’t logged"
        let result: String
        if item.endAt != nil {
            result = "Back at \(ending)"
        } else if item.returnMissing {
            result = "Return not recorded"
        } else if (model.data.status[item.user]?.active ?? false) {
            result = "Break in progress"
        } else {
            result = ""
        }
        let later = item.startAddedLater || item.endAddedLater
        return HStack(alignment: .top, spacing: 10) {
            Text(String(item.user.prefix(1)))
                .font(.subheadline)
                .fontWeight(.bold)
                .foregroundColor(.white)
                .frame(width: 30, height: 30)
                .background(Site.blue)
                .clipShape(Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text("\(item.user) · \(summary)")
                    .font(.subheadline)
                    .foregroundColor(Site.navyHeading)
                Text("\(result)\(later ? " · added later" : "")")
                    .font(.caption)
                    .foregroundColor(Site.muted)
            }
        }
    }
}
