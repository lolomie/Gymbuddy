import Foundation

/// Stable storage identifiers, not localized display strings.
public enum CardioModality: String, Codable, CaseIterable, Sendable {
    case walk, run, cycle, elliptical, row, swim, stairs, other
    public var acceptsDistance: Bool { self != .stairs && self != .other }
}

public struct CardioSession: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    /// Local calendar date expressed as Unix epoch-day, not a timestamp or UTC workout time.
    public var day: Int64
    public var modality: CardioModality
    public var minutes: Int
    /// Optional measured/reported distance only; nil never implies zero.
    public var distanceMeters: Int?
    /// Optional self-reported effort (1...10), not a heart-rate or calorie estimate.
    public var intensity: Int?
    public var note: String
    public init(day: Int64, modality: CardioModality, minutes: Int,
                distanceMeters: Int? = nil, intensity: Int? = nil, note: String = "", id: String = gymID()) {
        self.id = id; self.day = day; self.modality = modality; self.minutes = minutes
        self.distanceMeters = distanceMeters; self.intensity = intensity; self.note = note
    }
    public var isValid: Bool {
        !id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && id.utf8.count <= 256 &&
        (0...2_932_896).contains(day) && (1...1440).contains(minutes) &&
        (distanceMeters.map { modality.acceptsDistance && (1...1_000_000).contains($0) } ?? true) &&
        (intensity.map { (1...10).contains($0) } ?? true) && note.utf16.count <= 500 &&
        !note.unicodeScalars.contains { ($0.value <= 0x1F || (0x7F...0x9F).contains($0.value)) && $0.value != 9 && $0.value != 10 }
    }
    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id); try c.encode(day, forKey: .day)
        try c.encode(modality, forKey: .modality); try c.encode(minutes, forKey: .minutes)
        try c.encode(distanceMeters, forKey: .distanceMeters); try c.encode(intensity, forKey: .intensity)
        try c.encode(note, forKey: .note)
    }
}

public struct CardioSummary: Equatable, Sendable {
    public let sessionCount: Int
    public let minutes: Int
    public let distanceRecordedSessionCount: Int
    /// Sum of reported distances only, or nil if no session has a distance.
    public let recordedDistanceMeters: Int?
}

public enum CardioCalendar {
    /// Capture the user's local date at entry. Later timezone changes do not move saved history.
    public static func epochDay(on date: Date = Date(), timeZone: TimeZone = .current) -> Int64? {
        guard date.timeIntervalSince1970.isFinite else { return nil }
        var local = Calendar(identifier: .gregorian); local.timeZone = timeZone
        var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(secondsFromGMT: 0)!
        let fields = local.dateComponents([.year, .month, .day], from: date)
        guard let midnight = utc.date(from: fields) else { return nil }
        let days = midnight.timeIntervalSince1970 / 86_400
        guard days.isFinite, (0...2_932_896).contains(days) else { return nil }
        return Int64(days.rounded(.down))
    }
}

public extension GymSnapshot {
    /// Separate history; never inserted into strength sessions, volume, sets, PRs or coach forecasts.
    var cardioHistory: [CardioSession] { cardio.sorted { ($0.day, $0.id) > ($1.day, $1.id) } }

    /// Explicit retrospective save; prevent future entries and duplicate save IDs.
    mutating func addCardio(_ row: CardioSession, today: Int64) throws {
        guard row.isValid, (0...2_932_896).contains(today), row.day <= today,
              !cardio.contains(where: { $0.id == row.id }) else { throw GymCoreError.invalid("Invalid or duplicate cardio session") }
        var candidate = self; candidate.cardio.append(row); self = try candidate.validated()
    }

    /// Explicit edit with the same stable ID; no other cardio or strength record changes.
    mutating func editCardio(_ row: CardioSession, today: Int64) throws {
        guard row.isValid, (0...2_932_896).contains(today), row.day <= today,
              let index = cardio.firstIndex(where: { $0.id == row.id }) else { throw GymCoreError.invalid("Invalid or unknown cardio session") }
        var candidate = self; candidate.cardio[index] = row; self = try candidate.validated()
    }

    /// Calling UI must confirm deletion; only this explicit cardio ID can be removed.
    mutating func removeCardio(id: String) throws {
        guard let index = cardio.firstIndex(where: { $0.id == id }) else { throw GymCoreError.invalid("Unknown cardio session") }
        var candidate = self; candidate.cardio.remove(at: index); self = try candidate.validated()
    }

    func cardioSummary(from firstDay: Int64, through lastDay: Int64, modality: CardioModality? = nil) -> CardioSummary {
        let rows = cardio.filter { $0.day >= firstDay && $0.day <= lastDay && (modality == nil || $0.modality == modality) && $0.isValid }
        let distances = rows.compactMap(\.distanceMeters)
        return CardioSummary(sessionCount: rows.count, minutes: rows.reduce(0) { $0 + $1.minutes },
                             distanceRecordedSessionCount: distances.count,
                             recordedDistanceMeters: distances.isEmpty ? nil : distances.reduce(0, +))
    }
}

/// Separate user-requested text export. Not a backup format; no automatic file/network write.
public enum CardioCSV {
    public static func export(_ rows: [CardioSession]) throws -> String {
        guard rows.allSatisfy(\.isValid) else { throw GymCoreError.invalid("Cardio export") }
        var lines = ["id,date,modality,minutes,distance_m,intensity,note"]
        var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(secondsFromGMT: 0)!
        for row in rows.sorted(by: { ($0.day, $0.id) > ($1.day, $1.id) }) {
            let date = Date(timeIntervalSince1970: Double(row.day) * 86_400)
            let fields = utc.dateComponents([.year, .month, .day], from: date)
            guard let year = fields.year, let month = fields.month, let day = fields.day else { throw GymCoreError.invalid("Cardio date") }
            let iso = String(format: "%04d-%02d-%02d", year, month, day)
            let values = [row.id, iso, row.modality.rawValue, String(row.minutes), row.distanceMeters.map { String($0) } ?? "",
                          row.intensity.map { String($0) } ?? "", row.note]
            lines.append(values.map(cell).joined(separator: ","))
        }
        return lines.joined(separator: "\r\n") + "\r\n"
    }

    private static func cell(_ raw: String) -> String {
        // CSV spreadsheet formula defense for user-entered IDs/notes. The JSON backup remains exact.
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let potentialFormula = trimmed.first.map { "=+-@".contains($0) } ?? false
        let content = potentialFormula || raw.hasPrefix("\t") || raw.hasPrefix("\r") || raw.hasPrefix("\n") ? "'" + raw : raw
        return "\"" + content.replacingOccurrences(of: "\"", with: "\"\"") + "\""
    }
}
