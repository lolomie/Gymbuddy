import SwiftUI

@main
@MainActor
struct GymOSApp: App {
    var body: some Scene {
        WindowGroup { GymRoot() }
    }
}

// Only complete localizations are exposed in Settings. Future markets do not
// silently advertise an unfinished translation.
enum MarketLanguage: String, CaseIterable {
    case de, en, sv, fr, es, nl, it, ja, ko, ar
    var isAvailable: Bool { self == .de || self == .en }
    var direction: LayoutDirection { self == .ar ? .rightToLeft : .leftToRight }
    static func resolve(_ selection: String, preferred: [String] = Locale.preferredLanguages) -> Self {
        let requested = selection == "system" ? preferred : [selection]
        for identifier in requested {
            let code = Locale(identifier: identifier).language.languageCode?.identifier ?? identifier
            if let language = Self(rawValue: code), language.isAvailable { return language }
        }
        return .en
    }
}

struct AppCopy {
    let language: MarketLanguage
    func callAsFunction(_ key: String) -> String {
        let fallback = Bundle.main.path(forResource: "en", ofType: "lproj").flatMap(Bundle.init(path:))
        let selected = Bundle.main.path(forResource: language.rawValue, ofType: "lproj").flatMap(Bundle.init(path:))
        let english = fallback?.localizedString(forKey: key, value: key, table: nil) ?? key
        return selected?.localizedString(forKey: key, value: english, table: nil) ?? english
    }
}

enum ThemePreference: String, CaseIterable {
    case dark, light, system
    var preferredScheme: ColorScheme? {
        switch self { case .dark: return .dark; case .light: return .light; case .system: return nil }
    }
}

struct GymPalette {
    let dark: Bool
    static let lime = Color(rgb: 0xD8F872)
    static let onLime = Color(rgb: 0x17210F)
    var background: Color { Color(rgb: dark ? 0x101310 : 0xF5F7F1) }
    var surface: Color { dark ? Color(rgb: 0x1C221C) : .white }
    var raised: Color { Color(rgb: dark ? 0x263025 : 0xE6EDDD) }
    var text: Color { Color(rgb: dark ? 0xF2F5EF : 0x162012) }
    var muted: Color { Color(rgb: dark ? 0xB5BFB4 : 0x4F5D4D) }
    var border: Color { Color(rgb: dark ? 0x354035 : 0xD3DCCE) }
    var accent: Color { dark ? Self.lime : Color(rgb: 0x3B5C09) }
    var onAccent: Color { dark ? Self.onLime : .white }
}

private extension Color {
    init(rgb: UInt32) {
        self.init(red: Double((rgb >> 16) & 255) / 255, green: Double((rgb >> 8) & 255) / 255, blue: Double(rgb & 255) / 255)
    }
}

private struct PaletteKey: EnvironmentKey { static let defaultValue = GymPalette(dark: true) }
private struct CopyKey: EnvironmentKey { static let defaultValue = AppCopy(language: .en) }
extension EnvironmentValues {
    var gymPalette: GymPalette { get { self[PaletteKey.self] } set { self[PaletteKey.self] = newValue } }
    var gymCopy: AppCopy { get { self[CopyKey.self] } set { self[CopyKey.self] = newValue } }
}

enum GymTab: String, CaseIterable, Identifiable {
    case today, training, coach, progress
    var id: String { rawValue }
    var icon: String {
        switch self { case .today: return "house"; case .training: return "dumbbell"; case .coach: return "bolt.shield"; case .progress: return "chart.line.uptrend.xyaxis" }
    }
}

enum LocalGoal: String, CaseIterable { case build, lose, general }

@MainActor
struct GymRoot: View {
    @AppStorage("gym.ios.theme") private var theme: ThemePreference = .dark
    @AppStorage("gym.ios.language") private var language = "system"
    @AppStorage("gym.ios.goal") private var goal = ""
    @Environment(\.colorScheme) private var systemScheme
    @StateObject private var trainingModel = LocalTrainingModel()
    @State private var tab: GymTab = .today
    @State private var sheet: Sheet?
    private enum Sheet: String, Identifiable { case crew, settings; var id: String { rawValue } }

    var body: some View {
        let market = MarketLanguage.resolve(language)
        let copy = AppCopy(language: market)
        let palette = GymPalette(dark: (theme.preferredScheme ?? systemScheme) == .dark)
        TabView(selection: $tab) {
            ForEach(GymTab.allCases) { item in
                NavigationStack {
                    screen(item)
                        .navigationTitle(copy("tab.\(item.rawValue)"))
                        .navigationBarTitleDisplayMode(.inline)
                        .toolbarBackground(palette.surface, for: .navigationBar)
                        .toolbarBackground(.visible, for: .navigationBar)
                        .toolbar {
                            ToolbarItem(placement: .topBarLeading) {
                                Text("GYM.OS").font(.headline.weight(.black))
                                    .foregroundStyle(palette.text).accessibilityHidden(true)
                            }
                            ToolbarItemGroup(placement: .topBarTrailing) {
                                Button { sheet = .crew } label: { Image(systemName: "person.2") }
                                    .accessibilityLabel(copy("crew.title"))
                                    .accessibilityIdentifier("crew.entry")
                                Button { sheet = .settings } label: { Image(systemName: "slider.horizontal.3") }
                                    .accessibilityLabel(copy("settings.title"))
                                    .accessibilityIdentifier("settings.entry")
                            }
                        }
                }
                .tabItem { Label(copy("tab.\(item.rawValue)"), systemImage: item.icon) }
                .tag(item)
                .toolbarBackground(palette.surface, for: .tabBar)
                .toolbarBackground(.visible, for: .tabBar)
            }
        }
        .environmentObject(trainingModel)
        .task { await trainingModel.load() }
        .tint(palette.accent)
        .preferredColorScheme(theme.preferredScheme)
        .environment(\.gymPalette, palette)
        .environment(\.gymCopy, copy)
        .environment(\.locale, Locale(identifier: market.rawValue))
        .environment(\.layoutDirection, market.direction)
        .sheet(item: $sheet) { target in
            NavigationStack {
                switch target {
                case .crew: CrewPreview()
                case .settings: SettingsPreview(theme: $theme, language: $language, goal: $goal)
                }
            }
            .tint(palette.accent)
            .preferredColorScheme(theme.preferredScheme)
            .environment(\.gymPalette, palette)
            .environment(\.gymCopy, copy)
            .environment(\.locale, Locale(identifier: market.rawValue))
            .environment(\.layoutDirection, market.direction)
        }
    }

    @ViewBuilder private func screen(_ item: GymTab) -> some View {
        switch item {
        case .today: TodayPreview(goal: $goal) { tab = .training }
        case .training: TrainingPreview()
        case .coach: CoachPreview()
        case .progress: ProgressPreview()
        }
    }
}
