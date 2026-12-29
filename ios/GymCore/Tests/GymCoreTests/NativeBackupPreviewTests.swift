import Foundation
import XCTest
@testable import GymCore

final class NativeBackupPreviewTests: XCTestCase {
    private func syntheticSnapshot() throws -> GymSnapshot {
        let ex = Exercise(name: "Synthetic exercise", muscle: "Brust", gear: "Langhantel", id: "x")
        let done = WorkoutSession(name: "Synthetic completed", start: 1000, end: 2000, id: "s")
        let live = WorkoutSession(name: "Synthetic active", start: 3000, id: "l")
        let move = WorkoutSessionExercise(session: done.id, exercise: ex.id, pos: 0, id: "m")
        let set = WorkoutSet(move: move.id, pos: 0, kg: 40, reps: 6, confirmed: true, id: "r")
        let cardio = CardioSession(day: 200, modality: .walk, minutes: 12, id: "c")
        return try GymSnapshot(exercises: [ex], sessions: [done, live], moves: [move],
                               sets: [set], cardio: [cardio]).validated()
    }

    func testPreflightCountsAndNoMutationUntilExplicitReplacement() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(gymID(), isDirectory: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let original = GymSnapshot()
        let store = try GymStore(directory: directory, initial: original)
        let candidate = try syntheticSnapshot()
        let imported = directory.appendingPathComponent("synthetic-import.json")
        try GymBackup.encode(candidate).write(to: imported)
        let preflight = try NativeBackupPreview.read(from: imported)
        XCTAssertEqual(preflight.snapshot, candidate)
        XCTAssertEqual(preflight.counts.completedWorkouts, 1)
        XCTAssertEqual(preflight.counts.confirmedSets, 1)
        XCTAssertEqual(preflight.counts.exercises, 1)
        XCTAssertEqual(preflight.counts.plans, 0)
        XCTAssertEqual(preflight.counts.cardioSessions, 1)
        XCTAssertTrue(preflight.counts.containsActiveWorkout)
        let unchanged = await store.snapshot()
        XCTAssertEqual(unchanged, original)
        // The UI's explicit confirmation is the only point that invokes replacement.
        try await store.replace(with: preflight.snapshot)
        let stored = await store.snapshot()
        XCTAssertEqual(stored, candidate)
        let reopened = try GymStore(directory: directory)
        let persisted = await reopened.snapshot()
        XCTAssertEqual(persisted, candidate)
    }

    func testCorruptAndOversizePreflightNeverReplaceExistingData() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(gymID(), isDirectory: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let original = try syntheticSnapshot()
        let store = try GymStore(directory: directory, initial: original)
        let malformed = directory.appendingPathComponent("malformed.json")
        try Data("{bad-json".utf8).write(to: malformed)
        XCTAssertThrowsError(try NativeBackupPreview.read(from: malformed))
        XCTAssertThrowsError(try NativeBackupPreview.read(from: directory))
        let oversized = directory.appendingPathComponent("oversized.json")
        try Data().write(to: oversized)
        let handle = try FileHandle(forWritingTo: oversized)
        try handle.truncate(atOffset: UInt64(GymBackup.maxBytes) + 1)
        try handle.close()
        XCTAssertThrowsError(try NativeBackupPreview.read(from: oversized)) {
            XCTAssertEqual($0 as? GymCoreError, .backupTooLarge)
        }
        let unchanged = await store.snapshot()
        XCTAssertEqual(unchanged, original)
        let reopened = try GymStore(directory: directory)
        let persisted = await reopened.snapshot()
        XCTAssertEqual(persisted, original)
    }

    func testCancelledPreflightNeverReturnsCandidate() async throws {
        let bytes = try GymBackup.encode(syntheticSnapshot())
        let task = Task {
            withUnsafeCurrentTask { $0?.cancel() }
            do { _ = try NativeBackupPreview(data: bytes); return false }
            catch is CancellationError { return true }
            catch { return false }
        }
        let cancelled = await task.value
        XCTAssertTrue(cancelled)
    }
}
