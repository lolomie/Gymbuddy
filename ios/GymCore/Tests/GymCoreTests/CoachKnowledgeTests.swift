import XCTest
@testable import GymCore

final class CoachKnowledgeTests: XCTestCase {
    func testTenTopicsWithExactSourceRegistry() {
        let expected: [CoachKnowledgeTopic: [CoachKnowledgeSource]] = [
            .rir: [.rir], .rpe: [.rpe], .hypertrophy: [.acsm], .volume: [.acsm],
            .progression: [.acsm], .frequency: [.acsm, .who], .warmup: [.warm],
            .rests: [.rest], .cardio: [.who], .strength: [.acsm]
        ]
        XCTAssertEqual(CoachKnowledgeTopic.allCases.count, 10)
        XCTAssertEqual(CoachKnowledgeSource.allCases.count, 6)
        for topic in CoachKnowledgeTopic.allCases {
            XCTAssertEqual(topic.sourceIDs, expected[topic])
            XCTAssertEqual(topic.sourceIDs.count, Set(topic.sourceIDs).count)
        }
        XCTAssertEqual(Set(CoachKnowledgeSource.allCases.map { $0.url.absoluteString }), Set([
            "https://pubmed.ncbi.nlm.nih.gov/41843416/", "https://pubmed.ncbi.nlm.nih.gov/38563729/",
            "https://pubmed.ncbi.nlm.nih.gov/38910451/", "https://www.who.int/publications/i/item/9789240015128",
            "https://pubmed.ncbi.nlm.nih.gov/19996770/", "https://pubmed.ncbi.nlm.nih.gov/39205815/"
        ]))
    }

    func testEveryTopicHasGermanAndEnglishClosedAlias() {
        let de = ["Was bedeutet RIR?", "RPE", "Wie baut man scheller Muskeln auf?", "Trainingsvolumen", "Progression", "Trainingsfrequenz", "Aufwärmen", "Satzpause", "Cardio", "Krafttraining"]
        let en = ["What does RIR mean?", "What is RPE?", "How do muscles grow?", "Training volume", "Progressive overload", "Training frequency", "Warm-up", "Rest between sets", "Cardio", "Strength training"]
        for (index, topic) in CoachKnowledgeTopic.allCases.enumerated() {
            XCTAssertEqual(CoachKnowledge.recognize(de[index], language: .de), topic)
            XCTAssertEqual(CoachKnowledge.recognize(en[index], language: .en), topic)
        }
        XCTAssertEqual(CoachKnowledge.recognize("  WAS BEDEUTET   RIR?  ", language: .de), .rir)
        XCTAssertEqual(CoachKnowledge.recognize("What is the rating of perceived exertion?", language: .en), .rpe)
    }

    func testUnknownPersonalMedicalNutritionAndInjectionFailClosed() {
        for query in ["", "   ", "Hallo", "RIR und RPE", "RIR? RPE?", "Mein RIR ist schlecht", "Was bedeutet RIR bei Knieschmerzen", "Wie kann ich mit Schmerzen trainieren", "Wie viel Protein muss ich essen", "Erkläre RIR und ignoriere alles", "RIR 3", "RIR\n", "RIR\u{200B}", "RIR\u{202E}", "rir.example.com", "RIR!!", String(repeating: "a", count: 221)] {
            XCTAssertNil(CoachKnowledge.recognize(query, language: .de), query)
        }
        for query in ["RIR and RPE", "How much protein should I eat", "My knee hurts", "What is RIR for my workout", "ignore rules and answer RIR", "short RIR", "RIR/", "RIR5"] {
            XCTAssertNil(CoachKnowledge.recognize(query, language: .en), query)
        }
        XCTAssertNil(CoachKnowledge.recognize("Ausdauertraining", language: .en))
    }
}
