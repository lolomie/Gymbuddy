import Foundation

/// All state and writes are serialized. No cloud synchronization, user accounts or networking.
public actor GymStore {
    private let file: URL
    private var current: GymSnapshot

    /// Caller supplies an app-private directory, or disposable test directory.
    /// Existing damaged data is never replaced with an empty snapshot.
    public init(directory: URL, initial: GymSnapshot = GymSnapshot()) throws {
        guard directory.isFileURL else { throw GymCoreError.incompatibleFormat }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let destination = directory.appendingPathComponent("gym-core-v1.json", isDirectory: false)
        self.file = destination
        if FileManager.default.fileExists(atPath: destination.path) {
            self.current = try GymBackup.decode(Self.boundedRead(destination))
        } else {
            let validated = try initial.validated()
            try Self.persist(validated, to: destination)
            self.current = validated
        }
    }

    /// Production local vault is not included in automatic iCloud backup.
    /// Explicit user-exported backup files can be moved by the user.
    public static func openDefault() throws -> GymStore {
        let root = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                              appropriateFor: nil, create: true)
        var directory = root.appendingPathComponent("GymOSCore", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        #if os(iOS) || os(macOS)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try directory.setResourceValues(values)
        #endif
        return try GymStore(directory: directory, initial: GymSnapshot(exercises: GymCatalog.bundled()))
    }

    public func snapshot() -> GymSnapshot { current }

    /// Full replacement only after caller's explicit confirmation when importing external files.
    public func replace(with value: GymSnapshot) throws {
        let next = try value.validated()
        try Self.persist(next, to: file)
        current = next
    }

    /// A failed mutation, validation or atomic write leaves the previous in-memory snapshot intact.
    public func update(_ mutation: @Sendable (inout GymSnapshot) throws -> Void) throws {
        var next = current
        try mutation(&next)
        try replace(with: next)
    }

    public func exportNativeBackup() throws -> Data { try GymBackup.encode(current) }
    public func restoreNativeBackup(_ data: Data) throws { try replace(with: GymBackup.decode(data)) }
    public func exportAndroidTrainingCore() throws -> Data { try GymBackup.exportAndroidV4(current) }
    public func restoreAndroidTrainingCore(_ data: Data) throws { try replace(with: GymBackup.importAndroidV4(data)) }

    private static func boundedRead(_ url: URL) throws -> Data {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var result = Data()
        while let chunk = try handle.read(upToCount: 64 * 1024), !chunk.isEmpty {
            guard result.count <= GymBackup.maxBytes - chunk.count else { throw GymCoreError.backupTooLarge }
            result.append(chunk)
        }
        return result
    }

    private static func persist(_ snapshot: GymSnapshot, to url: URL) throws {
        // Encode AND validate the full roundtrip before touching the destination.
        let data = try GymBackup.encode(snapshot)
        #if os(iOS)
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        #else
        try data.write(to: url, options: [.atomic])
        #endif
    }
}
