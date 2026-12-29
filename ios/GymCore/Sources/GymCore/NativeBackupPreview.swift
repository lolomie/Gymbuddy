import Foundation

/// Counts from a completely validated native backup. No persistence or data change occurs here.
public struct NativeBackupCounts: Equatable, Sendable {
    public let completedWorkouts: Int
    public let confirmedSets: Int
    public let exercises: Int
    public let plans: Int
    public let cardioSessions: Int
    public let containsActiveWorkout: Bool

    public init(_ snapshot: GymSnapshot) {
        completedWorkouts = snapshot.sessions.filter { $0.end != nil }.count
        confirmedSets = snapshot.sets.filter(\.confirmed).count
        exercises = snapshot.exercises.count
        plans = snapshot.plans.count
        cardioSessions = snapshot.cardio.count
        containsActiveWorkout = snapshot.live != nil
    }
}

/// A reviewed native backup stays immutable in memory until the UI explicitly confirms replacement.
public struct NativeBackupPreview: Sendable {
    public let snapshot: GymSnapshot
    public let counts: NativeBackupCounts

    public init(data: Data) throws {
        try Task.checkCancellation()
        let validated = try GymBackup.decode(data)
        try Task.checkCancellation()
        snapshot = validated
        counts = NativeBackupCounts(validated)
    }

    /// The caller must be authorized to read the selected file (on iOS, security scope and
    /// coordination are handled by the file-picker UI). Reject remote and non-regular URLs.
    /// Read bounded chunks to avoid allocating a foreign oversized document into memory.
    public static func read(from file: URL) throws -> NativeBackupPreview {
        try Task.checkCancellation()
        guard file.isFileURL else { throw GymCoreError.incompatibleFormat }
        let values = try file.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey])
        guard values.isRegularFile == true else { throw GymCoreError.incompatibleFormat }
        if let size = values.fileSize, size > GymBackup.maxBytes { throw GymCoreError.backupTooLarge }
        let handle = try FileHandle(forReadingFrom: file)
        defer { try? handle.close() }
        var bytes = Data()
        while true {
            try Task.checkCancellation()
            guard let chunk = try handle.read(upToCount: 64 * 1024), !chunk.isEmpty else { break }
            guard bytes.count <= GymBackup.maxBytes - chunk.count else { throw GymCoreError.backupTooLarge }
            bytes.append(chunk)
        }
        try Task.checkCancellation()
        return try NativeBackupPreview(data: bytes)
    }
}
