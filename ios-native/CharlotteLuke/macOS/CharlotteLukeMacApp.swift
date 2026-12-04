import SwiftUI

// macOS app shell: a REAL Mac app, not the iPhone app in a phone window —
// a resizable window with a sidebar (NavigationSplitView) and menu-bar
// commands (Cmd+1…9 jump to the main sections, Cmd+Opt+S toggles the
// sidebar). The screens themselves are the same shared SwiftUI views
// as iOS; only the shell differs. The sidebar covers every screen, so
// nothing is only reachable from a Hub tile.
@main
struct CharlotteLukeMacApp: App {
    @StateObject private var appState = AppState()
    @State private var columnVisibility = NavigationSplitViewVisibility.all

    var body: some Scene {
        WindowGroup {
            Group {
                if appState.isSignedIn, let user = appState.user {
                    NavigationSplitView(columnVisibility: $columnVisibility) {
                        MacSidebar(user: user)
                    } detail: {
                        MacDetail(user: user)
                    }
                    .navigationSplitViewStyle(.balanced)
                } else if appState.isCheckingSession {
                    ProgressView("Checking your sign-in…")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(Site.cream)
                } else {
                    LoginView()
                        .frame(minWidth: 420, minHeight: 560)
                }
            }
            .environmentObject(appState)
            .task {
                // The offline outbox watches for reconnection from
                // launch; Mood and Bathroom flush on load too.
                OfflineSync.shared.start()
                await appState.restoreSession()
            }
        }
        .defaultSize(width: 1100, height: 750)
        .windowResizability(.contentMinSize)
        .commands {
            CommandMenu("Go") {
                Button("Hub") { appState.route = .hub }
                    .keyboardShortcut("1", modifiers: .command)
                Button("Mood tracker") { appState.route = .mood }
                    .keyboardShortcut("2", modifiers: .command)
                Button("Bathroom check-ins") { appState.route = .bathroom }
                    .keyboardShortcut("3", modifiers: .command)
                Button("Calendar") { appState.route = .calendar }
                    .keyboardShortcut("4", modifiers: .command)
                Button("Our plant") { appState.route = .plant }
                    .keyboardShortcut("5", modifiers: .command)
                Button("Gallery") { appState.route = .gallery }
                    .keyboardShortcut("6", modifiers: .command)
                Button("Whiteboard") { appState.route = .whiteboard }
                    .keyboardShortcut("7", modifiers: .command)
                Button("Vault") { appState.route = .vault }
                    .keyboardShortcut("8", modifiers: .command)
                Button("Games") { appState.route = .games }
                    .keyboardShortcut("9", modifiers: .command)
                Divider()
                Button("Upload a video") { appState.route = .videoUpload }
                Button("Journal") { appState.route = .journal }
                Button("Wishlist") { appState.route = .wishlist }
                Button("Timeline") { appState.route = .timeline }
                Button("Messages") { appState.route = .messages }
                Button("Love store") { appState.route = .loveStore }
                Button("Achievements") { appState.route = .achievements }
                Button("Advent calendar") { appState.route = .advent }
                Button("Photo of the day") { appState.route = .photoOfTheDay }
                Button("Milestones") { appState.route = .milestones }
                Button("Our Story") { appState.route = .story }
                Button("Bucket list") { appState.route = .bucketList }
                Button("On this day") { appState.route = .onThisDay }
                Button("Secrets journey") { appState.route = .secrets }
                Button("Watch together") { appState.route = .watch }
            }
            CommandMenu("View") {
                Button("Toggle Sidebar") {
                    withAnimation {
                        columnVisibility = columnVisibility == .all ? .detailOnly : .all
                    }
                }
                .keyboardShortcut("s", modifiers: [.command, .option])
            }
        }
    }
}

private struct MacSidebar: View {
    @EnvironmentObject private var appState: AppState
    let user: String

    var body: some View {
        List(selection: $appState.route) {
            Section("Our little universe") {
                Label("Hub", systemImage: "house").tag(AppRoute.hub)
                Label("Mood tracker", systemImage: "face.smiling").tag(AppRoute.mood)
                Label("Bathroom check-ins", systemImage: "figure.stand").tag(AppRoute.bathroom)
            }
            Section("Plans & dates") {
                Label("Calendar", systemImage: "calendar").tag(AppRoute.calendar)
                Label("Our plant", systemImage: "leaf").tag(AppRoute.plant)
            }
            Section("Memories") {
                Label("Gallery", systemImage: "photo").tag(AppRoute.gallery)
                Label("Upload a video", systemImage: "video.badge.plus").tag(AppRoute.videoUpload)
                Label("Journal", systemImage: "book").tag(AppRoute.journal)
                Label("Wishlist", systemImage: "gift").tag(AppRoute.wishlist)
                Label("Timeline", systemImage: "photo.on.rectangle").tag(AppRoute.timeline)
                Label("Photo of the day", systemImage: "camera").tag(AppRoute.photoOfTheDay)
                Label("Milestones", systemImage: "flag").tag(AppRoute.milestones)
                Label("Our Story", systemImage: "book.pages").tag(AppRoute.story)
                Label("Bucket list", systemImage: "checkmark.circle").tag(AppRoute.bucketList)
                Label("On this day", systemImage: "clock.arrow.circlepath").tag(AppRoute.onThisDay)
            }
            Section("Words & letters") {
                Label("Messages", systemImage: "envelope").tag(AppRoute.messages)
                Label("Secrets journey", systemImage: "key").tag(AppRoute.secrets)
            }
            Section("Play") {
                Label("Games", systemImage: "gamecontroller").tag(AppRoute.games)
                Label("Watch together", systemImage: "play.tv").tag(AppRoute.watch)
                Label("Love store", systemImage: "heart").tag(AppRoute.loveStore)
                Label("Achievements", systemImage: "trophy").tag(AppRoute.achievements)
                Label("Advent calendar", systemImage: "gift.fill").tag(AppRoute.advent)
                Label("Whiteboard", systemImage: "pencil.and.scribble").tag(AppRoute.whiteboard)
                Label("Vault", systemImage: "lock").tag(AppRoute.vault)
            }
        }
        .listStyle(.sidebar)
        .navigationTitle("Charlotte & Luke")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button("Sign out") {
                    Task { await appState.signOut() }
                }
            }
        }
    }
}

private struct MacDetail: View {
    @EnvironmentObject private var appState: AppState
    let user: String

    var body: some View {
        switch appState.route {
        case .hub:
            HubView()
        case .mood:
            MoodView(user: user)
        case .bathroom:
            BathroomView(user: user)
        case .calendar:
            CalendarView(user: user)
        case .plant:
            PlantView(user: user)
        case .gallery:
            GalleryView(user: user)
        case .videoUpload:
            VideoUploadView()
        case .whiteboard:
            WhiteboardView(user: user)
        case .vault:
            VaultView()
        case .games:
            GamesView(user: user)
        case .saveTheHeart:
            SaveTheHeartView(user: user)
        case .ourWord:
            OurWordView(user: user)
        case .fourInARow:
            FourInARowView(user: user)
        case .bubblePop:
            BubblePopView(user: user)
        case .colorTap:
            ColorTapView()
        case .ballCourse:
            BallCourseView(user: user)
        case .dateSpinner:
            DateSpinnerView()
        case .wouldYouRather:
            WouldYouRatherView(user: user)
        case .journal:
            JournalView(user: user)
        case .wishlist:
            WishlistView(user: user)
        case .timeline:
            TimelineView(user: user)
        case .messages:
            MessagesView(user: user)
        case .loveStore:
            LoveStoreView(user: user)
        case .achievements:
            AchievementsView(user: user)
        case .advent:
            AdventView(user: user)
        case .photoOfTheDay:
            PhotoOfTheDayView()
        case .milestones:
            MilestonesView(user: user)
        case .story:
            StoryView(user: user)
        case .bucketList:
            BucketListView(user: user)
        case .onThisDay:
            OnThisDayView(user: user)
        case .secrets:
            SecretsView(user: user)
        case .watch:
            WatchView(user: user)
        case .comingSoon(let title):
            VStack(spacing: 12) {
                Text(title).font(.siteTitle2).foregroundColor(Site.navyHeading)
                Text("Coming in a later update.")
                    .foregroundColor(Site.muted)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Site.cream)
        }
    }
}
