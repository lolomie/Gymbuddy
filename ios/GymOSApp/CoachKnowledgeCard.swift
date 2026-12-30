import SwiftUI
import GymCore

/// A local reference card rather than a chat or generative model. Query state is not persisted.
struct CoachKnowledgeCard: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @FocusState private var questionFocused: Bool
    @State private var question = ""
    @State private var selected: CoachKnowledgeTopic?
    @State private var unsupported = false

    private var hasQuestion: Bool {
        !question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        GymCard {
            Text(copy("knowledge.heading")).font(.headline).accessibilityAddTraits(.isHeader)
                .accessibilityIdentifier("knowledge.heading")
            GymHint(title: copy("knowledge.detail"))
            // The closed grammar accepts one line. The native Search action also works
            // when the onscreen keyboard covers the card or a hardware keyboard is attached.
            TextField(copy("knowledge.question"), text: $question)
                .textFieldStyle(.roundedBorder)
                .submitLabel(.search)
                .onSubmit(answerQuestion)
                .focused($questionFocused)
                .accessibilityLabel(copy("knowledge.question"))
                .accessibilityIdentifier("knowledge.question")
                .onChange(of: question) { _, value in
                    // Reject overlong input rather than truncating it into a valid question.
                    if value.utf8.count > CoachKnowledge.maxQuestionLength {
                        question = ""; selected = nil; unsupported = true
                    }
                }
            Button(action: answerQuestion) { Text(copy("knowledge.ask")) }
                .buttonStyle(GymPrimaryStyle())
                .disabled(!hasQuestion)
                .accessibilityIdentifier("knowledge.ask")
            Menu {
                ForEach(CoachKnowledgeTopic.allCases) { topic in
                    Button { pick(topic) } label: { Text(copy("\(topic.copyKey).label")) }
                        .accessibilityIdentifier("knowledge.pick.\(topic.rawValue)")
                }
            } label: {
                HStack {
                    Text(copy("knowledge.choose")).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 4)
                    Image(systemName: "chevron.down").accessibilityHidden(true)
                }.frame(minHeight: 48)
            }
            .buttonStyle(.bordered)
            .accessibilityIdentifier("knowledge.choose")
            if unsupported && question.isEmpty {
                GymHint(title: copy("knowledge.unsupported"))
                    .accessibilityIdentifier("knowledge.unsupported")
            }
            if let selected, question.isEmpty { answer(selected) }
        }
        .toolbar {
            ToolbarItemGroup(placement: .keyboard) {
                Spacer()
                // Dismiss without submitting, discarding, or persisting the typed question.
                Button(copy("common.done")) { questionFocused = false }
                    .accessibilityIdentifier("knowledge.dismissKeyboard")
            }
        }
        .onDisappear { question = ""; selected = nil; unsupported = false; questionFocused = false }
        .onChange(of: copy.language.rawValue) { _, _ in
            question = ""; selected = nil; unsupported = false; questionFocused = false
        }
    }

    @ViewBuilder private func answer(_ topic: CoachKnowledgeTopic) -> some View {
        Divider().overlay(palette.border)
        Text(copy("\(topic.copyKey).label")).font(.headline).accessibilityAddTraits(.isHeader)
        Text(copy("\(topic.copyKey).answer")).font(.body).fixedSize(horizontal: false, vertical: true)
            .accessibilityIdentifier("knowledge.answer.\(topic.rawValue)")
        Text(copy("knowledge.sources")).font(.subheadline.weight(.semibold)).accessibilityAddTraits(.isHeader)
        ForEach(topic.sourceIDs, id: \.self) { source in
            VStack(alignment: .leading, spacing: 4) {
                // A fixed URL opens only from an explicit tap; there is no fetch in this card.
                Link(destination: source.url) {
                    HStack {
                        Text(source.publication).fixedSize(horizontal: false, vertical: true)
                        Spacer(minLength: 4)
                        Image(systemName: "arrow.up.right").accessibilityHidden(true)
                    }.frame(minHeight: 48, alignment: .leading)
                }
                .foregroundStyle(palette.accent)
                .accessibilityIdentifier("knowledge.source.\(source.rawValue)")
                GymHint(title: copy("\(source.copyKey).limit"))
                    .accessibilityIdentifier("knowledge.limit.\(source.rawValue)")
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        GymHint(title: copy("knowledge.linkNotice"))
    }

    private func answerQuestion() {
        // Unlike the button, Return can be pressed with an empty field. Keep a prior
        // unsupported notice (e.g. over-limit input) intact and just dismiss the keyboard.
        guard hasQuestion else { questionFocused = false; return }
        let topic = CoachKnowledge.recognize(question, language: copy.language == .de ? .de : .en)
        question = ""; questionFocused = false
        selected = topic; unsupported = topic == nil
    }

    private func pick(_ topic: CoachKnowledgeTopic) {
        question = ""; questionFocused = false; unsupported = false; selected = topic
    }
}
