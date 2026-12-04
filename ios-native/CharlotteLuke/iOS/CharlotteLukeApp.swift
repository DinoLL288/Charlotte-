import SwiftUI

// iOS app shell: a NavigationStack over the shared screens. The hub is
// the root; the feature screens are pushed from it.
@main
struct CharlotteLukeApp: App {
    @StateObject private var appState = AppState()
    @State private var path: [AppRoute] = []

    var body: some Scene {
        WindowGroup {
            Group {
                if appState.isSignedIn, let user = appState.user {
                    NavigationStack(path: $path) {
                        HubView()
                            .navigationDestination(for: AppRoute.self) { route in
                                switch route {
                                case .hub:
                                    HubView()
                                case .mood:
                                    MoodView(user: user)
                                        .navigationTitle("Mood tracker")
                                case .bathroom:
                                    BathroomView(user: user)
                                        .navigationTitle("Bathroom check-ins")
                                case .calendar:
                                    CalendarView(user: user)
                                        .navigationTitle("Calendar")
                                case .plant:
                                    PlantView(user: user)
                                        .navigationTitle("Our plant")
                                case .gallery:
                                    GalleryView(user: user)
                                        .navigationTitle("Gallery")
                                case .whiteboard:
                                    WhiteboardView(user: user)
                                        .navigationTitle("Whiteboard")
                                case .vault:
                                    VaultView()
                                        .navigationTitle("Our little safe")
                                case .comingSoon(let title):
                                    Text("\(title) is coming in a later update.")
                                        .foregroundColor(Site.muted)
                                        .navigationTitle(title)
                                }
                            }
                    }
                    .onChange(of: appState.route) { route in
                        // Hub tiles that are real screens push; the hub
                        // itself pops back to the root.
                        if route == .hub {
                            path = []
                        }
                    }
                    .onChange(of: appState.user) { _ in
                        path = []
                    }
                } else if appState.isCheckingSession {
                    ProgressView("Checking your sign-in…")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(Site.cream)
                } else {
                    LoginView()
                }
            }
            .environmentObject(appState)
            .task {
                await appState.restoreSession()
            }
        }
    }
}
