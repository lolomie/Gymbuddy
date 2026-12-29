import Foundation
import XCTest
@testable import GymCore

final class CardioTests: XCTestCase {
    private let today: Int64 = 20_600
    private let start: Int64 = 1_767_225_600_000
    private func strengthFixture() throws -> GymSnapshot {
        let ex = Exercise(name: "Bankdrücken", muscle: "Brust", gear: "Langhantel", id: "base-0-0")
        let session = WorkoutSession(name: "Synthetic strength", start: start, end: start + 60_000, id: "synthetic-strength")
        let move = WorkoutSessionExercise(session: session.id, exercise: ex.id, pos: 0, id: "synthetic-move")
        let row = WorkoutSet(move: move.id, pos: 0, kg: 62.5, reps: 8, rir: 2, confirmed: true, id: "synthetic-row")
        return try GymSnapshot(exercises: [ex], sessions: [session], moves: [move], sets: [row]).validated()
    }
    func testCardioSeparateFromStrengthAndMissingDistanceNotZero() throws {
        var snapshot = try strengthFixture(); let prior = snapshot
        try snapshot.addCardio(CardioSession(day: today, modality: .run, minutes: 25, distanceMeters: 4000, intensity: 6, id: "run"), today: today)
        try snapshot.addCardio(CardioSession(day: today - 1, modality: .stairs, minutes: 15, note: "Synthetic", id: "stairs"), today: today)
        XCTAssertEqual(snapshot.history, prior.history); XCTAssertEqual(snapshot.sets, prior.sets)
        XCTAssertEqual(GymMetrics.completedSessionVolume(snapshot, sessionID: "synthetic-strength"), 500)
        XCTAssertEqual(snapshot.reviewCompletedSession("synthetic-strength"), prior.reviewCompletedSession("synthetic-strength"))
        let all = snapshot.cardioSummary(from: today - 7, through: today)
        XCTAssertEqual(all.sessionCount, 2); XCTAssertEqual(all.minutes, 40)
        XCTAssertEqual(all.recordedDistanceMeters, 4000); XCTAssertEqual(all.distanceRecordedSessionCount, 1)
        let stairs = snapshot.cardioSummary(from: today - 7, through: today, modality: .stairs)
        XCTAssertEqual(stairs.minutes, 15); XCTAssertNil(stairs.recordedDistanceMeters)
        XCTAssertEqual(stairs.distanceRecordedSessionCount, 0)
        XCTAssertEqual(snapshot.cardioHistory.map(\.id), ["run", "stairs"])
    }
    func testCardioValidationAndExplicitEditDelete() throws {
        var snapshot = GymSnapshot()
        let row = CardioSession(day: today, modality: .cycle, minutes: 30, distanceMeters: 9000, intensity: 7, id: "synthetic-bike")
        try snapshot.addCardio(row, today: today)
        let saved = snapshot
        XCTAssertThrowsError(try snapshot.addCardio(row, today: today)); XCTAssertEqual(snapshot, saved)
        for invalid in [CardioSession(day: today + 1, modality: .walk, minutes: 30),
                        CardioSession(day: today, modality: .walk, minutes: 0),
                        CardioSession(day: today, modality: .walk, minutes: 1441),
                        CardioSession(day: today, modality: .walk, minutes: 1, intensity: 11),
                        CardioSession(day: today, modality: .walk, minutes: 1, distanceMeters: 0),
                        CardioSession(day: today, modality: .stairs, minutes: 1, distanceMeters: 1),
                        CardioSession(day: today, modality: .walk, minutes: 1, note: String(repeating: "x", count: 501)),
                        CardioSession(day: today, modality: .walk, minutes: 1, note: "\u{0000}")] {
            XCTAssertThrowsError(try snapshot.addCardio(invalid, today: today)); XCTAssertEqual(snapshot, saved)
        }
        var edited = row; edited.minutes = 45; edited.distanceMeters = nil; edited.note = "Line\nTab\t"
        try snapshot.editCardio(edited, today: today)
        XCTAssertEqual(snapshot.cardio.first?.id, row.id); XCTAssertEqual(snapshot.cardio.first?.minutes, 45)
        XCTAssertNil(snapshot.cardio.first?.distanceMeters)
        XCTAssertThrowsError(try snapshot.removeCardio(id: "different"))
        try snapshot.removeCardio(id: row.id); XCTAssertTrue(snapshot.cardio.isEmpty)
    }
    func testLegacyNativeV1AndStrictV2RoundTrip() throws {
        var original = try strengthFixture()
        let v2 = try GymBackup.encode(original)
        var object = try XCTUnwrap(JSONSerialization.jsonObject(with: v2) as? [String: Any])
        XCTAssertEqual(object["version"] as? Int, 2)
        var body = try XCTUnwrap(object["snapshot"] as? [String: Any]); body.removeValue(forKey: "cardio")
        object["snapshot"] = body; object["version"] = 1
        let v1 = try JSONSerialization.data(withJSONObject: object)
        XCTAssertEqual(try GymBackup.decode(v1), original)
        object["version"] = 2
        XCTAssertThrowsError(try GymBackup.decode(JSONSerialization.data(withJSONObject: object)))
        // Native v2 preserves every cardio field. Lossy Android-v4 export is explicitly rejected.
        try original.addCardio(CardioSession(day: today, modality: .row, minutes: 10, id: "synthetic-rower"), today: today)
        XCTAssertEqual(try GymBackup.decode(GymBackup.encode(original)), original)
        XCTAssertThrowsError(try GymBackup.exportAndroidV4(original)) { XCTAssertEqual($0 as? GymCoreError, .unsupportedAndroidData(["cardio"])) }
        let core = try strengthFixture()
        XCTAssertEqual(try GymBackup.importAndroidV4(GymBackup.exportAndroidV4(core)), core)
        var strict = try XCTUnwrap(JSONSerialization.jsonObject(with: GymBackup.encode(original)) as? [String: Any])
        var strictSnapshot = try XCTUnwrap(strict["snapshot"] as? [String: Any])
        var rows = try XCTUnwrap(strictSnapshot["cardio"] as? [[String: Any]]); rows[0].removeValue(forKey: "intensity")
        strictSnapshot["cardio"] = rows; strict["snapshot"] = strictSnapshot
        XCTAssertThrowsError(try GymBackup.decode(JSONSerialization.data(withJSONObject: strict)))
    }
    func testLegacyStoreReopenedAndAtomicCardioSavedWithoutStrengthLoss() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(gymID(), isDirectory: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let original = try strengthFixture()
        var object = try XCTUnwrap(JSONSerialization.jsonObject(with: GymBackup.encode(original)) as? [String: Any])
        var body = try XCTUnwrap(object["snapshot"] as? [String: Any]); body.removeValue(forKey: "cardio")
        object["snapshot"] = body; object["version"] = 1
        try JSONSerialization.data(withJSONObject: object).write(to: directory.appendingPathComponent("gym-core-v1.json"))
        let store = try GymStore(directory: directory)
        let opened = await store.snapshot(); XCTAssertEqual(opened, original)
        let row = CardioSession(day: today, modality: .walk, minutes: 20, id: "synthetic-walk")
        let capturedToday = today
        try await store.update { try $0.addCardio(row, today: capturedToday) }
        let expected = await store.snapshot()
        do { try await store.update { try $0.addCardio(row, today: capturedToday) }; XCTFail("Duplicate accepted") } catch { }
        let reopened = try GymStore(directory: directory)
        let final = await reopened.snapshot(); XCTAssertEqual(final, expected)
        XCTAssertEqual(final.sessions, original.sessions); XCTAssertEqual(final.sets, original.sets)
        XCTAssertEqual(final.cardio, [row])
    }
    func testSeparateCsvMissingMeasurementsAndFormulaSafeNote() throws {
        let row = CardioSession(day: 0, modality: .walk, minutes: 5, note: "=synthetic, \"quoted\"", id: "csv-fixture")
        let csv = try CardioCSV.export([row])
        XCTAssertTrue(csv.hasPrefix("id,date,modality,minutes,distance_m,intensity,note\r\n"))
        XCTAssertTrue(csv.contains("\"1970-01-01\",\"walk\",\"5\",\"\",\"\""))
        XCTAssertTrue(csv.contains("\"'=synthetic, \"\"quoted\"\"\""))
        XCTAssertFalse(csv.contains("weight")); XCTAssertFalse(csv.contains("calories"))
        XCTAssertEqual(CardioSession(day: 0, modality: .walk, minutes: 5, note: "=synthetic, \"quoted\"", id: "csv-fixture"), row)
    }
    func testLocalCalendarDateAndStableModalityKeys() throws {
        let utc = TimeZone(secondsFromGMT: 0)!
        let east = TimeZone(secondsFromGMT: 14 * 3600)!
        let sample = Date(timeIntervalSince1970: 20_000 * 86_400 + 23 * 3600)
        XCTAssertEqual(CardioCalendar.epochDay(on: sample, timeZone: utc), 20_000)
        XCTAssertEqual(CardioCalendar.epochDay(on: sample, timeZone: east), 20_001)
        XCTAssertEqual(Set(CardioModality.allCases.map(\.rawValue)), ["walk", "run", "cycle", "elliptical", "row", "swim", "stairs", "other"])
    }
}
