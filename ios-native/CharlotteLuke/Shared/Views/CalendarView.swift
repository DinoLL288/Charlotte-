import SwiftUI
import UniformTypeIdentifiers

// Calendar — calendar.html, ported the way the Android app did it
// (CalendarScreen.kt): month grid with both people's events, a day's
// events with add/edit/delete, drag an event onto another day to move
// it, a list view, the WhatsApp-call log, and the sync card (device
// calendar copy + the private .ics feed link).
//
// There is no Google/Apple API sync: the site hands out a private
// .ics feed, so the app copies events to the local device calendar
// (EventKit, with a permission prompt) and offers the feed link for
// cloud subscription. If calendar access is denied the screen says
// so plainly instead of pretending sync worked.
@MainActor
final class CalendarViewModel: ObservableObject {
    @Published var events: [String: [CalendarEvent]] = [:]
    @Published var apartEntries: [ApartEntry] = []
    @Published var loading = true
    @Published var error: String? = nil
    @Published var status: String? = nil
    @Published var feedUrl: String? = nil
    @Published var feedBusy = false

    private let api = ApiClient.shared
    private let user: String

    init(user: String) {
        self.user = user
    }

    func load() async {
        loading = true
        defer { loading = false }
        do {
            let response = try await api.calendar()
            events = response.events
            OfflineStore.shared.saveCachedCalendar(response)
            error = nil
        } catch {
            // Offline: show the last saved calendar, read-only — the
            // screen says so, and writes still need a connection.
            if isOfflineError(error), let cached = OfflineStore.shared.loadCachedCalendar() {
                events = cached.events
                self.error = "You're offline — showing the last saved calendar. Changes need a connection."
            } else {
                self.error = "Could not load the calendar."
            }
        }
        // Quiet days are only for the device-calendar copy; a failure
        // there must not break the calendar itself.
        if let apart = try? await api.apart() {
            apartEntries = apart.entries
        }
    }

    func save(dateKey: String, index: Int, id: String?, event: [String: Any], isNew: Bool) async -> Bool {
        do {
            if isNew {
                events = try await api.addCalendarEvent(dateKey: dateKey, event: event).events
                status = "Event added."
            } else {
                events = try await api.updateCalendarEvent(
                    dateKey: dateKey, index: index, id: id, newDateKey: dateKey, event: event
                ).events
                status = "Event saved."
            }
            return true
        } catch {
            status = "Could not save that event."
            return false
        }
    }

    func delete(dateKey: String, index: Int, id: String?) async {
        do {
            events = try await api.deleteCalendarEvent(dateKey: dateKey, index: index, id: id).events
            status = "Event deleted."
        } catch {
            status = "Could not delete that event."
        }
    }

    func move(dateKey: String, index: Int, event: CalendarEvent, to newDateKey: String) async {
        guard newDateKey != dateKey else { return }
        do {
            let body = ApiClient.calendarEventBody(
                title: event.title, startTime: event.startTime, endTime: event.endTime,
                details: event.time, forPerson: event.forPerson ?? "both", author: event.author
            )
            events = try await api.updateCalendarEvent(
                dateKey: dateKey, index: index, id: event.id, newDateKey: newDateKey, event: body
            ).events
            status = "Moved “\(event.displayTitle)” to \(dayTitle(newDateKey))."
        } catch {
            status = "Could not move that event."
        }
    }

    func loadFeedLink(rotate: Bool = false) async {
        feedBusy = true
        defer { feedBusy = false }
        do {
            let link = try await api.calendarFeedLink(rotate: rotate)
            feedUrl = link.url
            status = rotate ? "Made a new private link — the old one stopped working." : nil
        } catch {
            status = "Could not get the calendar link."
        }
    }

    private func dayTitle(_ key: String) -> String {
        guard let date = dateFromKey(key) else { return key }
        let formatter = DateFormatter()
        formatter.calendar = perthCalendar()
        formatter.timeZone = perthTimeZone
        formatter.locale = Locale(identifier: "en_AU")
        formatter.dateFormat = "EEEE, d MMMM yyyy"
        return formatter.string(from: date)
    }
}

@MainActor
struct CalendarView: View {
    @EnvironmentObject private var appState: AppState
    @StateObject private var model: CalendarViewModel
    @StateObject private var deviceSync = DeviceCalendarSync()

    @State private var monthCursor: Date
    @State private var selectedDay: Date
    @State private var viewMode = "month"
    @State private var editing: EditingCalendarEvent? = nil
    @State private var confirmDelete: EditingCalendarEvent? = nil
    @State private var dropTargetKey: String? = nil
    @State private var syncBusy = false
    @State private var confirmRotate = false

    init(user: String) {
        _model = StateObject(wrappedValue: CalendarViewModel(user: user))
        _monthCursor = State(initialValue: Date())
        _selectedDay = State(initialValue: Date())
    }

    private var user: String { appState.user ?? "Luke" }
    private var selectedKey: String { perthDateKey(selectedDay) }
    private var selectedEvents: [CalendarEvent] { model.events[selectedKey] ?? [] }
    private var todayKey: String { perthDateKey() }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                SiteHero(
                    eyebrow: "Dates, plans and countdowns",
                    title: "Calendar",
                    subtitle: "Our shared calendar — both of us, in one place."
                )

                VStack(alignment: .leading, spacing: 16) {
                    if model.loading {
                        ProgressView().frame(maxWidth: .infinity)
                    } else if let error = model.error {
                        SiteCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text(error).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                                SiteButton(title: "Try again") { Task { await model.load() } }
                            }
                        }
                    } else {
                        HStack {
                            Picker("View", selection: $viewMode) {
                                Text("Month").tag("month")
                                Text("List").tag("list")
                            }
                            .pickerStyle(.segmented)
                            Spacer()
                            SiteButton(title: "+ Add event") {
                                editing = EditingCalendarEvent(dateKey: selectedKey, index: -1, event: nil)
                            }
                        }

                        if viewMode == "month" {
                            monthGridCard
                            dayEventsCard
                        } else {
                            listView
                        }

                        syncCard
                        whatsappCallCard
                    }

                    StatusText(text: model.status)
                }
                .padding(16)
            }
        }
        .background(Site.cream.ignoresSafeArea())
        .task { await model.load() }
        .refreshable { await model.load() }
        .sheet(item: $editing) { edit in
            EventFormSheet(editing: edit, user: user) { dateKey, eventBody in
                let saved = await model.save(
                    dateKey: edit.dateKey, index: edit.index, id: edit.event?.id,
                    event: eventBody, isNew: edit.isNew
                )
                if saved { editing = nil }
            } onDelete: {
                confirmDelete = edit
            }
        }
        .alert("Delete this event?", isPresented: Binding(get: { confirmDelete != nil }, set: { if !$0 { confirmDelete = nil } }), presenting: confirmDelete) { target in
            Button("Delete", role: .destructive) {
                confirmDelete = nil
                editing = nil
                Task { await model.delete(dateKey: target.dateKey, index: target.index, id: target.event?.id) }
            }
            Button("Cancel", role: .cancel) { confirmDelete = nil }
        } message: { target in
            Text("“\(target.event?.displayTitle ?? "This event")” will be removed from the calendar.")
        }
        .alert("Make a new calendar link?", isPresented: $confirmRotate) {
            Button("Make a new link", role: .destructive) {
                Task { await model.loadFeedLink(rotate: true) }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("The old link will stop working — re-subscribe anywhere you used it.")
        }
    }

    // MARK: - Month grid

    private var monthGridCard: some View {
        SiteCard {
            VStack(spacing: 8) {
                HStack {
                    Text(monthTitle)
                        .font(.headline)
                        .foregroundColor(Site.navyHeading)
                    Spacer()
                    Button("‹") { shiftMonth(by: -1) }.font(.title2).foregroundColor(Site.navyHeading)
                    Button("›") { shiftMonth(by: 1) }.font(.title2).foregroundColor(Site.navyHeading)
                }
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 5), count: 7), spacing: 5) {
                    ForEach(["S", "M", "T", "W", "T", "F", "S"], id: \.self) { day in
                        Text(day).font(.caption2).fontWeight(.bold).foregroundColor(Site.muted)
                    }
                    ForEach(monthCells, id: \.id) { cell in
                        monthCell(cell)
                    }
                }
                if selectedKey == todayKey {
                    Text("Today").font(.caption).foregroundColor(Site.muted)
                }
            }
        }
    }

    private var monthCells: [MonthCell] {
        let calendar = perthCalendar()
        let year = calendar.component(.year, from: monthCursor)
        let month = calendar.component(.month, from: monthCursor)
        return monthGrid(year: year, month: month).flatMap { $0 }
    }

    private var monthTitle: String {
        let formatter = DateFormatter()
        formatter.calendar = perthCalendar()
        formatter.timeZone = perthTimeZone
        formatter.locale = Locale(identifier: "en_AU")
        formatter.dateFormat = "MMMM yyyy"
        return formatter.string(from: monthCursor)
    }

    private func monthCell(_ cell: MonthCell) -> some View {
        let key = perthDateKey(cell.date)
        let dayEvents = model.events[key] ?? []
        let isToday = key == todayKey
        let isSelected = key == selectedKey
        let isDropTarget = key == dropTargetKey
        let cellView = VStack(spacing: 2) {
            Text("\(perthCalendar().component(.day, from: cell.date))")
                .font(.caption2)
                .foregroundColor(isSelected ? .white : (cell.inMonth ? Site.navyHeading : Color(red: 0xB9 / 255, green: 0xCB / 255, blue: 0xD6 / 255)))
                .fontWeight(isToday || isSelected ? .bold : .regular)
            HStack(spacing: 2) {
                ForEach(Array(dayEvents.prefix(3).enumerated()), id: \.offset) { _, event in
                    Circle()
                        .fill(event.kind == "whatsapp-call" ? Site.sectionGold : Site.blue)
                        .frame(width: 5, height: 5)
                }
            }
        }
        .frame(maxWidth: .infinity, minHeight: 52)
        .background(
            isDropTarget ? Site.blue.opacity(0.18)
            : isSelected ? Site.blue
            : isToday ? Site.wash : Color.clear
        )
        .cornerRadius(10)
        .overlay(
            RoundedRectangle(cornerRadius: 10)
                .stroke(isDropTarget ? Site.blue : (isToday && !isSelected ? Site.sectionGold : .clear),
                        lineWidth: isDropTarget ? 2 : 1)
        )
        if cell.inMonth {
            return AnyView(
                Button { selectDay(cell.date) } label: { cellView }
                    .buttonStyle(.plain)
                    .onDrop(of: [.plainText], delegate: CalendarCellDropDelegate(
                        dateKey: key,
                        onEnter: { dropTargetKey = key },
                        onExit: { if dropTargetKey == key { dropTargetKey = nil } },
                        onDrop: { payload in
                            dropTargetKey = nil
                            handleDrop(payload: payload, to: key)
                        }
                    ))
            )
        }
        return AnyView(cellView)
    }

    private func selectDay(_ date: Date) {
        selectedDay = date
        let calendar = perthCalendar()
        if calendar.component(.month, from: date) != calendar.component(.month, from: monthCursor)
            || calendar.component(.year, from: date) != calendar.component(.year, from: monthCursor) {
            var components = calendar.dateComponents([.year, .month], from: date)
            components.day = 1
            if let first = calendar.date(from: components) { monthCursor = first }
        }
    }

    private func shiftMonth(by months: Int) {
        if let shifted = perthCalendar().date(byAdding: .month, value: months, to: monthCursor) {
            monthCursor = shifted
        }
    }

    @MainActor
    private func handleDrop(payload: String, to dateKey: String) {
        // Payload is "sourceDateKey|index" from the event row's onDrag.
        let parts = payload.split(separator: "|", maxSplits: 1).map(String.init)
        guard parts.count == 2, let index = Int(parts[1]),
              let list = model.events[parts[0]], index >= 0, index < list.count else { return }
        let event = list[index]
        guard dragMoveAllowed(event) else { return }
        Task { await model.move(dateKey: parts[0], index: index, event: event, to: dateKey) }
    }

    // MARK: - Day's events

    private var dayEventsCard: some View {
        SiteCard {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(dayTitle(selectedKey))
                        .font(.headline)
                        .foregroundColor(Site.navyHeading)
                    Spacer()
                    Button("+ Add") {
                        editing = EditingCalendarEvent(dateKey: selectedKey, index: -1, event: nil)
                    }
                    .font(.subheadline)
                    .foregroundColor(Site.blue)
                }
                if selectedEvents.isEmpty {
                    Text("Nothing on this day.").foregroundColor(Site.muted)
                } else {
                    if selectedEvents.contains(where: dragMoveAllowed) {
                        Text("Long-press an event, then drag it onto another day to move it.")
                            .font(.caption)
                            .foregroundColor(Site.muted)
                    }
                    // Displayed by start time, but the index passed to
                    // the server is the position in the stored list.
                    ForEach(Array(selectedEvents.enumerated()).sorted(by: { $0.element.startTime < $1.element.startTime }), id: \.offset) { index, event in
                        eventRow(dayKey: selectedKey, index: index, event: event)
                    }
                }
            }
        }
    }

    private func eventRow(dayKey: String, index: Int, event: CalendarEvent) -> some View {
        let who: String = {
            switch event.forPerson {
            case "Luke", "Charlotte": return " · \(event.forPerson!) only"
            default: return ""
            }
        }()
        let editable = event.id != nil && !event.specialDate && !event.quietDay
        let row = HStack(spacing: 8) {
            if dragMoveAllowed(event) {
                Text("⋮⋮").foregroundColor(Site.muted).font(.caption)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(event.displayTitle)
                    .fontWeight(.medium)
                    .foregroundColor(Site.navyHeading)
                Text("\(formatEventTime(event))\(who)\(event.quietDay ? " · Quiet day 🤍" : "")")
                    .font(.caption)
                    .foregroundColor(Site.muted)
            }
            Spacer()
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
        if editable {
            return AnyView(
                row
                    .onTapGesture {
                        editing = EditingCalendarEvent(dateKey: dayKey, index: index, event: event)
                    }
                    .onDrag {
                        guard dragMoveAllowed(event) else { return NSItemProvider() }
                        return NSItemProvider(object: "\(dayKey)|\(index)" as NSString)
                    }
            )
        }
        return AnyView(row)
    }

    private func dayTitle(_ key: String) -> String {
        guard let date = dateFromKey(key) else { return key }
        let formatter = DateFormatter()
        formatter.calendar = perthCalendar()
        formatter.timeZone = perthTimeZone
        formatter.locale = Locale(identifier: "en_AU")
        formatter.dateFormat = "EEEE, d MMMM yyyy"
        return formatter.string(from: date)
    }

    // MARK: - List view

    private var listView: some View {
        let today = perthCalendar().startOfDay(for: Date())
        let days = model.events.keys
            .compactMap { dateFromKey($0) }
            .filter { $0 >= perthCalendar().date(byAdding: .day, value: -1, to: today)! }
            .sorted()
            .prefix(60)
        return VStack(alignment: .leading, spacing: 12) {
            if days.isEmpty {
                SiteCard { Text("Nothing coming up.").foregroundColor(Site.muted) }
            }
            ForEach(days, id: \.self) { day in
                let key = perthDateKey(day)
                let list = model.events[key] ?? []
                if !list.isEmpty {
                    SiteCard {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(dayTitle(key))
                                .font(.headline)
                                .foregroundColor(Site.navyHeading)
                            ForEach(Array(list.enumerated()).sorted(by: { $0.element.startTime < $1.element.startTime }), id: \.offset) { index, event in
                                eventRow(dayKey: key, index: index, event: event)
                            }
                        }
                    }
                }
            }
        }
    }

    // MARK: - Sync card

    private var syncCard: some View {
        SiteCard {
            VStack(alignment: .leading, spacing: 10) {
                Text("Sync our calendar").font(.siteTitle3).foregroundColor(Site.navyHeading)
                Text("There is no Google or Apple calendar sync on the site — it hands out a private .ics feed instead. This app can copy our events to this device's calendar, and the feed link below is the route for subscribing in Google or Apple Calendar.")
                    .font(.subheadline)
                    .foregroundColor(Site.muted)

                Toggle("Copy our events to this device", isOn: $deviceSync.isEnabled)
                    .onChange(of: deviceSync.isEnabled) { enabled in
                        Task { await toggleDeviceSync(enabled) }
                    }
                if deviceSync.isEnabled {
                    SiteButton(title: syncBusy ? "Syncing…" : "Sync now", isEnabled: !syncBusy) {
                        Task { await syncDeviceCalendar() }
                    }
                }
                if deviceSync.authorizationStatus == .denied || deviceSync.authorizationStatus == .restricted {
                    Text("Calendar access is denied — turn it on in Settings to copy our events to this device.")
                        .font(.subheadline)
                        .foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                }
                if let status = deviceSync.status {
                    Text(status).font(.subheadline).foregroundColor(Site.muted)
                }

                Divider()

                if let feedUrl = model.feedUrl {
                    Text("Private feed link").font(.headline).foregroundColor(Site.navyHeading)
                    Text(feedUrl).font(.caption).foregroundColor(Site.muted)
                    HStack(spacing: 8) {
                        SiteButton(title: "Copy link") {
                            copyToClipboard(feedUrl)
                            model.status = "Feed link copied."
                        }
                        SiteButton(title: "Make a new link", isSecondary: true) {
                            confirmRotate = true
                        }
                    }
                } else {
                    SiteButton(title: model.feedBusy ? "Getting link…" : "Set up the feed link", isEnabled: !model.feedBusy) {
                        Task { await model.loadFeedLink() }
                    }
                }
            }
        }
    }

    @MainActor
    private func toggleDeviceSync(_ enabled: Bool) async {
        if !enabled {
            do {
                try deviceSync.removeAllCopiedEvents()
                deviceSync.status = "Device copy removed."
            } catch {
                deviceSync.status = "Could not remove the device copy."
            }
            return
        }
        await syncDeviceCalendar()
    }

    @MainActor
    private func syncDeviceCalendar() async {
        syncBusy = true
        defer { syncBusy = false }
        if deviceSync.authorizationStatus == .notDetermined {
            let granted = await deviceSync.requestAccess()
            if !granted {
                deviceSync.status = "Calendar access is denied — turn it on in Settings to copy our events to this device."
                deviceSync.isEnabled = false
                return
            }
        }
        if deviceSync.authorizationStatus == .denied || deviceSync.authorizationStatus == .restricted {
            deviceSync.status = "Calendar access is denied — turn it on in Settings to copy our events to this device."
            deviceSync.isEnabled = false
            return
        }
        do {
            let year = perthCalendar().component(.year, from: Date())
            let items = buildSyncItems(events: model.events, apartEntries: model.apartEntries, year: year)
            let result = try deviceSync.sync(items: items)
            deviceSync.status = "Copied to this device: \(result.added) added, \(result.updated) updated, \(result.removed) removed."
        } catch {
            deviceSync.status = error.localizedDescription
        }
    }

    // MARK: - WhatsApp call log

    private var whatsappCallCard: some View {
        WhatsAppCallCard(user: user) { newEvents in
            model.events = newEvents
            model.status = "Call saved to our shared calendar."
        } onError: { message in
            model.status = message
        }
    }
}

/// The event being added or edited, with its day and position in that day.
struct EditingCalendarEvent: Identifiable {
    let dateKey: String
    let index: Int // position in that day's stored list (-1 when adding)
    let event: CalendarEvent?
    var id: String { "\(dateKey)-\(index)-\(event?.id ?? "new")" }
    var isNew: Bool { event == nil }
}

/// A drop target for one month-grid day.
private struct CalendarCellDropDelegate: DropDelegate {
    let dateKey: String
    let onEnter: () -> Void
    let onExit: () -> Void
    let onDrop: (String) -> Void

    func dropEntered(info: DropInfo) { onEnter() }
    func dropExited(info: DropInfo) { onExit() }

    func performDrop(info: DropInfo) -> Bool {
        guard let provider = info.itemProviders(for: [.plainText]).first else { return false }
        provider.loadObject(ofClass: NSString.self) { object, _ in
            guard let payload = object as? String else { return }
            Task { @MainActor in onDrop(payload) }
        }
        return true
    }
}

// MARK: - Event add/edit form (calendar.html eventModal)

private struct EventFormSheet: View {
    let editing: EditingCalendarEvent
    let user: String
    let onSave: (String, [String: Any]) async -> Void
    let onDelete: () -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var title: String
    @State private var date: String
    @State private var start: String
    @State private var end: String
    @State private var forPerson: String
    @State private var repeatFrequency = "none"
    @State private var interval = "2"
    @State private var until = ""
    @State private var details: String
    @State private var formError: String? = nil
    @State private var saving = false

    init(editing: EditingCalendarEvent, user: String, onSave: @escaping (String, [String: Any]) async -> Void, onDelete: @escaping () -> Void) {
        self.editing = editing
        self.user = user
        self.onSave = onSave
        self.onDelete = onDelete
        _title = State(initialValue: editing.event?.title ?? "")
        _date = State(initialValue: editing.dateKey)
        _start = State(initialValue: editing.event?.startTime ?? "")
        _end = State(initialValue: editing.event?.endTime ?? "")
        _forPerson = State(initialValue: editing.event?.forPerson ?? "both")
        _details = State(initialValue: editing.event?.time ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Title", text: $title)
                    TextField("Date (YYYY-MM-DD)", text: $date)
                    HStack {
                        TextField("Start (HH:MM)", text: $start)
                        TextField("End (HH:MM)", text: $end)
                    }
                }
                Section("For") {
                    Picker("For", selection: $forPerson) {
                        Text("Both of us").tag("both")
                        Text("Just Luke").tag("Luke")
                        Text("Just Charlotte").tag("Charlotte")
                    }
                    .pickerStyle(.segmented)
                }
                if editing.isNew {
                    Section("Repeat") {
                        Picker("Repeat", selection: $repeatFrequency) {
                            Text("No repeat").tag("none")
                            Text("Daily").tag("daily")
                            Text("Weekly").tag("weekly")
                            Text("Weekdays (Mon–Fri)").tag("weekdays")
                            Text("Monthly").tag("monthly")
                            Text("Every few days…").tag("every-n-days")
                        }
                        if repeatFrequency == "every-n-days" {
                            TextField("Repeat every (days, 2–30)", text: $interval)
                        }
                        if repeatFrequency != "none" {
                            TextField("Repeat until (YYYY-MM-DD)", text: $until)
                        }
                    }
                }
                Section {
                    TextField("Details (optional)", text: $details, axis: .vertical)
                }
                if let formError {
                    Text(formError).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                }
            }
            .navigationTitle(editing.isNew ? "Add event" : "Edit event")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saving ? "Saving…" : "Save") { Task { await save() } }
                        .disabled(saving)
                }
                if !editing.isNew {
                    ToolbarItem(placement: .destructiveAction) {
                        Button("Delete", role: .destructive) { onDelete() }
                    }
                }
            }
        }
    }

    private func save() async {
        if title.trimmingCharacters(in: .whitespaces).isEmpty {
            formError = "Give it a title first."
            return
        }
        let dateKey = date.trimmingCharacters(in: .whitespaces)
        guard isValidDateKey(dateKey) else {
            formError = "Date needs to look like 2026-12-25."
            return
        }
        var repeatBody: [String: Any]? = nil
        // A repeat only applies when adding a new event; the server
        // expands it into one instance per occurrence.
        if editing.isNew && repeatFrequency != "none" {
            let untilKey = until.trimmingCharacters(in: .whitespaces)
            guard isValidDateKey(untilKey) else {
                formError = "“Until” needs to look like 2026-12-25."
                return
            }
            guard untilKey >= dateKey else {
                formError = "The “until” date is before the event date."
                return
            }
            var intervalValue: Int? = nil
            if repeatFrequency == "every-n-days" {
                guard let value = Int(interval.trimmingCharacters(in: .whitespaces)),
                      (2...30).contains(value) else {
                    formError = "Repeat every 2 to 30 days — pick a whole number in that range."
                    return
                }
                intervalValue = value
            }
            repeatBody = ApiClient.calendarRepeatBody(frequency: repeatFrequency, until: untilKey, interval: intervalValue)
        }
        let forValue = (forPerson == "Luke" || forPerson == "Charlotte") ? forPerson : "both"
        saving = true
        defer { saving = false }
        await onSave(
            dateKey,
            ApiClient.calendarEventBody(
                title: title, startTime: start, endTime: end, details: details,
                forPerson: forValue, author: user, repeatBody: repeatBody
            )
        )
    }
}

// MARK: - Log a WhatsApp call (calendar.html tool card)

private struct WhatsAppCallCard: View {
    let user: String
    let onSaved: ([String: [CalendarEvent]]) -> Void
    let onError: (String) -> Void

    @State private var date = perthDateKey()
    @State private var time = ""
    @State private var type = "voice"
    @State private var duration = ""
    @State private var formError: String? = nil
    @State private var busy = false

    var body: some View {
        SiteCard {
            VStack(alignment: .leading, spacing: 10) {
                Text("Log a WhatsApp call").font(.siteTitle3).foregroundColor(Site.navyHeading)
                Text("Add a call here after it happens. Our website can't automatically read personal WhatsApp call history.")
                    .font(.subheadline)
                    .foregroundColor(Site.muted)
                HStack(spacing: 8) {
                    TextField("Day (YYYY-MM-DD)", text: $date)
                        .textFieldStyle(.roundedBorder)
                    TextField("Time (HH:MM)", text: $time)
                        .textFieldStyle(.roundedBorder)
                }
                HStack(spacing: 8) {
                    Picker("Type", selection: $type) {
                        Text("Voice call").tag("voice")
                        Text("Video call").tag("video")
                    }
                    .pickerStyle(.segmented)
                    TextField("Minutes (optional)", text: $duration)
                        .textFieldStyle(.roundedBorder)
                }
                SiteButton(title: busy ? "Saving…" : "Save call", isEnabled: !busy) {
                    Task { await save() }
                }
                if let formError {
                    Text(formError).foregroundColor(Color(red: 0xA1 / 255, green: 0x44 / 255, blue: 0x3A / 255))
                }
            }
        }
    }

    private func save() async {
        let dateKey = date.trimmingCharacters(in: .whitespaces)
        let minutes = duration.trimmingCharacters(in: .whitespaces).isEmpty
            ? nil : Int(duration.trimmingCharacters(in: .whitespaces))
        guard isValidDateKey(dateKey),
              (duration.trimmingCharacters(in: .whitespaces).isEmpty
               || (minutes != nil && (1...1440).contains(minutes!))) else {
            formError = "Choose a valid day and call duration."
            return
        }
        formError = nil
        busy = true
        defer { busy = false }
        var body: [String: Any] = [
            "title": "WhatsApp \(type) call",
            "kind": "whatsapp-call",
            "callType": type,
            "initiatedBy": user,
            "startTime": time.trimmingCharacters(in: .whitespaces),
            "time": "",
            "author": user,
        ]
        if let minutes { body["durationMinutes"] = minutes }
        do {
            let response = try await ApiClient.shared.addCalendarEvent(dateKey: dateKey, event: body)
            onSaved(response.events)
            duration = ""
            time = ""
        } catch {
            onError("Could not save that call.")
        }
    }
}
