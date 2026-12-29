import Foundation
import GymCore
import SwiftUI

// Confirmed workouts and explicit plan transactions use the native local store.
// A load failure is fail-closed: do not create an alternate empty database.
@MainActor
final class LocalTrainingModel: ObservableObject {
    enum Failure: String { case load, save, input, active, empty }
    struct ReadState {
        let snapshot: GymSnapshot
        let index: GymHistoryIndex
        let cardioIndex: CardioHistoryIndex
        let revision = UUID()
    }
    @Published private(set) var readState: ReadState?
    var snapshot: GymSnapshot? { readState?.snapshot }
    private func publish(_ value: GymSnapshot) async {
        let (index, cardioIndex) = await Task.detached(priority: .userInitiated) {
            (GymHistoryIndex(value), CardioHistoryIndex(value.cardio))
        }.value
        readState = ReadState(snapshot: value, index: index, cardioIndex: cardioIndex)
    }
    @Published private(set) var busy = false
    @Published var failure: Failure?
    @Published private(set) var lastCompletedSessionID: String?
    private var store: GymStore?

    func load() async {
        guard store == nil, !busy else { return }
        busy = true
        defer { busy = false }
        do {
            let opened = try await Task.detached(priority: .userInitiated) { try GymStore.openDefault() }.value
            store = opened
            await publish(await opened.snapshot())
            failure = nil
        } catch { failure = .load }
    }

    private func transact(_ change: @escaping @Sendable (inout GymSnapshot) throws -> Void) async -> Bool {
        guard let store, !busy else { return false }
        busy = true
        defer { busy = false }
        do {
            try await store.update(change)
            await publish(await store.snapshot())
            failure = nil
            return true
        } catch {
            failure = .save
            return false
        }
    }

    /// The caller presents the user's file exporter; the app never writes to a remote service.
    func exportBackup() async throws -> Data {
        guard let store, !busy else { throw GymCoreError.invalid("Local store is unavailable") }
        busy = true
        defer { busy = false }
        let bytes = try await store.exportNativeBackup()
        try Task.checkCancellation()
        return bytes
    }

    /// The caller has reviewed the exact immutable candidate and explicitly confirmed replacing.
    /// A changed revision or an active workout fails closed, never overwriting newer local state.
    func restoreReviewedBackup(_ candidate: NativeBackupPreview, expectedRevision: UUID) async -> Bool {
        guard let state = readState, state.revision == expectedRevision,
              state.snapshot.live == nil, !busy else { return false }
        let replacement = candidate.snapshot
        let restored = await transact { data in data = replacement }
        if restored { lastCompletedSessionID = nil }
        return restored
    }

    func start(named name: String) async {
        guard snapshot?.live == nil else { failure = .active; return }
        _ = await transact { data in
            guard data.live == nil else { throw GymCoreError.invalid("Active workout") }
            try data.startWorkout(name: name)
        }
    }

    func savePlan(_ draft: TrainingPlanDraft) async -> Bool {
        await transact { data in _ = try data.saveNewInactivePlan(draft) }
    }

    func activatePlan(_ id: String, enabled: Bool) async {
        _ = await transact { data in try data.setPlanEnabled(id, enabled: enabled) }
    }

    func startScheduled(_ id: String) async {
        _ = await transact { data in _ = try data.startScheduledWorkout(dayID: id) }
    }

    func saveCardio(_ row: CardioSession, existing: Bool) async -> Bool {
        guard let today = CardioCalendar.epochDay() else { failure = .input; return false }
        return await transact { data in
            if existing { try data.editCardio(row, today: today) }
            else { try data.addCardio(row, today: today) }
        }
    }

    func deleteCardio(_ id: String) async -> Bool {
        await transact { data in try data.removeCardio(id: id) }
    }

    func addSet(sessionID: String, exerciseID: String, kg: Double, reps: Int, rir: Int? = nil) async -> Bool {
        guard snapshot?.live?.id == sessionID, (0.01...3000).contains(kg), kg.isFinite, (1...500).contains(reps), rir.map({ (0...10).contains($0) }) ?? true else {
            failure = .input; return false
        }
        return await transact { data in
            guard data.live?.id == sessionID, data.exercise(exerciseID) != nil else { throw GymCoreError.invalid("Workout or exercise missing") }
            let existing = data.movesOf(sessionID).first { $0.exercise == exerciseID && !$0.skipped }
            let moveID: String
            if let existing { moveID = existing.id }
            else { moveID = try data.addWorkoutExercise(sessionID: sessionID, exerciseID: exerciseID, goal: Target(count: 1, seconds: 0)) }
            let rows = data.setsOf(moveID)
            let setID: String
            if let draft = rows.first(where: { !$0.confirmed }) { setID = draft.id }
            else {
                let last = rows.last?.pos ?? -1
                guard last < Int.max else { throw GymCoreError.invalid("Position overflow") }
                let row = WorkoutSet(move: moveID, pos: last + 1, kg: 0, reps: reps)
                data.sets.append(row)
                setID = row.id
            }
            try data.confirmWorkoutSet(id: setID, kg: kg, reps: reps, rir: rir)
        }
    }

    func finish(sessionID: String) async {
        guard let data = snapshot, data.live?.id == sessionID,
              readState?.index.movesOf(sessionID).contains(where: { move in
                  readState?.index.setsOf(move.id).contains(where: \.confirmed) == true
              }) == true else {
            failure = .empty; return
        }
        if await transact({ data in
            guard data.live?.id == sessionID else { throw GymCoreError.invalid("Workout no longer active") }
            try data.finishWorkout()
        }) { lastCompletedSessionID = sessionID }
    }
}

struct TrainingLive: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.locale) private var locale
    @EnvironmentObject private var model: LocalTrainingModel
    private enum InputField: Hashable { case weight, reps, reserve }
    @FocusState private var inputFocused: InputField?
    @State private var exerciseID: String?
    @State private var showCatalogue = false
    @State private var weight = ""
    @State private var reps = ""
    @State private var reserve = ""
    let session: WorkoutSession
    let data: GymSnapshot
    var body: some View {
        GymCard {
            Text(session.name).font(.title2.weight(.black)).accessibilityAddTraits(.isHeader)
            Text(copy("workout.active")).font(.caption.weight(.bold)).foregroundStyle(palette.accent)
                .accessibilityIdentifier("workout.active")
            ForEach((model.readState?.index.movesOf(session.id) ?? [])) { move in
                if let exercise = model.readState?.index.exercise(move.exercise) {
                    Button { exerciseID = exercise.id } label: {
                        HStack(alignment: .firstTextBaseline) {
                            Text(exercise.name).font(.headline)
                            Spacer()
                            if exerciseID == exercise.id { Image(systemName: "checkmark.circle.fill").accessibilityHidden(true) }
                        }.frame(minHeight: 48)
                    }.buttonStyle(.plain).foregroundStyle(palette.accent)
                    .accessibilityAddTraits(exerciseID == exercise.id ? .isSelected : [])
                    if (model.readState?.index.setsOf(move.id) ?? []).contains(where: { !$0.confirmed }) {
                        GymHint(title: "\(move.goal.count) × \(move.goal.low)–\(move.goal.high) \(copy("workout.reps"))")
                    }
                    ForEach((model.readState?.index.setsOf(move.id) ?? []).filter(\.confirmed)) { row in
                        Label("\(row.kg.formatted(.number.locale(locale))) kg × \(row.reps)", systemImage: "checkmark.circle.fill")
                            .foregroundStyle(palette.text).accessibilityIdentifier("workout.confirmedSet")
                    }
                }
            }
            Button { inputFocused = nil; showCatalogue = true } label: {
                Label(exerciseID.flatMap(data.exercise)?.name ?? copy("workout.chooseExercise"), systemImage: "magnifyingglass")
                    .frame(maxWidth: .infinity, alignment: .leading).padding(10).frame(minHeight: 48)
                    .background(palette.raised, in: RoundedRectangle(cornerRadius: 12))
            }.buttonStyle(.plain).foregroundStyle(palette.accent).accessibilityIdentifier("workout.chooseExercise")
            VStack(alignment: .leading, spacing: 6) {
                Text(copy("workout.weight"))
                TextField(copy("workout.weight"), text: $weight).keyboardType(.decimalPad).textFieldStyle(.roundedBorder)
                    .focused($inputFocused, equals: .weight).accessibilityIdentifier("workout.weight")
                Text(copy("workout.reps"))
                TextField(copy("workout.reps"), text: $reps).keyboardType(.numberPad).textFieldStyle(.roundedBorder)
                    .focused($inputFocused, equals: .reps).accessibilityIdentifier("workout.reps")
                Text(copy("workout.reserve"))
                TextField(copy("workout.reserveOptional"), text: $reserve).keyboardType(.numberPad).textFieldStyle(.roundedBorder)
                    .focused($inputFocused, equals: .reserve).accessibilityIdentifier("workout.reserve")
                GymHint(title: copy("workout.reserveHint"))
            }
            Button(copy("workout.confirmSet")) {
                inputFocused = nil
                guard let exerciseID, let kg = parseWeight(weight), let count = Int(reps), (1...500).contains(count) else {
                    model.failure = .input; return
                }
                let parsedReserve = reserve.isEmpty ? nil : Int(reserve)
                guard reserve.isEmpty || parsedReserve.map({ (0...10).contains($0) }) == true else { model.failure = .input; return }
                Task {
                    if await model.addSet(sessionID: session.id, exerciseID: exerciseID, kg: kg, reps: count, rir: parsedReserve) {
                        weight = ""; reps = ""; reserve = ""
                    }
                }
            }.buttonStyle(GymPrimaryStyle()).disabled(model.busy).accessibilityIdentifier("workout.confirmSet")
            GymHint(title: copy("workout.confirmHint"))
            Button(copy("workout.finish")) { Task { await model.finish(sessionID: session.id) } }
                .buttonStyle(.bordered).frame(minHeight: 48).disabled(model.busy)
                .accessibilityIdentifier("workout.finish")
        }
        .onAppear { if exerciseID == nil { exerciseID = (model.readState?.index.movesOf(session.id) ?? []).first?.exercise } }
        .sheet(isPresented: $showCatalogue) {
            NavigationStack {
                ExerciseSelection(exercises: data.exercises) { exercise in exerciseID = exercise.id; showCatalogue = false }
            }
        }
        .toolbar { ToolbarItemGroup(placement: .keyboard) { Spacer(); Button(copy("common.done")) { inputFocused = nil } } }
    }

    private func parseWeight(_ input: String) -> Double? {
        let normal = input.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: locale.decimalSeparator ?? ".", with: ".")
        guard !normal.isEmpty, normal.filter({ $0 == "." }).count <= 1,
              normal.allSatisfy({ "0123456789.".contains($0) }),
              let value = Double(normal), value.isFinite, (0.01...3000).contains(value) else { return nil }
        return value
    }
}

struct ExerciseSelection: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @State private var search = ""
    let exercises: [Exercise]
    let selection: (Exercise) -> Void
    private var filtered: [Exercise] {
        let sorted = exercises.sorted { $0.label.localizedStandardCompare($1.label) == .orderedAscending }
        return search.isEmpty ? sorted : sorted.filter { $0.label.localizedCaseInsensitiveContains(search) }
    }
    var body: some View {
        List {
            Section { Text(copy("workout.catalogLanguage")).font(.subheadline) }
            ForEach(filtered) { exercise in
                Button { selection(exercise) } label: {
                    VStack(alignment: .leading) { Text(exercise.name).font(.headline); Text(exercise.gear).font(.caption) }
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                }.accessibilityIdentifier("workout.exercise.\(exercise.id)")
            }
        }
        .navigationTitle(copy("workout.chooseExercise"))
        .searchable(text: $search, prompt: copy("workout.search"))
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(copy("common.done")) { dismiss() } } }
        .tint(palette.accent)
    }
}

/// Result belongs to a single committed revision, selected session and local timezone.
private struct ReviewLoadKey: Hashable {
    let revision: UUID
    let sessionID: String
    let zone: TimeZone
}

@MainActor
struct AsyncCompletedReview: View {
    @Environment(\.gymCopy) private var copy
    @EnvironmentObject private var model: LocalTrainingModel
    let sessionID: String
    var detailsOnly = false
    @State private var result: CompletedSessionReview?
    @State private var resultKey: ReviewLoadKey?

    var body: some View {
        if let state = model.readState {
            let key = ReviewLoadKey(revision: state.revision, sessionID: sessionID, zone: .current)
            Group {
                if resultKey == key {
                    if let review = result {
                        if detailsOnly { ReviewDetails(review: review, data: state.snapshot) }
                        else { CompletedReviewCard(review: review, data: state.snapshot) }
                    } else { GymHint(title: copy("review.empty")) }
                } else { ProgressView(copy("workout.loading")) }
            }
            .task(id: key) {
                result = nil; resultKey = nil
                let index = state.index
                let worker = Task.detached(priority: .userInitiated) {
                    index.reviewCompletedSession(key.sessionID, timeZone: key.zone)
                }
                let loaded = await withTaskCancellationHandler(operation: { await worker.value }, onCancel: { worker.cancel() })
                guard !Task.isCancelled, model.readState?.revision == key.revision else { return }
                result = loaded; resultKey = key
            }
        }
    }
}

struct WorkoutHistory: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.locale) private var locale
    @EnvironmentObject private var model: LocalTrainingModel
    @State private var page = 0
    @State private var expandedID: String?
    private let pageSize = 20

    var body: some View {
        GymCard {
            Text(copy("progress.history")).font(.headline).accessibilityAddTraits(.isHeader)
            if let state = model.readState {
                let total = state.index.history.count
                let lastPage = max(0, (total - 1) / pageSize)
                let safePage = min(page, lastPage)
                let offset = safePage * pageSize
                if total == 0 { GymHint(title: copy("workout.historyEmpty")) }
                else {
                    ForEach(state.index.page(offset: offset, limit: pageSize)) { session in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(session.name).font(.headline)
                            Text(Date(timeIntervalSince1970: Double(session.start) / 1000).formatted(.dateTime.year().month().day().locale(locale)))
                            Text("\(copy("workout.volume")): \(state.index.completedVolume(session.id).formatted(.number.locale(locale))) kg")
                            DisclosureGroup(copy("review.details"), isExpanded: Binding(
                                get: { expandedID == session.id },
                                set: { expandedID = $0 ? session.id : nil }
                            )) {
                                if expandedID == session.id {
                                    AsyncCompletedReview(sessionID: session.id, detailsOnly: true).id(session.id)
                                }
                            }.frame(minHeight: 48)
                        }.accessibilityIdentifier("workout.historyEntry")
                    }
                    GymHint(title: "\(offset + 1)–\(min(total, offset + pageSize)) / \(total)")
                    HStack {
                        Button(copy("history.previous")) { page = max(0, safePage - 1); expandedID = nil }
                            .frame(minHeight: 48).disabled(safePage == 0)
                        Spacer()
                        Button(copy("history.next")) { page = safePage + 1; expandedID = nil }
                            .frame(minHeight: 48).disabled(safePage >= lastPage)
                    }
                }
            }
        }
    }
}
