import Foundation

public enum GymCatalog {
    /// Generated from the Android stable catalog at the pinned project revision.
    /// No network and no random IDs for built-in exercises.
    public static func bundled() throws -> [Exercise] {
        guard let url = Bundle.module.url(forResource: "exercises", withExtension: "json") else { throw GymCoreError.corruptBackup }
        let data = try Data(contentsOf: url)
        let exercises = try JSONDecoder().decode([Exercise].self, from: data)
        return try GymSnapshot(exercises: exercises).validated().exercises
    }
}
