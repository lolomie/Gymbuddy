import SwiftUI

struct GymPage<Content: View>: View {
    @Environment(\.gymPalette) private var palette
    @ViewBuilder let content: Content
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) { content }
                .frame(maxWidth: 620)
                .padding(16)
                .frame(maxWidth: .infinity, alignment: .center)
        }
        .background(palette.background.ignoresSafeArea())
        .foregroundStyle(palette.text)
    }
}

struct GymCard<Content: View>: View {
    @Environment(\.gymPalette) private var palette
    @ViewBuilder let content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 10) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(palette.surface, in: RoundedRectangle(cornerRadius: 18))
            .overlay { RoundedRectangle(cornerRadius: 18).strokeBorder(palette.border, lineWidth: 1) }
    }
}

struct GymHeading: View {
    let title: String
    var body: some View {
        Text(title).font(.largeTitle.weight(.black)).fixedSize(horizontal: false, vertical: true)
            .accessibilityAddTraits(.isHeader)
    }
}

struct GymHint: View {
    @Environment(\.gymPalette) private var palette
    let title: String
    var body: some View { Text(title).font(.subheadline).foregroundStyle(palette.muted).fixedSize(horizontal: false, vertical: true) }
}

struct GymFeatureNotice: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    let title: String
    let detail: String
    let icon: String
    var body: some View {
        GymCard {
            Label(title, systemImage: icon).font(.headline).foregroundStyle(palette.text)
                .accessibilityAddTraits(.isHeader)
            GymHint(title: detail)
            Text(copy("status.pending"))
                .font(.caption.weight(.bold)).foregroundStyle(palette.accent)
        }
    }
}

struct GymPrimaryStyle: ButtonStyle {
    @Environment(\.gymPalette) private var palette
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.headline)
            .multilineTextAlignment(.center)
            .padding(.horizontal, 12).padding(.vertical, 12)
            .frame(minHeight: 52).frame(maxWidth: .infinity)
            .foregroundStyle(palette.onAccent)
            .background(palette.accent, in: RoundedRectangle(cornerRadius: 14))
            .opacity(configuration.isPressed ? 0.75 : 1)
    }
}

struct TodayPreview: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Binding var goal: String
    let training: () -> Void
    var body: some View {
        GymPage {
            GymHeading(title: copy("today.heading"))
            VStack(alignment: .leading, spacing: 10) {
                Label(copy("today.mission"), systemImage: "bolt.fill").font(.caption.weight(.black))
                Text(copy("today.hero.title")).font(.title.weight(.black)).accessibilityAddTraits(.isHeader)
                Text(copy("today.hero.detail")).font(.body)
                Button(action: training) { Text(copy("today.openTraining")).font(.headline)
                    .padding(14).frame(minHeight: 48).frame(maxWidth: .infinity)
                    .background(GymPalette.onLime, in: RoundedRectangle(cornerRadius: 14))
                    .foregroundStyle(GymPalette.lime)
                }.buttonStyle(.plain).accessibilityIdentifier("today.training")
            }
            .foregroundStyle(GymPalette.onLime)
            .padding(18).frame(maxWidth: .infinity, alignment: .leading)
            .background(GymPalette.lime, in: RoundedRectangle(cornerRadius: 20))
            CardioEntry()
            GymCard {
                Text(copy("goal.heading")).font(.title3.weight(.bold)).accessibilityAddTraits(.isHeader)
                GymHint(title: copy("goal.detail"))
                GoalChoices(goal: $goal)
            }
            GymCard {
                Label(copy("status.preview"), systemImage: "hammer").font(.headline)
                GymHint(title: copy("status.preview.detail"))
                    .accessibilityIdentifier("preview.notice")
            }
        }
    }
}

struct GoalChoices: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Binding var goal: String
    var body: some View {
        ForEach(LocalGoal.allCases, id: \.rawValue) { item in
            Button { goal = item.rawValue } label: {
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    Image(systemName: goal == item.rawValue ? "checkmark.circle.fill" : "circle")
                        .foregroundStyle(palette.accent).accessibilityHidden(true)
                    Text(copy("goal.\(item.rawValue)")).font(.body.weight(.semibold))
                    Spacer(minLength: 4)
                }
                .padding(12).frame(minHeight: 48).frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
                .background(palette.raised, in: RoundedRectangle(cornerRadius: 12))
                .foregroundStyle(palette.text)
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(goal == item.rawValue ? .isSelected : [])
            .accessibilityIdentifier("goal.\(item.rawValue)")
        }
    }
}

struct TrainingPreview: View {
    @Environment(\.gymCopy) private var copy
    @EnvironmentObject private var model: LocalTrainingModel
    var body: some View {
        GymPage {
            GymHeading(title: copy("tab.training"))
            if let data = model.snapshot {
                if let session = data.live {
                    TrainingLive(session: session, data: data).id(session.id)
                } else {
                    if let last = model.lastCompletedSessionID, let review = data.reviewCompletedSession(last) {
                        CompletedReviewCard(review: review, data: data)
                    }
                    LocalPlansView(data: data)
                    GymCard {
                        Text(copy("workout.free")).font(.headline).accessibilityAddTraits(.isHeader)
                        GymHint(title: copy("workout.freeHint"))
                        if data.scheduledPlanDays(on: Date()).isEmpty {
                            Button(copy("workout.start")) { Task { await model.start(named: copy("workout.free")) } }
                                .buttonStyle(GymPrimaryStyle()).disabled(model.busy).accessibilityIdentifier("workout.start")
                        } else {
                            Button(copy("workout.start")) { Task { await model.start(named: copy("workout.free")) } }
                                .buttonStyle(.bordered).frame(minHeight: 48).disabled(model.busy).accessibilityIdentifier("workout.start")
                        }
                    }
                    CardioEntry()
                }
                WorkoutHistory(data: data)
            } else if model.busy || model.failure == nil {
                ProgressView(copy("workout.loading"))
            } else {
                GymCard {
                    GymHint(title: copy("error.load"))
                    Button(copy("workout.retry")) { Task { await model.load() } }.buttonStyle(.bordered)
                }
            }
            if let failure = model.failure, failure != .load {
                GymCard { Text(copy("error.\(failure.rawValue)")) }
            }
            GymFeatureNotice(title: copy("training.session"), detail: copy("training.session.detail"), icon: "timer")
        }
    }
}

struct CoachPreview: View {
    @EnvironmentObject private var model: LocalTrainingModel
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    var body: some View {
        GymPage {
            GymHeading(title: copy("tab.coach"))
            GymCard {
                Label(copy("coach.local"), systemImage: "lock.shield").font(.headline).foregroundStyle(palette.accent)
                Text(copy("coach.heading")).font(.title2.weight(.black)).accessibilityAddTraits(.isHeader)
                GymHint(title: copy("coach.detail"))
            }
            if let data = model.snapshot, let last = data.history.first, let review = data.reviewCompletedSession(last.id) { CompletedReviewCard(review: review, data: data) }
            else { GymHint(title: copy("review.empty")) }
            GymFeatureNotice(title: copy("coach.ask"), detail: copy("coach.ask.detail"), icon: "bubble.left.and.bubble.right")
            GymFeatureNotice(title: copy("coach.review"), detail: copy("coach.review.detail"), icon: "calendar")
        }
    }
}

struct ProgressPreview: View {
    @Environment(\.gymCopy) private var copy
    @EnvironmentObject private var model: LocalTrainingModel
    var body: some View {
        GymPage {
            GymHeading(title: copy("tab.progress"))
            if let data = model.snapshot {
                CardioEntry()
                WorkoutHistory(data: data)
            }
            else { GymHint(title: copy(model.failure == .load ? "error.load" : "workout.loading")) }
            GymFeatureNotice(title: copy("progress.trend"), detail: copy("progress.trend.detail"), icon: "chart.line.uptrend.xyaxis")
            GymFeatureNotice(title: copy("progress.weight"), detail: copy("progress.weight.detail"), icon: "scalemass")
        }
    }
}

struct CrewPreview: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        GymPage {
            GymHeading(title: copy("crew.title"))
            GymCard {
                Label(copy("crew.private"), systemImage: "person.2.fill").font(.headline).foregroundStyle(palette.accent)
                Text(copy("crew.heading")).font(.title2.weight(.black)).accessibilityAddTraits(.isHeader)
                GymHint(title: copy("crew.detail"))
            }
            GymFeatureNotice(title: copy("crew.account"), detail: copy("crew.account.detail"), icon: "person.crop.circle.badge.plus")
                .accessibilityIdentifier("crew.registrationPreview")
            GymFeatureNotice(title: copy("crew.photos"), detail: copy("crew.photos.detail"), icon: "photo")
            Button(copy("crew.continueOffline")) { dismiss() }.buttonStyle(GymPrimaryStyle())
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(copy("common.done")) { dismiss() } } }
    }
}

struct SettingsPreview: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @Binding var theme: ThemePreference
    @Binding var language: String
    @Binding var goal: String
    var body: some View {
        GymPage {
            GymHeading(title: copy("settings.title"))
            GymCard {
                Text(copy("settings.appearance")).font(.headline).accessibilityAddTraits(.isHeader)
                Picker(copy("settings.appearance"), selection: $theme) {
                    ForEach(ThemePreference.allCases, id: \.self) { item in Text(copy("theme.\(item.rawValue)")).tag(item) }
                }.pickerStyle(.inline).accessibilityIdentifier("settings.theme")
            }
            GymCard {
                Text(copy("settings.language")).font(.headline).accessibilityAddTraits(.isHeader)
                Picker(copy("settings.language"), selection: $language) {
                    Text(copy("language.system")).tag("system")
                    Text("Deutsch").tag("de")
                    Text("English").tag("en")
                }.pickerStyle(.inline).accessibilityIdentifier("settings.language")
            }
            GymCard { Text(copy("goal.heading")).font(.headline).accessibilityAddTraits(.isHeader); GoalChoices(goal: $goal) }
            GymCard {
                Label(copy("settings.privacy"), systemImage: "lock.shield").font(.headline)
                GymHint(title: copy("settings.privacy.detail"))
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(copy("common.done")) { dismiss() } } }
    }
}
