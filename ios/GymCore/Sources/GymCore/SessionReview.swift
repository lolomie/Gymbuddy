import Foundation

/// Offline evidence only; not a diagnosis, AI output, or automatically applied plan edit.
/// iOS does not yet persist Android-style readiness check-ins; callers may explicitly supply today's answer.
public struct SessionReviewContext: Equatable, Sendable {
    public var lowEnergy: Bool
    public init(lowEnergy: Bool = false) { self.lowEnergy = lowEnergy }
}

public enum SessionReviewPositive: Equatable, Sendable {
    case recordedWork(sets: Int, repetitions: Int)
    case improvedRepetitions(exerciseID: String, delta: Int, priorSessionID: String)
    case baselineRecorded
}

public enum SessionReviewLimitation: Equatable, Sendable {
    case possibleSymptomsInNote
    case lowEnergy
    case skippedExercises(Int)
    case incompleteRegularSets(Int)
    case missingReserve(Int)
    case fewerRepetitions(exerciseID: String, count: Int, priorSessionID: String)
    case noComparablePrior
}

/// These are conservative suggestions for the UI to localize, never mutations or commands.
public enum SessionReviewRecommendation: Equatable, Sendable {
    case pauseAndSeekAdviceForSignificantOrPersistentSymptoms
    case recoverAndReassess
    case checkTechniqueAndHoldOrReduce(exerciseID: String)
    case recordReserveBeforeIncreasingLoad
    case repeatComparableEffort(exerciseID: String?)
}

public struct SessionProjection: Equatable, Sendable {
    public let exerciseID: String
    public let sessionIDs: [String]
    public let loadKg: Double
    public let lastTotalReps: Int
    /// Observed one-step envelope, not confidence interval or guaranteed future performance.
    public let lowerTotalReps: Int
    public let upperTotalReps: Int
}

/// A structured, localizable explanation; never a fake forecast or an instruction to increase load.
public enum ProjectionUnavailableReason: Equatable, Sendable {
    case noRegularSets
    case incompleteUniformRegularSets
    case positiveReserveRequired
    case latestOutsideTarget
    case targetAlreadyReached
    case consecutiveComparableAttempts(count: Int, required: Int)
    case unstableRepetitionTrend
    case possibleSymptoms
    case lowEnergy
    case unsupportedExercise
}

private enum ProjectionAssessment {
    case available(SessionProjection)
    case unavailable(ProjectionUnavailableReason)
    var projection: SessionProjection? { if case .available(let value) = self { return value }; return nil }
    var reason: ProjectionUnavailableReason? { if case .unavailable(let value) = self { return value }; return nil }
}

public struct SessionExerciseReview: Equatable, Sendable {
    public let exerciseID: String
    public let moveIDs: [String]
    /// Valid confirmed logged sets, including warm-up; calculations below exclude warm-up.
    public let confirmedSets: [WorkoutSet]
    public let workingVolumeKg: Double
    public let priorSessionID: String?
    public let comparableRepetitionDelta: Int?
    public let projection: SessionProjection?
    public let projectionReason: ProjectionUnavailableReason?
}

public struct CompletedSessionReview: Equatable, Sendable {
    public let sessionID: String
    public let confirmedWorkingSets: Int
    public let workingRepetitions: Int
    public let workingVolumeKg: Double
    /// Separate total of all completed sessions on the selected session's local day, not comparative evidence.
    public let completedDaySessionIDs: [String]
    public let completedDayVolumeKg: Double
    public let projectionReason: ProjectionUnavailableReason?
    public let projectionReasonExerciseID: String?
    public let positives: [SessionReviewPositive]
    public let limitations: [SessionReviewLimitation]
    public let recommendation: SessionReviewRecommendation
    public let exercises: [SessionExerciseReview]
    public var projection: SessionProjection? { exercises.compactMap(\.projection).first }
}

private struct ReviewAttempt {
    let session: WorkoutSession
    let target: Target
    let sets: [WorkoutSet]
    var load: Double? { sets.first?.kg }
    var repetitions: [Int] { sets.map(\.reps) }
    var reserve: [Int?] { sets.map(\.rir) }
    var complete: Bool {
        target.isValid && sets.count == target.count && load != nil &&
        sets.allSatisfy { $0.isValid && $0.isWorking && $0.kind == .work && $0.kg == load }
    }
}

private func localCalendar(_ timeZone: TimeZone) -> Calendar {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = timeZone
    return calendar
}

private func sessionDate(_ session: WorkoutSession, _ calendar: Calendar) -> Date {
    calendar.startOfDay(for: Date(timeIntervalSince1970: Double(session.start) / 1000))
}

private func gapDays(_ previous: WorkoutSession, _ current: WorkoutSession, _ calendar: Calendar) -> Int? {
    calendar.dateComponents([.day], from: sessionDate(previous, calendar), to: sessionDate(current, calendar)).day
}

private func comparable(_ prior: ReviewAttempt, _ current: ReviewAttempt, _ calendar: Calendar) -> Bool {
    guard prior.complete, current.complete, prior.target == current.target, prior.load == current.load,
          prior.reserve.allSatisfy({ $0 != nil }), prior.reserve == current.reserve,
          let gap = gapDays(prior.session, current.session, calendar), (1...21).contains(gap) else { return false }
    return true
}

private func assessProjection(_ attempts: [ReviewAttempt], exerciseID: String, calendar: Calendar) -> ProjectionAssessment {
    let rows = Array(attempts.suffix(4))
    guard let last = rows.last, let load = last.load else { return .unavailable(.noRegularSets) }
    guard load.isFinite, load > 0, last.complete else { return .unavailable(.incompleteUniformRegularSets) }
    guard last.reserve.allSatisfy({ ($0 ?? 0) > 0 }) else { return .unavailable(.positiveReserveRequired) }
    guard last.repetitions.allSatisfy({ (last.target.low...last.target.high).contains($0) }) else { return .unavailable(.latestOutsideTarget) }
    guard !last.repetitions.allSatisfy({ $0 >= last.target.high }) else { return .unavailable(.targetAlreadyReached) }
    func matches(_ row: ReviewAttempt) -> Bool {
        row.complete && row.load == load && row.target == last.target && row.reserve == last.reserve &&
            row.reserve.allSatisfy { ($0 ?? 0) > 0 } && row.repetitions.allSatisfy { (row.target.low...row.target.high).contains($0) }
    }
    var count = 1
    var newer = last
    for older in rows.dropLast().reversed() {
        guard matches(older), let gap = gapDays(older.session, newer.session, calendar), (1...21).contains(gap) else { break }
        count += 1
        newer = older
    }
    guard count == 4 else { return .unavailable(.consecutiveComparableAttempts(count: count, required: 4)) }
    let totals = rows.map { $0.repetitions.reduce(0, +) }
    let changes = zip(totals, totals.dropFirst()).map { $0.1 - $0.0 }
    guard !changes.contains(where: { abs($0) > 2 }),
          !(changes.contains(where: { $0 < 0 }) && changes.contains(where: { $0 > 0 })) else { return .unavailable(.unstableRepetitionTrend) }
    let baseline = last.repetitions.reduce(0, +)
    let lower = max(last.target.count * last.target.low, baseline + min(0, changes.min() ?? 0))
    let upper = min(last.target.count * last.target.high, baseline + max(0, changes.max() ?? 0))
    return .available(SessionProjection(exerciseID: exerciseID, sessionIDs: rows.map { $0.session.id }, loadKg: load,
                                         lastTotalReps: baseline, lowerTotalReps: lower, upperTotalReps: upper))
}

public extension GymSnapshot {
    /// Read-only report over the selected completed session plus strictly earlier matching evidence.
    /// Android v13 SessionReview.kt rule alignment: exact same plan day and exercise, regular confirmed work at
    /// same uniform load/target/reserve, >=4 distinct local dates with 1...21 day gaps and bounded same-sign trend.
    func reviewCompletedSession(_ sessionID: String, context: SessionReviewContext = SessionReviewContext(),
                                timeZone: TimeZone = .current) -> CompletedSessionReview? {
        GymHistoryIndex(self).reviewCompletedSession(sessionID, context: context, timeZone: timeZone)
    }
}

public extension GymHistoryIndex {
    func reviewCompletedSession(_ sessionID: String, context: SessionReviewContext = SessionReviewContext(),
                                timeZone: TimeZone = .current) -> CompletedSessionReview? {
        guard let session = completedSession(sessionID) else { return nil }
        let calendar = localCalendar(timeZone)
        let moves = movesOf(sessionID)
        let activeMoves = moves.filter { !$0.skipped }
        let working = activeMoves.flatMap { setsOf($0.id).filter(\.isWorking) }
        // Local conservative text gate only. Never return the note or infer a diagnosis.
        let concerns = ["schmerz", "verletz", "schwind", "atemnot", "brustdruck", "übelkeit", "fieber", "krank", "tut weh", "pain"]
        let note = session.note.lowercased()
        let concern = concerns.contains { note.contains($0) }
        func attempt(_ logged: WorkoutSession, _ exerciseID: String) -> ReviewAttempt? {
            let matching = movesOf(logged.id).filter { $0.exercise == exerciseID && !$0.skipped }
            guard matching.count == 1, let move = matching.first else { return nil }
            return ReviewAttempt(session: logged, target: move.goal,
                                 sets: setsOf(move.id).filter { $0.isWorking && $0.kind == .work })
        }
        let earlier = history.filter { previous in
            previous.start < session.start && previous.day == session.day &&
            sessionDate(previous, calendar) < sessionDate(session, calendar)
        }
        var orderedIDs: [String] = []
        for move in activeMoves where !orderedIDs.contains(move.exercise) { orderedIDs.append(move.exercise) }
        var details: [SessionExerciseReview] = []
        var currentAttempts: [String: ReviewAttempt] = [:]
        for id in orderedIDs {
            let matching = activeMoves.filter { $0.exercise == id }
            let rows = matching.flatMap { setsOf($0.id).filter { $0.confirmed && $0.isValid } }
            let current = attempt(session, id)
            if let current { currentAttempts[id] = current }
            if Task.isCancelled { return nil }
            // Only the most recent three eligible attempts can affect the prior comparison
            // and four-attempt forecast. Preserve chronological order and all existing rules.
            let priorAttempts = Array(earlier.lazy.compactMap { attempt($0, id) }.prefix(3).reversed())
            let prior = priorAttempts.last.flatMap { p in current.flatMap { c in comparable(p, c, calendar) ? p : nil } }
            let delta = prior.flatMap { p in current.map { $0.repetitions.reduce(0, +) - p.repetitions.reduce(0, +) } }
            let gear = exercise(id)?.gear
            let assessment: ProjectionAssessment
            if concern { assessment = .unavailable(.possibleSymptoms) }
            else if context.lowEnergy { assessment = .unavailable(.lowEnergy) }
            else if gear == nil || ["Körpergewicht", "Unterstützt"].contains(gear ?? "") { assessment = .unavailable(.unsupportedExercise) }
            else if let current { assessment = assessProjection(priorAttempts + [current], exerciseID: id, calendar: calendar) }
            else { assessment = .unavailable(.noRegularSets) }
            details.append(SessionExerciseReview(exerciseID: id, moveIDs: matching.map(\.id), confirmedSets: rows,
                                                 workingVolumeKg: GymMetrics.volume(rows), priorSessionID: prior?.session.id,
                                                 comparableRepetitionDelta: delta, projection: assessment.projection, projectionReason: assessment.reason))
        }
        let repetitions = working.reduce(0) { $0 + $1.reps }
        var positives: [SessionReviewPositive] = []
        if !working.isEmpty { positives.append(.recordedWork(sets: working.count, repetitions: repetitions)) }
        if let best = details.filter({ ($0.comparableRepetitionDelta ?? 0) > 0 }).max(by: { ($0.comparableRepetitionDelta ?? 0) < ($1.comparableRepetitionDelta ?? 0) }),
           let change = best.comparableRepetitionDelta, let prior = best.priorSessionID {
            positives.append(.improvedRepetitions(exerciseID: best.exerciseID, delta: change, priorSessionID: prior))
        }
        if working.isEmpty || details.allSatisfy({ $0.priorSessionID == nil }) { positives.append(.baselineRecorded) }
        var limits: [SessionReviewLimitation] = []
        if concern { limits.append(.possibleSymptomsInNote) }
        if context.lowEnergy { limits.append(.lowEnergy) }
        let skipped = moves.filter(\.skipped).count
        if skipped > 0 { limits.append(.skippedExercises(skipped)) }
        let incomplete = activeMoves.filter { move in setsOf(move.id).filter { $0.isWorking && $0.kind == .work }.count < move.goal.count }.count
        if incomplete > 0 { limits.append(.incompleteRegularSets(incomplete)) }
        let unknownReserve = working.filter { $0.rir == nil }.count
        if unknownReserve > 0 { limits.append(.missingReserve(unknownReserve)) }
        if let decline = details.filter({ ($0.comparableRepetitionDelta ?? 0) < 0 }).min(by: { ($0.comparableRepetitionDelta ?? 0) < ($1.comparableRepetitionDelta ?? 0) }),
           let delta = decline.comparableRepetitionDelta, let prior = decline.priorSessionID {
            limits.append(.fewerRepetitions(exerciseID: decline.exerciseID, count: -delta, priorSessionID: prior))
        }
        if details.allSatisfy({ $0.priorSessionID == nil }) { limits.append(.noComparablePrior) }
        let safer = details.first { row in currentAttempts[row.exerciseID]?.sets.contains(where: { $0.rir == 0 }) == true || (row.comparableRepetitionDelta ?? 0) < 0 }
        let recommendation: SessionReviewRecommendation
        if concern { recommendation = .pauseAndSeekAdviceForSignificantOrPersistentSymptoms }
        else if context.lowEnergy { recommendation = .recoverAndReassess }
        else if let safer { recommendation = .checkTechniqueAndHoldOrReduce(exerciseID: safer.exerciseID) }
        else if unknownReserve > 0 { recommendation = .recordReserveBeforeIncreasingLoad }
        else { recommendation = .repeatComparableEffort(exerciseID: details.first(where: { $0.projection != nil })?.exerciseID ?? details.first?.exerciseID) }
        let daySessions = history.filter { calendar.isDate(sessionDate($0, calendar), inSameDayAs: sessionDate(session, calendar)) }
        let dayVolume = daySessions.reduce(0.0) { $0 + completedVolume($1.id) }
        let hasProjection = details.contains { $0.projection != nil }
        let reasonRow = details.first { row in
            guard let gear = exercise(row.exerciseID)?.gear else { return false }
            return !["Körpergewicht", "Unterstützt"].contains(gear)
        } ?? details.first
        let reason: ProjectionUnavailableReason? = hasProjection ? nil : (concern ? .possibleSymptoms : (context.lowEnergy ? .lowEnergy : (reasonRow?.projectionReason ?? .noRegularSets)))
        let reasonExercise = hasProjection || concern || context.lowEnergy ? nil : reasonRow?.exerciseID
        return CompletedSessionReview(sessionID: sessionID, confirmedWorkingSets: working.count, workingRepetitions: repetitions,
                                      workingVolumeKg: GymMetrics.volume(working), completedDaySessionIDs: daySessions.map(\.id),
                                      completedDayVolumeKg: dayVolume, projectionReason: reason, projectionReasonExerciseID: reasonExercise,
                                      positives: positives, limitations: limits, recommendation: recommendation, exercises: details)
    }
}
