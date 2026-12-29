import Foundation

public enum GymCoreError: Error, Equatable, Sendable {
    case invalid(String)
    case unsupportedVersion(Int)
    case unsupportedAndroidData([String])
    case backupTooLarge
    case incompatibleFormat
    case corruptBackup
}

private func validID(_ value: String) -> Bool {
    !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && value.utf8.count <= 256
}
private func nonblank(_ value: String) -> Bool { !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
private func unique<T: Hashable>(_ values: [T]) -> Bool { Set(values).count == values.count }
private struct Position: Hashable { let parent: String; let index: Int }

public extension GymSnapshot {
    /// Validate complete transactions before making any local persistence changes.
    func validated() throws -> GymSnapshot {
        for ids in [exercises.map(\.id), plans.map(\.id), days.map(\.id), targets.map(\.id),
                    sessions.map(\.id), moves.map(\.id), sets.map(\.id), cardio.map(\.id)] {
            guard unique(ids) && ids.allSatisfy(validID) else { throw GymCoreError.invalid("Duplicate or invalid stable ID") }
        }
        let exerciseIDs = Set(exercises.map(\.id))
        let planIDs = Set(plans.map(\.id))
        let dayIDs = Set(days.map(\.id))
        let sessionByID = Dictionary(uniqueKeysWithValues: sessions.map { ($0.id, $0) })
        let moveByID = Dictionary(uniqueKeysWithValues: moves.map { ($0.id, $0) })
        guard exercises.allSatisfy({ nonblank($0.name) && Exercise.muscles.contains($0.muscle) && Exercise.gearTypes.contains($0.gear) }) else {
            throw GymCoreError.invalid("Exercise")
        }
        guard plans.allSatisfy({ nonblank($0.name) }),
              Set(days.map(\.plan)) == planIDs,
              Set(targets.map(\.day)) == dayIDs,
              days.allSatisfy({ nonblank($0.name) && (1...7).contains($0.weekday) && planIDs.contains($0.plan) &&
                                  ($0.minute.map { (0...1439).contains($0) } ?? true) }),
              targets.allSatisfy({ dayIDs.contains($0.day) && exerciseIDs.contains($0.exercise) && $0.pos >= 0 && $0.goal.isValid }),
              unique(targets.map({ Position(parent: $0.day, index: $0.pos) })) else {
            throw GymCoreError.invalid("Plan references or targets")
        }
        guard sessions.filter({ $0.end == nil }).count <= 1,
              sessions.allSatisfy({ session in
                  guard nonblank(session.name), session.start > 0, session.pause >= 0 else { return false }
                  if let end = session.end { return session.active == nil && end >= session.start }
                  return session.active == 1
              }) else { throw GymCoreError.invalid("Session state") }
        guard moves.allSatisfy({ sessionByID[$0.session] != nil && exerciseIDs.contains($0.exercise) && $0.pos >= 0 && $0.goal.isValid }),
              unique(moves.map({ Position(parent: $0.session, index: $0.pos) })) else {
            throw GymCoreError.invalid("Session exercise references or positions")
        }
        guard unique(sets.map({ Position(parent: $0.move, index: $0.pos) })),
              sets.allSatisfy({ row in
                  guard row.isValid, let move = moveByID[row.move], let session = sessionByID[move.session] else { return false }
                  return row.confirmed ? !move.skipped : session.end == nil
              }) else { throw GymCoreError.invalid("Set reference, state or values") }
        let confirmedSessions = Set(sets.filter(\.confirmed).compactMap { moveByID[$0.move]?.session })
        guard sessions.allSatisfy({ $0.end == nil || confirmedSessions.contains($0.id) }) else {
            throw GymCoreError.invalid("Completed session without confirmed set")
        }
        guard goals.count <= 1 && goals.allSatisfy({ $0.id == 1 && (1...14).contains($0.weekly) }) else {
            throw GymCoreError.invalid("Weekly goal")
        }
        guard cardio.allSatisfy(\.isValid) else { throw GymCoreError.invalid("Cardio session") }
        return self
    }
}
