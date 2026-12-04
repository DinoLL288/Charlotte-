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
                                case .videoUpload:
                                    VideoUploadView()
                                        .navigationTitle("Upload a video")
                                case .whiteboard:
                                    WhiteboardView(user: user)
                                        .navigationTitle("Whiteboard")
                                case .vault:
                                    VaultView()
                                        .navigationTitle("Our little safe")
                                case .games:
                                    GamesView(user: user)
                                        .navigationTitle("Games")
                                case .saveTheHeart:
                                    SaveTheHeartView(user: user)
                                        .navigationTitle("Save the heart")
                                case .ourWord:
                                    OurWordView(user: user)
                                        .navigationTitle("Our Word")
                                case .fourInARow:
                                    FourInARowView(user: user)
                                        .navigationTitle("Four in a Row")
                                case .bubblePop:
                                    BubblePopView(user: user)
                                        .navigationTitle("Bubble Pop")
                                case .colorTap:
                                    ColorTapView()
                                        .navigationTitle("Color Tap")
                                case .ballCourse:
                                    BallCourseView(user: user)
                                        .navigationTitle("Ball course")
                                case .dateSpinner:
                                    DateSpinnerView()
                                        .navigationTitle("Date Night Spinner")
                                case .wouldYouRather:
                                    WouldYouRatherView(user: user)
                                        .navigationTitle("Would you rather")
                                case .journal:
                                    JournalView(user: user)
                                        .navigationTitle("Journal")
                                case .wishlist:
                                    WishlistView(user: user)
                                        .navigationTitle("Wishlist")
                                case .timeline:
                                    TimelineView(user: user)
                                        .navigationTitle("Timeline")
                                case .messages:
                                    MessagesView(user: user)
                                        .navigationTitle("Messages")
                                case .loveStore:
                                    LoveStoreView(user: user)
                                        .navigationTitle("Love store")
                                case .achievements:
                                    AchievementsView(user: user)
                                        .navigationTitle("Achievements")
                                case .advent:
                                    AdventView(user: user)
                                        .navigationTitle("Advent calendar")
                                case .photoOfTheDay:
                                    PhotoOfTheDayView()
                                        .navigationTitle("Photo of the day")
                                case .milestones:
                                    MilestonesView(user: user)
                                        .navigationTitle("Milestones")
                                case .story:
                                    StoryView(user: user)
                                        .navigationTitle("Our Story")
                                case .bucketList:
                                    BucketListView(user: user)
                                        .navigationTitle("Bucket list")
                                case .onThisDay:
                                    OnThisDayView(user: user)
                                        .navigationTitle("On this day")
                                case .secrets:
                                    SecretsView(user: user)
                                        .navigationTitle("Secrets journey")
                                case .watch:
                                    WatchView(user: user)
                                        .navigationTitle("Watch together")
                                case .comingSoon(let title):
                                    Text("\(title) is coming in a later update.")
                                        .foregroundColor(Site.muted)
                                        .navigationTitle(title)
                                }
                            }
                    }
                    .onChange(of: appState.route) { route in
                        // Hub tiles that are real screens push; the hub
                        // itself pops back to the root. A screen can
                        // also ask for a route (Gallery → video upload):
                        // push it, unless it is already on top.
                        if route == .hub {
                            path = []
                        } else if path.last != route {
                            path.append(route)
                        }
                    }
                    .onChange(of: path) { newPath in
                        // Keep appState.route in step with the stack,
                        // so a screen can ask for the same route twice
                        // in a row (pop back to Gallery, tap the video
                        // button again). The guards stop the two
                        // handlers echoing each other.
                        if let top = newPath.last {
                            if appState.route != top { appState.route = top }
                        } else if appState.route != .hub {
                            appState.route = .hub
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
                // The offline outbox watches for reconnection from
                // launch; Mood and Bathroom flush on load too.
                OfflineSync.shared.start()
                await appState.restoreSession()
            }
        }
    }
}
