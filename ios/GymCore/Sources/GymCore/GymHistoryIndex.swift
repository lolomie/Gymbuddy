import Foundation

/// Ephemeral read projection. Build once per committed snapshot off the UI actor.
/// Never persisted; the validated GymSnapshot and backup remain authoritative.
public struct GymHistoryIndex: Sendable {
    public let history: [WorkoutSession]
    private let completed: [String: WorkoutSession]
    private let exercises: [String: Exercise]
    private let moves: [String: [WorkoutSessionExercise]]
    private let sets: [String: [WorkoutSet]]
    private let volumes: [String: Double]

    public init(_ snapshot: GymSnapshot) {
        history = snapshot.history
        completed = Dictionary(history.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        exercises = Dictionary(snapshot.exercises.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        moves = Dictionary(grouping: snapshot.moves, by: \.session).mapValues { $0.sorted { $0.pos < $1.pos } }
        sets = Dictionary(grouping: snapshot.sets, by: \.move).mapValues { $0.sorted { $0.pos < $1.pos } }
        let included = Dictionary(snapshot.moves.filter { !$0.skipped }.map { ($0.id, $0.session) }, uniquingKeysWith: { first, _ in first })
        var totals: [String: Double] = [:]
        for row in snapshot.sets where row.isWorking {
            guard let id = included[row.move], completed[id] != nil else { continue }
            totals[id, default: 0] += row.kg * Double(row.reps)
        }
        volumes = totals
    }

    public func completedSession(_ id: String) -> WorkoutSession? { completed[id] }
    public func exercise(_ id: String) -> Exercise? { exercises[id] }
    public func movesOf(_ id: String) -> [WorkoutSessionExercise] { moves[id] ?? [] }
    public func setsOf(_ id: String) -> [WorkoutSet] { sets[id] ?? [] }
    public func completedVolume(_ id: String) -> Double { volumes[id] ?? 0 }
    public func page(offset: Int, limit: Int = 20) -> [WorkoutSession] {
        guard offset >= 0, offset < history.count, limit > 0 else { return [] }
        return Array(history[offset..<(offset + min(100, limit, history.count - offset))])
    }
}
