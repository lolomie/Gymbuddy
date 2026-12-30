import Foundation

/// Monday-based local calendar windows; only the current and previous weeks are exposed.
public enum WeeklyReportPeriod: String, CaseIterable, Hashable, Sendable {
    case current, previous
}

public struct WeeklyStrengthFacts: Equatable, Sendable {
    public let completedSessions: Int
    public let recordedTrainingDays: Int
    public let confirmedWorkingSets: Int
    public let workingVolumeKg: Double
    public let recordedMinutes: Int64
}

public struct WeeklyCoachEvidence: Equatable, Sendable {
    public let sessionID: String
    public let day: Int64
    public let recommendation: SessionReviewRecommendation
    public let projection: SessionProjection?
    public let projectionReason: ProjectionUnavailableReason?
    public let projectionReasonExerciseID: String?
    /// A safer recommendation takes priority over an otherwise available projection.
    public let projectionWithheldForRecommendation: Bool
}

public enum WeeklyCoachOutlook: Equatable, Sendable {
    case noRecordedStrength
    case noRecordedWork
    case historicalOnly
    case activeWorkout
    case uncertainHistory
    case evidence(WeeklyCoachEvidence)
}

/// Ephemeral report, never a plan mutation, account, model request or stored coach transcript.
public struct WeeklyCoachReport: Equatable, Sendable {
    public let period: WeeklyReportPeriod
    public let firstDay: Int64
    public let throughDay: Int64
    public let strength: WeeklyStrengthFacts
    public let cardio: CardioSummary
    /// Previous full week relative to the selected full week, only with recorded strength work
    /// in both. This is a count of logs, never a performance change or adherence assessment.
    public let comparisonStrengthSessions: Int?
    public let outlook: WeeklyCoachOutlook
}

public enum WeeklyCoachReview {
    /// Reuse committed read indexes rather than rebuilding the store on the UI actor.
    /// Strength sessions are attributed by their local start date, when completed as of now.
    /// Cardio's stored day is already a local epoch-day; it is never converted as a UTC timestamp.
    /// No historical training goal, scheduled-plan adherence, body-weight trend or medical state is inferred.
    public static func report(snapshot: GymSnapshot, index: GymHistoryIndex, cardioIndex: CardioHistoryIndex,
                              period: WeeklyReportPeriod, asOf: Date = Date(), timeZone: TimeZone = .current) -> WeeklyCoachReport? {
        guard !Task.isCancelled, let today = CardioCalendar.epochDay(on: asOf, timeZone: timeZone) else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone; calendar.firstWeekday = 2; calendar.minimumDaysInFirstWeek = 4
        guard let current = calendar.dateInterval(of: .weekOfYear, for: asOf),
              let monday = CardioCalendar.epochDay(on: current.start, timeZone: timeZone) else { return nil }
        let first = period == .current ? monday : monday - 7
        let last = period == .current ? today : monday - 1
        guard first >= 0, last >= first else { return nil }
        let cutoff = epochMilliseconds(asOf)

        var rows: [(session: WorkoutSession, day: Int64)] = []
        var latest: WorkoutSession?
        var olderWeek: [(session: WorkoutSession, day: Int64)] = []
        for (i, session) in index.history.enumerated() {
            if i % 128 == 0 && Task.isCancelled { return nil }
            guard session.start > 0, let end = session.end, end >= session.start, end <= cutoff else { continue }
            if latest == nil { latest = session } // index is ordered newest start first
            let date = Date(timeIntervalSince1970: Double(session.start) / 1000)
            guard let day = CardioCalendar.epochDay(on: date, timeZone: timeZone) else { continue }
            if (first...last).contains(day) { rows.append((session, day)) }
            else if period == .previous, day >= first - 7, day < first { olderWeek.append((session, day)) }
            // No rows before the older comparison week can affect current aggregates.
            if day < (period == .previous ? first - 7 : first) { break }
        }
        func summarize(_ sessions: [(session: WorkoutSession, day: Int64)]) -> WeeklyStrengthFacts? {
            var sets = 0, volume = 0.0, duration: Int64 = 0
            for row in sessions {
                if Task.isCancelled { return nil }
                let session = row.session
                for move in index.movesOf(session.id) where !move.skipped {
                    if Task.isCancelled { return nil }
                    sets += index.setsOf(move.id).filter(\.isWorking).count
                }
                volume += index.completedVolume(session.id)
                if let end = session.end { duration += end - session.start }
            }
            return WeeklyStrengthFacts(completedSessions: sessions.count, recordedTrainingDays: Set(sessions.map(\.day)).count,
                                       confirmedWorkingSets: sets, workingVolumeKg: volume, recordedMinutes: duration / 60_000)
        }
        guard let facts = summarize(rows), let cardio = cardioIndex.query(from: first, through: last, pageSize: 1)?.summary else { return nil }
        var comparison: Int?
        if period == .previous, facts.confirmedWorkingSets > 0, let older = summarize(olderWeek), older.confirmedWorkingSets > 0 {
            comparison = older.completedSessions
        }

        let outlook: WeeklyCoachOutlook
        if rows.isEmpty { outlook = .noRecordedStrength }
        else if facts.confirmedWorkingSets == 0 { outlook = .noRecordedWork }
        else if snapshot.live != nil { outlook = .activeWorkout }
        else if let recent = rows.first, recent.session.id != latest?.id { outlook = .historicalOnly }
        else if let recent = rows.first {
            // Existing per-session comparison uses strictly earlier starts/days. On an imported
            // overlapping or future-ended log, earlier starts would not prove prior completed effort.
            let overlap = index.history.contains { previous in
                previous.id != recent.session.id && previous.start <= recent.session.start &&
                    (previous.end.map { $0 > recent.session.start } ?? true)
            }
            if overlap { outlook = .uncertainHistory }
            else if let detail = index.reviewCompletedSession(recent.session.id, timeZone: timeZone), detail.confirmedWorkingSets > 0 {
                // Keep the existing safety/hold/recovery recommendation in front of a projection.
                let forecast = detail.projection
                let permitted: Bool
                if case .repeatComparableEffort(let exerciseID) = detail.recommendation {
                    permitted = forecast.map { $0.exerciseID == exerciseID } ?? false
                } else { permitted = false }
                outlook = .evidence(WeeklyCoachEvidence(sessionID: recent.session.id, day: recent.day, recommendation: detail.recommendation,
                                                         projection: permitted ? forecast : nil, projectionReason: detail.projectionReason,
                                                         projectionReasonExerciseID: detail.projectionReasonExerciseID,
                                                         projectionWithheldForRecommendation: forecast != nil && !permitted))
            } else { outlook = .noRecordedWork }
        } else { outlook = .noRecordedStrength }
        guard !Task.isCancelled else { return nil }
        return WeeklyCoachReport(period: period, firstDay: first, throughDay: last, strength: facts,
                                 cardio: cardio, comparisonStrengthSessions: comparison, outlook: outlook)
    }
}
