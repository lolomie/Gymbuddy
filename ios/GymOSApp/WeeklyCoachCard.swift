import Foundation
import Combine
import SwiftUI
import GymCore

private struct WeeklyLoadKey: Hashable {
    let revision: UUID
    let period: WeeklyReportPeriod
    let day: Int64
    let asOf: Date
    let zone: TimeZone
}

@MainActor
struct WeeklyCoachCard: View {
    @EnvironmentObject private var model: LocalTrainingModel
    @Environment(\.gymCopy) private var copy
    @Environment(\.locale) private var locale
    @Environment(\.scenePhase) private var phase
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var period: WeeklyReportPeriod = .current
    @State private var now = Date()
    @State private var result: WeeklyCoachReport?
    @State private var resultKey: WeeklyLoadKey?

    var body: some View {
        GymCard {
            Text(copy("coach.review")).font(.headline).accessibilityAddTraits(.isHeader)
                .accessibilityIdentifier("weekly.heading")
            Picker(copy("weekly.period"), selection: $period) {
                Text(copy("weekly.current")).tag(WeeklyReportPeriod.current)
                Text(copy("weekly.previous")).tag(WeeklyReportPeriod.previous)
            }
            .pickerStyle(.menu).frame(minHeight: 44, alignment: .leading)
            .accessibilityIdentifier("weekly.period")
            if let state = model.readState, let day = CardioCalendar.epochDay(on: now) {
                let key = WeeklyLoadKey(revision: state.revision, period: period, day: day, asOf: now, zone: .current)
                Group {
                    if resultKey == key, let result { report(result, index: state.index) }
                    else if resultKey == key { GymHint(title: copy("weekly.unavailable")) }
                    else { ProgressView(copy("workout.loading")) }
                }
                .task(id: key) {
                    result = nil; resultKey = nil
                    let snapshot = state.snapshot, index = state.index, cardioIndex = state.cardioIndex
                    let worker = Task.detached(priority: .userInitiated) {
                        WeeklyCoachReview.report(snapshot: snapshot, index: index, cardioIndex: cardioIndex,
                                                 period: key.period, asOf: key.asOf, timeZone: key.zone)
                    }
                    let loaded = await withTaskCancellationHandler(operation: { await worker.value }, onCancel: { worker.cancel() })
                    guard !Task.isCancelled, model.readState?.revision == key.revision, period == key.period,
                          now == key.asOf, CardioCalendar.epochDay(on: now) == key.day, TimeZone.current == key.zone else { return }
                    result = loaded; resultKey = key
                }
            } else { GymHint(title: copy(model.failure == .load ? "error.load" : "workout.loading")) }
        }
        .onAppear { now = Date() }
        .onChange(of: model.readState?.revision) { _, _ in now = Date() }
        .onChange(of: phase) { _, value in if value == .active { now = Date() } }
        .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged)) { _ in now = Date() }
        .onReceive(NotificationCenter.default.publisher(for: .NSSystemTimeZoneDidChange)) { _ in now = Date() }
    }

    @ViewBuilder private func report(_ value: WeeklyCoachReport, index: GymHistoryIndex) -> some View {
        Text("\(dateLabel(value.firstDay)) – \(dateLabel(value.throughDay))")
            .font(.subheadline.weight(.semibold)).accessibilityIdentifier("weekly.range")
        GymHint(title: copy(value.period == .current ? "weekly.inProgress" : "weekly.complete"))
            .accessibilityIdentifier("weekly.windowStatus")
        GymHint(title: copy("weekly.recordedOnly"))
        if value.strength.completedSessions == 0 { GymHint(title: copy("weekly.noStrength")) }
        else {
            metric("weekly.strengthSessions", String(value.strength.completedSessions))
            metric("weekly.strengthDays", String(value.strength.recordedTrainingDays))
            metric("weekly.workingSets", String(value.strength.confirmedWorkingSets))
            metric("weekly.volume", "\(value.strength.workingVolumeKg.formatted(.number.locale(locale))) kg")
            metric("weekly.strengthMinutes", String(value.strength.recordedMinutes))
        }
        if let comparison = value.comparisonStrengthSessions {
            metric("weekly.priorCount", String(comparison))
            GymHint(title: copy("weekly.comparisonLimit"))
        }
        Divider()
        Text(copy("weekly.cardioHeading")).font(.subheadline.weight(.semibold)).accessibilityAddTraits(.isHeader)
        if value.cardio.sessionCount == 0 { GymHint(title: copy("weekly.noCardio")) }
        else {
            metric("weekly.cardioSessions", String(value.cardio.sessionCount))
            metric("weekly.cardioMinutes", String(value.cardio.minutes))
        }
        GymHint(title: copy("weekly.cardioSeparate"))
        Divider()
        outlook(value.outlook, index: index)
    }

    private func metric(_ key: String, _ value: String) -> some View {
        let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 3)) : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 8))
        return layout {
            Text(copy(key)).fixedSize(horizontal: false, vertical: true)
            Text(value).fontWeight(.semibold).fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .ignore).accessibilityLabel(copy(key)).accessibilityValue(value)
        .accessibilityIdentifier(key)
    }

    @ViewBuilder private func outlook(_ value: WeeklyCoachOutlook, index: GymHistoryIndex) -> some View {
        Text(copy("weekly.outlook")).font(.subheadline.weight(.semibold)).accessibilityAddTraits(.isHeader)
        switch value {
        case .noRecordedStrength: GymHint(title: copy("weekly.baseline"))
        case .noRecordedWork: GymHint(title: copy("weekly.noWork"))
        case .historicalOnly: GymHint(title: copy("weekly.historical"))
        case .activeWorkout: GymHint(title: copy("weekly.active"))
        case .uncertainHistory: GymHint(title: copy("weekly.uncertain"))
        case .evidence(let evidence):
            GymHint(title: copy("weekly.latest") + " · " + dateLabel(evidence.day))
                .accessibilityIdentifier("weekly.evidence")
            Text(recommendation(evidence.recommendation, index: index)).font(.body)
                .accessibilityIdentifier("weekly.recommendation")
            if let projection = evidence.projection {
                Text(copy("review.forecast") + " · " + name(projection.exerciseID, index: index)).font(.headline)
                Text("\(projection.loadKg.formatted(.number.locale(locale))) kg · \(projection.lowerTotalReps)–\(projection.upperTotalReps) " + copy("workout.reps"))
                    .accessibilityIdentifier("weekly.projection")
                GymHint(title: copy("review.forecastLimit") + " · \(projection.sessionIDs.count) " + copy("review.attempts"))
            } else if evidence.projectionWithheldForRecommendation {
                GymHint(title: copy("weekly.withheld"))
            } else if let reason = evidence.projectionReason {
                GymHint(title: copy("review.noForecastTitle") + ": " + (evidence.projectionReasonExerciseID.map { name($0, index: index) + " · " } ?? "") + projectionReasonText(reason, copy: copy))
            }
        }
    }

    private func recommendation(_ value: SessionReviewRecommendation, index: GymHistoryIndex) -> String {
        switch value {
        case .pauseAndSeekAdviceForSignificantOrPersistentSymptoms: return copy("review.pause")
        case .recoverAndReassess: return copy("review.recover")
        case .checkTechniqueAndHoldOrReduce(let id): return name(id, index: index) + ": " + copy("review.hold")
        case .recordReserveBeforeIncreasingLoad: return copy("review.recordRIR")
        case .repeatComparableEffort(let id): return (id.map { name($0, index: index) + ": " } ?? "") + copy("review.repeat")
        }
    }
    private func name(_ exerciseID: String, index: GymHistoryIndex) -> String { index.exercise(exerciseID)?.name ?? copy("workout.chooseExercise") }
    private func dateLabel(_ day: Int64) -> String {
        // Epoch-day denotes a calendar date, not a local-time instant. Format in UTC to avoid date drift.
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.timeZone = TimeZone(secondsFromGMT: 0)!
        formatter.dateStyle = .medium
        formatter.timeStyle = .none
        return formatter.string(from: Date(timeIntervalSince1970: Double(day) * 86_400))
    }
}
