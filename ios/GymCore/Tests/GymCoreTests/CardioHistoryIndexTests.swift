import Foundation
import XCTest
@testable import GymCore

final class CardioHistoryIndexTests: XCTestCase {
    func testSyntheticLargeCardioIndexAndPaging() throws {
        let today: Int64 = 20_600
        let rows = (0..<10_000).map { i in
            CardioSession(day: today - Int64(i / 10), modality: i % 2 == 0 ? .walk : .stairs,
                          minutes: 10, distanceMeters: i % 2 == 0 ? 500 : nil,
                          id: "synthetic-\(i)")
        }
        let snapshot = try GymSnapshot(cardio: rows).validated()
        let start = ProcessInfo.processInfo.systemUptime
        let index = CardioHistoryIndex(rows)
        let indexMs = (ProcessInfo.processInfo.systemUptime - start) * 1000
        let before = ProcessInfo.processInfo.systemUptime
        let all = try XCTUnwrap(index.query(from: 0, through: today))
        let queryMs = (ProcessInfo.processInfo.systemUptime - before) * 1000
        XCTAssertEqual(all.summary, snapshot.cardioSummary(from: 0, through: today))
        XCTAssertEqual(all.summary.sessionCount, 10_000)
        XCTAssertEqual(all.summary.minutes, 100_000)
        XCTAssertEqual(all.summary.recordedDistanceMeters, 2_500_000)
        XCTAssertEqual(all.summary.distanceRecordedSessionCount, 5_000)
        XCTAssertEqual(all.rows.count, 20)
        XCTAssertEqual(all.pageCount, 500)
        XCTAssertEqual(all.byModality[.walk], snapshot.cardioSummary(from: 0, through: today, modality: .walk))
        XCTAssertNil(all.byModality[.stairs]?.recordedDistanceMeters)
        XCTAssertEqual(index.dailySummary(today), snapshot.cardioSummary(from: today, through: today))
        let scoped = try XCTUnwrap(index.query(from: today - 6, through: today, modality: .walk))
        XCTAssertEqual(scoped.summary, snapshot.cardioSummary(from: today - 6, through: today, modality: .walk))
        XCTAssertEqual(scoped.summary.sessionCount, 35)
        let second = try XCTUnwrap(index.query(from: today - 6, through: today, modality: .walk, page: 1))
        XCTAssertEqual(second.rows.count, 15)
        XCTAssertEqual(scoped.rows + second.rows, snapshot.cardioHistory.filter { $0.day >= today - 6 && $0.modality == .walk })
        XCTAssertEqual(second.summary, scoped.summary)
        let clamped = try XCTUnwrap(index.query(from: today - 6, through: today, modality: .walk, page: Int.max))
        XCTAssertEqual(clamped, second)
        let last = try XCTUnwrap(index.query(from: 0, through: today, page: Int.max, pageSize: Int.max))
        XCTAssertEqual(last.pageSize, 100)
        XCTAssertEqual(last.page, 99)
        XCTAssertEqual(last.rows, Array(snapshot.cardioHistory.suffix(100)))
        print("SYNTHETIC_CARDIO_10000 index_ms=\(indexMs) query_ms=\(queryMs)")
    }

    func testDateAndDistanceSemanticsAndRevisionRebuild() throws {
        let old = CardioSession(day: 200, modality: .walk, minutes: 20, distanceMeters: 2000, id: "a")
        let sameDate = CardioSession(day: 201, modality: .stairs, minutes: 5, id: "b")
        // A pre-existing record may be one day ahead after the user crosses a timezone.
        let index = CardioHistoryIndex([old, sameDate])
        XCTAssertEqual(index.latestDay, 201)
        let today = try XCTUnwrap(index.query(from: 200, through: 200))
        XCTAssertEqual(today.rows, [old])
        let all = try XCTUnwrap(index.query(from: 0, through: index.latestDay!))
        XCTAssertEqual(all.rows, [sameDate, old])
        XCTAssertEqual(all.summary.distanceRecordedSessionCount, 1)
        XCTAssertEqual(all.summary.recordedDistanceMeters, 2000)
        XCTAssertNil(index.dailySummary(201).recordedDistanceMeters)
        let empty = try XCTUnwrap(index.query(from: 202, through: 201, page: Int.max))
        XCTAssertEqual(empty.summary.sessionCount, 0)
        XCTAssertEqual(empty.page, 0)
        XCTAssertTrue(empty.rows.isEmpty)
        let edited = CardioSession(day: 200, modality: .walk, minutes: 25, id: "a")
        let next = CardioHistoryIndex([edited])
        XCTAssertEqual(next.dailySummary(200).minutes, 25)
        XCTAssertNil(next.dailySummary(200).recordedDistanceMeters)
        XCTAssertEqual(next.latestDay, 200)
        XCTAssertEqual(index.dailySummary(200).minutes, 20) // prior immutable revision
    }

    func testCancelledQueryReturnsNoPartialTotals() async {
        let index = CardioHistoryIndex([])
        let task = Task {
            // Cancellation is guaranteed inside the task before the query.
            withUnsafeCurrentTask { $0?.cancel() }
            return index.query(from: 0, through: 200)
        }
        let result = await task.value
        XCTAssertNil(result)
    }
}
