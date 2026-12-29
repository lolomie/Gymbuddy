import Foundation

public enum GymMetrics {
    /// Matches Android Analysis.kt: confirmed non-warmup work, drops and supersets.
    public static func volume(_ rows: [WorkoutSet]) -> Double {
        rows.filter(\.isWorking).reduce(0) { $0 + $1.kg * Double($1.reps) }
    }

    /// Epley estimate, only confirmed non-warmup rows and 1...12 repetitions.
    /// A single rep reports measured load; longer sets intentionally return nil.
    public static func estimated1RM(_ row: WorkoutSet) -> Double? {
        guard row.isWorking, (1...12).contains(row.reps) else { return nil }
        return row.reps == 1 ? row.kg : row.kg * (1 + Double(row.reps) / 30)
    }

    /// Completed sessions only, and skipped movements never enter historical metrics.
    public static func completedSessionVolume(_ snapshot: GymSnapshot, sessionID: String) -> Double {
        guard snapshot.history.contains(where: { $0.id == sessionID }) else { return 0 }
        let included = Set(snapshot.movesOf(sessionID).filter { !$0.skipped }.map(\.id))
        return volume(snapshot.sets.filter { included.contains($0.move) })
    }

    public static func bestEstimated1RM(_ snapshot: GymSnapshot, exerciseID: String) -> Double? {
        let completedIDs = Set(snapshot.history.map(\.id))
        let included = Set(snapshot.moves.filter { !$0.skipped && $0.exercise == exerciseID && completedIDs.contains($0.session) }.map(\.id))
        return snapshot.sets.filter { included.contains($0.move) }.compactMap { estimated1RM($0) }.max()
    }
}
