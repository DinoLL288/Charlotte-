import SwiftUI

// Our little safe — vault.html + assets/js/vault.js, ported the way
// the Android app did it (VaultScreen.kt): a shared passphrase (at
// least 10 characters) seals logins with AES-GCM before anything
// reaches the site, so the server only ever stores an opaque blob.
//
// The passphrase and the derived key only ever live in memory. The
// safe locks itself after 5 idle minutes (the site's IDLE_MS) and
// the moment the app goes to the background — app-wide auto-lock,
// like the Android app's VaultAutoLock — and leaving the screen
// locks it too.
@MainActor
final class VaultViewModel: ObservableObject {
    @Published var blob: VaultBlob? = nil
    @Published var entries: [VaultEntry] = []
    @Published var unlocked = false
    @Published var loading = true
    @Published var status: String? = nil
    @Published var busy = false

    private let api = ApiClient.shared
    private var passphrase: String? = nil
    private var idleTimer: Timer? = nil

    var hasVault: Bool { blob != nil }

    func load() async {
        loading = true
        defer { loading = false }
        do {
            let response = try await api.vault()
            blob = response.vault
            status = nil
        } catch {
            status = "Our little safe is temporarily unavailable."
        }
    }

    /// The idle timer: 5 minutes from the last thing the user did in
    /// the safe, then it locks itself. Every action bumps it.
    func bumpIdle() {
        idleTimer?.invalidate()
        guard unlocked else { return }
        idleTimer = Timer.scheduledTimer(withTimeInterval: 5 * 60, repeats: false) { [weak self] _ in
            Task { @MainActor in
                self?.lockNow(message: "It locked itself while we were away. Type our passphrase to carry on.")
            }
        }
    }

    func lockNow(message: String? = nil) {
        idleTimer?.invalidate()
        idleTimer = nil
        passphrase = nil
        entries = []
        unlocked = false
        status = message ?? "Locked. Type our passphrase when we’re ready to peek inside."
    }

    /// First run: make a safe with a shared passphrase.
    func setup(passphrase: String) async -> Bool {
        guard passphrase.count >= 10 else {
            status = "Make it at least 10 characters so it’s worth keeping."
            return false
        }
        busy = true
        defer { busy = false }
        do {
            let data = VaultData(entries: [], updatedAt: isoNow())
            let blob = try seal(data: data, passphrase: passphrase)
            try await api.saveVault(blob)
            self.blob = blob
            self.passphrase = passphrase
            self.entries = []
            self.unlocked = true
            status = "Our safe is ready."
            bumpIdle()
            return true
        } catch {
            status = "Could not make our safe."
            return false
        }
    }

    /// Open the safe with the shared passphrase.
    func unlock(passphrase: String) async -> Bool {
        guard let blob else {
            status = "There isn’t a safe yet — make one with a passphrase we’ll both remember."
            return false
        }
        busy = true
        defer { busy = false }
        do {
            let json = try vaultUnseal(blob, passphrase: passphrase)
            let data = try JSONDecoder().decode(VaultData.self, from: Data(json.utf8))
            self.passphrase = passphrase
            self.entries = data.entries
            self.unlocked = true
            status = nil
            bumpIdle()
            return true
        } catch let error as VaultCryptoError {
            status = error.errorDescription
            return false
        } catch {
            status = "That passphrase didn’t open it. Take a breath and try again."
            return false
        }
    }

    /// Seal the current entries with the passphrase and save.
    private func persist() async -> Bool {
        guard let passphrase else { return false }
        let now = isoNow()
        let cleaned = entries.map { vaultCleanEntry($0, nowIso: now, newId: UUID().uuidString) }
        entries = cleaned
        do {
            let data = VaultData(entries: cleaned, updatedAt: now)
            let blob = try seal(data: data, passphrase: passphrase)
            guard blob.ciphertext.count <= vaultMaxCiphertext else {
                status = "Our little safe is full. Remove a login or shorten a note, then try again."
                return false
            }
            try await api.saveVault(blob)
            self.blob = blob
            bumpIdle()
            return true
        } catch {
            status = "Could not save our safe right now."
            return false
        }
    }

    private func seal(data: VaultData, passphrase: String) throws -> VaultBlob {
        let encoder = JSONEncoder()
        let jsonData = try encoder.encode(data)
        guard let json = String(data: jsonData, encoding: .utf8) else {
            throw VaultCryptoError.sealFailed
        }
        return try vaultSeal(plaintextJson: json, passphrase: passphrase)
    }

    func addEntry(_ entry: VaultEntry) async {
        entries.append(entry)
        if await persist() { status = "Saved to our safe." }
    }

    func updateEntry(_ entry: VaultEntry) async {
        guard let index = entries.firstIndex(where: { $0.id == entry.id }) else { return }
        var updated = entry
        updated.updatedAt = isoNow()
        entries[index] = updated
        if await persist() { status = "Saved to our safe." }
    }

    func deleteEntry(_ entry: VaultEntry) async {
        entries.removeAll { $0.id == entry.id }
        if await persist() { status = "Removed from our safe." }
    }

    func changePassphrase(to newPassphrase: String) async -> Bool {
        guard newPassphrase.count >= 10 else {
            status = "Make the new one at least 10 characters."
            return false
        }
        guard passphrase != nil else {
            status = "Unlock our safe again before changing the passphrase."
            return false
        }
        busy = true
        defer { busy = false }
        do {
            let data = VaultData(entries: entries, updatedAt: isoNow())
            let blob = try seal(data: data, passphrase: newPassphrase)
            try await api.saveVault(blob)
            self.blob = blob
            self.passphrase = newPassphrase
            status = "Passphrase changed."
            bumpIdle()
            return true
        } catch {
            status = "Could not change the passphrase."
            return false
        }
    }

    func erase() async {
        busy = true
        defer { busy = false }
        do {
            try await api.eraseVault()
        } catch {
            status = "Could not clear our safe right now."
            return
        }
        lockNow()
        blob = nil
        status = "Our safe is empty now — make a new one whenever we’re ready."
    }

    private func isoNow() -> String {
        ISO8601DateFormatter().string(from: Date())
    }
}

@MainActor
struct VaultView: View {
    @StateObject private var model = VaultViewModel()
    @Environment(\.scenePhase) private var scenePhase

    @State private var setupPassphrase = ""
    @State private var setupConfirm = ""
    @State private var unlockPassphrase = ""
    @State private var search = ""
    @State private var showSettings = false
    @State private var entryDialog: VaultEntryDraft? = nil
    @State private var confirmDelete: VaultEntry? = nil
    @State private var confirmErase = false

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Shared logins",
                    title: "Our little safe",
                    subtitle: "Shared logins, locked with a passphrase only we know. The server never sees a readable word."
                )

                VStack(alignment: .leading, spacing: 16) {
                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if !model.hasVault {
                        setupCard
                    } else if !model.unlocked {
                        lockCard
                    } else {
                        safeCard
                    }
                    StatusText(text: model.status)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.load() }
        .onChange(of: scenePhase) { phase in
            // App-wide auto-lock: the moment the app backgrounds, the
            // safe locks — leaving it open in the background is not an option.
            if phase == .background && model.unlocked {
                model.lockNow(message: "It locked itself while we were away. Type our passphrase to carry on.")
            }
        }
        .onDisappear {
            // Leaving the screen locks it too.
            if model.unlocked { model.lockNow() }
        }
        .sheet(item: $entryDialog) { draft in
            VaultEntrySheet(draft: draft) { entry in
                Task {
                    if draft.isNew {
                        await model.addEntry(entry)
                    } else {
                        await model.updateEntry(entry)
                    }
                    entryDialog = nil
                }
            }
        }
        .alert("Remove this login?", isPresented: Binding(get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } }), presenting: confirmDelete) { entry in
            Button("Remove it", role: .destructive) {
                confirmDelete = nil
                Task { await model.deleteEntry(entry) }
            }
            Button("Keep it", role: .cancel) { confirmDelete = nil }
        } message: { entry in
            Text("“\(entry.title)” will be removed from our safe for both of us.")
        }
        .alert("Empty our safe?", isPresented: $confirmErase) {
            Button("Erase everything", role: .destructive) {
                Task { await model.erase() }
            }
            Button("Keep it", role: .cancel) {}
        } message: {
            Text("Every login inside our safe will be deleted for both of us, and the passphrase lock goes with it. This can’t be undone.")
        }
    }

    // MARK: - Setup (no safe yet)

    private var setupCard: some View {
        SiteCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("Make our safe").font(.siteTitle3).foregroundColor(Site.navyHeading)
                Text("Pick a shared passphrase we’ll both remember — at least 10 characters.")
                    .foregroundColor(Site.muted)
                SecureField("Shared passphrase (at least 10 characters)", text: $setupPassphrase)
                    .textFieldStyle(.roundedBorder)
                SecureField("Type it again", text: $setupConfirm)
                    .textFieldStyle(.roundedBorder)
                if !setupPassphrase.isEmpty {
                    Text(vaultStrengthLabel(setupPassphrase))
                        .font(.caption)
                        .foregroundColor(Site.muted)
                }
                SiteButton(title: model.busy ? "Making…" : "Create our safe", isEnabled: !model.busy) {
                    Task {
                        guard setupPassphrase == setupConfirm else {
                            model.status = "Those two don’t match yet — try the second one again."
                            return
                        }
                        if await model.setup(passphrase: setupPassphrase) {
                            setupPassphrase = ""
                            setupConfirm = ""
                        }
                    }
                }
            }
        }
    }

    // MARK: - Locked

    private var lockCard: some View {
        SiteCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("Our safe is locked").font(.siteTitle3).foregroundColor(Site.navyHeading)
                Text("Type our shared passphrase to see what’s inside.")
                    .foregroundColor(Site.muted)
                SecureField("Passphrase", text: $unlockPassphrase)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { Task { await unlock() } }
                SiteButton(title: model.busy ? "Opening…" : "Open our safe", isEnabled: !model.busy) {
                    Task { await unlock() }
                }
                Button("Start over") { confirmErase = true }
                    .font(.subheadline)
                    .foregroundColor(Site.muted)
            }
        }
    }

    private func unlock() async {
        if await model.unlock(passphrase: unlockPassphrase) {
            unlockPassphrase = ""
        } else {
            unlockPassphrase = ""
        }
    }

    // MARK: - Unlocked

    private var safeCard: some View {
        VStack(alignment: .leading, spacing: 16) {
            SiteCard {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        SiteButton(title: "Add a login") {
                            entryDialog = VaultEntryDraft(entry: nil)
                        }
                        Spacer()
                        Button("Lock") { model.lockNow() }
                            .font(.subheadline)
                            .foregroundColor(Site.blue)
                        Button("Settings") { showSettings.toggle() }
                            .font(.subheadline)
                            .foregroundColor(Site.blue)
                    }
                    TextField("Search logins", text: $search)
                        .textFieldStyle(.roundedBorder)
                        .onChange(of: search) { _ in model.bumpIdle() }
                    if showSettings {
                        VaultSettingsCard(model: model, onErase: { confirmErase = true })
                    }
                }
            }

            if filteredEntries.isEmpty {
                SiteCard {
                    Text(model.entries.isEmpty
                         ? "Nothing in our safe yet — add our first login."
                         : "No logins match that search.")
                        .foregroundColor(Site.muted)
                }
            } else {
                ForEach(filteredEntries) { entry in
                    VaultEntryRow(
                        entry: entry,
                        onCopy: { value, label in
                            copyToClipboard(value)
                            model.status = "\(label) copied."
                            model.bumpIdle()
                        },
                        onEdit: { entryDialog = VaultEntryDraft(entry: entry) },
                        onDelete: { confirmDelete = entry }
                    )
                }
            }
        }
    }

    private var filteredEntries: [VaultEntry] {
        let query = search.trimmingCharacters(in: .whitespaces).lowercased()
        guard !query.isEmpty else { return model.entries }
        return model.entries.filter {
            $0.title.lowercased().contains(query)
            || $0.username.lowercased().contains(query)
            || $0.notes.lowercased().contains(query)
        }
    }
}

/// A draft for the add/edit sheet: nil entry means a new login.
struct VaultEntryDraft: Identifiable {
    let entry: VaultEntry?
    var id: String { entry?.id ?? "new" }
    var isNew: Bool { entry == nil }
}

private struct VaultSettingsCard: View {
    @ObservedObject var model: VaultViewModel
    let onErase: () -> Void

    @State private var newPassphrase = ""
    @State private var newConfirm = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Divider()
            Text("Change passphrase").font(.siteTitle3).foregroundColor(Site.navyHeading)
            SecureField("New passphrase (at least 10 characters)", text: $newPassphrase)
                .textFieldStyle(.roundedBorder)
            SecureField("Type it again", text: $newConfirm)
                .textFieldStyle(.roundedBorder)
            SiteButton(title: model.busy ? "Saving…" : "Save new passphrase", isEnabled: !model.busy) {
                Task {
                    guard newPassphrase == newConfirm else {
                        model.status = "Those two don’t match yet — try the second one again."
                        return
                    }
                    if await model.changePassphrase(to: newPassphrase) {
                        newPassphrase = ""
                        newConfirm = ""
                    }
                }
            }
            Button("Erase everything") { onErase() }
                .font(.subheadline)
                .foregroundColor(Color(red: 0x8A / 255, green: 0x4B / 255, blue: 0x2D / 255))
        }
    }
}

private struct VaultEntryRow: View {
    let entry: VaultEntry
    let onCopy: (String, String) -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void

    @State private var passwordShown = false

    var body: some View {
        SiteCard {
            VStack(alignment: .leading, spacing: 8) {
                Text(entry.title).font(.headline).foregroundColor(Site.navyHeading)
                if !entry.notes.isEmpty {
                    Text(entry.notes).font(.subheadline).foregroundColor(Site.muted)
                }
                if !entry.username.isEmpty {
                    HStack {
                        VStack(alignment: .leading, spacing: 0) {
                            Text("Username").font(.caption2).fontWeight(.bold).foregroundColor(Site.muted)
                            Text(entry.username).foregroundColor(Site.navyHeading)
                        }
                        Spacer()
                        Button("Copy") { onCopy(entry.username, "Username") }
                            .font(.caption)
                            .foregroundColor(Site.blue)
                    }
                }
                if !entry.password.isEmpty {
                    HStack {
                        VStack(alignment: .leading, spacing: 0) {
                            Text("Password").font(.caption2).fontWeight(.bold).foregroundColor(Site.muted)
                            Text(passwordShown ? entry.password : String(repeating: "•", count: min(12, entry.password.count)))
                                .foregroundColor(Site.navyHeading)
                        }
                        Spacer()
                        Button("Copy") { onCopy(entry.password, "Password") }
                            .font(.caption)
                            .foregroundColor(Site.blue)
                        Button(passwordShown ? "Hide" : "Show") { passwordShown.toggle() }
                            .font(.caption)
                            .foregroundColor(Site.blue)
                    }
                }
                HStack {
                    Button("Edit", action: onEdit)
                        .font(.caption)
                        .foregroundColor(Site.blue)
                    Button("Remove", action: onDelete)
                        .font(.caption)
                        .foregroundColor(Color(red: 0x8A / 255, green: 0x4B / 255, blue: 0x2D / 255))
                    Spacer()
                }
            }
        }
    }
}

private struct VaultEntrySheet: View {
    let draft: VaultEntryDraft
    let onSave: (VaultEntry) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var title: String
    @State private var username: String
    @State private var password: String
    @State private var notes: String
    @State private var passwordShown = false

    init(draft: VaultEntryDraft, onSave: @escaping (VaultEntry) -> Void) {
        self.draft = draft
        self.onSave = onSave
        _title = State(initialValue: draft.entry?.title ?? "")
        _username = State(initialValue: draft.entry?.username ?? "")
        _password = State(initialValue: draft.entry?.password ?? "")
        _notes = State(initialValue: draft.entry?.notes ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField("Name", text: $title)
                TextField("Username", text: $username)
                HStack {
                    if passwordShown {
                        TextField("Password", text: $password)
                    } else {
                        SecureField("Password", text: $password)
                    }
                    Button(passwordShown ? "Hide" : "Show") { passwordShown.toggle() }
                        .font(.caption)
                }
                Button("Generate a password") { password = vaultGeneratePassword() }
                    .font(.subheadline)
                TextField("Notes (optional)", text: $notes, axis: .vertical)
            }
            .navigationTitle(draft.isNew ? "Add to our safe" : "Edit this login")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(draft.isNew ? "Save it" : "Save changes") {
                        let now = ISO8601DateFormatter().string(from: Date())
                        onSave(VaultEntry(
                            id: draft.entry?.id ?? UUID().uuidString,
                            title: title, username: username, password: password, notes: notes,
                            createdAt: draft.entry?.createdAt ?? now,
                            updatedAt: now
                        ))
                    }
                }
            }
        }
    }
}
