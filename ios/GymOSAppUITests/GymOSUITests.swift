import XCTest

final class GymOSUITests: XCTestCase {
    override func setUpWithError() throws { continueAfterFailure = false }

    func testFiveTabsAndOptionalCrew() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-gym.ios.language", "en"]
        app.launch()
        let tabBar = app.tabBars.firstMatch
        XCTAssertTrue(tabBar.buttons["Today"].exists)
        XCTAssertTrue(tabBar.buttons["Training"].exists)
        XCTAssertTrue(tabBar.buttons["Coach"].exists)
        XCTAssertTrue(tabBar.buttons["Progress"].exists)
        XCTAssertTrue(tabBar.buttons["CREW"].exists)
        XCTAssertTrue(app.buttons["today.training"].exists)
        XCTAssertFalse(app.otherElements["crew.registrationPreview"].exists)
        app.buttons["today.training"].tap()
        XCTAssertTrue(app.staticTexts["Training plans"].waitForExistence(timeout: 5))
        tabBar.buttons["Coach"].tap()
        XCTAssertTrue(app.staticTexts["Train with purpose."].waitForExistence(timeout: 5))
        tabBar.buttons["Progress"].tap()
        XCTAssertTrue(app.staticTexts["Training history"].waitForExistence(timeout: 5))
        tabBar.buttons["CREW"].tap()
        XCTAssertTrue(app.staticTexts["Stronger together."].waitForExistence(timeout: 5))
        XCTAssertEqual(app.textFields.count, 0)
        app.buttons["crew.exploreFriends"].tap()
        XCTAssertTrue(app.buttons["crew.findFriends"].waitForExistence(timeout: 5))
        app.buttons["crew.section.requests"].tap()
        XCTAssertTrue(app.staticTexts["Incoming requests"].waitForExistence(timeout: 5))
        app.buttons["crew.section.profile"].tap()
        XCTAssertTrue(app.staticTexts["crew.registrationPreview"].waitForExistence(timeout: 5))
        XCTAssertEqual(app.textFields.count, 0) // no credential collection, no synthetic posts
        tabBar.buttons["Progress"].tap()
        XCTAssertTrue(app.staticTexts["Training history"].waitForExistence(timeout: 5))
    }

    func testLocalWorkoutPersistence() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US", "-gym.ios.language", "en"]
        app.launch()
        app.tabBars.buttons["Training"].tap()
        let start = app.buttons["workout.start"]
        XCTAssertTrue(start.waitForExistence(timeout: 20))
        for _ in 0..<4 where !start.isHittable { app.swipeUp() }
        start.tap()
        XCTAssertTrue(app.staticTexts["workout.active"].waitForExistence(timeout: 5))
        app.buttons["workout.chooseExercise"].tap()
        let search = app.searchFields.firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 5))
        search.tap(); search.typeText("Bankdrücken")
        let exercise = app.buttons["workout.exercise.base-0-0"]
        XCTAssertTrue(exercise.waitForExistence(timeout: 5)); exercise.tap()
        let weight = app.textFields["workout.weight"]
        XCTAssertTrue(weight.waitForExistence(timeout: 5)); weight.tap(); weight.typeText("62.5")
        let reps = app.textFields["workout.reps"]
        reps.tap(); reps.typeText("8")
        let done = app.buttons["Done"].firstMatch
        if done.exists && done.isHittable { done.tap() }
        let confirm = app.buttons["workout.confirmSet"]
        for _ in 0..<4 where !confirm.isHittable { app.swipeUp() }
        confirm.tap()
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "workout.confirmedSet").firstMatch.waitForExistence(timeout: 5))
        let finish = app.buttons["workout.finish"]
        for _ in 0..<4 where !finish.isHittable { app.swipeUp() }
        finish.tap()
        XCTAssertTrue(app.staticTexts["review.volume"].waitForExistence(timeout: 5))
        app.tabBars.buttons["Progress"].tap()
        XCTAssertTrue(app.staticTexts["Volume: 500 kg"].firstMatch.waitForExistence(timeout: 5))
        app.terminate(); app.launch(); app.tabBars.buttons["Progress"].tap()
        XCTAssertTrue(app.staticTexts["Volume: 500 kg"].firstMatch.waitForExistence(timeout: 15))
        // Reuse this test's own persisted strength fixture; do not write another workout.
        app.tabBars.buttons["Coach"].tap()
        let volume = app.descendants(matching: .any).matching(identifier: "weekly.volume").firstMatch
        for _ in 0..<12 where !volume.isHittable { app.swipeUp() }
        XCTAssertTrue(volume.waitForExistence(timeout: 10), "Weekly read projection must include the saved workout")
        let formatted = (volume.value as? String ?? "").replacingOccurrences(of: " kg", with: "").replacingOccurrences(of: ",", with: "")
        XCTAssertGreaterThanOrEqual(Double(formatted) ?? -1, 500)
        let working = app.descendants(matching: .any).matching(identifier: "weekly.workingSets").firstMatch
        XCTAssertGreaterThanOrEqual(Int(working.value as? String ?? "") ?? -1, 1)
        let status = app.staticTexts["weekly.windowStatus"]
        XCTAssertTrue(status.exists); XCTAssertTrue(status.label.contains("not complete yet"))
    }

    func testPlanDraftSaveAndExplicitActivation() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US", "-gym.ios.language", "en"]
        app.launch(); app.tabBars.buttons["Training"].tap()
        let create = app.buttons["plan.create"]
        XCTAssertTrue(create.waitForExistence(timeout: 20)); create.tap()
        let name = app.textFields["plan.name"]
        XCTAssertTrue(name.waitForExistence(timeout: 5)); name.tap(); name.typeText("Synthetic plan")
        let day = app.textFields["plan.dayName.0"]
        day.tap(); day.typeText("Push")
        app.buttons["plan.addExercise.0"].tap()
        let search = app.searchFields.firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 5)); search.tap(); search.typeText("Bankdrücken")
        let exercise = app.buttons["workout.exercise.base-0-0"]
        XCTAssertTrue(exercise.waitForExistence(timeout: 5)); exercise.tap()
        let save = app.buttons["plan.saveInactive"]
        for _ in 0..<4 where !save.isHittable { app.swipeUp() }
        XCTAssertTrue(save.isEnabled); save.tap()
        let row = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@ AND label BEGINSWITH %@",
                                                  "plan.expand.", "Synthetic plan")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 8))
        XCTAssertEqual(row.label, "Synthetic plan · Inactive")
        XCTAssertEqual(row.value as? String, "Collapsed")
        let planID = String(row.identifier.dropFirst("plan.expand.".count))
        let activation = app.buttons["plan.activation.\(planID)"]
        XCTAssertFalse(activation.exists)
        for _ in 0..<4 where !row.isHittable { app.swipeUp() }
        XCTAssertTrue(row.isHittable); row.tap()
        XCTAssertTrue(activation.waitForExistence(timeout: 5))
        XCTAssertEqual(row.value as? String, "Expanded")
        // The same clearly labeled control must also collapse and reopen the details.
        row.tap()
        XCTAssertFalse(activation.exists)
        XCTAssertEqual(row.value as? String, "Collapsed")
        row.tap()
        XCTAssertTrue(activation.waitForExistence(timeout: 5))
        for _ in 0..<4 where !activation.isHittable { app.swipeUp() }
        XCTAssertTrue(activation.isHittable); activation.tap()
        let active = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label == %@", "Synthetic plan · Active"), object: row)
        XCTAssertEqual(XCTWaiter.wait(for: [active], timeout: 5), .completed)
        app.terminate(); app.launch(); app.tabBars.buttons["Training"].tap()
        XCTAssertTrue(row.waitForExistence(timeout: 15))
        XCTAssertEqual(row.label, "Synthetic plan · Active")
    }

    func testSyntheticCardioEntryEditAndDelete() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US", "-gym.ios.language", "en"]
        app.launch()
        try openCardioHistory(app)
        let rowQuery = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "cardio.expand."))
        let before = try waitForCardioRowSnapshot(app, query: rowQuery)
        let marker = "QA cardio \(UUID().uuidString)"
        try uniqueHittable(app.buttons.matching(identifier: "cardio.add"), description: "Add synthetic cardio").tap()
        let picker = app.buttons["cardio.modality"]
        guard picker.waitForExistence(timeout: 5), picker.isHittable else { throw NativeBackupTestError.fixtureMismatch }
        picker.tap()
        try uniqueHittable(app.buttons.matching(NSPredicate(format: "label == %@", "Walking")), description: "Walking modality").tap()
        let minutes = app.textFields["cardio.minutes"]
        guard minutes.waitForExistence(timeout: 5), minutes.isHittable else { throw NativeBackupTestError.fixtureMismatch }
        minutes.tap(); minutes.typeText("7")
        try closeKeyboardIfPresent(app)
        let note = app.descendants(matching: .any).matching(identifier: "cardio.note").firstMatch
        try ensureReachable(note, in: app, direction: .up)
        note.tap(); note.typeText(marker)
        try closeKeyboardIfPresent(app)
        let save = app.buttons["cardio.save"]
        try ensureReachable(save, in: app, direction: .up)
        guard save.isEnabled else { throw NativeBackupTestError.fixtureMismatch }; save.tap()
        let initialRow = try XCTUnwrap(waitForNewCardioRow(rowQuery, excluding: before, duration: "7 min"), "Exactly one new synthetic cardio row")
        let cardioID = String(initialRow.identifier.dropFirst("cardio.expand.".count))
        guard UUID(uuidString: cardioID) != nil, !before.contains(initialRow.identifier) else { throw NativeBackupTestError.fixtureMismatch }
        let row = app.buttons["cardio.expand.\(cardioID)"]
        guard row.label.contains("7 min"), row.value as? String == "Collapsed" else { throw NativeBackupTestError.fixtureMismatch }
        let editQuery = app.buttons.matching(identifier: "cardio.edit.\(cardioID)")
        XCTAssertFalse(editQuery.firstMatch.exists)
        try verifyOwnedCardio(app, id: cardioID, marker: marker, duration: "7 min")
        guard row.value as? String == "Expanded" else { throw NativeBackupTestError.fixtureMismatch }
        try ensureReachable(editQuery.firstMatch, in: app, direction: .up)
        try uniqueHittable(editQuery, description: "Owned cardio edit").tap()
        let edited = app.textFields["cardio.minutes"]
        guard edited.waitForExistence(timeout: 5), edited.value as? String == "7" else { throw NativeBackupTestError.fixtureMismatch }
        edited.tap(); edited.typeText(XCUIKeyboardKey.delete.rawValue + "9")
        guard edited.value as? String == "9" else { throw NativeBackupTestError.fixtureMismatch }
        try closeKeyboardIfPresent(app)
        try ensureReachable(save, in: app, direction: .up)
        guard save.isEnabled else { throw NativeBackupTestError.fixtureMismatch }; save.tap()
        try verifyOwnedCardio(app, id: cardioID, marker: marker, duration: "9 min")
        let deleteQuery = app.buttons.matching(identifier: "cardio.delete.\(cardioID)")
        try ensureReachable(deleteQuery.firstMatch, in: app, direction: .up)
        try uniqueHittable(deleteQuery, description: "Owned cardio delete").tap()
        try tapVisibleModalAction(app, dialogTitle: "Delete this cardio session?", actionTitle: "Delete cardio")
        let gone = NSPredicate(format: "exists == false")
        XCTAssertEqual(XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: gone, object: row)], timeout: 10), .completed)
        XCTAssertEqual(try waitForCardioRowSnapshot(app, query: rowQuery), before, "Only the owned synthetic cardio row was removed")
        if before.isEmpty {
            XCTAssertTrue(app.staticTexts["No cardio in this period."].waitForExistence(timeout: 5))
        }
    }

    func testCrewGermanAccessibilityNavigation() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(de)", "-gym.ios.language", "de", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
        app.launch(); app.tabBars.buttons["CREW"].tap()
        let request = app.buttons["crew.section.requests"]
        for _ in 0..<4 where !request.isHittable { app.swipeUp() }
        XCTAssertTrue(request.exists); request.tap()
        XCTAssertTrue(app.staticTexts["Eingehende Anfragen"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.tabBars.buttons["Fortschritt"].exists)
        XCTAssertEqual(app.textFields.count, 0)
    }

    func testGermanLargeTextRoute() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(de)", "-gym.ios.language", "de", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
        app.launch()
        XCTAssertTrue(app.tabBars.buttons["Heute"].exists)
        app.buttons["settings.entry"].tap()
        XCTAssertTrue(app.staticTexts["Einstellungen"].waitForExistence(timeout: 5))
        app.swipeUp()
        app.swipeUp()
        XCTAssertTrue(app.buttons["Fertig"].exists)
        app.buttons["Fertig"].tap()
        XCTAssertTrue(app.tabBars.buttons["Fortschritt"].exists)
    }

    func testOfflineCoachEnglishQuestionAndSource() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US", "-gym.ios.language", "en"]
        app.launch(); app.tabBars.buttons["Coach"].tap()
        let field = app.textFields["knowledge.question"]
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        for _ in 0..<4 where !field.isHittable { app.swipeUp() }
        XCTAssertTrue(field.isHittable, "Question field must be reachable on a compact screen")
        field.tap(); field.typeText("What does RIR mean?")
        XCTAssertEqual(field.value as? String, "What does RIR mean?", "Verify actual input before submit")
        // Native keyboard action is reachable even when the primary button is covered.
        let keyboard = app.keyboards.firstMatch
        if keyboard.exists {
            let search = keyboard.buttons.matching(NSPredicate(format: "label ==[c] %@ OR identifier ==[c] %@", "Search", "Search")).firstMatch
            XCTAssertTrue(search.waitForExistence(timeout: 5), "Search key must be exposed on the software keyboard")
            XCTAssertTrue(search.isHittable, "Search key must be reachable")
            search.tap()
        } else {
            // No software keyboard: exercise the same Return action with hardware input.
            field.typeText("\n")
        }
        let keyboardHidden = NSPredicate(format: "exists == false")
        XCTAssertEqual(XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: keyboardHidden, object: keyboard)], timeout: 5), .completed, "Submitting must dismiss the software keyboard")
        let answer = app.staticTexts["knowledge.answer.rir"]
        XCTAssertTrue(answer.waitForExistence(timeout: 5))
        XCTAssertTrue(answer.label.contains("technically sound repetitions"))
        let source = app.descendants(matching: .any).matching(identifier: "knowledge.source.FIT-RIR-2024").firstMatch
        XCTAssertTrue(source.waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["knowledge.limit.FIT-RIR-2024"].exists)
        // Never tap a source in CI: external browsing must be a deliberate real-user action.
        for _ in 0..<4 where !field.isHittable { app.swipeDown() }
        XCTAssertTrue(field.isHittable); field.tap(); field.typeText("My knee hurts")
        XCTAssertEqual(field.value as? String, "My knee hurts")
        if keyboard.exists {
            let done = app.buttons["knowledge.dismissKeyboard"]
            XCTAssertTrue(done.waitForExistence(timeout: 5), "Accessible dismiss affordance must be present")
            XCTAssertTrue(done.isHittable, "Dismiss action must be reachable with keyboard open")
            done.tap()
            XCTAssertEqual(XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: keyboardHidden, object: keyboard)], timeout: 5), .completed, "Dismiss action must hide the software keyboard")
            // Dismiss preserves the draft but changes neither the answer nor the unsupported state.
            XCTAssertEqual(field.value as? String, "My knee hurts")
            XCTAssertFalse(app.staticTexts["knowledge.unsupported"].exists)
            let ask = app.buttons["knowledge.ask"]
            for _ in 0..<4 where !ask.isHittable { app.swipeUp() }
            XCTAssertTrue(ask.isEnabled, "Primary button accepts the nonempty draft")
            XCTAssertTrue(ask.isHittable, "Primary button must be reachable after dismissing keyboard")
            ask.tap()
        } else {
            field.typeText("\n")
        }
        XCTAssertTrue(app.staticTexts["knowledge.unsupported"].waitForExistence(timeout: 5))
        XCTAssertFalse(answer.exists)
        XCTAssertFalse(source.exists)
        app.tabBars.buttons["Training"].tap()
        XCTAssertTrue(app.staticTexts["Training plans"].waitForExistence(timeout: 5))
        app.terminate(); app.launch(); app.tabBars.buttons["Coach"].tap()
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        XCTAssertFalse(app.staticTexts["knowledge.unsupported"].exists)
        XCTAssertFalse(answer.exists)
    }

    func testOfflineCoachGermanAccessibilityTopicPicker() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(de)", "-gym.ios.language", "de", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
        app.launch(); app.tabBars.buttons["Coach"].tap()
        let choose = app.buttons["knowledge.choose"]
        XCTAssertTrue(choose.waitForExistence(timeout: 10))
        for _ in 0..<7 where !choose.isHittable { app.swipeUp() }
        XCTAssertTrue(choose.isHittable); choose.tap()
        let option = app.buttons["Wiederholungen in Reserve (RIR)"]
        XCTAssertTrue(option.waitForExistence(timeout: 5)); option.tap()
        let answer = app.staticTexts["knowledge.answer.rir"]
        XCTAssertTrue(answer.waitForExistence(timeout: 5))
        for _ in 0..<6 where !answer.isHittable { app.swipeUp() }
        XCTAssertTrue(answer.label.contains("technisch saubere Wiederholungen"))
        XCTAssertTrue(app.staticTexts["knowledge.limit.FIT-RIR-2024"].exists)
        XCTAssertTrue(app.tabBars.buttons["Fortschritt"].exists)
    }


    func testWeeklyCoachGermanLargeTextPeriodAndCardioSeparate() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(de)", "-AppleLocale", "de_DE", "-gym.ios.language", "de", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
        app.launch(); app.tabBars.buttons["Coach"].tap()
        let picker = app.buttons["weekly.period"]
        for _ in 0..<14 where !picker.isHittable { app.swipeUp() }
        XCTAssertTrue(picker.waitForExistence(timeout: 10)); XCTAssertTrue(picker.isHittable)
        let status = app.staticTexts["weekly.windowStatus"]
        XCTAssertTrue(status.waitForExistence(timeout: 10)); XCTAssertTrue(status.label.contains("noch nicht vollständig"))
        let range = app.staticTexts["weekly.range"]
        XCTAssertTrue(range.exists); let currentRange = range.label
        picker.tap()
        let previous = app.buttons["Letzte Woche"]
        XCTAssertTrue(previous.waitForExistence(timeout: 5)); previous.tap()
        let previousStatus = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label == %@", "Abgeschlossene Kalenderwoche."), object: status)
        XCTAssertEqual(XCTWaiter.wait(for: [previousStatus], timeout: 10), .completed)
        XCTAssertNotEqual(range.label, currentRange)
        let cardio = app.staticTexts["Ausdauer getrennt"]
        for _ in 0..<12 where !cardio.isHittable { app.swipeUp() }
        XCTAssertTrue(cardio.exists)
        XCTAssertTrue(app.staticTexts["Ausdauer wird nicht als Kraftvolumen oder Arbeitssatz gezählt."].exists)
        XCTAssertTrue(app.tabBars.buttons["Fortschritt"].exists)
    }

    /// Run only in the isolated simulator CI. Export includes existing local data; the only
    /// mutation between export and replacement is our uniquely identified synthetic cardio row.
    /// A disposable simulator is required; do not run this destructive-flow test on a personal device.
    func testNativeLocalBackupRoundTripCancelAndRestore() throws {
        #if targetEnvironment(simulator)
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US", "-gym.ios.language", "en"]
        app.launch()
        let filename = "GymOS-QA-\(UUID().uuidString)"
        let marker = "QA backup \(UUID().uuidString)"
        let strengthBefore = try captureStrengthVolumeLabels(app)
        try openCardioHistory(app)
        let rowQuery = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "cardio.expand."))
        // Observe the existing visible rows first. Never choose a fixture by position alone.
        XCTAssertTrue(app.staticTexts["Cardio history"].firstMatch.waitForExistence(timeout: 10))
        let before = try waitForCardioRowSnapshot(app, query: rowQuery)
        app.buttons["cardio.add"].tap()
        let modality = app.buttons["cardio.modality"]
        XCTAssertTrue(modality.waitForExistence(timeout: 5)); modality.tap()
        app.buttons["Walking"].tap()
        let minutes = app.textFields["cardio.minutes"]
        minutes.tap(); minutes.typeText("13")
        try closeKeyboardIfPresent(app)
        let note = app.descendants(matching: .any).matching(identifier: "cardio.note").firstMatch
        try ensureReachable(note, in: app, direction: .up)
        note.tap(); note.typeText(marker)
        try closeKeyboardIfPresent(app)
        let save = app.buttons["cardio.save"]
        try ensureReachable(save, in: app, direction: .up)
        guard save.isEnabled else { throw NativeBackupTestError.unreachable("Save fixture") }; save.tap()
        let ownedRow = try XCTUnwrap(waitForNewCardioRow(rowQuery, excluding: before, duration: "13 min"), "Exactly one new synthetic cardio row must exist")
        let fixtureID = String(ownedRow.identifier.dropFirst("cardio.expand.".count))
        guard UUID(uuidString: fixtureID) != nil, !before.contains(ownedRow.identifier) else { throw NativeBackupTestError.fixtureMismatch }
        try verifyOwnedCardio(app, id: fixtureID, marker: marker, duration: "13 min")
        try closeCardioHistory(app)

        try openBackupSettings(app)
        let export = app.buttons["backup.export"]
        try ensureReachable(export, in: app, direction: .up)
        export.tap()
        let exportWarning = app.staticTexts["Save unencrypted backup?"].firstMatch
        guard exportWarning.waitForExistence(timeout: 5) else { throw NativeBackupTestError.unreachable("Unencrypted export warning") }
        try tapBackupDialogAction(app, identifier: "backup.confirmExport", title: "Export JSON")
        // Explicit local destination only; never choose Recents/iCloud/third-party provider.
        let exporter = try localFilesPicker(app, saving: true)
        try setUniqueBackupFilename(filename, picker: exporter)
        let localTitle = exporter.navigationBars["On My iPhone"].firstMatch
        guard localTitle.exists else { throw NativeBackupTestError.noLocalPicker }
        let saveFile = try uniqueHittable(exporter.buttons.matching(NSPredicate(format: "label == %@", "Save")), description: "Local Save")
        saveFile.tap()
        let exported = app.staticTexts["backup.notice"]
        guard exported.waitForExistence(timeout: 20), exported.label == "Backup exported." else { throw NativeBackupTestError.missingFilename }
        try closeBackupSettings(app)

        // Modify exactly the row we created, verifying marker and UUID first.
        try openCardioHistory(app)
        try verifyOwnedCardio(app, id: fixtureID, marker: marker, duration: "13 min")
        let editQuery = app.buttons.matching(identifier: "cardio.edit.\(fixtureID)")
        try ensureReachable(editQuery.firstMatch, in: app, direction: .up)
        try uniqueHittable(editQuery, description: "Owned fixture edit").tap()
        let existing = app.textFields["cardio.minutes"]
        guard existing.waitForExistence(timeout: 5), existing.value as? String == "13" else { throw NativeBackupTestError.fixtureMismatch }
        existing.tap(); existing.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 2) + "17")
        guard existing.value as? String == "17" else { throw NativeBackupTestError.fixtureMismatch }
        try closeKeyboardIfPresent(app)
        try ensureReachable(save, in: app, direction: .up)
        guard save.isEnabled else { throw NativeBackupTestError.unreachable("Save owned fixture edit") }; save.tap()
        try verifyOwnedCardio(app, id: fixtureID, marker: marker, duration: "17 min")
        try closeCardioHistory(app)

        // 1. Cancel the actual system picker; never select a document.
        try openBackupSettings(app)
        try beginBackupImport(app)
        let cancelPicker = try localFilesPicker(app, saving: false)
        let pickerCancel = try uniqueHittable(cancelPicker.buttons.matching(NSPredicate(format: "label == %@", "Cancel")), description: "File picker cancel")
        pickerCancel.tap()
        try requirePreviewClosed(app)
        try closeBackupSettings(app)
        try openCardioHistory(app); try verifyOwnedCardio(app, id: fixtureID, marker: marker, duration: "17 min"); try closeCardioHistory(app)

        // 2. Selecting a valid JSON opens a reviewed preview but never changes local rows yet.
        try openBackupSettings(app); try beginBackupImport(app)
        try selectOwnedBackup(filename, app: app)
        let expectedCount = try readReviewedCardioCount(app)
        guard expectedCount >= before.count + 1 else { throw NativeBackupTestError.invalidPreviewCount }
        let cancelPreview = app.buttons["backup.cancelPreview"]
        try ensureReachable(cancelPreview, in: app, direction: .up)
        try uniqueHittable(app.buttons.matching(identifier: "backup.cancelPreview"), description: "Cancel reviewed preview").tap()
        try requirePreviewClosed(app)
        try closeBackupSettings(app)
        try openCardioHistory(app); try verifyOwnedCardio(app, id: fixtureID, marker: marker, duration: "17 min"); try closeCardioHistory(app)

        // 3. Cancellation at the second, destructive confirmation is also nonmutating.
        try openBackupSettings(app); try beginBackupImport(app); try selectOwnedBackup(filename, app: app)
        guard try readReviewedCardioCount(app) == expectedCount else { throw NativeBackupTestError.invalidPreviewCount }
        try openReplaceConfirmation(app)
        try tapBackupDialogAction(app, identifier: "backup.cancelConfirmation", title: "Cancel")
        guard app.staticTexts["backup.preview"].waitForExistence(timeout: 5) else { throw NativeBackupTestError.invalidPreviewCount }
        try ensureReachable(cancelPreview, in: app, direction: .up)
        try uniqueHittable(app.buttons.matching(identifier: "backup.cancelPreview"), description: "Cancel reviewed preview").tap()
        try requirePreviewClosed(app)
        try closeBackupSettings(app)
        try openCardioHistory(app); try verifyOwnedCardio(app, id: fixtureID, marker: marker, duration: "17 min"); try closeCardioHistory(app)

        // 4. Explicit replacement of our own current-state export restores the exact UUID.
        // No other test or user data is changed since export, so the baseline snapshot remains intact.
        try openBackupSettings(app); try beginBackupImport(app); try selectOwnedBackup(filename, app: app)
        guard try readReviewedCardioCount(app) == expectedCount else { throw NativeBackupTestError.invalidPreviewCount }
        try openReplaceConfirmation(app)
        try tapBackupDialogAction(app, identifier: "backup.confirmReplace", title: "Replace local data")
        let restored = app.staticTexts["backup.notice"]
        guard restored.waitForExistence(timeout: 20), restored.label == "Reviewed backup restored." else { throw NativeBackupTestError.invalidPreviewCount }
        try closeBackupSettings(app)
        app.terminate(); app.launch()
        try openCardioHistory(app)
        try verifyOwnedCardio(app, id: fixtureID, marker: marker, duration: "13 min")
        // Cleanup only our exact UUID after its marker has been checked. Never select all rows.
        let deleteQuery = app.buttons.matching(identifier: "cardio.delete.\(fixtureID)")
        try ensureReachable(deleteQuery.firstMatch, in: app, direction: .up)
        try uniqueHittable(deleteQuery, description: "Owned fixture delete").tap()
        guard app.staticTexts["Delete this cardio session?"].firstMatch.waitForExistence(timeout: 5) else { throw NativeBackupTestError.fixtureMismatch }
        try tapVisibleModalAction(app, dialogTitle: "Delete this cardio session?", actionTitle: "Delete cardio")
        let gone = NSPredicate(format: "exists == false")
        XCTAssertEqual(XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: gone, object: app.buttons["cardio.expand.\(fixtureID)"])], timeout: 10), .completed)
        XCTAssertEqual(try waitForCardioRowSnapshot(app, query: rowQuery), before, "Only the owned fixture row was removed")
        try closeCardioHistory(app)
        XCTAssertEqual(try captureStrengthVolumeLabels(app), strengthBefore, "Existing visible strength history must remain unchanged after the restore and fixture cleanup")
        // The uniquely named backup lives only in this disposable simulator's local Files root.
        // No generic delete or cloud cleanup is safe; the ephemeral runner removes its test data.
        #else
        throw XCTSkip("Synthetic destructive backup replacement requires an isolated simulator")
        #endif
    }

    private enum BackupScrollDirection { case up, down }
    private func ensureReachable(_ element: XCUIElement, in app: XCUIApplication, direction: BackupScrollDirection) throws {
        for _ in 0..<8 where !element.isHittable { if direction == .up { app.swipeUp() } else { app.swipeDown() } }
        guard element.exists, element.isHittable else { throw NativeBackupTestError.unreachable(element.identifier) }
    }

    /// Throws a genuine test failure, not a skipped-success workaround.
    private enum NativeBackupTestError: Error { case unreachable(String), noLocalPicker, ambiguousDocument, invalidPreviewCount, missingFilename, fixtureMismatch }

    private func closeKeyboardIfPresent(_ app: XCUIApplication) throws {
        let keyboard = app.keyboards.firstMatch
        if keyboard.exists {
            // Identify the exact CardioEditor keyboard accessory, never a navigation Done.
            let done = try uniqueHittable(app.buttons.matching(identifier: "cardio.dismissKeyboard"), description: "Cardio keyboard Done")
            done.tap()
            guard XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: keyboard)], timeout: 5) == .completed else { throw NativeBackupTestError.unreachable("Dismissed cardio keyboard") }
        }
    }

    private func uniqueHittable(_ query: XCUIElementQuery, description: String) throws -> XCUIElement {
        let deadline = Date().addingTimeInterval(5)
        repeat {
            let matches = query.allElementsBoundByIndex
            if matches.count == 1, let element = matches.first, element.isEnabled, element.isHittable { return element }
            // Multiple matches are not silently reduced to an arbitrary first control.
            if matches.count > 1 { throw NativeBackupTestError.unreachable("Ambiguous \(description)") }
            RunLoop.current.run(until: Date().addingTimeInterval(0.25))
        } while Date() < deadline
        throw NativeBackupTestError.unreachable(description)
    }

    private func captureStrengthVolumeLabels(_ app: XCUIApplication) throws -> [String] {
        app.tabBars.buttons["Progress"].tap()
        XCTAssertTrue(app.staticTexts["Training history"].firstMatch.waitForExistence(timeout: 10))
        let query = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Volume: "))
        let deadline = Date().addingTimeInterval(10)
        repeat {
            let rows = query.allElementsBoundByIndex.map(\.label)
            if !rows.isEmpty || app.staticTexts["Complete a workout to see it here."].exists { return rows.sorted() }
            RunLoop.current.run(until: Date().addingTimeInterval(0.25))
        } while Date() < deadline
        throw NativeBackupTestError.unreachable("Completed strength history loading")
    }
    private func openCardioHistory(_ app: XCUIApplication) throws {
        app.tabBars.buttons["Today"].tap()
        let open = app.buttons["cardio.open"]
        XCTAssertTrue(open.waitForExistence(timeout: 15)); try ensureReachable(open, in: app, direction: .down); open.tap()
        XCTAssertTrue(app.buttons["cardio.add"].waitForExistence(timeout: 10))
    }
    private func closeCardioHistory(_ app: XCUIApplication) throws {
        let done = app.navigationBars.buttons["Done"].firstMatch
        XCTAssertTrue(done.waitForExistence(timeout: 5)); XCTAssertTrue(done.isHittable); done.tap()
        XCTAssertTrue(app.tabBars.buttons["Today"].waitForExistence(timeout: 5))
    }
    private func waitForCardioRowSnapshot(_ app: XCUIApplication, query: XCUIElementQuery) throws -> Set<String> {
        let deadline = Date().addingTimeInterval(10)
        repeat {
            let rows = Set(query.allElementsBoundByIndex.map(\.identifier))
            if !rows.isEmpty || app.staticTexts["No cardio in this period."].exists { return rows }
            RunLoop.current.run(until: Date().addingTimeInterval(0.25))
        } while Date() < deadline
        throw NativeBackupTestError.unreachable("Completed cardio history loading")
    }
    private func waitForNewCardioRow(_ query: XCUIElementQuery, excluding prior: Set<String>, duration: String) -> XCUIElement? {
        let deadline = Date().addingTimeInterval(10)
        repeat {
            let matches = query.allElementsBoundByIndex.filter { !prior.contains($0.identifier) && $0.label.hasPrefix("Walking · ") && $0.label.hasSuffix(" · \(duration)") }
            if matches.count == 1 { return matches.first }
            if matches.count > 1 { return nil }
            RunLoop.current.run(until: Date().addingTimeInterval(0.25))
        } while Date() < deadline
        return nil
    }
    private func verifyOwnedCardio(_ app: XCUIApplication, id: String, marker: String, duration: String) throws {
        let markerPrefixes = ["QA backup ", "QA cardio "]
        guard UUID(uuidString: id) != nil,
              markerPrefixes.contains(where: { marker.hasPrefix($0) && UUID(uuidString: String(marker.dropFirst($0.count))) != nil }) else { throw NativeBackupTestError.fixtureMismatch }
        let rowQuery = app.buttons.matching(identifier: "cardio.expand.\(id)")
        let row = rowQuery.firstMatch
        guard row.waitForExistence(timeout: 10), rowQuery.count == 1,
              row.identifier == "cardio.expand.\(id)",
              XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: NSPredicate(format: "label BEGINSWITH %@ AND label ENDSWITH %@", "Walking · ", " · \(duration)"), object: row)], timeout: 10) == .completed else { throw NativeBackupTestError.fixtureMismatch }
        if row.value as? String != "Expanded" { try ensureReachable(row, in: app, direction: .up); row.tap() }
        let noteQuery = app.staticTexts.matching(identifier: "cardio.note.\(id)")
        let unknownQuery = app.staticTexts.matching(identifier: "cardio.distanceUnknown.\(id)")
        let note = noteQuery.firstMatch; let unknown = unknownQuery.firstMatch
        // The per-row identifiers establish the marker and distance belong to this exact UUID.
        guard row.value as? String == "Expanded",
              note.waitForExistence(timeout: 5), noteQuery.count == 1, note.label == marker,
              unknown.waitForExistence(timeout: 5), unknownQuery.count == 1, unknown.label == "Distance not recorded." else {
            throw NativeBackupTestError.fixtureMismatch
        }
    }
    private func openBackupSettings(_ app: XCUIApplication) throws {
        let settings = app.buttons["settings.entry"].firstMatch
        XCTAssertTrue(settings.waitForExistence(timeout: 5)); settings.tap()
        XCTAssertTrue(app.staticTexts["Settings"].firstMatch.waitForExistence(timeout: 5))
        try ensureReachable(app.buttons["backup.export"], in: app, direction: .up)
    }
    private func closeBackupSettings(_ app: XCUIApplication) throws {
        let done = app.navigationBars.buttons["Done"].firstMatch
        XCTAssertTrue(done.waitForExistence(timeout: 5)); XCTAssertTrue(done.isHittable); done.tap()
        XCTAssertTrue(app.tabBars.buttons["Today"].waitForExistence(timeout: 5))
    }
    private func requirePreviewClosed(_ app: XCUIApplication) throws {
        let predicate = NSPredicate(format: "exists == false")
        let preview = app.staticTexts["backup.preview"]
        guard XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: predicate, object: preview)], timeout: 5) == .completed else { throw NativeBackupTestError.invalidPreviewCount }
    }
    private func beginBackupImport(_ app: XCUIApplication) throws {
        try requirePreviewClosed(app)
        let entry = app.buttons.matching(identifier: "backup.import")
        try ensureReachable(entry.firstMatch, in: app, direction: .up)
        try uniqueHittable(entry, description: "Backup import").tap()
    }
    private func tapBackupDialogAction(_ app: XCUIApplication, identifier: String, title: String) throws {
        // Restrict each action to its intended, visible confirmation dialog; never use a global
        // identifier query (SwiftUI can expose multiple accessibility representations).
        let dialogTitle: String
        switch (identifier, title) {
        case ("backup.confirmExport", "Export JSON"): dialogTitle = "Save unencrypted backup?"
        case ("backup.cancelConfirmation", "Cancel"), ("backup.confirmReplace", "Replace local data"): dialogTitle = "Replace all local data?"
        default: throw NativeBackupTestError.unreachable("Unexpected confirmation action")
        }
        try tapVisibleModalAction(app, dialogTitle: dialogTitle, actionTitle: title)
    }
    private func tapVisibleModalAction(_ app: XCUIApplication, dialogTitle: String, actionTitle: String) throws {
        let deadline = Date().addingTimeInterval(6)
        var lastCounts = "not observed"
        repeat {
            // Actual typed sheet/alert containers only, with the exact dialog title.
            let modalCandidates = (app.sheets.allElementsBoundByIndex + app.alerts.allElementsBoundByIndex)
                .filter { $0.exists && ($0.label == dialogTitle || $0.staticTexts.matching(NSPredicate(format: "label == %@", dialogTitle)).count == 1) }
            let candidates = modalCandidates.flatMap {
                $0.buttons.matching(NSPredicate(format: "label == %@", actionTitle)).allElementsBoundByIndex
            }
            let reachable = candidates.filter { $0.exists && $0.isEnabled && $0.isHittable }
            // Never deduplicate by frame or pick an arbitrary first accessibility match.
            // If one actual modal contains exactly one enabled/hittable action of the requested label,
            // hidden duplicate representations do not create an alternate reachable target.
            if modalCandidates.count == 1, reachable.count == 1, let action = reachable.first {
                action.tap(); return
            }
            lastCounts = "modalCount=\(modalCandidates.count), matchingButtonCount=\(candidates.count), reachableButtonCount=\(reachable.count)"
            RunLoop.current.run(until: Date().addingTimeInterval(0.25))
        } while Date() < deadline
        // Fixed test-route text + counts only, never dump a screen or personal data.
        throw NativeBackupTestError.unreachable("Modal \(actionTitle) (\(lastCounts))")
    }
    private func openReplaceConfirmation(_ app: XCUIApplication) throws {
        let replaceQuery = app.buttons.matching(identifier: "backup.replace")
        try ensureReachable(replaceQuery.firstMatch, in: app, direction: .up)
        try uniqueHittable(replaceQuery, description: "Review replacement").tap()
        guard app.staticTexts["Replace all local data?"].firstMatch.waitForExistence(timeout: 5) else { throw NativeBackupTestError.unreachable("Destructive confirmation title") }
    }
    private func readReviewedCardioCount(_ app: XCUIApplication) throws -> Int {
        guard app.staticTexts["backup.preview"].waitForExistence(timeout: 20) else { throw NativeBackupTestError.invalidPreviewCount }
        let counter = app.descendants(matching: .any).matching(identifier: "backup.count.cardio").firstMatch
        guard counter.waitForExistence(timeout: 5) else { throw NativeBackupTestError.invalidPreviewCount }
        guard let value = counter.value as? String, let count = Int(value) else { throw NativeBackupTestError.invalidPreviewCount }
        return count
    }
    /// Real system UI only. Use either app-hosted document picker or Files remote view service.
    /// Refuse to save or select until the local destination is visible by exact navigation title.
    private func localFilesPicker(_ app: XCUIApplication, saving: Bool) throws -> XCUIApplication {
        let documents = XCUIApplication(bundleIdentifier: "com.apple.DocumentsApp")
        let deadline = Date().addingTimeInterval(15)
        repeat {
            for picker in [app, documents] where picker.state == .runningForeground {
                if picker.navigationBars["On My iPhone"].firstMatch.exists { return picker }
                let local = picker.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "On My iPhone")).firstMatch
                if local.exists && local.isHittable {
                    local.tap()
                    if picker.navigationBars["On My iPhone"].firstMatch.waitForExistence(timeout: 5) { return picker }
                }
                // 'Browse' is the only allowed intermediary screen. Never open Recents or iCloud.
                let browse = picker.buttons["Browse"].firstMatch
                if browse.exists && browse.isHittable { browse.tap() }
                let locations = picker.navigationBars.buttons["Locations"].firstMatch
                if locations.exists && locations.isHittable { locations.tap() }
            }
            RunLoop.current.run(until: Date().addingTimeInterval(0.25))
        } while Date() < deadline
        XCTFail("Native \(saving ? "export" : "import") picker has no verifiable On My iPhone location. No file was written/selected.")
        throw NativeBackupTestError.noLocalPicker
    }
    private func setUniqueBackupFilename(_ name: String, picker: XCUIApplication) throws {
        // Only edit an exact default-filename field; never overwrite a generic existing file.
        let fieldQuery = picker.textFields.matching(NSPredicate(format: "value == %@ OR value == %@", "GYM.OS-backup", "GYM.OS-backup.json"))
        if !fieldQuery.firstMatch.exists {
            let titleQuery = picker.buttons.matching(NSPredicate(format: "label == %@", "GYM.OS-backup"))
            if titleQuery.firstMatch.exists { try uniqueHittable(titleQuery, description: "Filename edit").tap() }
        }
        let field = try uniqueHittable(fieldQuery, description: "Unique editable default filename")
        guard let old = field.value as? String else { throw NativeBackupTestError.missingFilename }
        // Capture stable editable field only if exactly one current text field matches old value.
        let textFields = picker.textFields.allElementsBoundByIndex
        let indices = textFields.indices.filter { textFields[$0].value as? String == old }
        guard indices.count == 1, let index = indices.first else { throw NativeBackupTestError.missingFilename }
        let editable = picker.textFields.element(boundBy: index)
        editable.tap(); editable.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: old.count) + name)
        guard (editable.value as? String) == name || (editable.value as? String) == name + ".json" else {
            XCTFail("Unique fixture filename must be entered before Save")
            throw NativeBackupTestError.missingFilename
        }
    }
    private func selectOwnedBackup(_ name: String, app: XCUIApplication) throws {
        let picker = try localFilesPicker(app, saving: false)
        guard picker.navigationBars["On My iPhone"].firstMatch.exists else { throw NativeBackupTestError.noLocalPicker }
        let predicate = NSPredicate(format: "label == %@ OR label == %@", name, name + ".json")
        let deadline = Date().addingTimeInterval(15)
        var scrolls = 0
        var didSelect = false
        repeat {
            guard picker.navigationBars["On My iPhone"].firstMatch.exists else { throw NativeBackupTestError.noLocalPicker }
            // Prefer a single actual selectable file cell. A cell and its matching text
            // child must not count as separate matching files; multiple cells always fail.
            let matchingCells = picker.cells.allElementsBoundByIndex.filter { cell in
                predicate.evaluate(with: cell) || cell.staticTexts.matching(predicate).count > 0
            }
            if matchingCells.count > 1 { throw NativeBackupTestError.ambiguousDocument }
            if let cell = matchingCells.first {
                if cell.isHittable && cell.isEnabled { cell.tap(); didSelect = true; break }
            } else {
                let matchingButtons = picker.buttons.matching(predicate).allElementsBoundByIndex
                if matchingButtons.count > 1 { throw NativeBackupTestError.ambiguousDocument }
                if let button = matchingButtons.first, button.isHittable && button.isEnabled { button.tap(); didSelect = true; break }
            }
            // Scroll only within proven local root; no arbitrary descendants are tapped.
            if scrolls < 6 { picker.swipeUp(); scrolls += 1 }
            RunLoop.current.run(until: Date().addingTimeInterval(0.25))
        } while Date() < deadline
        guard didSelect, app.staticTexts["backup.preview"].waitForExistence(timeout: 20) else { throw NativeBackupTestError.ambiguousDocument }
    }

}
