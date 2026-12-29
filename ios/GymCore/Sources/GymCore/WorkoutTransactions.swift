import Foundation

/// Value-level transactions intended for GymStore.update. No suggestions are confirmed automatically.
public extension GymSnapshot {
    @discardableResult
    mutating func startWorkout(name: String = "Freies Training", dayID: String? = nil,
                               at start: Int64 = epochMilliseconds()) throws -> String {
        guard live == nil else { throw GymCoreError.invalid("Workout already active") }
        var candidate = self
        let day = dayID.flatMap { id in candidate.days.first { $0.id == id } }
        if dayID != nil && day == nil { throw GymCoreError.invalid("Unknown plan day") }
        let session = WorkoutSession(name: day?.name ?? name, start: start, day: dayID)
        candidate.sessions.append(session)
        if let day = day {
            for target in candidate.targetsOf(day.id) {
                try candidate.addWorkoutExercise(sessionID: session.id, exerciseID: target.exercise, goal: target.goal)
            }
        }
        self = try candidate.validated()
        return session.id
    }

    @discardableResult
    mutating func addWorkoutExercise(sessionID: String, exerciseID: String, goal: Target = Target()) throws -> String {
        guard live?.id == sessionID, exercise(exerciseID) != nil, goal.isValid else {
            throw GymCoreError.invalid("Exercise cannot be added to this workout")
        }
        var candidate = self
        let last = candidate.movesOf(sessionID).last?.pos ?? -1
        guard last < Int.max else { throw GymCoreError.invalid("Position overflow") }
        let move = WorkoutSessionExercise(session: sessionID, exercise: exerciseID, pos: last + 1, goal: goal)
        candidate.moves.append(move)
        for pos in 0..<goal.count {
            candidate.sets.append(WorkoutSet(move: move.id, pos: pos, kg: 0, reps: goal.low))
        }
        self = try candidate.validated()
        return move.id
    }

    mutating func confirmWorkoutSet(id: String, kg: Double, reps: Int, rir: Int? = nil,
                                   at now: Int64 = epochMilliseconds()) throws {
        guard let index = sets.firstIndex(where: { $0.id == id }),
              let move = moves.first(where: { $0.id == sets[index].move && !$0.skipped }),
              let sessionIndex = sessions.firstIndex(where: { $0.id == move.session && $0.end == nil }),
              now >= sessions[sessionIndex].start else { throw GymCoreError.invalid("Set is not in the active workout") }
        var candidate = self
        let old = candidate.sets[index]
        candidate.sets[index].kg = kg
        candidate.sets[index].reps = reps
        candidate.sets[index].rir = rir
        candidate.sets[index].confirmed = true
        guard candidate.sets[index].isValid else { throw GymCoreError.invalid("Workout set values") }
        if !old.confirmed {
            let seconds = (move.goal.seconds == 0 || old.kind == .superset) ? 0 : Int64(move.goal.seconds)
            guard now <= Int64.max - seconds * 1000 else { throw GymCoreError.invalid("Timer overflow") }
            candidate.sessions[sessionIndex].pause = seconds == 0 ? 0 : now + seconds * 1000
            candidate.sessions[sessionIndex].timerId = gymID()
            candidate.sessions[sessionIndex].timerStart = now
            for i in candidate.sets.indices where candidate.sets[i].move == move.id &&
                !candidate.sets[i].confirmed && candidate.sets[i].pos > old.pos && candidate.sets[i].kg == 0 {
                candidate.sets[i].kg = kg
                candidate.sets[i].reps = reps
            }
        }
        self = try candidate.validated()
    }

    mutating func finishWorkout(at now: Int64 = epochMilliseconds()) throws {
        guard let active = live, let index = sessions.firstIndex(where: { $0.id == active.id }),
              now >= active.start else { throw GymCoreError.invalid("No active workout") }
        let moveIDs = Set(movesOf(active.id).map(\.id))
        guard sets.contains(where: { moveIDs.contains($0.move) && $0.confirmed }) else {
            throw GymCoreError.invalid("Confirm at least one set before finishing")
        }
        var candidate = self
        candidate.sets.removeAll { moveIDs.contains($0.move) && !$0.confirmed }
        candidate.sessions[index].end = now
        candidate.sessions[index].active = nil
        candidate.sessions[index].pause = 0
        candidate.sessions[index].timerId = nil
        candidate.sessions[index].timerStart = nil
        self = try candidate.validated()
    }
}
