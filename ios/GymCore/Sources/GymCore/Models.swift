import Foundation

/// New local IDs are UUIDs; existing Android catalog/custom IDs must never be regenerated.
public func gymID() -> String { UUID().uuidString.lowercased() }
public func epochMilliseconds(_ date: Date = Date()) -> Int64 {
    Int64((date.timeIntervalSince1970 * 1000).rounded(.down))
}

public enum SetKind: String, Codable, CaseIterable, Sendable {
    case work = "Arbeit"
    case warmup = "Warm-up"
    case drop = "Dropsatz"
    case superset = "Supersatz"
}

public struct Target: Codable, Equatable, Sendable {
    public var count: Int
    public var low: Int
    public var high: Int
    public var seconds: Int
    public var step: Double

    public init(count: Int = 3, low: Int = 8, high: Int = 12, seconds: Int = 90, step: Double = 2.5) {
        self.count = count; self.low = low; self.high = high; self.seconds = seconds; self.step = step
    }

    public var isValid: Bool {
        (1...30).contains(count) && (1...200).contains(low) && high >= low && high <= 200 &&
        (0...1800).contains(seconds) && step.isFinite && (0.01...100).contains(step)
    }
}

public struct Exercise: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var name: String
    public var muscle: String
    public var gear: String
    public var note: String

    public init(name: String, muscle: String, gear: String, note: String = "", id: String = gymID()) {
        self.id = id; self.name = name; self.muscle = muscle; self.gear = gear; self.note = note
    }
    public var label: String { "\(name) · \(gear)" }
    public static let muscles = ["Brust", "Rücken", "Schultern", "Bizeps", "Trizeps", "Quadrizeps", "Beinbeuger", "Gesäß", "Waden", "Bauch"]
    public static let gearTypes = ["Langhantel", "Kurzhanteln", "Maschine", "Kabelzug", "Körpergewicht", "Unterstützt"]
}

public struct WorkoutPlan: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var name: String
    public var enabled: Bool?
    public init(name: String, id: String = gymID(), enabled: Bool? = nil) {
        self.id = id; self.name = name; self.enabled = enabled
    }
    // Explicit null required by Android v4's lossless exported schema.
    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id); try c.encode(name, forKey: .name); try c.encode(enabled, forKey: .enabled)
    }
}

public struct WorkoutPlanDay: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var plan: String
    public var name: String
    /// ISO weekday, Monday 1 through Sunday 7.
    public var weekday: Int
    public var minute: Int?
    public init(plan: String, name: String, weekday: Int, id: String = gymID(), minute: Int? = nil) {
        self.id = id; self.plan = plan; self.name = name; self.weekday = weekday; self.minute = minute
    }
    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id); try c.encode(plan, forKey: .plan); try c.encode(name, forKey: .name)
        try c.encode(weekday, forKey: .weekday); try c.encode(minute, forKey: .minute)
    }
}

public struct WorkoutPlanExercise: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var day: String
    public var exercise: String
    public var pos: Int
    public var goal: Target
    public init(day: String, exercise: String, pos: Int, goal: Target = Target(), id: String = gymID()) {
        self.id = id; self.day = day; self.exercise = exercise; self.pos = pos; self.goal = goal
    }
}

public struct WorkoutSession: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var name: String
    public var start: Int64
    public var end: Int64?
    public var note: String
    public var pause: Int64
    public var day: String?
    /// Android's unique active marker: 1 for an unfinished session, null after finish.
    public var active: Int?
    public var timerId: String?
    public var timerStart: Int64?

    public init(name: String, start: Int64 = epochMilliseconds(), end: Int64? = nil, note: String = "",
                pause: Int64 = 0, day: String? = nil, id: String = gymID(), timerId: String? = nil, timerStart: Int64? = nil) {
        self.id = id; self.name = name; self.start = start; self.end = end; self.note = note
        self.pause = pause; self.day = day; self.active = end == nil ? 1 : nil
        self.timerId = timerId; self.timerStart = timerStart
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id); try c.encode(name, forKey: .name); try c.encode(start, forKey: .start)
        try c.encode(end, forKey: .end); try c.encode(note, forKey: .note); try c.encode(pause, forKey: .pause)
        try c.encode(day, forKey: .day); try c.encode(active, forKey: .active)
        try c.encode(timerId, forKey: .timerId); try c.encode(timerStart, forKey: .timerStart)
    }
}

public struct WorkoutSessionExercise: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var session: String
    public var exercise: String
    public var pos: Int
    public var goal: Target
    public var skipped: Bool
    public init(session: String, exercise: String, pos: Int, goal: Target = Target(), skipped: Bool = false, id: String = gymID()) {
        self.id = id; self.session = session; self.exercise = exercise; self.pos = pos; self.goal = goal; self.skipped = skipped
    }
}

public struct WorkoutSet: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var move: String
    public var pos: Int
    public var kg: Double
    public var reps: Int
    public var rir: Int?
    public var kind: SetKind
    public var confirmed: Bool
    public init(move: String, pos: Int, kg: Double, reps: Int, rir: Int? = nil,
                kind: SetKind = .work, confirmed: Bool = false, id: String = gymID()) {
        self.id = id; self.move = move; self.pos = pos; self.kg = kg; self.reps = reps
        self.rir = rir; self.kind = kind; self.confirmed = confirmed
    }
    public var isValid: Bool {
        pos >= 0 && kg.isFinite && ((0.01...3000).contains(kg) || (!confirmed && kg == 0)) &&
        (1...500).contains(reps) && (rir.map { (0...10).contains($0) } ?? true)
    }
    public var isWorking: Bool { isValid && confirmed && kind != .warmup }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id); try c.encode(move, forKey: .move); try c.encode(pos, forKey: .pos)
        try c.encode(kg, forKey: .kg); try c.encode(reps, forKey: .reps); try c.encode(rir, forKey: .rir)
        try c.encode(kind, forKey: .kind); try c.encode(confirmed, forKey: .confirmed)
    }
}

public struct UserGoal: Codable, Equatable, Sendable {
    public var weekly: Int
    public let id: Int
    public init(weekly: Int = 3) { self.weekly = weekly; self.id = 1 }
}

public struct GymSnapshot: Codable, Equatable, Sendable {
    public var exercises: [Exercise]
    public var plans: [WorkoutPlan]
    public var days: [WorkoutPlanDay]
    public var targets: [WorkoutPlanExercise]
    public var sessions: [WorkoutSession]
    public var moves: [WorkoutSessionExercise]
    public var sets: [WorkoutSet]
    public var goals: [UserGoal]
    public var light: Bool
    public var cardio: [CardioSession]

    public init(exercises: [Exercise] = [], plans: [WorkoutPlan] = [], days: [WorkoutPlanDay] = [],
                targets: [WorkoutPlanExercise] = [], sessions: [WorkoutSession] = [], moves: [WorkoutSessionExercise] = [],
                sets: [WorkoutSet] = [], goals: [UserGoal] = [], light: Bool = false, cardio: [CardioSession] = []) {
        self.exercises = exercises; self.plans = plans; self.days = days; self.targets = targets
        self.sessions = sessions; self.moves = moves; self.sets = sets; self.goals = goals; self.light = light; self.cardio = cardio
    }

    // Existing v1 native snapshots and Android v4 training-core imports have no cardio field.
    // GymBackup verifies the exact version-specific shape before decoding.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.exercises = try c.decode([Exercise].self, forKey: .exercises)
        self.plans = try c.decode([WorkoutPlan].self, forKey: .plans)
        self.days = try c.decode([WorkoutPlanDay].self, forKey: .days)
        self.targets = try c.decode([WorkoutPlanExercise].self, forKey: .targets)
        self.sessions = try c.decode([WorkoutSession].self, forKey: .sessions)
        self.moves = try c.decode([WorkoutSessionExercise].self, forKey: .moves)
        self.sets = try c.decode([WorkoutSet].self, forKey: .sets)
        self.goals = try c.decode([UserGoal].self, forKey: .goals)
        self.light = try c.decode(Bool.self, forKey: .light)
        self.cardio = try c.decodeIfPresent([CardioSession].self, forKey: .cardio) ?? []
    }

    public var live: WorkoutSession? { sessions.first { $0.end == nil } }
    public var history: [WorkoutSession] {
        sessions.filter { $0.end != nil }.sorted { ($0.start, $0.id) > ($1.start, $1.id) }
    }
    public var weekly: Int { goals.first?.weekly ?? 3 }
    public func exercise(_ id: String) -> Exercise? { exercises.first { $0.id == id } }
    public func movesOf(_ sessionID: String) -> [WorkoutSessionExercise] {
        moves.filter { $0.session == sessionID }.sorted { $0.pos < $1.pos }
    }
    public func setsOf(_ moveID: String) -> [WorkoutSet] {
        sets.filter { $0.move == moveID }.sorted { $0.pos < $1.pos }
    }
    public func targetsOf(_ dayID: String) -> [WorkoutPlanExercise] {
        targets.filter { $0.day == dayID }.sorted { $0.pos < $1.pos }
    }
}
