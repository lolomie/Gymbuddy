import Foundation
import GymCore
import SwiftUI

private func dayName(_ weekday: Int, locale: Locale) -> String {
    let formatter = DateFormatter(); formatter.locale = locale
    let names = formatter.weekdaySymbols ?? []
    let index = weekday % 7
    return names.indices.contains(index) ? names[index] : String(weekday)
}

@MainActor
struct LocalPlansView: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.locale) private var locale
    @EnvironmentObject private var model: LocalTrainingModel
    @State private var editorOpen = false
    let data: GymSnapshot
    var body: some View {
        GymCard {
            Text(copy("training.plans")).font(.title3.weight(.bold)).accessibilityAddTraits(.isHeader)
            if let due = data.scheduledPlanDays(on: Date()).first, data.live == nil {
                GymHint(title: copy("plan.due"))
                Text(due.day.name).font(.title2.weight(.black))
                Button(copy("plan.startDue")) { Task { await model.startScheduled(due.day.id) } }
                    .buttonStyle(GymPrimaryStyle()).disabled(model.busy).accessibilityIdentifier("plan.startDue")
            } else if let next = data.nextScheduledWorkout(from: Date()) {
                GymHint(title: copy("plan.next") + ": " + next.day.name + " · " + next.date.formatted(.dateTime.month().day().locale(locale)))
            } else { GymHint(title: copy("plan.noSchedule")) }
            ForEach(data.plans) { plan in
                let status = copy(plan.enabled == false ? "plan.inactive" : "plan.active")
                GymExpandableRow(controlID: "plan.expand.\(plan.id)", rowLabel: plan.name + " · " + status) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(plan.name).font(.headline)
                        GymHint(title: status)
                    }
                } detail: {
                    VStack(alignment: .leading, spacing: 10) {
                        ForEach(data.days.filter { $0.plan == plan.id }) { day in
                            Text(dayName(day.weekday, locale: locale) + " · " + day.name).font(.headline)
                            if let minute = day.minute { GymHint(title: String(format: "%02d:%02d", minute / 60, minute % 60)) }
                            ForEach(data.targetsOf(day.id)) { item in
                                Text((data.exercise(item.exercise)?.name ?? item.exercise) + " · \(item.goal.count) × \(item.goal.low)–\(item.goal.high)")
                                    .font(.subheadline)
                            }
                        }
                        Button(copy(plan.enabled == false ? "plan.activate" : "plan.deactivate")) {
                            Task { await model.activatePlan(plan.id, enabled: plan.enabled == false) }
                        }.buttonStyle(.bordered).frame(minHeight: 48).disabled(model.busy)
                            .accessibilityIdentifier("plan.activation.\(plan.id)")
                    }.padding(.top, 8)
                }
            }
            Button { editorOpen = true } label: { Label(copy("plan.create"), systemImage: "plus.circle") }
                .buttonStyle(.bordered).frame(minHeight: 48).accessibilityIdentifier("plan.create")
        }
        .sheet(isPresented: $editorOpen) {
            NavigationStack { PlanDraftEditor(data: data) }.tint(palette.accent)
        }
    }
}

private struct DaySelection: Identifiable { let id: Int }

@MainActor
private struct PlanDraftEditor: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.locale) private var locale
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var model: LocalTrainingModel
    @State private var draft = TrainingPlanDraft(name: "", days: [PlanDayDraft(name: "", weekday: 1, exercises: [])])
    @State private var selectDay: DaySelection?
    @State private var showInvalid = false
    let data: GymSnapshot
    private var valid: Bool { (try? data.validatePlanDraft(draft)) != nil }
    var body: some View {
        GymPage {
            GymHeading(title: copy("plan.create"))
            GymHint(title: copy("plan.manualHint"))
            GymCard {
                Text(copy("plan.name")).font(.headline)
                TextField(copy("plan.name"), text: $draft.name).textFieldStyle(.roundedBorder).accessibilityIdentifier("plan.name")
            }
            ForEach(draft.days.indices, id: \.self) { i in
                GymCard {
                    Text(copy("plan.day") + " \(i+1)").font(.title3.weight(.bold))
                    TextField(copy("plan.dayName"), text: $draft.days[i].name).textFieldStyle(.roundedBorder)
                        .accessibilityIdentifier("plan.dayName.\(i)")
                    Picker(copy("plan.weekday"), selection: $draft.days[i].weekday) {
                        ForEach(1...7, id: \.self) { day in Text(dayName(day, locale: locale)).tag(day) }
                    }.pickerStyle(.menu)
                    Toggle(copy("plan.useTime"), isOn: Binding(get: { draft.days[i].minute != nil }, set: { draft.days[i].minute = $0 ? 540 : nil }))
                    if let minute = draft.days[i].minute {
                        Stepper(copy("plan.hour") + ": \(minute / 60)",
                                value: Binding(get: { (draft.days[i].minute ?? 0) / 60 }, set: { draft.days[i].minute = $0 * 60 + (draft.days[i].minute ?? 0) % 60 }), in: 0...23)
                        Stepper(copy("plan.minute") + ": \(minute % 60)",
                                value: Binding(get: { (draft.days[i].minute ?? 0) % 60 }, set: { draft.days[i].minute = (draft.days[i].minute ?? 0) / 60 * 60 + $0 }), in: 0...59)
                    }
                    ForEach(draft.days[i].exercises.indices, id: \.self) { j in
                        DisclosureGroup {
                            PlanTargetFields(target: $draft.days[i].exercises[j].target)
                            Button(copy("plan.removeExercise"), role: .destructive) { draft.days[i].exercises.remove(at: j) }
                                .frame(minHeight: 48)
                        } label: {
                            let item = draft.days[i].exercises[j]
                            VStack(alignment: .leading) {
                                Text(data.exercise(item.exerciseID)?.name ?? item.exerciseID).font(.headline)
                                GymHint(title: "\(item.target.count) × \(item.target.low)–\(item.target.high)")
                            }.frame(minHeight: 48)
                        }
                    }
                    Button(copy("plan.addExercise")) { selectDay = DaySelection(id: i) }
                        .buttonStyle(.bordered).frame(minHeight: 48).disabled(draft.days[i].exercises.count >= 32)
                        .accessibilityIdentifier("plan.addExercise.\(i)")
                    if draft.days.count > 1 {
                        Button(copy("plan.removeDay"), role: .destructive) { draft.days.remove(at: i) }.frame(minHeight: 48)
                    }
                }
            }
            Button(copy("plan.addDay")) { draft.days.append(PlanDayDraft(name: "", weekday: (draft.days.last?.weekday ?? 0) % 7 + 1, exercises: [])) }
                .buttonStyle(.bordered).frame(minHeight: 48).disabled(draft.days.count >= 14)
            GymHint(title: copy("plan.saveHint"))
            if showInvalid || !valid { GymHint(title: copy("plan.validation")) }
            Button(copy("plan.saveInactive")) {
                guard valid else { showInvalid = true; return }
                Task { if await model.savePlan(draft) { dismiss() } else { showInvalid = true } }
            }.buttonStyle(GymPrimaryStyle()).disabled(model.busy || !valid).accessibilityIdentifier("plan.saveInactive")
            if model.failure == .save { GymHint(title: copy("error.save")) }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(copy("plan.cancel")) { dismiss() } } }
        .sheet(item: $selectDay) { target in
            if draft.days.indices.contains(target.id) {
                NavigationStack {
                    ExerciseSelection(exercises: data.exercises.filter { exercise in !draft.days[target.id].exercises.contains(where: { $0.exerciseID == exercise.id }) }) { exercise in
                        if draft.days.indices.contains(target.id) { draft.days[target.id].exercises.append(PlanMoveDraft(exerciseID: exercise.id)) }
                        selectDay = nil
                    }
                }
            }
        }
    }
}

private struct PlanTargetFields: View {
    @Environment(\.gymCopy) private var copy
    @Binding var target: Target
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Stepper(copy("plan.setCount") + ": \(target.count)", value: $target.count, in: 1...30)
            Stepper(copy("plan.repMin") + ": \(target.low)", value: $target.low, in: 1...max(1,target.high))
            Stepper(copy("plan.repMax") + ": \(target.high)", value: $target.high, in: max(1,target.low)...200)
            Stepper(copy("plan.restSeconds") + ": \(target.seconds)", value: $target.seconds, in: 0...1800, step: 15)
            Text(copy("plan.stepKg"))
            TextField(copy("plan.stepKg"), value: $target.step, format: .number).keyboardType(.decimalPad).textFieldStyle(.roundedBorder)
        }.padding(.vertical, 8)
    }
}

struct CompletedReviewCard: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.locale) private var locale
    let review: CompletedSessionReview
    let data: GymSnapshot
    var body: some View {
        GymCard {
            Label(copy("review.title"), systemImage: "checkmark.shield").font(.headline).foregroundStyle(palette.accent)
            Text(review.workingVolumeKg.formatted(.number.locale(locale)) + " kg").font(.largeTitle.weight(.black))
                .accessibilityIdentifier("review.volume")
            GymHint(title: copy("review.workingVolume"))
            if review.completedDaySessionIDs.count > 1 {
                GymHint(title: copy("review.dayVolume") + ": " + review.completedDayVolumeKg.formatted(.number.locale(locale)) + " kg · \(review.completedDaySessionIDs.count) " + copy("review.daySessions"))
            }
            Text("\(review.confirmedWorkingSets) \(copy("review.workingSets")) · \(review.workingRepetitions) \(copy("workout.reps"))")
            if let improvement = review.positives.first(where: { if case .improvedRepetitions = $0 { return true }; return false }) {
                Text(positive(improvement)).font(.headline)
            } else if review.positives.contains(.baselineRecorded) { GymHint(title: copy("review.baseline")) }
            Divider()
            Text(copy("review.next")).font(.headline).accessibilityAddTraits(.isHeader)
            Text(recommendation(review.recommendation)).font(.body)
            if let reason = review.projectionReason {
                GymHint(title: copy("review.noForecastTitle") + ": " + (review.projectionReasonExerciseID.map { name($0) + " · " } ?? "") + projectionReasonText(reason, copy: copy))
            }
            GymHint(title: copy("review.source"))
            DisclosureGroup(copy("review.details")) { ReviewDetails(review: review, data: data) }
        }
    }
    private func name(_ id: String) -> String { data.exercise(id)?.name ?? id }
    private func positive(_ value: SessionReviewPositive) -> String {
        switch value {
        case .recordedWork(let sets, let reps): return "\(sets) \(copy("review.workingSets")) · \(reps) \(copy("workout.reps"))"
        case .improvedRepetitions(let id, let delta, _): return name(id) + ": +\(delta) " + copy("review.moreMatched")
        case .baselineRecorded: return copy("review.baseline")
        }
    }
    private func recommendation(_ value: SessionReviewRecommendation) -> String {
        switch value {
        case .pauseAndSeekAdviceForSignificantOrPersistentSymptoms: return copy("review.pause")
        case .recoverAndReassess: return copy("review.recover")
        case .checkTechniqueAndHoldOrReduce(let id): return name(id) + ": " + copy("review.hold")
        case .recordReserveBeforeIncreasingLoad: return copy("review.recordRIR")
        case .repeatComparableEffort(let id): return (id.map { name($0) + ": " } ?? "") + copy("review.repeat")
        }
    }
}

struct ReviewDetails: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.locale) private var locale
    let review: CompletedSessionReview
    let data: GymSnapshot
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ForEach(review.limitations.indices, id: \.self) { index in
                GymHint(title: limitation(review.limitations[index]))
            }
            if let forecast = review.projection { forecastSection(forecast) }
            ForEach(review.exercises, id: \.exerciseID) { detail in
                exerciseSection(detail)
            }
        }.padding(.vertical, 8)
    }

    // Split the nested result builder into independently type-checked sections.
    // These are builder groups, not extra layout containers: same view order and spacing.
    @ViewBuilder private func forecastSection(_ forecast: SessionProjection) -> some View {
        Text(copy("review.forecast")).font(.headline).accessibilityAddTraits(.isHeader)
        Text(forecastLabel(forecast))
        GymHint(title: copy("review.forecastLimit") + " · \(forecast.sessionIDs.count) " + copy("review.attempts"))
    }

    @ViewBuilder private func exerciseSection(_ detail: SessionExerciseReview) -> some View {
        Text(name(detail.exerciseID)).font(.headline)
        if let reason = detail.projectionReason {
            GymHint(title: copy("review.noForecastTitle") + ": " + projectionReasonText(reason, copy: copy))
        }
        if let hint = priorComparisonLabel(detail.priorSessionID) {
            GymHint(title: hint)
        }
        ForEach(detail.confirmedSets) { row in
            Text(setLabel(row)).font(.subheadline)
        }
    }

    private func forecastLabel(_ forecast: SessionProjection) -> String {
        let exerciseName: String = name(forecast.exerciseID)
        let load: String = forecast.loadKg.formatted(.number.locale(locale))
        let repetitions: String = "\(forecast.lowerTotalReps)–\(forecast.upperTotalReps)"
        let repsLabel: String = copy("workout.reps")
        return "\(exerciseName) · \(load) kg · \(repetitions) \(repsLabel)"
    }

    private func priorComparisonLabel(_ id: String?) -> String? {
        guard let id, let session = data.history.first(where: { $0.id == id }) else { return nil }
        let date = Date(timeIntervalSince1970: Double(session.start) / 1000)
        let formatted: String = date.formatted(.dateTime.year().month().day().locale(locale))
        return copy("review.compared") + ": " + formatted
    }

    private func setLabel(_ row: WorkoutSet) -> String {
        let load: String = row.kg.formatted(.number.locale(locale))
        let setKind: String = kind(row.kind)
        let reserve: String = row.rir.map { String($0) } ?? "–"
        return "\(load) kg × \(row.reps) · \(setKind) · RIR \(reserve)"
    }

    private func name(_ id: String) -> String { data.exercise(id)?.name ?? id }
    private func kind(_ value: SetKind) -> String {
        switch value { case .work: return copy("review.kind.work"); case .warmup: return copy("review.kind.warmup"); case .drop: return copy("review.kind.drop"); case .superset: return copy("review.kind.superset") }
    }
    private func limitation(_ value: SessionReviewLimitation) -> String {
        switch value {
        case .possibleSymptomsInNote: return copy("review.symptoms")
        case .lowEnergy: return copy("review.lowEnergy")
        case .skippedExercises(let count): return "\(count) " + copy("review.skipped")
        case .incompleteRegularSets(let count): return "\(count) " + copy("review.incomplete")
        case .missingReserve(let count): return "\(count) " + copy("review.missingReserve")
        case .fewerRepetitions(let id, let count, _): return name(id) + ": −\(count) " + copy("review.fewerMatched")
        case .noComparablePrior: return copy("review.noPrior")
        }
    }
}

private func projectionReasonText(_ reason: ProjectionUnavailableReason, copy: AppCopy) -> String {
    switch reason {
    case .noRegularSets: return copy("review.reason.noRegularSets")
    case .incompleteUniformRegularSets: return copy("review.reason.incomplete")
    case .positiveReserveRequired: return copy("review.reason.reserve")
    case .latestOutsideTarget: return copy("review.reason.outsideTarget")
    case .targetAlreadyReached: return copy("review.reason.targetReached")
    case .consecutiveComparableAttempts(let count, let required): return "\(count)/\(required) " + copy("review.reason.count")
    case .unstableRepetitionTrend: return copy("review.reason.unstable")
    case .possibleSymptoms: return copy("review.reason.symptoms")
    case .lowEnergy: return copy("review.reason.lowEnergy")
    case .unsupportedExercise: return copy("review.reason.unsupported")
    }
}
