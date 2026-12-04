import SwiftUI

// Love store — love-store.html: spend love tokens on little promises
// you can do from school or on your nightly call. When you buy one,
// your partner has to do it — and it lands on the calendar. Items,
// costs and descriptions are the site's own list, verbatim. The token
// balance is the shared playful state, the same one the games award
// into (GET /api/question-room?view=playful-state).

@MainActor
final class LoveStoreViewModel: ObservableObject {
    @Published var balance = 0
    @Published var tasks: [LoveTask] = []
    @Published var kissWelcome: Bool? = nil
    @Published var loading = true
    @Published var error: String? = nil
    @Published var status: String? = nil

    private let api = ApiClient.shared
    private let user: String

    init(user: String) {
        self.user = user
    }

    var other: String { user == "Luke" ? "Charlotte" : "Luke" }

    func load() async {
        loading = true
        defer { loading = false }
        do {
            balance = try await api.playfulTokens(user: user)
            tasks = try await api.loveTasks()
            error = nil
        } catch {
            self.error = "Could not load the Love store."
        }
        if let state = try? await api.kissState(user: "Charlotte") {
            kissWelcome = state.welcome
        }
    }

    func buy(_ item: LoveStoreItem, dueDate: String, dueTime: String, note: String) async -> Bool {
        do {
            balance = try await api.buyLovePromise(user: user, item: item, dueDate: dueDate, dueTime: dueTime, note: note)
            // The site adds a calendar event for the promise, exactly
            // like calendar.html's add.
            let event = ApiClient.calendarEventBody(
                title: lovePromiseCalendarTitle(itemTitle: item.title, other: other),
                startTime: dueTime, endTime: dueTime, details: note,
                forPerson: other, author: user
            )
            _ = try? await api.addCalendarEvent(dateKey: dueDate, event: event)
            tasks = try await api.loveTasks()
            status = "Bought! \(other) owes you: \(item.title) 💛"
            return true
        } catch {
            status = "Could not buy that. \(error.localizedDescription)"
            return false
        }
    }

    func complete(_ task: LoveTask) async {
        do {
            try await api.completeLovePromise(user: user, id: task.id)
            tasks = try await api.loveTasks()
            status = "Done! Promise kept 💛"
        } catch {
            status = "Could not mark that done."
        }
    }

    func setKissWelcome(_ welcome: Bool) async {
        do {
            kissWelcome = try await api.setKissWelcome(welcome)?.welcome
            status = welcome ? "Kisses marked as welcome 💛" : "That setting is paused."
        } catch {
            status = "Could not update that setting."
        }
    }
}

@MainActor
struct LoveStoreView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: LoveStoreViewModel

    @State private var buyingItem: LoveStoreItem? = nil

    init(user: String) {
        _model = StateObject(wrappedValue: LoveStoreViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    private var pendingTasks: [LoveTask] {
        model.tasks.filter { !$0.isDone && !isHiddenKissTask($0.item) }
    }

    private var doneTasks: [LoveTask] {
        model.tasks.filter { $0.isDone && !isHiddenKissTask($0.item) }
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Little promises",
                    title: "Love store",
                    subtitle: "Spend love tokens on little promises — when you buy one, your partner has to do it."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteCard {
                        HStack {
                            Text("🪙")
                                .font(.largeTitle)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Your tokens")
                                    .font(.headline)
                                    .foregroundColor(Site.navyHeading)
                                Text("Earn more by playing games, opening Advent doors and finding secrets.")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                            }
                            Spacer()
                            Text("\(model.balance)")
                                .font(.siteTitle)
                                .foregroundColor(Site.sectionGold)
                        }
                    }

                    if let kissWelcome = model.kissWelcome {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 6) {
                                Text(kissWelcome ? "Kisses are welcome again 💛" : "Kisses aren’t currently marked as welcome")
                                    .font(.headline)
                                    .foregroundColor(Site.navyHeading)
                                Text("Charlotte has marked kisses as welcome. This is a general expression of welcome, not pressure or a promise; either person can say no or change their mind at any time.")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                                if user == "Charlotte" {
                                    SiteButton(title: kissWelcome ? "Pause this setting" : "Kisses are welcome again") {
                                        Task { await model.setKissWelcome(!kissWelcome) }
                                    }
                                }
                            }
                        }
                    }

                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else {
                        SiteSectionTitle(text: "Buy a promise")
                        LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                            ForEach(loveStoreItems, id: \.id) { item in
                                Button { buyingItem = item } label: {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(item.title)
                                            .font(.headline)
                                            .foregroundColor(Site.navyHeading)
                                        Text(item.desc)
                                            .font(.subheadline)
                                            .foregroundColor(Site.muted)
                                        Text("🪙 \(item.cost) tokens")
                                            .font(.subheadline)
                                            .fontWeight(.bold)
                                            .foregroundColor(item.cost <= model.balance ? Site.sectionGold : Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                    }
                                    .padding(14)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .background(Site.cardBg)
                                    .cornerRadius(16)
                                    .shadow(color: Color(red: 0x1D / 255, green: 0x5A / 255, blue: 0x80 / 255, opacity: 0.12),
                                            radius: 10, x: 0, y: 4)
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if !pendingTasks.isEmpty {
                            SiteSectionTitle(text: "Promises owed")
                            ForEach(pendingTasks) { task in
                                SiteCard {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(task.item)
                                            .font(.headline)
                                            .foregroundColor(Site.navyHeading)
                                        Text("\(task.buyer) bought it · \(task.assignee) owes it")
                                            .font(.subheadline)
                                            .foregroundColor(Site.muted)
                                        if !task.dueDate.isEmpty {
                                            Text("Due \(formatIsoDay(task.dueDate))\(task.dueTime.isEmpty ? "" : " at \(task.dueTime)")")
                                                .font(.caption)
                                                .foregroundColor(Site.muted)
                                        }
                                        if !task.note.isEmpty {
                                            Text(task.note)
                                                .font(.subheadline)
                                                .foregroundColor(Site.navyHeading)
                                        }
                                        if task.assignee == user {
                                            SiteButton(title: "Mark done ✓") {
                                                Task { await model.complete(task) }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if !doneTasks.isEmpty {
                            SiteSectionTitle(text: "Promises kept")
                            ForEach(doneTasks.prefix(5)) { task in
                                Text("✓ \(task.item) — kept by \(task.assignee)")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                            }
                        }
                    }

                    StatusText(text: model.status)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.load() }
        .refreshable { await model.load() }
        .sheet(item: $buyingItem) { item in
            BuyPromiseSheet(item: item, balance: model.balance) { dueDate, dueTime, note in
                if await model.buy(item, dueDate: dueDate, dueTime: dueTime, note: note) {
                    buyingItem = nil
                }
            }
        }
    }
}

private struct BuyPromiseSheet: View {
    let item: LoveStoreItem
    let balance: Int
    let onBuy: (String, String, String) async -> Void

    @State private var dueDate = Date()
    @State private var dueTime = ""
    @State private var note = ""
    @Environment(\.dismiss) private var dismiss

    private var affordable: Bool { balance >= item.cost }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(item.desc)
                    Text("🪙 \(item.cost) tokens · you have \(balance)")
                        .fontWeight(.bold)
                        .foregroundColor(affordable ? Site.sectionGold : Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                    if !affordable {
                        Text("Not enough tokens yet — play a game or open an Advent door to earn more.")
                            .font(.subheadline)
                            .foregroundColor(Site.muted)
                    }
                }
                Section("When should it happen?") {
                    DatePicker("Due date", selection: $dueDate, displayedComponents: .date)
                    TextField("Time (e.g. 15:30)", text: $dueTime)
                }
                Section("Note (optional)") {
                    TextField("Anything to add?", text: $note)
                }
            }
            .navigationTitle(item.title)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Buy for \(item.cost) 🪙") {
                        Task {
                            await onBuy(perthDateKey(dueDate), dueTime.trimmingCharacters(in: .whitespacesAndNewlines), note.trimmingCharacters(in: .whitespacesAndNewlines))
                        }
                    }
                    .disabled(!affordable)
                }
            }
        }
    }
}
