import Foundation
import GymCore
import SwiftUI

private func cardioLabel(_ modality: CardioModality, copy: AppCopy) -> String { copy("cardio.modality.\(modality.rawValue)") }

/// The stored date is a calendar day. Use local noon to render it without timezone drift.
private func cardioDisplayDate(_ epochDay: Int64) -> Date? {
    var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(secondsFromGMT: 0)!
    let instant = Date(timeIntervalSince1970: Double(epochDay) * 86_400)
    var fields = utc.dateComponents([.year, .month, .day], from: instant); fields.hour = 12
    var local = Calendar(identifier: .gregorian); local.timeZone = .current
    return local.date(from: fields)
}

@MainActor
struct CardioEntry: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @EnvironmentObject private var model: LocalTrainingModel
    @State private var showCardio = false
    var body: some View {
        GymCard {
            Label(copy("cardio.title"), systemImage: "figure.cooldown").font(.title3.weight(.bold)).foregroundStyle(palette.text)
            if let state = model.readState, let today = CardioCalendar.epochDay() {
                let summary = state.cardioIndex.dailySummary(today)
                GymHint(title: summary.sessionCount == 0 ? copy("cardio.emptyToday") : "\(summary.minutes) " + copy("cardio.min") + " · \(summary.sessionCount) " + copy("cardio.sessions"))
            } else { GymHint(title: copy("workout.loading")) }
            Button(copy("cardio.open")) { showCardio = true }
                .buttonStyle(.bordered).frame(minHeight: 48).disabled(model.snapshot == nil)
                .accessibilityIdentifier("cardio.open")
        }
        .sheet(isPresented: $showCardio) { NavigationStack { CardioHistoryPage() }.tint(palette.accent) }
    }
}

private struct CardioEditRoute: Identifiable {
    let id = UUID()
    let row: CardioSession?
}

private struct CardioQueryKey: Hashable, Sendable {
    let revision: UUID
    let first: Int64
    let last: Int64
    let modality: CardioModality?
    let page: Int
}

@MainActor
private struct CardioHistoryPage: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.locale) private var locale
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var model: LocalTrainingModel
    @State private var editor: CardioEditRoute?
    @State private var filter: CardioModality?
    @State private var period = 7
    @State private var page = 0
    @State private var result: CardioHistoryPageResult?
    @State private var resultKey: CardioQueryKey?
    @State private var deleteTarget: CardioSession?
    @State private var showDelete = false
    var body: some View {
        GymPage {
            GymHeading(title: copy("cardio.title"))
            GymHint(title: copy("cardio.separate"))
            Button(copy("cardio.add")) { editor = CardioEditRoute(row: nil) }
                .buttonStyle(GymPrimaryStyle()).disabled(model.busy || model.snapshot == nil).accessibilityIdentifier("cardio.add")
            if let state = model.readState, let today = CardioCalendar.epochDay() {
                let first = period == 0 ? Int64(0) : max(0, today - Int64(period - 1))
                // An existing local-date record can be a day ahead after timezone changes; all-time never hides it.
                let last = period == 0 ? max(today, state.cardioIndex.latestDay ?? today) : today
                let key = CardioQueryKey(revision: state.revision, first: first, last: last, modality: filter, page: page)
                let current = resultKey == key ? result : nil
                VStack(alignment: .leading, spacing: 16) {
                    CardioTotals(result: current, filter: filter, period: $period)
                    GymCard {
                        Text(copy("cardio.history")).font(.headline).accessibilityAddTraits(.isHeader)
                        Picker(copy("cardio.modality"), selection: $filter) {
                            Text(copy("cardio.allModalities")).tag(CardioModality?.none)
                            ForEach(CardioModality.allCases, id: \.self) { item in Text(cardioLabel(item, copy: copy)).tag(Optional(item)) }
                        }.pickerStyle(.menu)
                        if let current {
                            if current.rows.isEmpty { GymHint(title: copy("cardio.empty")) }
                            ForEach(current.rows) { row in
                                let title = cardioLabel(row.modality, copy: copy)
                                let date = cardioDisplayDate(row.day)?.formatted(.dateTime.year().month().day().locale(locale)) ?? "–"
                                let subtitle = date + " · \(row.minutes) " + copy("cardio.min")
                                GymExpandableRow(controlID: "cardio.expand.\(row.id)", rowLabel: title + " · " + subtitle) {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(title).font(.headline)
                                        GymHint(title: subtitle)
                                    }
                                } detail: {
                                    VStack(alignment: .leading, spacing: 8) {
                                        CardioRowDetails(row: row)
                                        Button(copy("cardio.edit")) { editor = CardioEditRoute(row: row) }
                                            .buttonStyle(.bordered).frame(minHeight: 48).disabled(model.busy).accessibilityIdentifier("cardio.edit.\(row.id)")
                                        Button(copy("cardio.delete"), role: .destructive) { deleteTarget = row; showDelete = true }
                                            .frame(minHeight: 48).disabled(model.busy).accessibilityIdentifier("cardio.delete.\(row.id)")
                                    }
                                }
                            }
                            if current.pageCount > 1 {
                                let offset = current.page * current.pageSize
                                GymHint(title: "\(offset + 1)–\(min(current.summary.sessionCount, offset + current.rows.count)) / \(current.summary.sessionCount)")
                                HStack {
                                    Button(copy("history.previous")) { page = max(0, current.page - 1) }
                                        .frame(minHeight: 48).disabled(current.page == 0).accessibilityIdentifier("cardio.previous")
                                    Spacer()
                                    Button(copy("history.next")) { page = current.page + 1 }
                                        .frame(minHeight: 48).disabled(current.page + 1 >= current.pageCount).accessibilityIdentifier("cardio.next")
                                }
                            }
                        } else { ProgressView(copy("workout.loading")) }
                    }
                }
                .task(id: key) {
                    result = nil; resultKey = nil
                    let index = state.cardioIndex
                    let worker = Task.detached(priority: .userInitiated) {
                        index.query(from: key.first, through: key.last, modality: key.modality, page: key.page)
                    }
                    let loaded = await withTaskCancellationHandler(operation: { await worker.value }, onCancel: { worker.cancel() })
                    guard !Task.isCancelled, model.readState?.revision == key.revision, let loaded else { return }
                    result = loaded; resultKey = key
                }
                .onChange(of: period) { _, _ in page = 0 }
                .onChange(of: filter) { _, _ in page = 0 }
            }
            if model.failure == .save { GymHint(title: copy("error.save")) }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(copy("common.done")) { dismiss() } } }
        .sheet(item: $editor) { route in NavigationStack { CardioEditor(row: route.row) } }
        .confirmationDialog(copy("cardio.deleteConfirm"), isPresented: $showDelete, titleVisibility: .visible) {
            Button(copy("cardio.delete"), role: .destructive) {
                if let row = deleteTarget { Task { _ = await model.deleteCardio(row.id); deleteTarget = nil } }
            }
            Button(copy("cardio.cancel"), role: .cancel) { deleteTarget = nil }
        } message: { Text(copy("cardio.deleteHint")) }
    }
}

private struct CardioTotals: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.locale) private var locale
    let result: CardioHistoryPageResult?
    let filter: CardioModality?
    @Binding var period: Int
    var body: some View {
        GymCard {
            Picker(copy("cardio.period"), selection: $period) {
                Text(copy("cardio.last7")).tag(7)
                Text(copy("cardio.last30")).tag(30)
                Text(copy("cardio.allTime")).tag(0)
            }.pickerStyle(.menu)
            if let result {
                let summary = result.summary
                Text("\(summary.minutes) " + copy("cardio.min")).font(.largeTitle.weight(.black))
                GymHint(title: "\(summary.sessionCount) " + copy("cardio.sessions"))
                if let distance = summary.recordedDistanceMeters {
                    Text((Double(distance)/1000).formatted(.number.locale(locale)) + " km · " + copy("cardio.recordedDistance"))
                    GymHint(title: "\(summary.distanceRecordedSessionCount)/\(summary.sessionCount) " + copy("cardio.measuredCount"))
                }
                if filter == nil {
                    DisclosureGroup(copy("cardio.byModality")) {
                        ForEach(CardioModality.allCases, id: \.self) { modality in
                            if let scoped = result.byModality[modality], scoped.sessionCount > 0 {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(cardioLabel(modality, copy: copy)).font(.headline)
                                    Text("\(scoped.minutes) " + copy("cardio.min") + " · \(scoped.sessionCount) " + copy("cardio.sessions"))
                                    if let distance = scoped.recordedDistanceMeters {
                                        GymHint(title: (Double(distance)/1000).formatted(.number.locale(locale)) + " km · \(scoped.distanceRecordedSessionCount)/\(scoped.sessionCount) " + copy("cardio.measuredCount"))
                                    }
                                }.padding(.vertical, 4)
                            }
                        }
                    }
                }
            } else { ProgressView(copy("workout.loading")) }
        }
    }
}

private struct CardioRowDetails: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.locale) private var locale
    let row: CardioSession
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let meters = row.distanceMeters { Text(copy("cardio.distance") + ": " + (Double(meters)/1000).formatted(.number.locale(locale)) + " km") }
            else if row.modality.acceptsDistance {
                GymHint(title: copy("cardio.distanceUnknown"))
                    .accessibilityIdentifier("cardio.distanceUnknown.\(row.id)")
            }
            if let intensity = row.intensity { Text(copy("cardio.intensity") + ": \(intensity)/10") }
            if !row.note.isEmpty { Text(row.note).font(.subheadline).accessibilityIdentifier("cardio.note.\(row.id)") }
        }.padding(.vertical, 6)
    }
}

@MainActor
private struct CardioEditor: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.locale) private var locale
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var model: LocalTrainingModel
    let existing: CardioSession?
    @State private var id: String
    @State private var date: Date
    @State private var modality: CardioModality?
    @State private var minutes: String
    @State private var distance: String
    @State private var intensity: Int?
    @State private var note: String
    @State private var invalid = false
    @FocusState private var field: InputField?
    private enum InputField: Hashable { case minutes, distance, note }
    init(row: CardioSession?) {
        existing = row
        _id = State(initialValue: row?.id ?? gymID())
        _date = State(initialValue: row.flatMap { cardioDisplayDate($0.day) } ?? Date())
        _modality = State(initialValue: row?.modality)
        _minutes = State(initialValue: row.map { String($0.minutes) } ?? "")
        _distance = State(initialValue: row.flatMap { $0.distanceMeters }.map { String(Double($0)/1000) } ?? "")
        _intensity = State(initialValue: row?.intensity)
        _note = State(initialValue: row?.note ?? "")
    }
    private var draft: CardioSession? {
        guard let modality, let day = CardioCalendar.epochDay(on: date), let today = CardioCalendar.epochDay(), day <= today,
              let amount = Int(minutes), (1...1440).contains(amount) else { return nil }
        let meters = modality.acceptsDistance && !distance.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? parseDistance(distance) : nil
        if modality.acceptsDistance && !distance.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && meters == nil { return nil }
        let candidate = CardioSession(day: day, modality: modality, minutes: amount, distanceMeters: meters, intensity: intensity, note: note, id: id)
        return candidate.isValid ? candidate : nil
    }
    var body: some View {
        GymPage {
            GymHeading(title: copy(existing == nil ? "cardio.add" : "cardio.edit"))
            GymHint(title: copy("cardio.retro"))
            GymCard {
                DatePicker(copy("cardio.date"), selection: $date, in: earliest...max(Date(), date), displayedComponents: .date)
                    .accessibilityIdentifier("cardio.date")
                Picker(copy("cardio.modality"), selection: $modality) {
                    Text(copy("cardio.chooseModality")).tag(CardioModality?.none)
                    ForEach(CardioModality.allCases, id: \.self) { item in Text(cardioLabel(item, copy: copy)).tag(Optional(item)) }
                }.pickerStyle(.menu).accessibilityIdentifier("cardio.modality")
                Text(copy("cardio.duration"))
                TextField(copy("cardio.duration"), text: $minutes).keyboardType(.numberPad).textFieldStyle(.roundedBorder)
                    .focused($field, equals: .minutes).accessibilityIdentifier("cardio.minutes")
                if modality?.acceptsDistance == true {
                    Text(copy("cardio.distance"))
                    TextField(copy("cardio.distanceOptional"), text: $distance).keyboardType(.decimalPad).textFieldStyle(.roundedBorder)
                        .focused($field, equals: .distance).accessibilityIdentifier("cardio.distance")
                    GymHint(title: copy("cardio.distanceHint"))
                }
                Picker(copy("cardio.intensity"), selection: $intensity) {
                    Text(copy("cardio.notSpecified")).tag(Int?.none)
                    ForEach(1...10, id: \.self) { value in Text("\(value)/10").tag(Optional(value)) }
                }.pickerStyle(.menu).accessibilityIdentifier("cardio.intensity")
                GymHint(title: copy("cardio.intensityHint"))
                Text(copy("cardio.note"))
                TextField(copy("cardio.noteOptional"), text: $note, axis: .vertical).textFieldStyle(.roundedBorder)
                    .lineLimit(2...5).focused($field, equals: .note).accessibilityIdentifier("cardio.note")
            }
            GymHint(title: copy("cardio.validation"))
            Button(copy("cardio.save")) {
                field = nil
                guard let draft else { invalid = true; return }
                Task { if await model.saveCardio(draft, existing: existing != nil) { dismiss() } else { invalid = true } }
            }.buttonStyle(GymPrimaryStyle()).disabled(model.busy || draft == nil).accessibilityIdentifier("cardio.save")
            if invalid || model.failure == .save { GymHint(title: copy("error.save")) }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button(copy("cardio.cancel")) { dismiss() } }
            ToolbarItemGroup(placement: .keyboard) {
                Spacer(); Button(copy("common.done")) { field = nil }
                    .accessibilityIdentifier("cardio.dismissKeyboard")
            }
        }
        .onAppear {
            if locale.decimalSeparator == "," { distance = distance.replacingOccurrences(of: ".", with: ",") }
        }
    }
    private var earliest: Date {
        var calendar = Calendar(identifier: .gregorian); calendar.timeZone = .current
        return calendar.date(from: DateComponents(year: 1970, month: 1, day: 1)) ?? Date(timeIntervalSince1970: 0)
    }
    /// Decimal kilometers → exact whole meters. No estimating missing distance; at most 3 decimal places.
    private func parseDistance(_ raw: String) -> Int? {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: locale.decimalSeparator ?? ".", with: ".")
        let parts = value.split(separator: ".", omittingEmptySubsequences: false)
        guard (1...2).contains(parts.count), parts.allSatisfy({ $0.allSatisfy { "0123456789".contains($0) } }),
              !parts.allSatisfy({ $0.isEmpty }), let whole = Int(parts[0].isEmpty ? "0" : String(parts[0])), (0...1000).contains(whole) else { return nil }
        let fraction = parts.count == 2 ? String(parts[1]) : ""
        guard fraction.count <= 3, let meters = Int(fraction + String(repeating: "0", count: 3 - fraction.count)) else { return nil }
        let total = whole * 1000 + meters
        return (1...1_000_000).contains(total) ? total : nil
    }
}
