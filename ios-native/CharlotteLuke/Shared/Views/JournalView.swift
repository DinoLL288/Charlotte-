import SwiftUI

// Journal — journal.html: entries list + write, same storage as the
// site (GET/POST /api/journal). Entries come back newest first.

/// "d MMM yyyy" for an ISO timestamp, in Perth time. Shared by the
/// batch-4 views (same module, so one definition serves them all).
func formatIsoDay(_ iso: String) -> String {
    // A bare "YYYY-MM-DD" key parses too, so due dates read nicely.
    guard let date = parseISODate(iso) ?? dateFromKey(iso) else { return iso }
    let formatter = DateFormatter()
    formatter.calendar = perthCalendar()
    formatter.timeZone = perthTimeZone
    formatter.locale = Locale(identifier: "en_AU")
    formatter.dateFormat = "d MMM yyyy"
    return formatter.string(from: date)
}

@MainActor
final class JournalViewModel: ObservableObject {
    @Published var entries: [JournalEntry] = []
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
            entries = try await api.journal()
            error = nil
        } catch {
            self.error = "Could not load the journal."
        }
    }

    func add(title: String, body: String) async -> Bool {
        do {
            entries = try await api.addJournalEntry(user: user, title: title, body: body)
            status = "Written in the journal ✍️"
            return true
        } catch {
            status = "Could not save that entry."
            return false
        }
    }

    func delete(_ entry: JournalEntry) async {
        do {
            entries = try await api.deleteJournalEntry(user: user, id: entry.id)
            status = "Entry deleted."
        } catch {
            status = "Could not delete that entry."
        }
    }
}

@MainActor
struct JournalView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: JournalViewModel

    @State private var showingAdd = false
    @State private var newTitle = ""
    @State private var newBody = ""

    init(user: String) {
        _model = StateObject(wrappedValue: JournalViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Our words",
                    title: "Journal",
                    subtitle: "Little entries, for future-us to find."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteButton(title: "✍️ Write an entry") { showingAdd = true }

                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else if model.entries.isEmpty {
                        SiteCard {
                            Text("No entries yet — write the first one.")
                                .foregroundColor(Site.muted)
                        }
                    } else {
                        ForEach(model.entries) { entry in
                            SiteCard {
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack {
                                        Text(entry.title.isEmpty ? "Untitled" : entry.title)
                                            .font(.headline)
                                            .foregroundColor(Site.navyHeading)
                                        Spacer()
                                        if entry.author.isEmpty || entry.author == "Unknown" || entry.author == user {
                                            Button("Delete") {
                                                Task { await model.delete(entry) }
                                            }
                                            .font(.caption)
                                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                        }
                                    }
                                    Text(entry.body)
                                        .foregroundColor(Site.navyHeading)
                                    Text("\(entry.author.isEmpty ? "One of us" : entry.author) · \(formatIsoDay(entry.createdAt))")
                                        .font(.caption)
                                        .foregroundColor(Site.muted)
                                }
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
        .sheet(isPresented: $showingAdd) {
            NavigationStack {
                Form {
                    TextField("Title", text: $newTitle)
                    TextField("Write it here…", text: $newBody, axis: .vertical)
                        .lineLimit(8...)
                }
                .navigationTitle("New entry")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { showingAdd = false }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Save") {
                            let title = newTitle.trimmingCharacters(in: .whitespacesAndNewlines)
                            let body = newBody.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !body.isEmpty else { return }
                            Task {
                                if await model.add(title: title, body: body) {
                                    newTitle = ""
                                    newBody = ""
                                    showingAdd = false
                                }
                            }
                        }
                        .disabled(newBody.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
        }
    }
}
