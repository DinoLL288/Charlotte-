import SwiftUI

// Messages — messages.html (notes) + the eight Open-when letters.
// Notes are shared little messages (GET/POST /api/notes); the letters
// are Luke's own words, from GET /api/open-when when reachable, with
// the built-in copy as the fallback the website itself uses. Luke can
// edit a letter's wording from here.

@MainActor
final class MessagesViewModel: ObservableObject {
    @Published var notes: [Note] = []
    @Published var sha: String? = nil
    @Published var letters: [OpenWhenLetterApi] = []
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
            let response = try await api.notes()
            notes = response.notes
            sha = response.sha
            error = nil
        } catch {
            self.error = "Could not load our messages."
        }
        do {
            letters = try await api.openWhenLetters()
        } catch {
            // The built-in letters are the website's own fallback.
            letters = openWhenLettersBuiltin.map {
                OpenWhenLetterApi(id: $0.id, emoji: $0.emoji, title: $0.title, body: $0.body, written: $0.written)
            }
        }
    }

    func addNote(title: String, body: String) async -> Bool {
        do {
            let response = try await api.addNote(title: title, body: body, author: user, sha: sha)
            notes = response.notes
            sha = response.sha
            status = "Note left ✉️"
            return true
        } catch {
            status = "Could not leave that note."
            return false
        }
    }

    func editNote(_ note: Note, title: String, body: String) async -> Bool {
        do {
            let response = try await api.editNote(id: note.id, title: title, body: body, user: user, sha: sha)
            notes = response.notes
            sha = response.sha
            status = "Note updated."
            return true
        } catch {
            status = "Could not update that note."
            return false
        }
    }

    func deleteNote(_ note: Note) async {
        do {
            let response = try await api.deleteNote(note, user: user, sha: sha)
            notes = response.notes
            sha = response.sha
            status = "Note deleted."
        } catch {
            status = "Could not delete that note."
        }
    }

    func setLock(_ note: Note, lock: Bool) async {
        do {
            let response = try await api.setNoteLock(note, lock: lock, user: user, sha: sha)
            notes = response.notes
            sha = response.sha
            status = lock ? "Note protected 🔒" : "Note unlocked."
        } catch {
            status = "Could not change that note."
        }
    }

    func editLetter(_ letter: OpenWhenLetterApi, body: [String]) async -> Bool {
        do {
            letters = try await api.editOpenWhenLetter(user: user, id: letter.id, body: body)
            status = "Letter updated 💌"
            return true
        } catch {
            status = "Could not update that letter."
            return false
        }
    }
}

@MainActor
struct MessagesView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: MessagesViewModel

    @State private var showingAddNote = false
    @State private var newNoteTitle = ""
    @State private var newNoteBody = ""
    @State private var editingNote: Note? = nil
    @State private var selectedLetter: OpenWhenLetterApi? = nil

    init(user: String) {
        _model = StateObject(wrappedValue: MessagesViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Little notes",
                    title: "Messages",
                    subtitle: "Tiny notes for each other — and letters for the moments that need one."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteSectionTitle(text: "Open when…")
                    Text("Eight letters, written by Luke — open the one for how you feel right now.")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        ForEach(model.letters) { letter in
                            Button { selectedLetter = letter } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(letter.emoji).font(.title2)
                                    Text(letter.title)
                                        .font(.headline)
                                        .foregroundColor(Site.navyHeading)
                                        .multilineTextAlignment(.leading)
                                    if !letter.written.isEmpty {
                                        Text("Written \(letter.written)")
                                            .font(.caption)
                                            .foregroundColor(Site.muted)
                                    }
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

                    SiteSectionTitle(text: "Notes")
                    SiteButton(title: "✉️ Leave a note") { showingAddNote = true }

                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else if model.notes.isEmpty {
                        SiteCard {
                            Text("No notes yet — leave the first one.")
                                .foregroundColor(Site.muted)
                        }
                    } else {
                        ForEach(model.notes) { note in
                            SiteCard {
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack {
                                        Text(note.title.isEmpty ? "A note" : note.title)
                                            .font(.headline)
                                            .foregroundColor(Site.navyHeading)
                                        Spacer()
                                        if note.locked {
                                            Text("🔒 Protected")
                                                .font(.caption)
                                                .foregroundColor(Site.muted)
                                        }
                                    }
                                    Text(note.body)
                                        .foregroundColor(Site.navyHeading)
                                    HStack(spacing: 12) {
                                        Text("\(note.author.isEmpty ? "One of us" : note.author) · \(formatIsoDay(note.date))")
                                            .font(.caption)
                                            .foregroundColor(Site.muted)
                                        Spacer()
                                        if note.canEdit(currentUser: user) {
                                            Button("Edit") { editingNote = note }
                                                .font(.caption)
                                        }
                                        if note.canLock(currentUser: user) {
                                            Button("Protect") {
                                                Task { await model.setLock(note, lock: true) }
                                            }
                                            .font(.caption)
                                        }
                                        if note.canUnlock(currentUser: user) {
                                            Button("Unprotect") {
                                                Task { await model.setLock(note, lock: false) }
                                            }
                                            .font(.caption)
                                        }
                                        if note.canDelete(currentUser: user) {
                                            Button("Delete") {
                                                Task { await model.deleteNote(note) }
                                            }
                                            .font(.caption)
                                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                        }
                                    }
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
        .sheet(isPresented: $showingAddNote) {
            NoteEditorSheet(title: "Leave a note", noteTitle: "", noteBody: "") { title, body in
                if await model.addNote(title: title, body: body) {
                    showingAddNote = false
                }
            }
        }
        .sheet(item: $editingNote) { note in
            NoteEditorSheet(title: "Edit note", noteTitle: note.title, noteBody: note.body) { title, body in
                if await model.editNote(note, title: title, body: body) {
                    editingNote = nil
                }
            }
        }
        .sheet(item: $selectedLetter) { letter in
            OpenWhenLetterSheet(letter: letter, canEdit: user == "Luke") { body in
                if await model.editLetter(letter, body: body) {
                    selectedLetter = nil
                }
            }
        }
    }
}

private struct NoteEditorSheet: View {
    let title: String
    @State private var noteTitle: String
    @State private var noteBody: String
    let onSave: (String, String) async -> Void
    @Environment(\.dismiss) private var dismiss

    init(title: String, noteTitle: String, noteBody: String, onSave: @escaping (String, String) async -> Void) {
        self.title = title
        _noteTitle = State(initialValue: noteTitle)
        _noteBody = State(initialValue: noteBody)
        self.onSave = onSave
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField("Title", text: $noteTitle)
                TextField("Write it here…", text: $noteBody, axis: .vertical)
                    .lineLimit(8...)
            }
            .navigationTitle(title)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let body = noteBody.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !body.isEmpty else { return }
                        Task {
                            await onSave(noteTitle.trimmingCharacters(in: .whitespacesAndNewlines), body)
                        }
                    }
                    .disabled(noteBody.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
}

private struct OpenWhenLetterSheet: View {
    let letter: OpenWhenLetterApi
    let canEdit: Bool
    let onSave: ([String]) async -> Void

    @State private var editing = false
    @State private var editedBody: String = ""
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text(letter.emoji).font(.largeTitle)
                    Text(letter.title)
                        .font(.siteTitle2)
                        .foregroundColor(Site.navyHeading)
                    if !letter.written.isEmpty {
                        Text("Written \(letter.written)")
                            .font(.subheadline)
                            .foregroundColor(Site.muted)
                    }
                    if editing {
                        TextField("One line per paragraph", text: $editedBody, axis: .vertical)
                            .lineLimit(12...)
                            .padding(12)
                            .background(Color.white)
                            .cornerRadius(12)
                        Text("One paragraph per line — the letter keeps your line breaks.")
                            .font(.caption)
                            .foregroundColor(Site.muted)
                    } else {
                        ForEach(letter.body, id: \.self) { line in
                            Text(line)
                                .foregroundColor(Site.navyHeading)
                        }
                    }
                    Text("❤️")
                        .font(.largeTitle)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.top, 8)
                }
                .padding(16)
            }
            .background(Site.cream.ignoresSafeArea())
            .navigationTitle("Open when…")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
                if canEdit {
                    ToolbarItem(placement: .confirmationAction) {
                        if editing {
                            Button("Save") {
                                let lines = editedBody
                                    .components(separatedBy: .newlines)
                                    .map { $0.trimmingCharacters(in: .whitespaces) }
                                    .filter { !$0.isEmpty }
                                guard !lines.isEmpty else { return }
                                Task { await onSave(lines) }
                            }
                        } else {
                            Button("Edit") {
                                editedBody = letter.body.joined(separator: "\n")
                                editing = true
                            }
                        }
                    }
                }
            }
        }
    }
}
