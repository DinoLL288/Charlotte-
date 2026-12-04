import SwiftUI

// Bucket list — bucket-list.html: items, add, check off, remove.
// Same storage as the site (GET/POST /api/bucket-list).

@MainActor
final class BucketListViewModel: ObservableObject {
    @Published var items: [BucketItem] = []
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
            items = try await api.bucketList()
            error = nil
        } catch {
            self.error = "Could not load the bucket list."
        }
    }

    func add(text: String) async -> Bool {
        do {
            items = try await api.addBucketItem(text: text, addedBy: user)
            status = "Added to the bucket list 🪣"
            return true
        } catch {
            status = "Could not add that."
            return false
        }
    }

    func toggle(_ item: BucketItem) async {
        do {
            items = try await api.toggleBucketItem(id: item.id, done: !item.done, doneBy: user)
        } catch {
            status = "Could not update that."
        }
    }

    func remove(_ item: BucketItem) async {
        do {
            items = try await api.removeBucketItem(id: item.id)
            status = "Removed from the bucket list."
        } catch {
            status = "Could not remove that."
        }
    }
}

@MainActor
struct BucketListView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: BucketListViewModel

    @State private var showingAdd = false
    @State private var newText = ""

    init(user: String) {
        _model = StateObject(wrappedValue: BucketListViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    private var openItems: [BucketItem] { model.items.filter { !$0.done } }
    private var doneItems: [BucketItem] { model.items.filter { $0.done } }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Someday, together",
                    title: "Bucket list",
                    subtitle: "\(doneItems.count) of \(model.items.count) done — the best ones are still ahead of us."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteButton(title: "🪣 Add a dream") { showingAdd = true }

                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else if model.items.isEmpty {
                        SiteCard {
                            Text("Nothing on the list yet — dream up the first one.")
                                .foregroundColor(Site.muted)
                        }
                    } else {
                        if !openItems.isEmpty {
                            SiteSectionTitle(text: "Still to do")
                            ForEach(openItems) { item in
                                bucketRow(item)
                            }
                        }
                        if !doneItems.isEmpty {
                            SiteSectionTitle(text: "Done ✓")
                            ForEach(doneItems) { item in
                                bucketRow(item)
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
                    TextField("Something we want to do together…", text: $newText, axis: .vertical)
                        .lineLimit(3...)
                }
                .navigationTitle("Add to the bucket list")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { showingAdd = false }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Add") {
                            let text = newText.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !text.isEmpty else { return }
                            Task {
                                if await model.add(text: text) {
                                    newText = ""
                                    showingAdd = false
                                }
                            }
                        }
                        .disabled(newText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
        }
    }

    private func bucketRow(_ item: BucketItem) -> some View {
        SiteCard {
            HStack(alignment: .top, spacing: 12) {
                Button {
                    Task { await model.toggle(item) }
                } label: {
                    Image(systemName: item.done ? "checkmark.circle.fill" : "circle")
                        .font(.title2)
                        .foregroundColor(item.done ? Site.blue : Site.muted)
                }
                .buttonStyle(.plain)
                VStack(alignment: .leading, spacing: 4) {
                    Text(item.text)
                        .font(.headline)
                        .foregroundColor(Site.navyHeading)
                        .strikethrough(item.done)
                    Text(item.done
                         ? "Done\(item.doneBy.isEmpty ? "" : " by \(item.doneBy)")"
                         : "Added by \(item.addedBy.isEmpty ? "one of us" : item.addedBy)")
                        .font(.caption)
                        .foregroundColor(Site.muted)
                }
                Spacer()
                Button("Remove") {
                    Task { await model.remove(item) }
                }
                .font(.caption)
                .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
            }
        }
    }
}
