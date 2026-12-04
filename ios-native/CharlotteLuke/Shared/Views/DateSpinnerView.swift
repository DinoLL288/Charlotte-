import SwiftUI

// Date Night Spinner — date-spinner.html, date-spinner.js. Can't decide
// what to do together? Spin the wheel and let fate pick tonight's plan.
// The wheel is drawn from the same 10 default ideas and 4 categories;
// custom ideas live on this device only, like the website
// (localStorage 'date-spinner-custom'), and the locked-in plan under
// 'date-spinner-plan'. Whatever it lands on — that's the plan. No
// take-backs (unless you both agree 😄).

@MainActor
final class DateSpinnerModel: ObservableObject {
    private let defaults = UserDefaults.standard

    @Published private(set) var customIdeas: [DateIdea] = []
    @Published var category = "all"
    @Published private(set) var rotation: Double = 0
    @Published private(set) var spinning = false
    @Published private(set) var result: DateIdea? = nil
    @Published var status = "Pick a mood, spin the wheel, and whatever it lands on — that's the plan."
    @Published private(set) var plan: String? = nil

    init() {
        loadCustom()
        plan = defaults.string(forKey: "date-spinner-plan")
    }

    var allIdeas: [DateIdea] { defaultDateIdeas + customIdeas }

    var currentIdeas: [DateIdea] {
        filterDateIdeas(allIdeas, category: category)
    }

    private func loadCustom() {
        guard let raw = defaults.data(forKey: "date-spinner-custom"),
              let saved = try? JSONDecoder().decode([DateIdea].self, from: raw) else { return }
        customIdeas = saved
    }

    private func saveCustom() {
        defaults.set(try? JSONEncoder().encode(customIdeas), forKey: "date-spinner-custom")
    }

    func spin() {
        guard !spinning else { return }
        guard currentIdeas.count >= 2 else {
            status = "Add at least two ideas to spin the wheel."
            return
        }
        spinning = true
        result = nil
        status = "Spinning…"
        let index = Int.random(in: 0..<currentIdeas.count)
        let target = spinnerTargetRotation(currentRotation: rotation, index: index, count: currentIdeas.count, extraTurns: 5)
        rotation = target
        // The wheel takes ~4s to settle, like the site's transition.
        Task {
            try? await Task.sleep(nanoseconds: 4_100_000_000)
            await MainActor.run {
                spinning = false
                let landed = spinnerSegmentForRotation(rotation, count: currentIdeas.count)
                result = currentIdeas[landed]
                status = "The wheel has spoken! 🎉"
            }
        }
    }

    func lockInPlan(_ idea: DateIdea) {
        let text = "\(idea.emoji) \(idea.label)"
        plan = text
        defaults.set(text, forKey: "date-spinner-plan")
        status = "Locked in! See you there. 💕"
    }

    func clearPlan() {
        plan = nil
        defaults.removeObject(forKey: "date-spinner-plan")
    }

    func addCustomIdea(label: String, category: String) -> Bool {
        let trimmed = label.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else {
            status = "Type an idea first!"
            return false
        }
        guard allIdeas.count < maxDateIdeas else {
            status = "The wheel is full (12 ideas max) — remove one first."
            return false
        }
        guard !isDuplicateDateIdea(allIdeas, label: trimmed) else {
            status = "That idea is already on the wheel!"
            return false
        }
        let catLabel = spinnerCategories.first { $0.id == category }?.label ?? "Cosy at home"
        customIdeas.append(DateIdea(
            label: trimmed, emoji: "💡", category: category,
            line: "Your idea — \(catLabel.lowercased()), your rules!", custom: true))
        saveCustom()
        status = "\"\(trimmed)\" is on the wheel now! 🎡"
        return true
    }

    func removeCustomIdea(_ idea: DateIdea) {
        customIdeas.removeAll { $0.label == idea.label }
        saveCustom()
    }
}

struct DateSpinnerView: View {
    @StateObject private var model = DateSpinnerModel()
    @State private var newIdea = ""
    @State private var newCategory = "home"

    private let wheelSize: CGFloat = 300

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                SiteHero(
                    eyebrow: "Plans & dates",
                    title: "Date Night Spinner",
                    subtitle: "Can't decide what to do together? Spin the wheel and let fate pick tonight's plan. Add your own ideas to the wheel, too."
                )
                VStack(spacing: 16) {
                    if let plan = model.plan {
                        HStack {
                            Text("💕 Tonight's plan: \(plan)")
                                .font(.subheadline)
                                .fontWeight(.bold)
                                .foregroundColor(Site.sectionGold)
                            Spacer()
                            Button("Change it") { model.clearPlan() }
                                .font(.subheadline)
                                .underline()
                                .foregroundColor(Site.sectionGold)
                        }
                        .padding(12)
                        .background(Color(red: 0xFF / 255, green: 0xF7 / 255, blue: 0xDF / 255))
                        .cornerRadius(14)
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(Color(red: 0xE9 / 255, green: 0xD9 / 255, blue: 0xB4 / 255)))
                    }

                    Text("Pick a mood, spin the wheel, and whatever it lands on — that's the plan. No take-backs (unless you both agree 😄).")
                        .font(.subheadline)
                        .foregroundColor(Site.muted)
                        .multilineTextAlignment(.center)

                    // Category picker.
                    Picker("Category", selection: $model.category) {
                        ForEach(spinnerCategories, id: \.id) { cat in
                            Text("\(cat.emoji) \(cat.label)").tag(cat.id)
                        }
                    }
                    .pickerStyle(.segmented)
                    .disabled(model.spinning)

                    // The wheel.
                    ZStack {
                        wheel
                            .rotationEffect(.degrees(model.rotation))
                            .animation(.easeOut(duration: 4.0), value: model.rotation)
                        // The pointer at the top.
                        Text("▼")
                            .font(.title)
                            .foregroundColor(Site.gold)
                            .offset(y: -wheelSize / 2 - 14)
                        // The hub.
                        Circle()
                            .fill(Site.navyHeading)
                            .frame(width: 54, height: 54)
                            .overlay(Text("💕").font(.title2))
                    }
                    .frame(width: wheelSize + 40, height: wheelSize + 40)

                    Text(model.status)
                        .font(.subheadline)
                        .fontWeight(.semibold)
                        .foregroundColor(Site.sectionGold)
                        .multilineTextAlignment(.center)

                    if let result = model.result {
                        SiteCard {
                            VStack(spacing: 6) {
                                Text(result.emoji).font(.system(size: 44))
                                Text(result.label).font(.siteTitle3).foregroundColor(Site.navyHeading)
                                Text(result.line).font(.subheadline).foregroundColor(Site.muted)
                                    .multilineTextAlignment(.center)
                                SiteButton(title: "That's the one! 💕") {
                                    model.lockInPlan(result)
                                }
                                .padding(.top, 4)
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }

                    SiteButton(title: model.result == nil ? "Spin the wheel 🎡" : "Spin again") {
                        model.spin()
                    }
                    .disabled(model.spinning)

                    // Add your own idea.
                    SiteCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Add your own idea")
                                .font(.headline)
                                .foregroundColor(Site.navyHeading)
                            TextField("An idea for a date…", text: $newIdea)
                                .textFieldStyle(.roundedBorder)
                            Picker("Category", selection: $newCategory) {
                                ForEach(spinnerCategories.filter { $0.id != "all" }, id: \.id) { cat in
                                    Text("\(cat.emoji) \(cat.label)").tag(cat.id)
                                }
                            }
                            .pickerStyle(.segmented)
                            SiteButton(title: "Add to the wheel") {
                                if model.addCustomIdea(label: newIdea, category: newCategory) {
                                    newIdea = ""
                                }
                            }
                            if !model.customIdeas.isEmpty {
                                Divider()
                                ForEach(model.customIdeas, id: \.label) { idea in
                                    HStack {
                                        Text("\(idea.emoji) \(idea.label)")
                                            .font(.subheadline)
                                            .foregroundColor(Site.navyHeading)
                                        Spacer()
                                        Button("Remove") { model.removeCustomIdea(idea) }
                                            .font(.caption)
                                            .foregroundColor(.red)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
    }

    /// The wheel, drawn with Canvas: one segment per idea, alternating
    /// navy/blue, labels split across two lines like the site.
    private var wheel: some View {
        Canvas { context, size in
            let ideas = model.currentIdeas
            guard !ideas.isEmpty else { return }
            let centre = CGPoint(x: size.width / 2, y: size.height / 2)
            let radius = min(size.width, size.height) / 2
            let segment = 360.0 / Double(ideas.count)
            let colours: [Color] = [Site.navy, Site.blue, Color(red: 0xE5 / 255, green: 0x6B / 255, blue: 0x9D / 255),
                                     Color(red: 0x2E / 255, green: 0x9E / 255, blue: 0x5B / 255)]
            for (i, idea) in ideas.enumerated() {
                let start = Angle(degrees: Double(i) * segment - 90)
                let end = Angle(degrees: Double(i + 1) * segment - 90)
                var path = Path()
                path.move(to: centre)
                path.addArc(center: centre, radius: radius, startAngle: start, endAngle: end, clockwise: false)
                path.closeSubpath()
                context.fill(path, with: .color(colours[i % colours.count]))
                // The label, along the segment's middle, two lines at most.
                let mid = Angle(degrees: (Double(i) + 0.5) * segment - 90)
                let labelRadius = radius * 0.62
                let labelCentre = CGPoint(
                    x: centre.x + labelRadius * cos(CGFloat(mid.radians)),
                    y: centre.y + labelRadius * sin(CGFloat(mid.radians)))
                let lines = splitSpinnerLabel(idea.label)
                var text = Text("\(idea.emoji)\n")
                for (j, line) in lines.enumerated() {
                    text = text + Text(line + (j < lines.count - 1 ? "\n" : ""))
                }
                context.draw(
                    text.font(.system(size: 11, weight: .bold)).foregroundColor(.white),
                    at: labelCentre,
                    anchor: .center
                )
            }
            // Rim.
            context.stroke(
                Path(ellipseIn: CGRect(x: centre.x - radius, y: centre.y - radius, width: radius * 2, height: radius * 2)),
                with: .color(.white), lineWidth: 4)
        }
        .frame(width: wheelSize, height: wheelSize)
    }
}
