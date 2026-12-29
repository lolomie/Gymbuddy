import Foundation

/// iOS core persistence format is versioned independently from Android's bare version-4 snapshot.
public enum GymBackup {
    public static let format = "gymos-ios-core"
    public static let version = 2
    public static let maxBytes = 20 * 1024 * 1024

    private struct Envelope: Codable {
        let format: String
        let version: Int
        let snapshot: GymSnapshot
    }

    private static let coreKeys: Set<String> = ["exercises", "plans", "days", "targets", "sessions", "moves", "sets", "goals", "light"]
    private static let androidUnsupported: Set<String> = ["settings", "logs", "profiles", "phases", "weeks", "weights", "schedule", "decisions"]
    private static let rowKeys: [String: Set<String>] = [
        "exercises": ["id", "name", "muscle", "gear", "note"],
        "plans": ["id", "name", "enabled"],
        "days": ["id", "plan", "name", "weekday", "minute"],
        "targets": ["id", "day", "exercise", "pos", "goal"],
        "sessions": ["id", "name", "start", "end", "note", "pause", "day", "active", "timerId", "timerStart"],
        "moves": ["id", "session", "exercise", "pos", "goal", "skipped"],
        "sets": ["id", "move", "pos", "kg", "reps", "rir", "kind", "confirmed"],
        "goals": ["id", "weekly"]
    ]
    private static let cardioKeys: Set<String> = ["id", "day", "modality", "minutes", "distanceMeters", "intensity", "note"]
    private static let targetKeys: Set<String> = ["count", "low", "high", "seconds", "step"]

    private static func checkSize(_ data: Data) throws {
        guard !data.isEmpty else { throw GymCoreError.corruptBackup }
        guard data.count <= maxBytes else { throw GymCoreError.backupTooLarge }
    }
    private static func object(_ data: Data) throws -> [String: Any] {
        try checkSize(data)
        guard let value = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { throw GymCoreError.corruptBackup }
        return value
    }
    private static func json(_ object: [String: Any]) throws -> Data {
        let data = try JSONSerialization.data(withJSONObject: object, options: [.sortedKeys, .withoutEscapingSlashes])
        try checkSize(data)
        return data
    }
    /// Android's Kotlin roundtrip compares JSON number spellings. Decimal fields
    /// must keep .0 for integral loads/steps, rather than Foundation's bare integer.
    private static func androidJSON(_ value: Any, key: String? = nil) throws -> String {
        if let object = value as? [String: Any] {
            let entries = try object.keys.sorted().map { key in
                guard let field = object[key] else { throw GymCoreError.corruptBackup }
                return try androidJSON(key) + ":" + androidJSON(field, key: key)
            }
            return "{" + entries.joined(separator: ",") + "}"
        }
        if let rows = value as? [Any] {
            return "[" + (try rows.map { try androidJSON($0) }).joined(separator: ",") + "]"
        }
        if (key == "kg" || key == "step"), let number = value as? NSNumber {
            let decimal = number.doubleValue
            guard decimal.isFinite else { throw GymCoreError.corruptBackup }
            return String(decimal)
        }
        let bytes = try JSONSerialization.data(withJSONObject: value, options: [.fragmentsAllowed, .withoutEscapingSlashes])
        guard let text = String(data: bytes, encoding: .utf8) else { throw GymCoreError.corruptBackup }
        return text
    }
    private static func encoder() -> JSONEncoder {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        return encoder
    }
    private static func checkCoreShape(_ object: [String: Any]) throws {
        guard Set(object.keys) == coreKeys else { throw GymCoreError.corruptBackup }
        for (field, keys) in rowKeys {
            guard let rows = object[field] as? [[String: Any]] else { throw GymCoreError.corruptBackup }
            for row in rows {
                guard Set(row.keys) == keys else { throw GymCoreError.corruptBackup }
                if field == "targets" || field == "moves" {
                    guard let goal = row["goal"] as? [String: Any], Set(goal.keys) == targetKeys else { throw GymCoreError.corruptBackup }
                }
            }
        }
    }

    private static func checkNativeShape(_ object: [String: Any], schema: Int) throws {
        if schema == 1 { try checkCoreShape(object); return }
        guard Set(object.keys) == coreKeys.union(["cardio"]), let cardio = object["cardio"] as? [[String: Any]],
              cardio.allSatisfy({ Set($0.keys) == cardioKeys }) else { throw GymCoreError.corruptBackup }
        try checkCoreShape(object.filter { coreKeys.contains($0.key) })
    }

    public static func encode(_ snapshot: GymSnapshot) throws -> Data {
        let value = try snapshot.validated()
        let data = try encoder().encode(Envelope(format: format, version: version, snapshot: value))
        try checkSize(data)
        guard try decode(data) == value else { throw GymCoreError.corruptBackup }
        return data
    }

    public static func decode(_ data: Data) throws -> GymSnapshot {
        let value = try object(data)
        guard Set(value.keys) == ["format", "version", "snapshot"], value["format"] as? String == format else {
            throw GymCoreError.incompatibleFormat
        }
        guard let schema = value["version"] as? Int else { throw GymCoreError.corruptBackup }
        guard schema == 1 || schema == version else { throw GymCoreError.unsupportedVersion(schema) }
        guard let snapshot = value["snapshot"] as? [String: Any] else { throw GymCoreError.corruptBackup }
        try checkNativeShape(snapshot, schema: schema)
        let envelope = try JSONDecoder().decode(Envelope.self, from: data)
        guard envelope.version == schema && envelope.format == format else { throw GymCoreError.incompatibleFormat }
        return try envelope.snapshot.validated()
    }

    /// Accept bare Android v4 only when all not-yet-implemented sections are empty.
    /// Reject (never silently omit) additional user profile/weight/coach/settings/history metadata.
    public static func importAndroidV4(_ data: Data) throws -> GymSnapshot {
        let value = try object(data)
        guard let schema = value["version"] as? Int else { throw GymCoreError.incompatibleFormat }
        guard schema == 4 else { throw GymCoreError.unsupportedVersion(schema) }
        let required = coreKeys.union(androidUnsupported).union(["version"])
        let actual = Set(value.keys)
        guard required.isSubset(of: actual), actual.isSubset(of: required.union(["planUndo"])) else {
            throw GymCoreError.corruptBackup
        }
        var unsupported: [String] = []
        for field in androidUnsupported.union(["planUndo"]).sorted() where value[field] != nil {
            guard let rows = value[field] as? [Any] else { throw GymCoreError.corruptBackup }
            if !rows.isEmpty { unsupported.append(field) }
        }
        guard unsupported.isEmpty else { throw GymCoreError.unsupportedAndroidData(unsupported) }
        let core = value.filter { coreKeys.contains($0.key) }
        try checkCoreShape(core)
        return try JSONDecoder().decode(GymSnapshot.self, from: json(core)).validated()
    }

    /// Export the Android-compatible training core, not a complete Android backup parity claim.
    public static func exportAndroidV4(_ snapshot: GymSnapshot) throws -> Data {
        let value = try snapshot.validated()
        guard value.cardio.isEmpty else { throw GymCoreError.unsupportedAndroidData(["cardio"]) }
        var raw = try object(encoder().encode(value))
        raw.removeValue(forKey: "cardio") // Android v4 cannot represent these records.
        raw["version"] = 4
        for field in androidUnsupported { raw[field] = [] as [Any] }
        let data = Data(try androidJSON(raw).utf8)
        try checkSize(data)
        guard try importAndroidV4(data) == value else { throw GymCoreError.corruptBackup }
        return data
    }
}
