import Foundation

/// Bundled editorial information only. No model, network, account, or training-store dependency.
public enum CoachKnowledgeLanguage: Equatable, Sendable { case de, en }

public enum CoachKnowledgeSource: String, CaseIterable, Sendable {
    case acsm = "FIT-ACSM-2026"
    case rir = "FIT-RIR-2024"
    case rpe = "FIT-RPE-REVIEW"
    case who = "FIT-WHO-2020"
    case warm = "FIT-WARM-2010"
    case rest = "FIT-REST-2024"

    public var publication: String {
        switch self {
        case .acsm: return "ACSM · Currier et al. (2026)"
        case .rir: return "Bastos, Machado & Teixeira (2024)"
        case .rpe: return "Petro et al. · Sports Health (2025)"
        case .who: return "WHO (2020)"
        case .warm: return "Fradkin et al. (2010)"
        case .rest: return "Singer et al. (2024)"
        }
    }

    /// Only these fixed original-publication URLs may be linked.
    public var url: URL {
        switch self {
        case .acsm: return URL(string: "https://pubmed.ncbi.nlm.nih.gov/41843416/")!
        case .rir: return URL(string: "https://pubmed.ncbi.nlm.nih.gov/38563729/")!
        case .rpe: return URL(string: "https://pubmed.ncbi.nlm.nih.gov/38910451/")!
        case .who: return URL(string: "https://www.who.int/publications/i/item/9789240015128")!
        case .warm: return URL(string: "https://pubmed.ncbi.nlm.nih.gov/19996770/")!
        case .rest: return URL(string: "https://pubmed.ncbi.nlm.nih.gov/39205815/")!
        }
    }

    public var copyKey: String { "knowledge.source.\(rawValue)" }
}

public enum CoachKnowledgeTopic: String, CaseIterable, Identifiable, Sendable {
    case rir, rpe, hypertrophy, volume, progression, frequency, warmup, rests, cardio, strength
    public var id: String { rawValue }
    public var copyKey: String { "knowledge.topic.\(rawValue)" }
    public var sourceIDs: [CoachKnowledgeSource] {
        switch self {
        case .rir: return [.rir]
        case .rpe: return [.rpe]
        case .hypertrophy, .volume, .progression, .strength: return [.acsm]
        case .frequency: return [.acsm, .who]
        case .warmup: return [.warm]
        case .rests: return [.rest]
        case .cardio: return [.who]
        }
    }

    fileprivate func aliases(language: CoachKnowledgeLanguage) -> [String] {
        switch (self, language) {
        case (.rir, .de): return ["rir", "wiederholungen in reserve"]
        case (.rir, .en): return ["rir", "repetitions in reserve"]
        case (.rpe, .de): return ["rpe", "subjektive belastung"]
        case (.rpe, .en): return ["rpe", "rating of perceived exertion", "perceived exertion"]
        case (.hypertrophy, .de): return ["hypertrophie", "muskelaufbau", "muskelwachstum", "muskeln aufbauen", "muskulatur aufbauen"]
        case (.hypertrophy, .en): return ["hypertrophy", "muscle growth", "building muscle", "muscle building"]
        case (.volume, .de): return ["trainingsvolumen"]
        case (.volume, .en): return ["training volume", "workout volume"]
        case (.progression, .de): return ["progressive überlastung", "progressive belastungssteigerung", "progression"]
        case (.progression, .en): return ["progressive overload", "progression"]
        case (.frequency, .de): return ["trainingsfrequenz", "trainingshäufigkeit"]
        case (.frequency, .en): return ["training frequency", "workout frequency"]
        case (.warmup, .de): return ["warm-up", "warmup", "aufwärmen"]
        case (.warmup, .en): return ["warm-up", "warmup", "warming up"]
        case (.rests, .de): return ["satzpause", "satzpausen", "pausendauer"]
        case (.rests, .en): return ["rest intervals", "rest between sets", "set rest"]
        case (.cardio, .de): return ["cardio", "ausdauertraining", "ausdauer"]
        case (.cardio, .en): return ["cardio", "endurance training", "aerobic training"]
        case (.strength, .de): return ["krafttraining"]
        case (.strength, .en): return ["strength training", "resistance training"]
        }
    }
}

public enum CoachKnowledge {
    /// A closed grammar, not arbitrary text or substring matching. Unknown, personal, medical,
    /// nutrition, multi-topic and malformed queries get no editorial answer at all.
    public static let maxQuestionLength = 220

    public static func recognize(_ raw: String, language: CoachKnowledgeLanguage) -> CoachKnowledgeTopic? {
        guard !raw.isEmpty, raw.utf8.count <= maxQuestionLength else { return nil }
        let allowed = CharacterSet.letters.union(.nonBaseCharacters).union(CharacterSet(charactersIn: " -?!."))
        guard raw.unicodeScalars.allSatisfy({ allowed.contains($0) }) else { return nil }
        var normalized = raw.lowercased(with: Locale(identifier: "en_US_POSIX"))
            .split(separator: " ").joined(separator: " ")
        if let tail = normalized.last, "?!.".contains(tail) { normalized.removeLast() }
        guard !normalized.isEmpty, !normalized.contains(where: { "?!.".contains($0) }) else { return nil }
        // Explicit benign growth phrasings only, including a reported typo. No fuzzy matching.
        let growth: Set<String> = language == .de ? [
            "wie baut man muskeln auf", "wie baut man schneller muskeln auf", "wie baut man scheller muskeln auf",
            "wie kann man muskeln aufbauen", "wie wachsen muskeln", "was hilft beim muskelaufbau"
        ] : ["how does muscle grow", "how do muscles grow", "how to build muscle", "how can one build muscle"]
        if growth.contains(normalized) { return .hypertrophy }
        let prefixes: [String] = language == .de ? ["was bedeutet ", "was ist ", "was bringt ", "wie funktioniert ", "wozu dient ", "erkläre ", "erklär ", "warum ist "] : ["what does ", "what is ", "what are ", "explain ", "how does ", "why is "]
        var subject = normalized
        if let prefix = prefixes.first(where: { subject.hasPrefix($0) }) {
            subject = String(subject.dropFirst(prefix.count))
            if language == .en && prefix == "what does " && subject.hasSuffix(" mean") { subject.removeLast(5) }
            else if language == .en && prefix == "how does " && subject.hasSuffix(" work") { subject.removeLast(5) }
            let articles = language == .de ? ["der ", "die ", "das ", "ein ", "eine "] : ["the ", "a ", "an "]
            if let article = articles.first(where: { subject.hasPrefix($0) }) { subject = String(subject.dropFirst(article.count)) }
        }
        let matches = CoachKnowledgeTopic.allCases.filter { $0.aliases(language: language).contains(subject) }
        return matches.count == 1 ? matches.first : nil
    }
}
