import Foundation
import XCTest
@testable import GymCore

final class WeeklyCoachReviewTests: XCTestCase {
    private let utc = TimeZone(secondsFromGMT: 0)!
    private let target = Target()
    private let exercise = Exercise(name: "Bench", muscle: "Chest", gear: "Langhantel", id: "bench")
    private func date(_ iso: String) -> Date { ISO8601DateFormatter().date(from: iso)! }
    private func day(_ iso: String, zone: TimeZone) -> Int64 { CardioCalendar.epochDay(on: date(iso), timeZone: zone)! }
    private func add(_ id: String, to snapshot: inout GymSnapshot, start: String, minutes: Int = 20,
                     reps: Int = 8, rir: Int? = 2, active: Bool = false, note: String = "") {
        let start = epochMilliseconds(date(start))
        let session = WorkoutSession(name: "Synthetic", start: start,
                                     end: active ? nil : start + Int64(minutes) * 60_000,
                                     note: note, day: "plan-day", id: id)
        let move = WorkoutSessionExercise(session: id, exercise: exercise.id, pos: 0, goal: target, id: "move-\(id)")
        snapshot.sessions.append(session); snapshot.moves.append(move)
        snapshot.sets += (0..<3).map { j in
            WorkoutSet(move: move.id, pos: j, kg: 50, reps: j == 0 ? reps : 8, rir: rir, kind: .work, confirmed: true, id: "set-\(id)-\(j)")
        }
    }
    private func report(_ s: GymSnapshot, now: String, zone: TimeZone? = nil, period: WeeklyReportPeriod = .current) throws -> WeeklyCoachReport {
        try XCTUnwrap(WeeklyCoachReview.report(snapshot: s, index: GymHistoryIndex(s), cardioIndex: CardioHistoryIndex(s.cardio),
                                                period: period, asOf: date(now), timeZone: zone ?? utc))
    }
    func testMondayDSTCurrentWeekAndSeparateRecordedMetrics() throws {
        let zone = try XCTUnwrap(TimeZone(identifier: "America/New_York"))
        var snapshot = GymSnapshot(exercises: [exercise])
        // DST starts Sunday, March 8. Local Monday begins at 04:00 UTC, not 05:00.
        add("previous", to: &snapshot, start: "2026-03-09T03:30:00Z")
        add("first", to: &snapshot, start: "2026-03-09T04:30:00Z", minutes: 25)
        add("second", to: &snapshot, start: "2026-03-09T13:00:00Z", minutes: 15)
        add("futureEnd", to: &snapshot, start: "2026-03-09T17:59:00Z", minutes: 20)
        add("active", to: &snapshot, start: "2026-03-09T14:00:00Z", active: true)
        snapshot.sets += [
            WorkoutSet(move: "move-first", pos: 3, kg: 500, reps: 10, rir: 2, kind: .warmup, confirmed: true),
            WorkoutSet(move: "move-first", pos: 4, kg: 100, reps: 10, rir: 2, kind: .work, confirmed: false)
        ]
        let skipped = WorkoutSessionExercise(session: "second", exercise: exercise.id, pos: 1, goal: target, skipped: true, id: "skipped")
        snapshot.moves.append(skipped)
        // Imported/malformed fixture: a skipped row must not enter weekly metrics even if confirmed.
        snapshot.sets.append(WorkoutSet(move: skipped.id, pos: 0, kg: 300, reps: 20, confirmed: true))
        snapshot.cardio = [
            CardioSession(day: day("2026-03-09T03:30:00Z", zone: zone), modality: .walk, minutes: 99),
            CardioSession(day: day("2026-03-09T04:30:00Z", zone: zone), modality: .cycle, minutes: 20, distanceMeters: 1000),
            CardioSession(day: day("2026-03-09T04:30:00Z", zone: zone), modality: .row, minutes: 5),
            CardioSession(day: day("2026-03-10T12:00:00Z", zone: zone), modality: .walk, minutes: 60)
        ]
        let original = snapshot
        let result = try report(snapshot, now: "2026-03-09T18:00:00Z", zone: zone)
        XCTAssertEqual(result.firstDay, day("2026-03-09T04:00:00Z", zone: zone))
        XCTAssertEqual(result.throughDay, result.firstDay)
        XCTAssertEqual(result.strength.completedSessions, 2)
        XCTAssertEqual(result.strength.recordedTrainingDays, 1)
        XCTAssertEqual(result.strength.confirmedWorkingSets, 6)
        XCTAssertEqual(result.strength.workingVolumeKg, 2400)
        XCTAssertEqual(result.strength.recordedMinutes, 40)
        XCTAssertEqual(result.cardio.sessionCount, 2); XCTAssertEqual(result.cardio.minutes, 25)
        XCTAssertEqual(result.cardio.recordedDistanceMeters, 1000); XCTAssertEqual(result.cardio.distanceRecordedSessionCount, 1)
        XCTAssertNil(result.comparisonStrengthSessions); XCTAssertEqual(result.outlook, .activeWorkout)
        XCTAssertEqual(snapshot, original)
    }
    func testFullWeekComparisonRequiresRecordedWorkAndNoHistoricalForecast() throws {
        var snapshot = GymSnapshot(exercises: [exercise])
        add("older", to: &snapshot, start: "2026-03-03T08:00:00Z")
        add("previous", to: &snapshot, start: "2026-03-10T08:00:00Z")
        add("current", to: &snapshot, start: "2026-03-17T08:00:00Z")
        let past = try report(snapshot, now: "2026-03-18T12:00:00Z", period: .previous)
        XCTAssertEqual(past.throughDay - past.firstDay, 6)
        XCTAssertEqual(past.strength.completedSessions, 1); XCTAssertEqual(past.comparisonStrengthSessions, 1)
        XCTAssertEqual(past.outlook, .historicalOnly)
        snapshot.sets.removeAll { $0.move == "move-older" }
        XCTAssertNil(try report(snapshot, now: "2026-03-18T12:00:00Z", period: .previous).comparisonStrengthSessions)
        let current = try report(snapshot, now: "2026-03-18T12:00:00Z")
        XCTAssertNil(current.comparisonStrengthSessions)
    }
    func testSparseCardioOnlyAndNoWorkingSetsNeverInventForecast() throws {
        var snapshot = GymSnapshot(exercises: [exercise])
        snapshot.cardio.append(CardioSession(day: day("2026-03-17T12:00:00Z", zone: utc), modality: .row, minutes: 7))
        let empty = try report(snapshot, now: "2026-03-18T12:00:00Z")
        XCTAssertEqual(empty.outlook, .noRecordedStrength); XCTAssertEqual(empty.strength.completedSessions, 0)
        XCTAssertEqual(empty.cardio.minutes, 7); XCTAssertNil(empty.cardio.recordedDistanceMeters)
        add("warmup", to: &snapshot, start: "2026-03-17T08:00:00Z")
        for i in snapshot.sets.indices { snapshot.sets[i].kind = .warmup }
        let noWork = try report(snapshot, now: "2026-03-18T12:00:00Z")
        XCTAssertEqual(noWork.strength.completedSessions, 1); XCTAssertEqual(noWork.strength.confirmedWorkingSets, 0)
        XCTAssertEqual(noWork.outlook, .noRecordedWork)
    }
    func testExistingFourAttemptProjectionOnlyWhenLatestAndSafe() throws {
        var snapshot = GymSnapshot(exercises: [exercise])
        add("a", to: &snapshot, start: "2026-03-10T08:00:00Z", reps: 8)
        add("b", to: &snapshot, start: "2026-03-12T08:00:00Z", reps: 9)
        add("c", to: &snapshot, start: "2026-03-14T08:00:00Z", reps: 10)
        add("d", to: &snapshot, start: "2026-03-17T08:00:00Z", reps: 11)
        let now = "2026-03-18T12:00:00Z"
        guard case .evidence(let result) = try report(snapshot, now: now).outlook else { return XCTFail("Expected actual latest evidence") }
        XCTAssertEqual(result.sessionID, "d")
        XCTAssertEqual(result.recommendation, .repeatComparableEffort(exerciseID: exercise.id))
        XCTAssertEqual(result.projection?.sessionIDs, ["a", "b", "c", "d"])
        XCTAssertEqual(result.projection?.lowerTotalReps, 27); XCTAssertEqual(result.projection?.upperTotalReps, 28)
        XCTAssertEqual(result.projection?.loadKg, 50)
        snapshot.sessions[3].note = "Knie schmerzt"
        guard case .evidence(let concern) = try report(snapshot, now: now).outlook else { return XCTFail("Expected conservative current recommendation") }
        XCTAssertNil(concern.projection); XCTAssertEqual(concern.recommendation, .pauseAndSeekAdviceForSignificantOrPersistentSymptoms)
        snapshot.sessions[3].note = ""
        snapshot.sets[9].rir = nil
        guard case .evidence(let sparse) = try report(snapshot, now: now).outlook else { return XCTFail("Expected no forecast without reserve") }
        XCTAssertNil(sparse.projection); XCTAssertEqual(sparse.recommendation, .recordReserveBeforeIncreasingLoad)
    }
    func testOverlapAndFutureEndedPriorDoNotBecomeCompletedEvidence() throws {
        var snapshot = GymSnapshot(exercises: [exercise])
        add("overlap", to: &snapshot, start: "2026-03-17T07:00:00Z", minutes: 600)
        add("latest", to: &snapshot, start: "2026-03-17T08:00:00Z")
        let now = "2026-03-17T12:00:00Z"
        let result = try report(snapshot, now: now)
        XCTAssertEqual(result.strength.completedSessions, 1)
        XCTAssertEqual(result.outlook, .uncertainHistory)
    }

    func testSaferRecommendationWithholdsOtherwiseAvailableForecast() throws {
        var snapshot = GymSnapshot(exercises: [exercise, Exercise(name: "Other", muscle: "Back", gear: "Langhantel", id: "other")])
        add("a", to: &snapshot, start: "2026-03-10T08:00:00Z", reps: 8)
        add("b", to: &snapshot, start: "2026-03-12T08:00:00Z", reps: 9)
        add("c", to: &snapshot, start: "2026-03-14T08:00:00Z", reps: 10)
        add("d", to: &snapshot, start: "2026-03-17T08:00:00Z", reps: 11)
        let other = WorkoutSessionExercise(session: "d", exercise: "other", pos: 1, goal: target, id: "other-move")
        snapshot.moves.append(other)
        snapshot.sets.append(WorkoutSet(move: other.id, pos: 0, kg: 20, reps: 8, rir: nil, confirmed: true))
        XCTAssertNotNil(snapshot.reviewCompletedSession("d", timeZone: utc)?.projection)
        guard case .evidence(let output) = try report(snapshot, now: "2026-03-18T12:00:00Z").outlook else { return XCTFail("Expected safer advice") }
        XCTAssertEqual(output.recommendation, .recordReserveBeforeIncreasingLoad)
        XCTAssertNil(output.projection)
        XCTAssertTrue(output.projectionWithheldForRecommendation)
    }

}
