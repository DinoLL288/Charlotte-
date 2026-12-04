import SwiftUI

// Fidget balls — the falling-balls toggle (assets/js/ui-bouncy-balls.js).
// Off by default on phone, same as the site: balls fall from the top
// and pile into a compact centred heap at the bottom, max ~160 balls.
// Spawning is free and endless — it never costs tokens; the live-ball
// cap (80) is just so phones stay smooth. Native animation, no WebView.
//
// The site piles balls at the bottom of the page you can scroll to;
// in the app the overlay covers the screen, so the heap sits at the
// bottom of the visible screen instead — the same thing you see.

@MainActor
final class FidgetBallsModel: ObservableObject {
    @Published private(set) var falling: [FidgetBall] = []
    @Published private(set) var pile: [FidgetBall] = []

    private var spawnAccumulator: Double = 0
    private var lastTick = Date()
    private var width: Double = 375
    private var height: Double = 700

    func setSize(_ size: CGSize) {
        width = max(120, size.width)
        height = max(200, size.height)
    }

    /// One frame: spawn on the site's 180ms tick, step every live ball,
    /// and collect the ones that settled into the heap.
    func tick(now: Date) {
        let dt = min(0.05, now.timeIntervalSince(lastTick))
        lastTick = now
        spawnAccumulator += dt * 1000
        while spawnAccumulator >= fidgetSpawnMs, falling.count < fidgetMaxLiveBalls {
            spawnAccumulator -= fidgetSpawnMs
            spawnBall()
        }
        if spawnAccumulator >= fidgetSpawnMs {
            spawnAccumulator = 0
        }
        for i in falling.indices {
            fidgetStep(&falling[i], dt: dt, width: width, floorY: height)
        }
        // Collect the settled balls into the heap, oldest first.
        var settled = falling.filter { $0.settled }
        falling.removeAll { $0.settled }
        for i in settled.indices {
            let position = fidgetHeapPosition(index: pile.count, ballRadius: 6, width: width, floorY: height)
            settled[i].x = position.x
            settled[i].y = position.y
            pile.append(settled[i])
        }
        // The heap caps at 160, like the site — oldest balls go first.
        if pile.count > fidgetMaxPile {
            pile.removeFirst(pile.count - fidgetMaxPile)
            // Re-pack the heap so it stays compact and centred.
            for i in pile.indices {
                let position = fidgetHeapPosition(index: i, ballRadius: 6, width: width, floorY: height)
                pile[i].x = position.x
                pile[i].y = position.y
            }
        }
    }

    private func spawnBall() {
        let r = Double.random(in: 4...8)
        falling.append(FidgetBall(
            x: Double.random(in: r...(width - r)),
            y: -r,
            vx: Double.random(in: -0.5...0.5),
            vy: Double.random(in: 0...1),
            r: r,
            hue: Double.random(in: 0...360)
        ))
    }
}

/// The falling balls, drawn over whatever screen they sit on. They never
/// intercept touches — they are decoration, like the site's canvas.
struct FidgetBallsOverlay: View {
    @StateObject private var model = FidgetBallsModel()
    private let frameTimer = Timer.publish(every: 1 / 60, on: .main, in: .common).autoconnect()

    var body: some View {
        GeometryReader { proxy in
            ZStack {
                ForEach(model.pile.indices, id: \.self) { i in
                    ballView(model.pile[i])
                }
                ForEach(model.falling.indices, id: \.self) { i in
                    ballView(model.falling[i])
                }
            }
            .onAppear { model.setSize(proxy.size) }
            .onChange(of: proxy.size) { size in model.setSize(size) }
            .onReceive(frameTimer) { now in model.tick(now: now) }
        }
        .allowsHitTesting(false)
    }

    private func ballView(_ ball: FidgetBall) -> some View {
        Circle()
            .fill(Color(hue: ball.hue / 360, saturation: 0.7, brightness: 0.95))
            .frame(width: ball.r * 2, height: ball.r * 2)
            .position(x: ball.x, y: ball.y)
    }
}
