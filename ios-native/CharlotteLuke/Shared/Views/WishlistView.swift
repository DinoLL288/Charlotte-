import SwiftUI

// Wishlist — wishlist.html: items list, add, mark bought, remove.
// Same storage as the site (GET/POST /api/wishlist).

@MainActor
final class WishlistViewModel: ObservableObject {
    @Published var items: [WishlistItem] = []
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
            items = try await api.wishlist()
            error = nil
        } catch {
            self.error = "Could not load the wishlist."
        }
    }

    func add(name: String, link: String, price: String) async -> Bool {
        do {
            items = try await api.addWishlistItem(name: name, link: link, price: price, addedBy: user)
            status = "Added to the wishlist 🎁"
            return true
        } catch {
            status = "Could not add that."
            return false
        }
    }

    func setBought(_ item: WishlistItem, bought: Bool) async {
        do {
            items = try await api.setWishlistBought(id: item.id, bought: bought, boughtBy: user)
        } catch {
            status = "Could not update that."
        }
    }

    func remove(_ item: WishlistItem) async {
        do {
            items = try await api.removeWishlistItem(id: item.id)
            status = "Removed from the wishlist."
        } catch {
            status = "Could not remove that."
        }
    }
}

@MainActor
struct WishlistView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: WishlistViewModel

    @State private var showingAdd = false
    @State private var newName = ""
    @State private var newLink = ""
    @State private var newPrice = ""

    init(user: String) {
        _model = StateObject(wrappedValue: WishlistViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Little wishes",
                    title: "Wishlist",
                    subtitle: "Things we’d love, for birthdays and just-because days."
                )

                VStack(alignment: .leading, spacing: 16) {
                    SiteButton(title: "🎁 Add something") { showingAdd = true }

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
                            Text("Nothing on the wishlist yet — add the first wish.")
                                .foregroundColor(Site.muted)
                        }
                    } else {
                        ForEach(model.items) { item in
                            SiteCard {
                                HStack(alignment: .top, spacing: 12) {
                                    Button {
                                        Task { await model.setBought(item, bought: !item.bought) }
                                    } label: {
                                        Image(systemName: item.bought ? "checkmark.circle.fill" : "circle")
                                            .font(.title2)
                                            .foregroundColor(item.bought ? Site.blue : Site.muted)
                                    }
                                    .buttonStyle(.plain)
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(item.name)
                                            .font(.headline)
                                            .foregroundColor(Site.navyHeading)
                                            .strikethrough(item.bought)
                                        if let price = item.price {
                                            Text(priceText(price))
                                                .font(.subheadline)
                                                .foregroundColor(Site.sectionGold)
                                        }
                                        if !item.link.isEmpty, let url = URL(string: item.link) {
                                            Link("View it ↗", destination: url)
                                                .font(.subheadline)
                                        }
                                        Text(item.bought
                                             ? "Bought\(item.boughtBy.isEmpty ? "" : " by \(item.boughtBy)")"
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
                    TextField("What is it?", text: $newName)
                    TextField("Link (optional)", text: $newLink)
                        .keyboardType(.URL)
                        .autocapitalization(.none)
                    TextField("Price (optional)", text: $newPrice)
                        .keyboardType(.decimalPad)
                }
                .navigationTitle("Add to the wishlist")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { showingAdd = false }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Add") {
                            let name = newName.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !name.isEmpty else { return }
                            Task {
                                if await model.add(
                                    name: name,
                                    link: newLink.trimmingCharacters(in: .whitespacesAndNewlines),
                                    price: newPrice.trimmingCharacters(in: .whitespacesAndNewlines)
                                ) {
                                    newName = ""
                                    newLink = ""
                                    newPrice = ""
                                    showingAdd = false
                                }
                            }
                        }
                        .disabled(newName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
        }
    }

    private func priceText(_ price: Double) -> String {
        if price == price.rounded() {
            return "$\(Int(price))"
        }
        return String(format: "$%.2f", price)
    }
}
