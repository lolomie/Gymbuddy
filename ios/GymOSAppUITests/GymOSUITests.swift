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
        let row = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", "plan.row.")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 8))
        XCTAssertTrue(app.staticTexts["Inactive"].exists)
        row.tap()
        let activation = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "plan.activation.")).firstMatch
        XCTAssertTrue(activation.waitForExistence(timeout: 5)); activation.tap()
        XCTAssertTrue(app.staticTexts["Active"].waitForExistence(timeout: 5))
        app.terminate(); app.launch(); app.tabBars.buttons["Training"].tap()
        XCTAssertTrue(app.staticTexts["Active"].waitForExistence(timeout: 15))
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
        let row = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", "cardio.row.")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 8)); row.tap()
        let edit = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "cardio.edit.")).firstMatch
        XCTAssertTrue(edit.waitForExistence(timeout: 5)); edit.tap()
        let edited = app.textFields["cardio.minutes"]
        XCTAssertTrue(edited.waitForExistence(timeout: 5)); edited.tap(); edited.typeText(XCUIKeyboardKey.delete.rawValue + "9")
        if done.exists && done.isHittable { done.tap() }
        for _ in 0..<5 where !save.isHittable { app.swipeUp() }
        save.tap()
        XCTAssertTrue(row.waitForExistence(timeout: 8))
        let delete = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "cardio.delete.")).firstMatch
        if !delete.exists { row.tap() }
        XCTAssertTrue(delete.waitForExistence(timeout: 5)); delete.tap()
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
}
