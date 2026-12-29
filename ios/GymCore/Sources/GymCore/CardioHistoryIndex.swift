import Foundation

private struct CardioAccumulator: Sendable {
    var count = 0
    var minutes = 0
    var distanceCount = 0
    var distanceMeters = 0
    mutating func add(_ row: CardioSession) {
        count += 1
        minutes += row.minutes
        if let distance = row.distanceMeters {
            distanceCount += 1
            distanceMeters += distance
        }
    }
    var summary: CardioSummary {
        CardioSummary(sessionCount: count, minutes: minutes,
                      distanceRecordedSessionCount: distanceCount,
                      recordedDistanceMeters: distanceCount == 0 ? nil : distanceMeters)
    }
}

/// Read-only page: totals always cover the entire selected period/modality, not just displayed rows.
public struct CardioHistoryPageResult: Equatable, Sendable {
    public let summary: CardioSummary
    public let byModality: [CardioModality: CardioSummary]
    public let rows: [CardioSession]
    public let page: Int
    public let pageSize: Int
    public var pageCount: Int { summary.sessionCount == 0 ? 0 : (summary.sessionCount - 1) / pageSize + 1 }
}

/// Ephemeral local projection, constructed off-main once per committed snapshot.
/// No storage format change, no network and no strength metrics.
public struct CardioHistoryIndex: Sendable {
    private let ordered: [CardioSession]
    private let daily: [Int64: CardioSummary]
    public var latestDay: Int64? { ordered.first?.day }

    public init(_ rows: [CardioSession]) {
        ordered = rows.filter(\.isValid).sorted { ($0.day, $0.id) > ($1.day, $1.id) }
        var totals: [Int64: CardioAccumulator] = [:]
        for row in ordered { totals[row.day, default: CardioAccumulator()].add(row) }
        daily = totals.mapValues(\.summary)
    }

    /// O(1) today's summary, useful on the three local entry surfaces.
    public func dailySummary(_ day: Int64) -> CardioSummary {
        daily[day] ?? CardioAccumulator().summary
    }

    /// Off-main call. The single range scan constructs all totals and never retains
    /// more than two pages of rows. A deleted last-page record clamps to the last
    /// remaining page, rather than incorrectly reporting an empty history.
    /// Returns nil for cancellation, never partial totals.
    public func query(from first: Int64, through last: Int64, modality: CardioModality? = nil,
                      page requestedPage: Int = 0, pageSize requestedSize: Int = 20) -> CardioHistoryPageResult? {
        guard !Task.isCancelled else { return nil }
        let size = max(1, min(100, requestedSize))
        let wanted = max(0, requestedPage)
        var total = CardioAccumulator()
        var groups: [CardioModality: CardioAccumulator] = [:]
        var selected: [CardioSession] = []
        var tail: [CardioSession] = []
        if first <= last {
            for (i, row) in ordered.enumerated() {
                if i % 128 == 0 && Task.isCancelled { return nil }
                if row.day > last { continue }
                if row.day < first { break }
                if let modality, row.modality != modality { continue }
                let index = total.count
                if index % size == 0 { tail.removeAll(keepingCapacity: true) }
                tail.append(row)
                if index / size == wanted { selected.append(row) }
                total.add(row)
                groups[row.modality, default: CardioAccumulator()].add(row)
            }
        }
        guard !Task.isCancelled else { return nil }
        let finalPage = total.count == 0 ? 0 : (total.count - 1) / size
        let actual = min(wanted, finalPage)
        return CardioHistoryPageResult(summary: total.summary, byModality: groups.mapValues(\.summary),
                                       rows: wanted > finalPage ? tail : selected,
                                       page: actual, pageSize: size)
    }
}
