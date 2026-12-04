import SwiftUI

// Shared whiteboard — whiteboard.html + assets/js/whiteboard.js +
// functions/api/whiteboard.js, ported the way the Android app did it
// (WhiteboardScreen.kt): one board both of us draw on, true
// fullscreen, free colour picker, brush sizes, clear, live sync.
//
// Live sync is a 2-second poll of GET /api/whiteboard (the site's
// POLL_MS), and each finished stroke is POSTed the moment the pen
// lifts, one at a time, in draw order — the server retries version
// clashes itself, so one call per stroke is enough.
//
// Strokes are normalised 0–1, so the same drawing renders the same
// on any screen size; size is a fraction of the board width.
// Eraser strokes are stored with eraser: true (the website erases
// for real); this app renders them as board-coloured strokes, which
// looks the same on the plain white board.
@MainActor
final class WhiteboardViewModel: ObservableObject {
    @Published var strokes: [WhiteboardStroke] = []
    @Published var clearedAt: String? = nil
    @Published var clearedBy: String = ""
    @Published var status: String = ""
    @Published var loading = true

    private let api = ApiClient.shared
    private let user: String
    private var pollTask: Task<Void, Never>? = nil

    init(user: String) {
        self.user = user
    }

    var countsText: String {
        var text = "\(strokes.count) stroke\(strokes.count == 1 ? "" : "s")"
        if !clearedBy.isEmpty {
            text += " · last cleared by \(clearedBy)"
        }
        return text
    }

    func start() async {
        await poll(quiet: false)
        pollTask?.cancel()
        pollTask = Task { [weak self] in
            while let self, !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 2_000_000_000)
                guard !Task.isCancelled else { return }
                await self.poll(quiet: true)
            }
        }
    }

    func stop() {
        pollTask?.cancel()
        pollTask = nil
    }

    func poll(quiet: Bool = false) async {
        if !quiet { loading = true }
        defer { loading = false }
        do {
            let board = try await api.whiteboard()
            strokes = capWhiteboardStrokes(board.strokes)
            clearedAt = board.clearedAt
            clearedBy = board.clearedBy
        } catch {
            if !quiet { status = "Could not load the board." }
        }
    }

    /// A finished stroke: optimistic append, then POST. On failure the
    /// stroke is taken back and the screen says so.
    func addStroke(_ stroke: WhiteboardStroke) async {
        strokes.append(stroke)
        do {
            let board = try await api.addWhiteboardStroke(user: user, stroke: stroke)
            strokes = capWhiteboardStrokes(board.strokes)
            clearedAt = board.clearedAt
            clearedBy = board.clearedBy
        } catch {
            strokes.removeAll { $0.id == stroke.id }
            status = "Could not save that stroke — try again."
        }
    }

    func undo() async {
        do {
            let board = try await api.undoWhiteboardStroke(user: user)
            strokes = capWhiteboardStrokes(board.strokes)
        } catch {
            status = "Nothing of yours to undo."
        }
    }

    func clear() async {
        do {
            let board = try await api.clearWhiteboard(user: user)
            strokes = board.strokes
            clearedAt = board.clearedAt
            clearedBy = board.clearedBy
            status = "Board cleared."
        } catch {
            status = "Could not clear the board."
        }
    }
}

@MainActor
struct WhiteboardView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: WhiteboardViewModel

    @State private var colorHex = "#143f5f"
    @State private var brushSize = 0.009
    @State private var isEraser = false
    @State private var gridOn = false
    @State private var confirmClear = false
    @State private var showFullscreen = false

    init(user: String) {
        _model = StateObject(wrappedValue: WhiteboardViewModel(user: user))
    }

    private var user: String { appState.user ?? "Luke" }

    var body: some View {
        VStack(spacing: 0) {
            SiteHero(
                eyebrow: "A shared board",
                title: "Whiteboard",
                subtitle: "A shared board to draw on together — squared paper for maths."
            )

            WhiteboardToolbar(
                colorHex: $colorHex,
                brushSize: $brushSize,
                isEraser: $isEraser,
                gridOn: $gridOn,
                onUndo: { Task { await model.undo() } },
                onClear: { confirmClear = true },
                onFullscreen: { enterFullscreen() }
            )

            WhiteboardBoard(
                model: model,
                colorHex: colorHex,
                brushSize: brushSize,
                isEraser: isEraser,
                gridOn: gridOn
            )

            HStack {
                Text(model.countsText).font(.caption).foregroundColor(Site.muted)
                Spacer()
                Text(model.status).font(.caption).fontWeight(.semibold).foregroundColor(Site.navyHeading)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.start() }
        .onDisappear { model.stop() }
        .alert("Clear the board?", isPresented: $confirmClear) {
            Button("Clear it", role: .destructive) {
                Task { await model.clear() }
            }
            Button("Keep it", role: .cancel) {}
        } message: {
            Text("Clear the whole board for both of you? This cannot be undone.")
        }
#if os(iOS)
        .fullScreenCover(isPresented: $showFullscreen) {
            WhiteboardFullscreen(
                model: model,
                colorHex: $colorHex,
                brushSize: $brushSize,
                isEraser: $isEraser,
                gridOn: $gridOn,
                onClose: { showFullscreen = false },
                onUndo: { Task { await model.undo() } },
                onClear: { confirmClear = true }
            )
        }
#endif
    }

    private func enterFullscreen() {
#if os(macOS)
        // A real Mac app goes fullscreen the Mac way.
        NSApp.mainWindow?.toggleFullScreen(nil)
#else
        showFullscreen = true
#endif
    }
}

/// The toolbar: preset colours, the free colour picker, brush sizes,
/// eraser, squared paper, undo, clear, fullscreen.
private struct WhiteboardToolbar: View {
    @Binding var colorHex: String
    @Binding var brushSize: Double
    @Binding var isEraser: Bool
    @Binding var gridOn: Bool
    let onUndo: () -> Void
    let onClear: () -> Void
    let onFullscreen: () -> Void
    var isFullscreen = false

    private let presets = ["#143f5f", "#2a78a8", "#ffc94d", "#c0392b", "#27ae60", "#8e44ad", "#222222"]

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(presets, id: \.self) { hex in
                        Button {
                            colorHex = hex
                            isEraser = false
                        } label: {
                            Circle()
                                .fill(colorFromHex(hex))
                                .frame(width: 28, height: 28)
                                .overlay(
                                    Circle().stroke(
                                        colorHex == hex && !isEraser ? Site.navyHeading : Color.clear,
                                        lineWidth: 2
                                    )
                                )
                        }
                        .buttonStyle(.plain)
                    }
                    ColorPicker("Any colour", selection: Binding(
                        get: { colorFromHex(colorHex) },
                        set: { colorHex = hexFromColor($0); isEraser = false }
                    ))
                    .labelsHidden()
                    Text("🎨 Any colour: \(colorHex)")
                        .font(.caption)
                        .foregroundColor(Site.muted)
                }
                .padding(.horizontal, 16)
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(whiteboardBrushSizes, id: \.label) { size in
                        Button(size.label) {
                            brushSize = size.size
                            isEraser = false
                        }
                        .font(.subheadline)
                        .fontWeight(brushSize == size.size && !isEraser ? .bold : .regular)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(brushSize == size.size && !isEraser ? Site.blue : .white)
                        .foregroundColor(brushSize == size.size && !isEraser ? .white : Site.navyHeading)
                        .cornerRadius(999)
                    }
                    Button(isEraser ? "🧽 Eraser on" : "🧽 Eraser") { isEraser.toggle() }
                        .font(.subheadline)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(isEraser ? Site.blue : .white)
                        .foregroundColor(isEraser ? .white : Site.navyHeading)
                        .cornerRadius(999)
                    Button(gridOn ? "▦ Squared paper: on" : "▦ Squared paper: off") { gridOn.toggle() }
                        .font(.subheadline)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(.white)
                        .foregroundColor(Site.navyHeading)
                        .cornerRadius(999)
                    Button("↩ Undo", action: onUndo)
                        .font(.subheadline)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(.white)
                        .foregroundColor(Site.navyHeading)
                        .cornerRadius(999)
                    Button("Clear", action: onClear)
                        .font(.subheadline)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(.white)
                        .foregroundColor(Site.navyHeading)
                        .cornerRadius(999)
                    Button(isFullscreen ? "⛶ Shrink" : "⛶ Expand", action: onFullscreen)
                        .font(.subheadline)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(.white)
                        .foregroundColor(Site.navyHeading)
                        .cornerRadius(999)
                }
                .padding(.horizontal, 16)
            }
            HStack(spacing: 8) {
                Text("Size").font(.caption).foregroundColor(Site.muted)
                Slider(value: $brushSize, in: whiteboardMinSize...whiteboardMaxSize)
                Text(String(format: "%.3f", brushSize)).font(.caption).foregroundColor(Site.muted)
            }
            .padding(.horizontal, 16)
        }
        .padding(.vertical, 10)
    }
}

/// The drawing board itself. The screen is a plain VStack (not a
/// ScrollView) so a drawing drag never fights the page scroll.
private struct WhiteboardBoard: View {
    @ObservedObject var model: WhiteboardViewModel
    let colorHex: String
    let brushSize: Double
    let isEraser: Bool
    let gridOn: Bool

    @State private var currentPoints: [[Double]] = []
    @State private var boardSize: CGSize = .zero

    var body: some View {
        GeometryReader { proxy in
            ZStack {
                Color.white
                Canvas { context, size in
                    if gridOn {
                        drawGrid(context: context, size: size)
                    }
                    for stroke in model.strokes {
                        drawStroke(context: context, size: size, stroke: stroke)
                    }
                    if currentPoints.count > 1 {
                        let preview = WhiteboardStroke(
                            id: "preview", color: colorHex, size: brushSize,
                            eraser: isEraser, points: currentPoints
                        )
                        drawStroke(context: context, size: size, stroke: preview)
                    } else if let point = currentPoints.first {
                        drawDot(context: context, size: size, x: point[0], y: point[1],
                                stroke: WhiteboardStroke(color: colorHex, size: brushSize, eraser: isEraser))
                    }
                }
            }
            .onAppear { boardSize = proxy.size }
            .onChange(of: proxy.size) { boardSize = $0 }
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        guard boardSize.width > 0, boardSize.height > 0 else { return }
                        let x = normalizeWhiteboardCoordinate(Double(value.location.x / boardSize.width))
                        let y = normalizeWhiteboardCoordinate(Double(value.location.y / boardSize.height))
                        if currentPoints.last != [x, y] {
                            currentPoints.append([x, y])
                        }
                    }
                    .onEnded { _ in
                        let points = normalizeWhiteboardPoints(currentPoints)
                        currentPoints = []
                        guard !points.isEmpty else { return }
                        let stroke = WhiteboardStroke(
                            id: UUID().uuidString,
                            author: "",
                            color: normalizeWhiteboardColor(colorHex),
                            size: normalizeWhiteboardSize(brushSize),
                            eraser: isEraser,
                            points: points,
                            createdAt: ISO8601DateFormatter().string(from: Date())
                        )
                        Task { await model.addStroke(stroke) }
                    }
            )
        }
    }

    private func drawGrid(context: GraphicsContext, size: CGSize) {
        var path = Path()
        let step: CGFloat = 24
        var x: CGFloat = step
        while x < size.width {
            path.move(to: CGPoint(x: x, y: 0))
            path.addLine(to: CGPoint(x: x, y: size.height))
            x += step
        }
        var y: CGFloat = step
        while y < size.height {
            path.move(to: CGPoint(x: 0, y: y))
            path.addLine(to: CGPoint(x: size.width, y: y))
            y += step
        }
        context.stroke(path, with: .color(Color(red: 0xD5 / 255, green: 0xE3 / 255, blue: 0xEC / 255)), lineWidth: 0.5)
    }

    private func drawStroke(context: GraphicsContext, size: CGSize, stroke: WhiteboardStroke) {
        let points = stroke.points.map { CGPoint(x: $0[0] * Double(size.width), y: $0[1] * Double(size.height)) }
        guard let first = points.first else { return }
        // The site draws a dot for a single-point stroke.
        guard points.count > 1 else {
            drawDot(context: context, size: size, x: stroke.points[0][0], y: stroke.points[0][1], stroke: stroke)
            return
        }
        var path = Path()
        path.move(to: first)
        for point in points.dropFirst() { path.addLine(to: point) }
        context.stroke(path, with: .color(strokeColor(stroke)), style: strokeStyle(size: size, stroke: stroke))
    }

    private func drawDot(context: GraphicsContext, size: CGSize, x: Double, y: Double, stroke: WhiteboardStroke) {
        let width = strokeWidth(size: size, stroke: stroke)
        let centre = CGPoint(x: x * Double(size.width), y: y * Double(size.height))
        let dot = Path(ellipseIn: CGRect(x: centre.x - width / 2, y: centre.y - width / 2, width: width, height: width))
        context.fill(dot, with: .color(strokeColor(stroke)))
    }

    private func strokeWidth(size: CGSize, stroke: WhiteboardStroke) -> CGFloat {
        // whiteboard.js: the pen is size × width, the eraser 3× that.
        let base = max(1, stroke.size * Double(size.width))
        return stroke.eraser ? max(2, base * 3) : base
    }

    private func strokeStyle(size: CGSize, stroke: WhiteboardStroke) -> StrokeStyle {
        StrokeStyle(lineWidth: strokeWidth(size: size, stroke: stroke), lineCap: .round, lineJoin: .round)
    }

    private func strokeColor(_ stroke: WhiteboardStroke) -> Color {
        // Eraser strokes are stored with eraser: true; the website
        // erases for real, and here a board-coloured stroke covers
        // the same ground on the plain white board.
        stroke.eraser ? .white : colorFromHex(stroke.color)
    }
}

/// Fullscreen on iOS: the same board, edge to edge, with a compact
/// toolbar and a Shrink button. (On macOS the Expand button uses the
/// window's own fullscreen instead.)
private struct WhiteboardFullscreen: View {
    @ObservedObject var model: WhiteboardViewModel
    @Binding var colorHex: String
    @Binding var brushSize: Double
    @Binding var isEraser: Bool
    @Binding var gridOn: Bool
    let onClose: () -> Void
    let onUndo: () -> Void
    let onClear: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Whiteboard").font(.headline).foregroundColor(Site.navyHeading)
                Spacer()
                Button("↩ Undo", action: onUndo)
                Button("Clear", action: onClear)
                Button("⛶ Shrink", action: onClose)
            }
            .padding(12)
            .background(Site.cream)
            WhiteboardToolbar(
                colorHex: $colorHex,
                brushSize: $brushSize,
                isEraser: $isEraser,
                gridOn: $gridOn,
                onUndo: onUndo,
                onClear: onClear,
                onFullscreen: onClose,
                isFullscreen: true
            )
            WhiteboardBoard(
                model: model,
                colorHex: colorHex,
                brushSize: brushSize,
                isEraser: isEraser,
                gridOn: gridOn
            )
        }
        .background(Color.white.ignoresSafeArea())
    }
}

// MARK: - Colour helpers

func colorFromHex(_ hex: String) -> Color {
    let clean = hex.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "#", with: "")
    guard clean.count == 6,
          let r = Int(clean.prefix(2), radix: 16),
          let g = Int(clean.dropFirst(2).prefix(2), radix: 16),
          let b = Int(clean.dropFirst(4).prefix(2), radix: 16) else {
        return Color(red: 0x14 / 255, green: 0x3F / 255, blue: 0x5F / 255)
    }
    return Color(red: Double(r) / 255, green: Double(g) / 255, blue: Double(b) / 255)
}

func hexFromColor(_ color: Color) -> String {
#if os(iOS)
    var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
    UIColor(color).getRed(&red, green: &green, blue: &blue, alpha: &alpha)
#else
    var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
    NSColor(color).getRed(&red, green: &green, blue: &blue, alpha: &alpha)
#endif
    return String(format: "#%02x%02x%02x",
                  Int((red * 255).rounded()), Int((green * 255).rounded()), Int((blue * 255).rounded()))
}
