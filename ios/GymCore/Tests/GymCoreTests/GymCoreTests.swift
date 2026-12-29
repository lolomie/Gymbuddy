import Foundation
import XCTest
@testable import GymCore

final class GymCoreTests: XCTestCase {
    let time: Int64 = 1_767_225_600_000

    func fixture() throws -> GymSnapshot {
        let exercise = Exercise(name: "Bankdrücken", muscle: "Brust", gear: "Langhantel", id: "base-0-0")
        let plan = WorkoutPlan(name: "Kraft", id: "plan-fixture")
        let day = WorkoutPlanDay(plan: plan.id, name: "Push", weekday: 1, id: "day-fixture")
        let target = WorkoutPlanExercise(day: day.id, exercise: exercise.id, pos: 0, goal: Target(step: 2), id: "goal-fixture")
        let session = WorkoutSession(name: "Synthetisch", start: time, end: time + 60_000, id: "session-fixture")
        let move = WorkoutSessionExercise(session: session.id, exercise: exercise.id, pos: 0, goal: target.goal, id: "move-fixture")
        return try GymSnapshot(exercises: [exercise], plans: [plan], days: [day], targets: [target], sessions: [session],
                               moves: [move], sets: [WorkoutSet(move: move.id, pos: 0, kg: 60, reps: 10, rir: 2,
                                                              confirmed: true, id: "set-fixture")], goals: [UserGoal(weekly: 4)]).validated()
    }

    func testStableBundledCatalog() throws {
        let first = try GymCatalog.bundled()
        let second = try GymCatalog.bundled()
        XCTAssertEqual(first, second)
        XCTAssertEqual(first.count, 1_167)
        XCTAssertEqual(Set(first.map(\.id)).count, first.count)
        XCTAssertEqual(first.first?.id, "base-0-0")
        XCTAssertEqual(first.first?.name, "Bankdrücken")
        XCTAssertTrue(first.contains { $0.id == "strength-3df369f974b013" })
    }

    func testMetricsConfirmedWorkOnlyAndEpleyBounds() {
        let rows = [
            WorkoutSet(move: "m", pos: 0, kg: 60, reps: 10, confirmed: true),
            WorkoutSet(move: "m", pos: 1, kg: 30, reps: 12, kind: .warmup, confirmed: true),
            WorkoutSet(move: "m", pos: 2, kg: 40, reps: 8, kind: .drop, confirmed: true),
            WorkoutSet(move: "m", pos: 3, kg: 80, reps: 5, kind: .superset, confirmed: false)
        ]
        XCTAssertEqual(GymMetrics.volume(rows), 920, accuracy: 0.0001)
        XCTAssertEqual(GymMetrics.estimated1RM(rows[0]) ?? -1, 80, accuracy: 0.0001)
        XCTAssertNil(GymMetrics.estimated1RM(rows[1]))
        XCTAssertNil(GymMetrics.estimated1RM(WorkoutSet(move: "m", pos: 0, kg: 25, reps: 13, confirmed: true)))
        XCTAssertEqual(GymMetrics.estimated1RM(WorkoutSet(move: "m", pos: 0, kg: 95, reps: 1, confirmed: true)), 95)
        XCTAssertEqual(GymMetrics.volume([WorkoutSet(move: "m", pos: 0, kg: .nan, reps: 10, confirmed: true)]), 0)
    }

    func testNativeAndAndroidRoundTripExplicitNullsAndDecimals() throws {
        let value = try fixture()
        let native = try GymBackup.encode(value)
        XCTAssertEqual(try GymBackup.decode(native), value)
        let android = try GymBackup.exportAndroidV4(value)
        XCTAssertEqual(try GymBackup.importAndroidV4(android), value)
        let json = String(decoding: android, as: UTF8.self)
        XCTAssertTrue(json.contains("\"version\":4"))
        XCTAssertTrue(json.contains("\"kg\":60.0"))
        XCTAssertTrue(json.contains("\"step\":2.0"))
        XCTAssertTrue(json.contains("\"active\":null"))
        XCTAssertTrue(json.contains("\"timerId\":null"))
        XCTAssertTrue(json.contains("\"enabled\":null"))
        XCTAssertFalse(json.contains("gymos-ios-core"))
    }

    func testMissingFieldsAndUnsupportedAndroidMetadataRefused() throws {
        let value = try fixture()
        let data = try GymBackup.exportAndroidV4(value)
        var object = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        object["weights"] = [["day": 20_000, "grams": 75_000]]
        let unsupported = try JSONSerialization.data(withJSONObject: object)
        XCTAssertThrowsError(try GymBackup.importAndroidV4(unsupported)) {
            XCTAssertEqual($0 as? GymCoreError, .unsupportedAndroidData(["weights"]))
        }
        object["weights"] = []
        var rows = try XCTUnwrap(object["sets"] as? [[String: Any]])
        rows[0].removeValue(forKey: "rir")
        object["sets"] = rows
        XCTAssertThrowsError(try GymBackup.importAndroidV4(JSONSerialization.data(withJSONObject: object)))
        object["version"] = 5
        XCTAssertThrowsError(try GymBackup.importAndroidV4(JSONSerialization.data(withJSONObject: object))) {
            XCTAssertEqual($0 as? GymCoreError, .unsupportedVersion(5))
        }
    }

    func testDuplicateOrInvalidReferencesRejected() throws {
        let value = try fixture()
        var invalid = value
        invalid.sets[0].kg = .infinity
        XCTAssertThrowsError(try invalid.validated())
        invalid = value
        invalid.sets.append(invalid.sets[0])
        XCTAssertThrowsError(try invalid.validated())
        invalid = value
        invalid.sets[0].move = "missing"
        XCTAssertThrowsError(try invalid.validated())
        invalid = value
        invalid.sets[0].confirmed = false
        XCTAssertThrowsError(try invalid.validated())
        invalid = value
        invalid.sessions.append(WorkoutSession(name: "Live1", start: time))
        invalid.sessions.append(WorkoutSession(name: "Live2", start: time))
        XCTAssertThrowsError(try invalid.validated())
    }

    func testWorkoutLifecycleAndHistoricalMetrics() throws {
        let exercise = Exercise(name: "Bankdrücken", muscle: "Brust", gear: "Langhantel", id: "base-0-0")
        var state = GymSnapshot(exercises: [exercise])
        let id = try state.startWorkout(at: time)
        XCTAssertThrowsError(try state.startWorkout(at: time))
        let move = try state.addWorkoutExercise(sessionID: id, exerciseID: exercise.id)
        let first = try XCTUnwrap(state.setsOf(move).first)
        XCTAssertThrowsError(try state.finishWorkout(at: time + 1000))
        XCTAssertThrowsError(try state.confirmWorkoutSet(id: first.id, kg: 0, reps: 10, at: time + 1000))
        XCTAssertEqual(state.setsOf(move).filter(\.confirmed).count, 0)
        try state.confirmWorkoutSet(id: first.id, kg: 60, reps: 10, rir: 1, at: time + 1000)
        XCTAssertEqual(state.setsOf(move).filter(\.confirmed).count, 1)
        XCTAssertEqual(state.setsOf(move).last?.kg, 60)
        XCTAssertEqual(GymMetrics.completedSessionVolume(state, sessionID: id), 0)
        try state.finishWorkout(at: time + 60_000)
        XCTAssertNil(state.live)
        XCTAssertEqual(state.setsOf(move).count, 1)
        XCTAssertEqual(GymMetrics.completedSessionVolume(state, sessionID: id), 600, accuracy: 0.001)
        XCTAssertEqual(GymMetrics.bestEstimated1RM(state, exerciseID: exercise.id) ?? -1, 80, accuracy: 0.001)
    }

    func testAtomicStoreReopenAndFailedRestoreRetainsState() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(gymID(), isDirectory: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let original = try fixture()
        let writer = try GymStore(directory: directory, initial: original)
        try await writer.update { $0.light = true }
        let expected = await writer.snapshot()
        let backup = try await writer.exportNativeBackup()
        let reopened = try GymStore(directory: directory)
        let loaded = await reopened.snapshot()
        XCTAssertEqual(loaded, expected)
        do {
            try await reopened.update { $0.sets[0].reps = 0 }
            XCTFail("Invalid state was accepted")
        } catch { }
        do {
            try await reopened.restoreNativeBackup(Data("{broken".utf8))
            XCTFail("Invalid restore was accepted")
        } catch { }
        let retained = await reopened.snapshot()
        XCTAssertEqual(retained, expected)
        let reopenedAgain = try GymStore(directory: directory)
        let persisted = await reopenedAgain.snapshot()
        XCTAssertEqual(persisted, expected)
        try await reopenedAgain.restoreNativeBackup(backup)
        let restored = await reopenedAgain.snapshot()
        XCTAssertEqual(restored, expected)
    }

    func testCorruptExistingFileIsNeverOverwrittenByInitialDefaults() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(gymID(), isDirectory: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let file = directory.appendingPathComponent("gym-core-v1.json")
        let bytes = Data("invalid file fixture".utf8)
        try bytes.write(to: file)
        XCTAssertThrowsError(try GymStore(directory: directory))
        XCTAssertEqual(try Data(contentsOf: file), bytes)
    }
}
