import SwiftUI

// Ball course — ball-course.html, ball-course.js. An almost-empty page
// where you build a course out of the site's 12 emoji stickers: tap one
// in the tray to add it, drag it where you want, tap × to remove it,
// then drop balls from the top — they fall, bounce off the stickers,
// and roll to the floor. The course is saved per user on this device,
// like the website (localStorage 'charlotte-ball-course-<user>').
//
// The physics is the site's own: gravity 0.35, floor bounce 0.72,
// sticker bounce 0.8, a ball that sits nearly still on the floor for
// 4 seconds fades out. No physics engine, just the same numbers.

@MainActor
final class BallCourseModel: ObservableObject {
    let user: String
    private let defaults = UserDefaults.standard

    @Published var stickers: [PlacedSticker] = []
    @Published var balls: [CourseBall] = []
    @Published var areaSize: CGSize = .zero

    private var nextUid = 1
    private var lastTick = Date()

    private var storeKey: String { "charlotte-ball-course-\(user)" }

    init(user: String) {
        self.user = user
        load()
    }

    private func load() {
        guard let raw = defaults.data(forKey: storeKey),
              let saved = try? JSONDecoder().decode([PlacedSticker].self, from: raw) else { return }
        stickers = saved.filter { ballCourseStickerById($0.id) != nil }
        nextUid = (stickers.map(\.uid).max() ?? 0) + 1
    }

    private func save() {
        defaults.set(try? JSONEncoder().encode(stickers), forKey: storeKey)
    }

    func addSticker(id: String) {
        guard ballCourseStickerById(id) != nil else { return }
        // Drop it in near the top, slightly off-centre, like the site.
        stickers.append(PlacedSticker(
            uid: nextUid,
            id: id,
            x: Double.random(in: 0.3...0.7),
            y: Double.random(in: 0.15...0.35)
        ))
        nextUid += 1
        save()
    }

    func removeSticker(uid: Int) {
        stickers.removeAll { $0.uid == uid }
        save()
    }

    func moveSticker(uid: Int, to point: CGPoint) {
        guard areaSize.width > 0, areaSize.height > 0,
              let index = stickers.firstIndex(where: { $0.uid == uid }) else { return }
        let r = ballCourseStickerRadius
        stickers[index].x = min(max(Double(point.x) / areaSize.width, r / areaSize.width), 1 - r / areaSize.width)
        stickers[index].y = min(max(Double(point.y) / areaSize.height, r / areaSize.height), 1 - r / areaSize.height)
    }

    func moveEnded() {
        save()
    }

    func dropBall() {
        guard balls.count < ballCourseMaxBalls, areaSize.width > 0 else { return }
        let r = Double.random(in: 8...13)
        balls.append(CourseBall(
            x: Double.random(in: r...(areaSize.width - r)),
            y: r,
            vx: Double.random(in: -0.5...0.5),
            vy: 0,
            r: r,
            hue: Double.random(in: 0...360)
        ))
    }

    func clearBalls() {
        balls = []
    }

    /// One frame of physics, like the site's requestAnimationFrame loop.
    func tick(now: Date) {
        guard areaSize.width > 0, areaSize.height > 0 else { return }
        let dtMs = min(40, now.timeIntervalSince(lastTick) * 1000)
        lastTick = now
        let points = stickers.map { (x: $0.x * areaSize.width, y: $0.y * areaSize.height) }
        var updated = balls
        for i in updated.indices {
            ballCourseStep(&updated[i], dtMs: dtMs, width: areaSize.width, height: areaSize.height, stickers: points)
        }
        // Ball-to-ball nudges, pairwise.
        for i in updated.indices {
            for j in (i + 1)..<updated.count {
                var first = updated[i]
                var second = updated[j]
                ballCourseCollideBalls(&first, &second)
                updated[i] = first
                updated[j] = second
            }
        }
        updated.removeAll { ballCourseIsResting($0) }
        balls = updated
    }
}

struct BallCourseView: View {
    let user: String
    @StateObject private var model: BallCourseModel
    private let frameTimer = Timer.publish(every: 1 / 60, on: .main, in: .common).autoconnect()

    init(user: String) {
        self.user = user
        _model = StateObject(wrappedValue: BallCourseModel(user: user))
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                SiteHero(
                    eyebrow: "Games",
                    title: "Ball course",
                    subtitle: "Build a course from stickers, then drop balls and watch them bounce off."
                )
                VStack(spacing: 16) {
                    // The course area.
                    GeometryReader { proxy in
                        ZStack {
                            RoundedRectangle(cornerRadius: 20)
                                .fill(Color.white.opacity(0.7))
                            // Balls, drawn as coloured discs.
                            ForEach(model.balls.indices, id: \.self) { i in
                                let ball = model.balls[i]
                                Circle()
                                    .fill(Color(hue: ball.hue / 360, saturation: 0.75, brightness: 0.95))
                                    .frame(width: ball.r * 2, height: ball.r * 2)
                                    .position(x: ball.x, y: ball.y)
                            }
                            // Placed stickers, draggable, with a × to remove.
                            ForEach(model.stickers, id: \.uid) { sticker in
                                placedSticker(sticker)
                                    .position(x: sticker.x * proxy.size.width,
                                              y: sticker.y * proxy.size.height)
                            }
                            if model.stickers.isEmpty {
                                Text("Tap a sticker below to start your course.")
                                    .font(.subheadline)
                                    .foregroundColor(Site.muted)
                            }
                        }
                        .onAppear { model.areaSize = proxy.size }
                        .onChange(of: proxy.size) { size in model.areaSize = size }
                        .coordinateSpace(name: "courseArea")
                    }
                    .frame(height: 420)
                    .onReceive(frameTimer) { now in model.tick(now: now) }

                    HStack(spacing: 10) {
                        SiteButton(title: "Drop a ball") { model.dropBall() }
                        SiteButton(title: "Clear balls", isSecondary: true) { model.clearBalls() }
                        Spacer()
                        Text("\(model.balls.count) balls")
                            .font(.subheadline)
                            .foregroundColor(Site.muted)
                    }

                    // The sticker tray.
                    SiteCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Stickers — tap to add")
                                .font(.headline)
                                .foregroundColor(Site.navyHeading)
                            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 6), spacing: 8) {
                                ForEach(ballCourseStickers, id: \.id) { sticker in
                                    Button {
                                        model.addSticker(id: sticker.id)
                                    } label: {
                                        Text(sticker.icon)
                                            .font(.largeTitle)
                                            .frame(maxWidth: .infinity, minHeight: 52)
                                            .background(Site.wash)
                                            .cornerRadius(12)
                                    }
                                    .accessibilityLabel("Add \(sticker.name)")
                                }
                            }
                            Text("Drag a placed sticker to move it. Tap × on one to remove it. Your course saves on this device.")
                                .font(.caption)
                                .foregroundColor(Site.muted)
                        }
                    }
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
    }

    private func placedSticker(_ sticker: PlacedSticker) -> some View {
        let def = ballCourseStickerById(sticker.id)
        return ZStack(alignment: .topTrailing) {
            Text(def?.icon ?? "❓")
                .font(.system(size: 40))
                .frame(width: 52, height: 52)
                .background(Color.white.opacity(0.9))
                .clipShape(Circle())
                .shadow(radius: 3)
            Button("×") { model.removeSticker(uid: sticker.uid) }
                .font(.headline)
                .fontWeight(.bold)
                .foregroundColor(.white)
                .frame(width: 22, height: 22)
                .background(Color.red.opacity(0.85))
                .clipShape(Circle())
                .offset(x: 6, y: -6)
                .accessibilityLabel("Remove \(def?.name ?? "sticker")")
        }
        .gesture(
            DragGesture(coordinateSpace: .named("courseArea"))
                .onChanged { value in
                    model.moveSticker(uid: sticker.uid, to: value.location)
                }
                .onEnded { _ in model.moveEnded() }
        )
        .accessibilityLabel("\(def?.name ?? "Sticker") — drag to move")
    }
}
