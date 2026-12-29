import Foundation

/// Editable value-only preview; never writes training data on construction.
public struct PlanMoveDraft: Equatable, Sendable {
    public var exerciseID: String
    public var target: Target
    public init(exerciseID: String, target: Target = Target()) {
        self.exerciseID = exerciseID; self.target = target
    }
}

public struct PlanDayDraft: Equatable, Sendable {
    public var name: String
    /// ISO weekday (Monday = 1), optional local wall-clock minute (0...1439).
    public var weekday: Int
    public var minute: Int?
    public var exercises: [PlanMoveDraft]
    public init(name: String, weekday: Int, minute: Int? = nil, exercises: [PlanMoveDraft]) {
        self.name = name; self.weekday = weekday; self.minute = minute; self.exercises = exercises
    }
}

public struct TrainingPlanDraft: Equatable, Sendable {
    /// Stable save identity: a repeated save cannot overwrite or silently duplicate a plan.
    public let id: String
    public var name: String
    public var days: [PlanDayDraft]
    public init(name: String, days: [PlanDayDraft]) {
        self.id = gymID(); self.name = name; self.days = days
    }
    public func duplicate() -> Self { Self(name: name, days: days) }
}

public struct ScheduledPlanDay: Equatable, Sendable {
    /// Local Gregorian date represented by start-of-day in the supplied time zone.
    public let date: Date
    public let plan: WorkoutPlan
    public let day: WorkoutPlanDay
}

private func validPlanText(_ value: String) -> Bool {
    !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && value.utf16.count <= 100 &&
    value.unicodeScalars.allSatisfy { !($0.value <= 0x1F || (0x7F...0x9F).contains($0.value)) }
}

private func normalizedPlanText(_ value: String) -> String {
    value.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ").lowercased()
}

public extension GymSnapshot {
    /// Validate Android plan-v1 bounds and exact existing exercise IDs before a preview can be saved.
    /// Imported or generated name/gear guesses must be resolved by a user before entering this API.
    func validatePlanDraft(_ draft: TrainingPlanDraft) throws {
        guard validPlanText(draft.name), (1...14).contains(draft.days.count) else {
            throw GymCoreError.invalid("Plan name or number of days")
        }
        let knownExercises = Set(exercises.map(\.id))
        var namedDays = Set<String>()
        for day in draft.days {
            let key = "\(day.weekday):\(normalizedPlanText(day.name))"
            guard validPlanText(day.name), (1...7).contains(day.weekday),
                  day.minute.map({ (0...1439).contains($0) }) ?? true,
                  (1...32).contains(day.exercises.count), namedDays.insert(key).inserted else {
                throw GymCoreError.invalid("Invalid or duplicate plan day")
            }
            var moves = Set<String>()
            for move in day.exercises {
                guard validPlanText(move.exerciseID), knownExercises.contains(move.exerciseID),
                      move.target.isValid, moves.insert(move.exerciseID).inserted else {
                    throw GymCoreError.invalid("Invalid, duplicate or unresolved plan exercise")
                }
            }
        }
    }

    /// Explicit save as a NEW inactive plan. Keep existing plans, snapshots, sets and history unchanged.
    /// Store through GymStore.update for atomic persistence and rollback on failure.
    @discardableResult
    mutating func saveNewInactivePlan(_ draft: TrainingPlanDraft) throws -> String {
        try validatePlanDraft(draft)
        guard !plans.contains(where: { $0.id == draft.id }) else {
            throw GymCoreError.invalid("Draft already saved; duplicate explicitly to create another plan")
        }
        var candidate = self
        candidate.plans.append(WorkoutPlan(name: draft.name.trimmingCharacters(in: .whitespacesAndNewlines),
                                           id: draft.id, enabled: false))
        for entry in draft.days {
            let day = WorkoutPlanDay(plan: draft.id, name: entry.name.trimmingCharacters(in: .whitespacesAndNewlines),
                                     weekday: entry.weekday, minute: entry.minute)
            candidate.days.append(day)
            for (position, exercise) in entry.exercises.enumerated() {
                candidate.targets.append(WorkoutPlanExercise(day: day.id, exercise: exercise.exerciseID,
                                                              pos: position, goal: exercise.target))
            }
        }
        self = try candidate.validated()
        return draft.id
    }

    /// Editable independent copy, never a reference that can change the existing plan.
    func newDraftCopy(of planID: String) throws -> TrainingPlanDraft {
        guard let plan = plans.first(where: { $0.id == planID }) else { throw GymCoreError.invalid("Unknown plan") }
        let draft = TrainingPlanDraft(name: plan.name, days: days.filter { $0.plan == planID }.map { day in
            PlanDayDraft(name: day.name, weekday: day.weekday, minute: day.minute,
                         exercises: targetsOf(day.id).map { PlanMoveDraft(exerciseID: $0.exercise, target: $0.goal) })
        })
        try validatePlanDraft(draft)
        return draft
    }

    /// Activation is a separate explicit action. Other plans and already-created session copies remain unchanged.
    mutating func setPlanEnabled(_ planID: String, enabled: Bool) throws {
        guard let index = plans.firstIndex(where: { $0.id == planID }) else { throw GymCoreError.invalid("Unknown plan") }
        var candidate = self
        candidate.plans[index].enabled = enabled
        self = try candidate.validated()
    }

    /// Matches Android activeDays: legacy nil means enabled, false means inactive.
    var activePlanDays: [WorkoutPlanDay] {
        let active = Set(plans.filter { $0.enabled != false }.map(\.id))
        return days.filter { active.contains($0.plan) }
    }

    /// Due plan days in existing stable order, excluding days completed on the same local calendar date.
    /// A planned hour remains a local minute, not a notification or UTC instant; no background scheduling.
    func scheduledPlanDays(on date: Date, timeZone: TimeZone = .current) -> [ScheduledPlanDay] {
        guard date.timeIntervalSince1970.isFinite else { return [] }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let localStart = calendar.startOfDay(for: date)
        let weekday = ((calendar.component(.weekday, from: localStart) + 5) % 7) + 1
        let completed = Set(history.compactMap { session -> String? in
            let start = Date(timeIntervalSince1970: Double(session.start) / 1000)
            return calendar.isDate(start, inSameDayAs: localStart) ? session.day : nil
        })
        return activePlanDays.compactMap { day in
            guard day.weekday == weekday, !completed.contains(day.id),
                  let plan = plans.first(where: { $0.id == day.plan }) else { return nil }
            return ScheduledPlanDay(date: localStart, plan: plan, day: day)
        }
    }

    /// Today then up to seven further local days (as Android Analysis.next); DST-safe calendar arithmetic.
    func nextScheduledWorkout(from date: Date, timeZone: TimeZone = .current) -> ScheduledPlanDay? {
        guard date.timeIntervalSince1970.isFinite else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let start = calendar.startOfDay(for: date)
        for offset in 0...7 {
            guard let next = calendar.date(byAdding: .day, value: offset, to: start) else { continue }
            if let due = scheduledPlanDays(on: next, timeZone: timeZone).first { return due }
        }
        return nil
    }

    /// User-confirmed start for a due active plan day, never called automatically by schedule queries.
    /// Existing manual free/plan workout API remains unchanged for intentional off-schedule training.
    @discardableResult
    mutating func startScheduledWorkout(dayID: String, at now: Int64 = epochMilliseconds(),
                                        timeZone: TimeZone = .current) throws -> String {
        let date = Date(timeIntervalSince1970: Double(now) / 1000)
        guard scheduledPlanDays(on: date, timeZone: timeZone).contains(where: { $0.day.id == dayID }) else {
            throw GymCoreError.invalid("Plan day is not due or is inactive")
        }
        return try startWorkout(dayID: dayID, at: now)
    }
}
