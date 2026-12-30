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

    func testSyntheticCardioEntryEditAndDelete() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US", "-gym.ios.language", "en"]
        app.launch(); app.tabBars.buttons["Today"].tap()
        let open = app.buttons["cardio.open"]
        XCTAssertTrue(open.waitForExistence(timeout: 20))
        for _ in 0..<4 where !open.isHittable { app.swipeUp() }
        open.tap(); app.buttons["cardio.add"].tap()
        let picker = app.buttons["cardio.modality"]
        XCTAssertTrue(picker.waitForExistence(timeout: 5)); picker.tap()
        app.buttons["Walking"].tap()
        let minutes = app.textFields["cardio.minutes"]
        minutes.tap(); minutes.typeText("7") // fictional test fixture only
        let done = app.buttons["Done"].firstMatch; if done.exists && done.isHittable { done.tap() }
        let save = app.buttons["cardio.save"]
        for _ in 0..<5 where !save.isHittable { app.swipeUp() }
        XCTAssertTrue(save.isEnabled); save.tap()
        let initialRow = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@ AND label BEGINSWITH %@",
                                                         "cardio.expand.", "Walking")).firstMatch
        XCTAssertTrue(initialRow.waitForExistence(timeout: 8))
        let cardioID = String(initialRow.identifier.dropFirst("cardio.expand.".count))
        let row = app.buttons["cardio.expand.\(cardioID)"]
        XCTAssertTrue(row.label.contains("7 min"))
        XCTAssertEqual(row.value as? String, "Collapsed")
        let edit = app.buttons["cardio.edit.\(cardioID)"]
        XCTAssertFalse(edit.exists)
        for _ in 0..<4 where !row.isHittable { app.swipeUp() }
        XCTAssertTrue(row.isHittable); row.tap()
        XCTAssertTrue(edit.waitForExistence(timeout: 5))
        XCTAssertEqual(row.value as? String, "Expanded")
        for _ in 0..<4 where !edit.isHittable { app.swipeUp() }
        XCTAssertTrue(edit.isHittable); edit.tap()
        let edited = app.textFields["cardio.minutes"]
        XCTAssertTrue(edited.waitForExistence(timeout: 5)); edited.tap(); edited.typeText(XCUIKeyboardKey.delete.rawValue + "9")
        if done.exists && done.isHittable { done.tap() }
        for _ in 0..<5 where !save.isHittable { app.swipeUp() }
        save.tap()
        XCTAssertTrue(row.waitForExistence(timeout: 8))
        let updated = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label CONTAINS %@", "9 min"), object: row)
        XCTAssertEqual(XCTWaiter.wait(for: [updated], timeout: 8), .completed)
        let delete = app.buttons["cardio.delete.\(cardioID)"]
        if !delete.exists {
            for _ in 0..<4 where !row.isHittable { app.swipeUp() }
            XCTAssertTrue(row.isHittable); row.tap()
        }
        XCTAssertTrue(delete.waitForExistence(timeout: 5))
        for _ in 0..<4 where !delete.isHittable { app.swipeUp() }
        XCTAssertTrue(delete.isHittable); delete.tap()
        let confirmedDelete = app.sheets.buttons["Delete cardio"].firstMatch
        XCTAssertTrue(confirmedDelete.waitForExistence(timeout: 5)); confirmedDelete.tap()
        XCTAssertTrue(app.staticTexts["No cardio in this period."].waitForExistence(timeout: 5))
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

}
