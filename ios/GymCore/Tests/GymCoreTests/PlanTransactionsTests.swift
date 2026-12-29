import Foundation
import XCTest
@testable import GymCore

final class PlanTransactionsTests: XCTestCase {
    private let exercise = Exercise(name: "Bankdrücken", muscle: "Brust", gear: "Langhantel", id: "base-0-0")
    private let second = Exercise(name: "Schrägbankdrücken", muscle: "Brust", gear: "Langhantel", id: "base-0-1")
    private let utc = TimeZone(secondsFromGMT: 0)!
    private func date(_ year: Int, _ month: Int, _ day: Int, _ hour: Int = 12, zone: TimeZone? = nil) -> Date {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone ?? utc
        return calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour))!
    }
    private func draft(_ weekday: Int = 1) -> TrainingPlanDraft {
        TrainingPlanDraft(name: "Kraft", days: [PlanDayDraft(name: "Push", weekday: weekday, minute: 540,
            exercises: [PlanMoveDraft(exerciseID: exercise.id, target: Target(count: 2, low: 8, high: 12, seconds: 90, step: 2.5)),
                        PlanMoveDraft(exerciseID: second.id)])])
    }
    func testSaveInactiveExplicitActivationAndCopy() throws {
        var state = GymSnapshot(exercises: [exercise, second])
        let d = draft()
        let before = state
        try state.validatePlanDraft(d)
        XCTAssertEqual(state, before)
        let id = try state.saveNewInactivePlan(d)
        XCTAssertEqual(id, d.id)
        XCTAssertEqual(state.plans.first?.enabled, false)
        XCTAssertNil(state.nextScheduledWorkout(from: date(2026, 12, 28), timeZone: utc))
        let saved = state
        XCTAssertThrowsError(try state.saveNewInactivePlan(d))
        XCTAssertEqual(state, saved)
        let day = try XCTUnwrap(state.days.first)
        XCTAssertEqual(day.minute, 540)
        XCTAssertEqual(state.targetsOf(day.id).map(\.exercise), [exercise.id, second.id])
        try state.setPlanEnabled(id, enabled: true)
        XCTAssertEqual(state.nextScheduledWorkout(from: date(2026, 12, 28), timeZone: utc)?.day.id, day.id)
        var copy = try state.newDraftCopy(of: id)
        copy.name = "Kraft 2"
        copy.days[0].exercises[0].target.count = 5
        let newID = try state.saveNewInactivePlan(copy)
        XCTAssertNotEqual(newID, id)
        XCTAssertEqual(state.plans.first(where: { $0.id == id })?.enabled, true)
        XCTAssertEqual(state.plans.first(where: { $0.id == newID })?.enabled, false)
        XCTAssertEqual(state.targetsOf(day.id).first?.goal.count, 2)
    }
    func testRejectsUnresolvedDuplicateAndOutOfBoundsWithoutMutation() throws {
        var state = GymSnapshot(exercises: [exercise, second])
        let original = state
        var invalid = draft(); invalid.days[0].exercises[0].exerciseID = "missing"
        XCTAssertThrowsError(try state.saveNewInactivePlan(invalid)); XCTAssertEqual(state, original)
        invalid = draft(); invalid.days[0].exercises.append(invalid.days[0].exercises[0])
        XCTAssertThrowsError(try state.saveNewInactivePlan(invalid)); XCTAssertEqual(state, original)
        invalid = draft(); invalid.days.append(PlanDayDraft(name: " push ", weekday: 1, exercises: [PlanMoveDraft(exerciseID: exercise.id)]))
        XCTAssertThrowsError(try state.saveNewInactivePlan(invalid)); XCTAssertEqual(state, original)
        invalid = draft(); invalid.days[0].minute = 1440
        XCTAssertThrowsError(try state.saveNewInactivePlan(invalid)); XCTAssertEqual(state, original)
        invalid = draft(); invalid.days[0].exercises[0].target.step = .nan
        XCTAssertThrowsError(try state.saveNewInactivePlan(invalid)); XCTAssertEqual(state, original)
        invalid = draft(); invalid.name = "\n"
        XCTAssertThrowsError(try state.saveNewInactivePlan(invalid)); XCTAssertEqual(state, original)
        XCTAssertThrowsError(try state.setPlanEnabled("missing", enabled: true)); XCTAssertEqual(state, original)
    }
    func testScheduleAndHistoryInLocalTimezoneAndPlanActivationDoesNotChangeLiveSession() throws {
        let berlin = try XCTUnwrap(TimeZone(identifier: "Europe/Berlin"))
        var state = GymSnapshot(exercises: [exercise, second])
        let plan = try state.saveNewInactivePlan(draft(7)) // Sunday DST transition 2026-03-29
        let day = try XCTUnwrap(state.days.first)
        let sunday = date(2026, 3, 29, zone: berlin)
        let start = epochMilliseconds(sunday)
        XCTAssertThrowsError(try state.startScheduledWorkout(dayID: day.id, at: start, timeZone: berlin))
        try state.setPlanEnabled(plan, enabled: true)
        let next = try XCTUnwrap(state.nextScheduledWorkout(from: date(2026, 3, 28, zone: berlin), timeZone: berlin))
        XCTAssertEqual(next.date, date(2026, 3, 29, 0, zone: berlin))
        XCTAssertEqual(next.day.id, day.id)
        let session = try state.startScheduledWorkout(dayID: day.id, at: start, timeZone: berlin)
        let move = try XCTUnwrap(state.movesOf(session).first)
        let first = try XCTUnwrap(state.setsOf(move.id).first)
        XCTAssertEqual(state.setsOf(move.id).count, 2)
        XCTAssertFalse(first.confirmed)
        let oldSession = state.live
        let oldMoves = state.moves; let oldSets = state.sets
        try state.setPlanEnabled(plan, enabled: false)
        XCTAssertEqual(state.live, oldSession); XCTAssertEqual(state.moves, oldMoves); XCTAssertEqual(state.sets, oldSets)
        try state.confirmWorkoutSet(id: first.id, kg: 62.5, reps: 8, at: start + 1000)
        try state.finishWorkout(at: start + 60_000)
        try state.setPlanEnabled(plan, enabled: true)
        XCTAssertEqual(GymMetrics.completedSessionVolume(state, sessionID: session), 500)
        XCTAssertTrue(state.scheduledPlanDays(on: sunday, timeZone: berlin).isEmpty)
        XCTAssertEqual(state.nextScheduledWorkout(from: sunday, timeZone: berlin)?.date, date(2026, 4, 5, 0, zone: berlin))
    }
    func testAtomicInactivePlanPersistsAndAndroidTrainingCoreRoundTrip() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(gymID(), isDirectory: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = try GymStore(directory: directory, initial: GymSnapshot(exercises: [exercise, second]))
        let d = draft()
        try await store.update { _ = try $0.saveNewInactivePlan(d) }
        let saved = await store.snapshot()
        do { try await store.update { _ = try $0.saveNewInactivePlan(d) }; XCTFail("Duplicate accepted") } catch { }
        let retained = await store.snapshot(); XCTAssertEqual(retained, saved)
        let reopened = try GymStore(directory: directory)
        let loaded = await reopened.snapshot(); XCTAssertEqual(loaded, saved)
        XCTAssertEqual(loaded.plans.first?.enabled, false)
        XCTAssertEqual(try GymBackup.importAndroidV4(GymBackup.exportAndroidV4(loaded)), loaded)
        let native = try await reopened.exportNativeBackup(); XCTAssertEqual(try GymBackup.decode(native), loaded)
    }
}
