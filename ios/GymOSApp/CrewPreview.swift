import SwiftUI

// Deliberately isolated UI preview. No account object, training store, network client,
// credential collection, contact permission, photo picker, user/post fixtures or background work.
private enum CrewSection: String, CaseIterable, Identifiable {
    case feed, friends, requests, profile
    var id: String { rawValue }
    var icon: String {
        switch self {
        case .feed: return "rectangle.stack"
        case .friends: return "person.2"
        case .requests: return "tray"
        case .profile: return "person.crop.circle"
        }
    }
}

struct CrewPreview: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var section: CrewSection = .feed
    let leave: () -> Void

    var body: some View {
        GymPage {
            GymHeading(title: copy("crew.title"))
            // Four explicit sub-areas; wrap at compact widths, stack at accessibility size.
            LazyVGrid(columns: [GridItem(.adaptive(minimum: typeSize.isAccessibilitySize ? 220 : 116), spacing: 8)], spacing: 8) {
                ForEach(CrewSection.allCases) { item in
                    Button { section = item } label: {
                        HStack(alignment: .firstTextBaseline, spacing: 8) {
                            Image(systemName: item.icon).accessibilityHidden(true)
                            Text(copy("crew.section.\(item.rawValue)")).font(.subheadline.weight(.semibold))
                            Spacer(minLength: 0)
                            if section == item { Image(systemName: "checkmark.circle.fill").accessibilityHidden(true) }
                        }
                        .padding(10).frame(maxWidth: .infinity, alignment: .leading).frame(minHeight: 48)
                        .foregroundStyle(section == item ? palette.onAccent : palette.text)
                        .background(section == item ? palette.accent : palette.raised, in: RoundedRectangle(cornerRadius: 12))
                    }.buttonStyle(.plain)
                    .accessibilityAddTraits(section == item ? .isSelected : [])
                    .accessibilityIdentifier("crew.section.\(item.rawValue)")
                }
            }
            switch section {
            case .feed: feed
            case .friends: friends
            case .requests: requests
            case .profile: profile
            }
        }
    }

    private var feed: some View {
        VStack(alignment: .leading, spacing: 16) {
            GymCard {
                Image(systemName: "person.2.badge.plus").font(.title2.weight(.bold)).foregroundStyle(palette.accent)
                    .accessibilityHidden(true)
                Text(copy("crew.heading")).font(.title2.weight(.black)).accessibilityAddTraits(.isHeader)
                GymHint(title: copy("crew.feedPreview"))
                GymHint(title: copy("crew.notConnected"))
                Button(copy("crew.exploreFriends")) { section = .friends }
                    .buttonStyle(GymPrimaryStyle()).accessibilityIdentifier("crew.exploreFriends")
            }
            GymCard {
                Label(copy("crew.private"), systemImage: "lock.shield").font(.headline).foregroundStyle(palette.accent)
                GymHint(title: copy("crew.detail"))
                GymHint(title: copy("crew.photos.detail"))
            }
            Button(copy("crew.continueOffline"), action: leave).buttonStyle(.bordered).frame(minHeight: 48)
                .accessibilityIdentifier("crew.leaveOffline")
        }
    }

    private var friends: some View {
        GymCard {
            Text(copy("crew.section.friends")).font(.title2.weight(.black)).accessibilityAddTraits(.isHeader)
            GymHint(title: copy("crew.friendsPreview"))
            // This navigates to an honest explanation; never asks for a real username yet.
            NavigationLink { CrewFindFriendPreview() } label: {
                Label(copy("crew.findFriends"), systemImage: "person.crop.circle.badge.plus")
                    .frame(maxWidth: .infinity, alignment: .leading).frame(minHeight: 48)
            }.buttonStyle(.bordered).accessibilityIdentifier("crew.findFriends")
            Button(copy("crew.section.requests")) { section = .requests }
                .buttonStyle(.bordered).frame(minHeight: 48)
            GymHint(title: copy("crew.friendControls"))
        }
    }

    private var requests: some View {
        GymCard {
            Text(copy("crew.section.requests")).font(.title2.weight(.black)).accessibilityAddTraits(.isHeader)
            GymHint(title: copy("crew.requestsPreview"))
            Divider()
            Text(copy("crew.incoming")).font(.headline)
            GymHint(title: copy("crew.requestsUnavailable"))
            Divider()
            Text(copy("crew.outgoing")).font(.headline)
            GymHint(title: copy("crew.requestsUnavailable"))
        }
    }

    private var profile: some View {
        GymCard {
            Text(copy("crew.section.profile")).font(.title2.weight(.black)).accessibilityAddTraits(.isHeader)
            Label(copy("crew.notConnected"), systemImage: "lock").font(.headline)
            GymHint(title: copy("crew.account.detail"))
                .accessibilityIdentifier("crew.registrationPreview")
            GymHint(title: copy("crew.profileControls"))
            Button(copy("crew.continueOffline"), action: leave).buttonStyle(.bordered).frame(minHeight: 48)
        }
    }
}

private struct CrewFindFriendPreview: View {
    @Environment(\.gymCopy) private var copy
    var body: some View {
        GymPage {
            GymHeading(title: copy("crew.findFriends"))
            GymCard {
                Label(copy("crew.exactUsername"), systemImage: "magnifyingglass").font(.headline)
                GymHint(title: copy("crew.findPreview"))
                GymHint(title: copy("crew.notConnected"))
            }
        }
        .navigationTitle(copy("crew.findFriends"))
        .navigationBarTitleDisplayMode(.inline)
    }
}
