import SwiftUI

// Add your own emotion — the "add your own emotion" form from the
// mood tracker (mood.html). A name and an emoji, saved forever via
// /api/custom-moods, shared between both of us. The server checks
// the same rules: one emoji (a single pictograph, or several joined
// with zero-width joiners), a name of 1–30 characters, no reusing a
// built-in mood's emoji, and at most 50 custom moods. Only the author
// may delete their own.
struct CustomMoodFormView: View {
    let user: String
    let customs: [CustomMood]
    let onAdd: (String, String) async -> Bool
    let onDelete: (CustomMood) async -> Void
    let onDone: () -> Void

    @State private var emoji = ""
    @State private var name = ""
    @State private var formError: String? = nil
    @State private var saving = false

    private var emojiValid: Bool { isValidCustomEmoji(emoji) }
    private var nameValid: Bool { isValidCustomMoodName(name) }
    private var duplicate: Bool {
        builtInEmojis.contains(emoji.trimmingCharacters(in: .whitespaces))
        || customs.contains { $0.emoji == emoji.trimmingCharacters(in: .whitespaces) }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text("Anyone can add a new emotion — sometimes the preset ones don’t fit, and Charlotte’s emotions are complicated.")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                    HStack {
                        TextField("Emoji", text: $emoji)
                        if !emoji.isEmpty {
                            Text(emojiValid && !duplicate ? "✓" : "✕")
                                .foregroundColor(emojiValid && !duplicate ? .green : .red)
                        }
                    }
                    TextField("Name for this feeling", text: $name)
                    if !emoji.isEmpty && !emojiValid {
                        Text("Pick a single emoji.")
                            .font(.caption)
                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                    }
                    if !emoji.isEmpty && emojiValid && duplicate {
                        Text("That emoji is already a mood.")
                            .font(.caption)
                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                    }
                    if !name.isEmpty && !nameValid {
                        Text("Give it a short name (1–30 characters).")
                            .font(.caption)
                            .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                    }
                }
                Section {
                    SiteButton(title: saving ? "Saving…" : "Add this emotion", isEnabled: !saving && emojiValid && nameValid && !duplicate) {
                        Task {
                            saving = true
                            defer { saving = false }
                            if await onAdd(emoji.trimmingCharacters(in: .whitespaces), name.trimmingCharacters(in: .whitespaces)) {
                                emoji = ""
                                name = ""
                                formError = nil
                            } else {
                                formError = "Could not add that emotion."
                            }
                        }
                    }
                    if let formError {
                        Text(formError).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                    }
                }

                if !customs.isEmpty {
                    Section("Our custom emotions") {
                        ForEach(customs) { custom in
                            HStack {
                                Text(custom.emoji).font(.title2)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(custom.name).foregroundColor(Site.navyHeading)
                                    Text("Added by \(custom.author.isEmpty ? "one of us" : custom.author)")
                                        .font(.caption)
                                        .foregroundColor(Site.muted)
                                }
                                Spacer()
                                if custom.author == user {
                                    Button("Delete") {
                                        Task { await onDelete(custom) }
                                    }
                                    .font(.caption)
                                    .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Add your own emotion")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done", action: onDone)
                }
            }
        }
    }
}
