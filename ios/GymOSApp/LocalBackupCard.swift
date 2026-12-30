import Foundation
import GymCore
import SwiftUI
import UniformTypeIdentifiers

/// Export only: import is deliberately routed through the bounded, coordinated preflight.
private struct NativeJSONDocument: FileDocument {
    static let readableContentTypes: [UTType] = [.json]
    let data: Data
    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { throw GymCoreError.incompatibleFormat }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

private struct ReviewedImport {
    let candidate: NativeBackupPreview
    let revision: UUID
}

private enum BackupDialog: Equatable {
    case export, replace
    var titleKey: String { self == .export ? "backup.export.warning" : "backup.replace.confirm" }
    var messageKey: String { self == .export ? "backup.unencrypted" : "backup.replace.detail" }
}

/// The picker is the only source of this URL. Pair each granted security scope with a stop.
/// Coordinated file-provider access may take time; all reading and JSON validation is off-main.
private func readSelectedBackup(_ url: URL) throws -> NativeBackupPreview {
    try Task.checkCancellation()
    let scoped = url.startAccessingSecurityScopedResource()
    defer { if scoped { url.stopAccessingSecurityScopedResource() } }
    let coordinator = NSFileCoordinator(filePresenter: nil)
    var coordinationError: NSError?
    var result: Result<NativeBackupPreview, Error>?
    coordinator.coordinate(readingItemAt: url, options: .withoutChanges, error: &coordinationError) { selected in
        result = Result { try NativeBackupPreview.read(from: selected) }
    }
    try Task.checkCancellation()
    if let coordinationError { throw coordinationError }
    guard let result else { throw GymCoreError.corruptBackup }
    return try result.get()
}

@MainActor
struct LocalBackupCard: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @EnvironmentObject private var model: LocalTrainingModel

    @State private var document: NativeJSONDocument?
    @State private var reviewed: ReviewedImport?
    @State private var preparation: Task<Void, Never>?
    @State private var generation = UUID()
    @State private var preparing = false
    @State private var applying = false
    @State private var noticeKey: String?
    @State private var dialog: BackupDialog?
    @State private var showExporter = false
    @State private var showImporter = false

    private var unavailable: Bool { model.readState == nil || model.busy || preparing || applying }
    private var activeWorkout: Bool { model.snapshot?.live != nil }

    var body: some View {
        GymCard {
            Label(copy("backup.title"), systemImage: "externaldrive").font(.headline).foregroundStyle(palette.text)
                .accessibilityAddTraits(.isHeader)
            GymHint(title: copy("backup.scope"))
            GymHint(title: copy("backup.unencrypted"))
            Button(copy("backup.export")) { dialog = .export }
                .buttonStyle(GymPrimaryStyle()).disabled(unavailable)
                .accessibilityIdentifier("backup.export")
            Button(copy("backup.import")) {
                reviewed = nil; noticeKey = nil; showImporter = true
            }
            .buttonStyle(.bordered).frame(minHeight: 48).disabled(unavailable || activeWorkout)
            .accessibilityIdentifier("backup.import")

            if model.readState == nil {
                GymHint(title: copy("backup.localUnavailable"))
            } else if activeWorkout {
                GymHint(title: copy("backup.finishWorkout"))
            }
            if preparing {
                ProgressView(copy("backup.preparing"))
                Button(copy("backup.cancel")) { cancelPreparation() }.frame(minHeight: 48)
            }
            if applying { ProgressView(copy("backup.applying")) }
            if let reviewed {
                Divider()
                Text(copy("backup.preview")).font(.headline).accessibilityAddTraits(.isHeader)
                    .accessibilityIdentifier("backup.preview")
                let counts = reviewed.candidate.counts
                LabeledContent(copy("backup.count.workouts"), value: String(counts.completedWorkouts))
                LabeledContent(copy("backup.count.sets"), value: String(counts.confirmedSets))
                LabeledContent(copy("backup.count.exercises"), value: String(counts.exercises))
                LabeledContent(copy("backup.count.plans"), value: String(counts.plans))
                LabeledContent(copy("backup.count.cardio"), value: String(counts.cardioSessions))
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(copy("backup.count.cardio"))
                    .accessibilityValue(String(counts.cardioSessions))
                    .accessibilityIdentifier("backup.count.cardio")
                if counts.containsActiveWorkout { GymHint(title: copy("backup.importActive")) }
                GymHint(title: copy("backup.replace.detail"))
                Button(copy("backup.replace"), role: .destructive) { dialog = .replace }
                    .buttonStyle(.bordered).frame(minHeight: 48)
                    .disabled(unavailable || activeWorkout || model.readState?.revision != reviewed.revision)
                    .accessibilityIdentifier("backup.replace")
                Button(copy("backup.cancel")) { self.reviewed = nil; noticeKey = nil }
                    .frame(minHeight: 48).disabled(applying)
                    .accessibilityIdentifier("backup.cancelPreview")
            }
            if let noticeKey { GymHint(title: copy(noticeKey)).accessibilityIdentifier("backup.notice") }
        }
        .confirmationDialog(copy(dialog?.titleKey ?? "backup.title"), isPresented: Binding(
            get: { dialog != nil }, set: { if !$0 { dialog = nil } }
        ), titleVisibility: .visible, presenting: dialog) { selected in
            switch selected {
            case .export: Button(copy("backup.export")) { prepareExport() }
                .accessibilityIdentifier("backup.confirmExport")
            case .replace: Button(copy("backup.replace"), role: .destructive) { applyReviewed() }
                .accessibilityIdentifier("backup.confirmReplace")
            }
            Button(copy("backup.cancel"), role: .cancel) {}
                .accessibilityIdentifier("backup.cancelConfirmation")
        } message: { selected in Text(copy(selected.messageKey)) }
        .fileExporter(isPresented: $showExporter, document: document, contentType: .json, defaultFilename: "GYM.OS-backup") { result in
            document = nil
            switch result {
            case .success: noticeKey = "backup.exported"
            case .failure(let error):
                if !isCancellation(error) { noticeKey = "backup.error.export" }
            }
        }
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.json]) { result in
            switch result {
            case .success(let url): prepareImport(url)
            case .failure(let error):
                if !isCancellation(error) { noticeKey = "backup.error.read" }
            }
        }
        .onDisappear {
            cancelPreparation()
            reviewed = nil
        }
        .onChange(of: model.readState?.revision) { _, revision in
            // A successful explicit replace changes the revision too; the applying task owns its result.
            if !applying, let reviewed, reviewed.revision != revision {
                self.reviewed = nil
                noticeKey = "backup.error.stale"
            }
        }
    }

    private func isCancellation(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        return (error as? CocoaError)?.code == .userCancelled
    }

    private func cancelPreparation() {
        generation = UUID()
        preparation?.cancel()
        preparation = nil
        preparing = false
    }

    private func prepareExport() {
        guard !unavailable else { return }
        cancelPreparation()
        reviewed = nil; noticeKey = nil; preparing = true
        let request = generation
        preparation = Task {
            do {
                let bytes = try await model.exportBackup()
                guard !Task.isCancelled, generation == request else { return }
                document = NativeJSONDocument(data: bytes)
                showExporter = true
            } catch {
                guard !Task.isCancelled, generation == request else { return }
                if !isCancellation(error) { noticeKey = "backup.error.export" }
            }
            guard generation == request else { return }
            preparing = false; preparation = nil
        }
    }

    private func prepareImport(_ url: URL) {
        guard !unavailable, !activeWorkout, let revision = model.readState?.revision else { return }
        cancelPreparation()
        reviewed = nil; noticeKey = nil; preparing = true
        let request = generation
        preparation = Task {
            let worker = Task.detached(priority: .userInitiated) { try readSelectedBackup(url) }
            do {
                let candidate = try await withTaskCancellationHandler(operation: { try await worker.value }, onCancel: { worker.cancel() })
                guard !Task.isCancelled, generation == request else { return }
                if model.readState?.revision == revision, !activeWorkout {
                    reviewed = ReviewedImport(candidate: candidate, revision: revision)
                } else { noticeKey = "backup.error.stale" }
            } catch {
                guard !Task.isCancelled, generation == request else { return }
                if !isCancellation(error) {
                    if (error as? GymCoreError) == .backupTooLarge { noticeKey = "backup.error.size" }
                    else { noticeKey = "backup.error.read" }
                }
            }
            guard generation == request else { return }
            preparing = false; preparation = nil
        }
    }

    private func applyReviewed() {
        guard !unavailable, !activeWorkout, let reviewed,
              model.readState?.revision == reviewed.revision else {
            self.reviewed = nil; noticeKey = "backup.error.stale"; return
        }
        applying = true; noticeKey = nil
        // Explicitly confirmed atomic transaction is not abandoned when the settings sheet closes.
        Task {
            let ok = await model.restoreReviewedBackup(reviewed.candidate, expectedRevision: reviewed.revision)
            self.reviewed = nil
            noticeKey = ok ? "backup.restored" : "backup.error.restore"
            applying = false
        }
    }
}
