import Foundation
import XCTest
@testable import GymCore

final class ProjectionReasonTests: XCTestCase {
    private let time: Int64 = 1_767_225_600_000
    private let utc = TimeZone(secondsFromGMT: 0)!
    private let exerciseID = "base-0-0"
    private func fixture(count: Int = 4) -> GymSnapshot {
        let exercise = Exercise(name: "Bankdrücken", muscle: "Brust", gear: "Langhantel", id: exerciseID)
        var snapshot = GymSnapshot(exercises: [exercise])
        for i in 0..<count {
            let start = time + Int64(i) * 2 * 86_400_000
            let session = WorkoutSession(name: "Synthetic", start: start, end: start + 60_000, day: "same-plan-day", id: "s\(i)")
            let move = WorkoutSessionExercise(session: session.id, exercise: exerciseID, pos: 0, id: "m\(i)")
            snapshot.sessions.append(session); snapshot.moves.append(move)
            snapshot.sets += (0..<3).map { j in WorkoutSet(move: move.id, pos: j, kg: 50, reps: j == 0 ? 8+i : 8, rir: 2, confirmed: true, id: "row-\(i)-\(j)") }
        }
        return snapshot
    }
    func testThreeAndFourComparableAttemptsReasonsAreExact() throws {
        let three = try XCTUnwrap(fixture(count: 3).reviewCompletedSession("s2", timeZone: utc))
        XCTAssertNil(three.projection)
        XCTAssertEqual(three.projectionReason, .consecutiveComparableAttempts(count: 3, required: 4))
        XCTAssertEqual(three.exercises.first?.projectionReason, three.projectionReason)
        XCTAssertEqual(three.projectionReasonExerciseID, exerciseID)
        let four = try XCTUnwrap(fixture().reviewCompletedSession("s3", timeZone: utc))
        XCTAssertNil(four.projectionReason); XCTAssertNil(four.projectionReasonExerciseID)
        XCTAssertEqual(four.projection?.lowerTotalReps, 27); XCTAssertEqual(four.projection?.upperTotalReps, 28)
    }
    func testDistinctReasonsNotGenericOrMisleading() throws {
        var sample = fixture(); sample.sets[9].rir = nil
        XCTAssertEqual(sample.reviewCompletedSession("s3", timeZone: utc)?.projectionReason, .positiveReserveRequired)
        sample = fixture(); sample.sets.removeLast()
        XCTAssertEqual(sample.reviewCompletedSession("s3", timeZone: utc)?.projectionReason, .incompleteUniformRegularSets)
        sample = fixture(); sample.sets[9].reps = 7
        XCTAssertEqual(sample.reviewCompletedSession("s3", timeZone: utc)?.projectionReason, .latestOutsideTarget)
        sample = fixture(); for i in 9...11 { sample.sets[i].reps = 12 }
        XCTAssertEqual(sample.reviewCompletedSession("s3", timeZone: utc)?.projectionReason, .targetAlreadyReached)
        sample = fixture(); sample.sets[9].reps = 9
        XCTAssertEqual(sample.reviewCompletedSession("s3", timeZone: utc)?.projectionReason, .unstableRepetitionTrend)
        sample = fixture(); sample.moves[2].goal.seconds = 60
        XCTAssertEqual(sample.reviewCompletedSession("s3", timeZone: utc)?.projectionReason, .consecutiveComparableAttempts(count: 1, required: 4))
        sample = fixture(); sample.sessions[3].note = "Knie schmerzt"
        XCTAssertEqual(sample.reviewCompletedSession("s3", timeZone: utc)?.projectionReason, .possibleSymptoms)
        XCTAssertEqual(fixture().reviewCompletedSession("s3", context: .init(lowEnergy: true), timeZone: utc)?.projectionReason, .lowEnergy)
    }
    func testSameDayVolumeSeparateAndNeverCountsAsFourthComparableAttempt() throws {
        var sample = fixture(count: 3)
        let start = sample.sessions[2].start - 7_200_000
        // The extra workout is on the SAME local date as s2, not a fourth comparable date.
        let zone = TimeZone(secondsFromGMT: 12 * 3600)!
        let extra = WorkoutSession(name: "Separate synthetic", start: start, end: start + 60_000, day: "same-plan-day", id: "extra")
        let move = WorkoutSessionExercise(session: extra.id, exercise: exerciseID, pos: 0, id: "extra-m")
        sample.sessions.append(extra); sample.moves.append(move)
        sample.sets.append(WorkoutSet(move: move.id, pos: 0, kg: 50, reps: 10, rir: 2, confirmed: true, id: "extra-row"))
        let result = try XCTUnwrap(sample.reviewCompletedSession("s2", timeZone: zone))
        XCTAssertEqual(result.workingVolumeKg, 1300)
        XCTAssertEqual(result.completedDayVolumeKg, 1800)
        XCTAssertEqual(Set(result.completedDaySessionIDs), ["s2", "extra"])
        XCTAssertNil(result.projection)
        XCTAssertEqual(result.projectionReason, .consecutiveComparableAttempts(count: 3, required: 4))
        XCTAssertEqual(result.exercises.first?.priorSessionID, "s1")
    }
}
