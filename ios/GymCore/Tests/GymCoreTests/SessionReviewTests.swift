import Foundation
import XCTest
@testable import GymCore

final class SessionReviewTests: XCTestCase {
    private let time: Int64 = 1_767_225_600_000
    private let zone = TimeZone(secondsFromGMT: 0)!
    private let exerciseID = "base-0-0"
    private let target = Target()
    private func state(gear: String = "Langhantel") -> GymSnapshot {
        let exercise = Exercise(name: "Bankdrücken", muscle: "Brust", gear: gear, id: exerciseID)
        var result = GymSnapshot(exercises: [exercise])
        for i in 0..<4 {
            let start = time + Int64(i) * 2 * 86_400_000
            let session = WorkoutSession(name: "Synthetic", start: start, end: start + 60_000, day: "day-a", id: "session-\(i)")
            let move = WorkoutSessionExercise(session: session.id, exercise: exerciseID, pos: 0, goal: target, id: "move-\(i)")
            result.sessions.append(session); result.moves.append(move)
            result.sets += (0..<3).map { j in
                WorkoutSet(move: move.id, pos: j, kg: 50, reps: j == 0 ? 8+i : 8, rir: 2, confirmed: true, id: "set-\(i)-\(j)")
            }
        }
        return result
    }
    private func review(_ snapshot: GymSnapshot, context: SessionReviewContext = SessionReviewContext()) throws -> CompletedSessionReview {
        try XCTUnwrap(snapshot.reviewCompletedSession("session-3", context: context, timeZone: zone))
    }
    func testFourMatchedAttemptsBoundedForecastAndExactPositive() throws {
        let snapshot = try state().validated()
        let before = snapshot
        let result = try review(snapshot)
        XCTAssertEqual(result.confirmedWorkingSets, 3)
        XCTAssertEqual(result.workingRepetitions, 27)
        XCTAssertEqual(result.workingVolumeKg, 1350)
        XCTAssertTrue(result.positives.contains(.improvedRepetitions(exerciseID: exerciseID, delta: 1, priorSessionID: "session-2")))
        XCTAssertEqual(result.exercises.first?.priorSessionID, "session-2")
        let p = try XCTUnwrap(result.projection)
        XCTAssertEqual(p.sessionIDs, ["session-0","session-1","session-2","session-3"])
        XCTAssertEqual(p.lastTotalReps, 27); XCTAssertEqual(p.lowerTotalReps, 27); XCTAssertEqual(p.upperTotalReps, 28)
        XCTAssertEqual(p.loadKg, 50)
        XCTAssertEqual(result.recommendation, .repeatComparableEffort(exerciseID: exerciseID))
        XCTAssertEqual(snapshot, before)
    }
    func testBaselineAndNoFutureOrSameDayEvidence() throws {
        let snapshot = state()
        let first = try XCTUnwrap(snapshot.reviewCompletedSession("session-0", timeZone: zone))
        XCTAssertEqual(first.positives, [.recordedWork(sets: 3, repetitions: 24), .baselineRecorded])
        XCTAssertTrue(first.limitations.contains(.noComparablePrior)); XCTAssertNil(first.projection)
        let third = try XCTUnwrap(snapshot.reviewCompletedSession("session-2", timeZone: zone))
        XCTAssertNil(third.projection)
        var sameDay = snapshot
        sameDay.sessions[3].start = sameDay.sessions[2].start + 3_600_000
        sameDay.sessions[3].end = sameDay.sessions[3].start + 60_000
        XCTAssertNil(try review(sameDay).projection)
        let laterDifferentDay = try review(sameDay)
        XCTAssertEqual(laterDifferentDay.exercises.first?.priorSessionID, "session-1")
        XCTAssertNil(snapshot.reviewCompletedSession("absent", timeZone: zone))
        var active = snapshot; active.sessions[3].end = nil; active.sessions[3].active = 1
        XCTAssertNil(active.reviewCompletedSession("session-3", timeZone: zone))
    }
    func testForecastFailsClosedForChangedTargetLoadReserveIncompleteAndMixedTrend() throws {
        for change in 0..<9 {
            var sample = state()
            switch change {
            case 0: sample.sets[9].kg = 51
            case 1: sample.sets[9].rir = nil
            case 2: sample.sets[9].rir = 1
            case 3: sample.sets[9].rir = 0
            case 4: sample.sets.removeLast()
            case 5: sample.sets[9].reps = 7
            case 6: sample.sets[9].reps = 9 // mixed trend
            case 7: sample.moves[3].goal.seconds = 60
            default: sample.sessions[3].start += 30 * 86_400_000; sample.sessions[3].end = sample.sessions[3].start + 60_000
            }
            XCTAssertNil(try review(sample).projection, "change \(change)")
        }
        XCTAssertNil(try review(state(gear: "Körpergewicht")).projection)
        XCTAssertNil(try review(state(gear: "Unterstützt")).projection)
    }
    func testSafetyGatesAndSpecificRecommendation() throws {
        var pain = state(); pain.sessions[3].note = "Knie schmerzt"
        let painResult = try review(pain)
        XCTAssertNil(painResult.projection); XCTAssertTrue(painResult.limitations.contains(.possibleSymptomsInNote))
        XCTAssertEqual(painResult.recommendation, .pauseAndSeekAdviceForSignificantOrPersistentSymptoms)
        let lowEnergy = try review(state(), context: SessionReviewContext(lowEnergy: true))
        XCTAssertNil(lowEnergy.projection); XCTAssertTrue(lowEnergy.limitations.contains(.lowEnergy))
        XCTAssertEqual(lowEnergy.recommendation, .recoverAndReassess)
        var unknown = state(); unknown.sets[9].rir = nil
        XCTAssertEqual(try review(unknown).recommendation, .recordReserveBeforeIncreasingLoad)
        var zero = state(); zero.sets[9].rir = 0
        XCTAssertEqual(try review(zero).recommendation, .checkTechniqueAndHoldOrReduce(exerciseID: exerciseID))
        var lower = state(); lower.sets[9].reps = 9
        let declined = try review(lower)
        XCTAssertTrue(declined.limitations.contains(.fewerRepetitions(exerciseID: exerciseID, count: 1, priorSessionID: "session-2")))
        XCTAssertEqual(declined.recommendation, .checkTechniqueAndHoldOrReduce(exerciseID: exerciseID))
    }
    func testWorkingMetricsConfirmedOnlyAndExactPlanDayAndVariant() throws {
        var sample = state()
        sample.sets += [WorkoutSet(move: "move-3", pos: 3, kg: 500, reps: 10, rir: 2, kind: .warmup, confirmed: true),
                        WorkoutSet(move: "move-3", pos: 4, kg: 20, reps: 5, rir: 2, kind: .drop, confirmed: true),
                        WorkoutSet(move: "move-3", pos: 5, kg: 100, reps: 20, kind: .work, confirmed: false)]
        // Defensive review of an in-memory invalid completed snapshot: never count unchecked rows.
        let result = try review(sample)
        XCTAssertEqual(result.confirmedWorkingSets, 4); XCTAssertEqual(result.workingRepetitions, 32)
        XCTAssertEqual(result.workingVolumeKg, 1450); XCTAssertEqual(result.exercises.first?.confirmedSets.count, 5)
        sample.sessions[3].day = "different-plan-day"
        XCTAssertNil(try review(sample).exercises.first?.priorSessionID)
        XCTAssertNil(try review(sample).projection)
        sample.sessions[3].day = "day-a"; sample.moves[3].exercise = "other-variant"
        sample.exercises.append(Exercise(name: "Bankdrücken", muscle: "Brust", gear: "Kurzhanteln", id: "other-variant"))
        XCTAssertNil(try review(sample).exercises.first?.priorSessionID)
        XCTAssertNil(try review(sample).projection)
    }
}
