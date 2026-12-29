import Foundation
import XCTest
@testable import GymCore

final class HistoryIndexTests: XCTestCase {
    func testLargeSyntheticHistoryBoundedPagingAndReview() throws {
        let ex = Exercise(name: "Synthetic press", muscle: "Brust", gear: "Langhantel", id: "synthetic-ex")
        var data = GymSnapshot(exercises: [ex])
        for i in 0..<500 {
            let time = Int64(1_600_000_000_000) + Int64(i) * 86_400_000
            let session = WorkoutSession(name: "Synthetic session", start: time, end: time + 60_000, id: "session-\(i)")
            let move = WorkoutSessionExercise(session: session.id, exercise: ex.id, pos: 0, id: "move-\(i)")
            data.sessions.append(session); data.moves.append(move)
            for j in 0..<40 {
                data.sets.append(WorkoutSet(move: move.id, pos: j, kg: 50, reps: 8, rir: 2,
                    kind: j == 0 ? .warmup : .work, confirmed: true, id: "set-\(i)-\(j)"))
            }
        }
        _ = try data.validated()
        let t = ProcessInfo.processInfo.systemUptime
        let index = GymHistoryIndex(data)
        let indexSeconds = ProcessInfo.processInfo.systemUptime - t
        XCTAssertEqual(index.history.count, 500); XCTAssertEqual(data.sets.count, 20_000)
        let pages = stride(from: 0, to: 500, by: 20).flatMap { index.page(offset: $0) }
        XCTAssertEqual(pages, data.history)
        XCTAssertEqual(index.page(offset: 480).count, 20)
        XCTAssertEqual(index.page(offset: 499, limit: Int.max).count, 1)
        XCTAssertTrue(index.page(offset: 500).isEmpty); XCTAssertTrue(index.page(offset: -1).isEmpty)
        XCTAssertEqual(index.page(offset: 0, limit: Int.max).count, 100)
        XCTAssertEqual(index.completedVolume("session-499"), 15_600)
        XCTAssertEqual(index.completedVolume("session-499"), GymMetrics.completedSessionVolume(data, sessionID: "session-499"))
        let r = ProcessInfo.processInfo.systemUptime
        let review = try XCTUnwrap(index.reviewCompletedSession("session-499", timeZone: TimeZone(secondsFromGMT: 0)!))
        let reviewSeconds = ProcessInfo.processInfo.systemUptime - r
        XCTAssertEqual(review.workingVolumeKg, 15_600); XCTAssertEqual(review.confirmedWorkingSets, 39)
        XCTAssertNil(review.projection)
        XCTAssertNil(index.reviewCompletedSession("unknown"))
        print("SYNTHETIC_HISTORY_500_20000 index_ms=\(indexSeconds * 1000) review_ms=\(reviewSeconds * 1000)")
    }

    func testIndexMatchesCompletedVolumeAndNeverIncludesActiveOrWarmup() throws {
        let ex = Exercise(name: "Synthetic press", muscle: "Brust", gear: "Langhantel", id: "x")
        let done = WorkoutSession(name: "Done", start: 1000, end: 2000, id: "done")
        let live = WorkoutSession(name: "Live", start: 3000, id: "live")
        let a = WorkoutSessionExercise(session: done.id, exercise: ex.id, pos: 0, id: "a")
        let b = WorkoutSessionExercise(session: live.id, exercise: ex.id, pos: 0, id: "b")
        let snapshot = try GymSnapshot(exercises: [ex], sessions: [done, live], moves: [a,b], sets: [
            WorkoutSet(move: a.id, pos: 0, kg: 50, reps: 8, confirmed: true),
            WorkoutSet(move: a.id, pos: 1, kg: 50, reps: 8, kind: .warmup, confirmed: true),
            WorkoutSet(move: b.id, pos: 0, kg: 50, reps: 8, confirmed: true)
        ]).validated()
        let index = GymHistoryIndex(snapshot)
        XCTAssertEqual(index.page(offset: 0).map(\.id), ["done"])
        XCTAssertEqual(index.completedVolume("done"), 400)
        XCTAssertEqual(index.completedVolume("live"), 0)
        XCTAssertNil(index.reviewCompletedSession("live"))
    }
}
