import XCTest

final class GymOSUITests: XCTestCase {
    override func setUpWithError() throws { continueAfterFailure = false }

    func testFourTabsAndOptionalCrew() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-gym.ios.language", "en"]
        app.launch()
        let tabBar = app.tabBars.firstMatch
        XCTAssertTrue(tabBar.buttons["Today"].exists)
        XCTAssertTrue(tabBar.buttons["Training"].exists)
        XCTAssertTrue(tabBar.buttons["Coach"].exists)
        XCTAssertTrue(tabBar.buttons["Progress"].exists)
        XCTAssertTrue(app.buttons["today.training"].exists)
        XCTAssertFalse(app.otherElements["crew.registrationPreview"].exists)
        app.buttons["today.training"].tap()
        XCTAssertTrue(app.staticTexts["Training plans"].waitForExistence(timeout: 5))
        tabBar.buttons["Coach"].tap()
        XCTAssertTrue(app.staticTexts["Train with purpose."].waitForExistence(timeout: 5))
        tabBar.buttons["Progress"].tap()
        XCTAssertTrue(app.staticTexts["Training history"].waitForExistence(timeout: 5))
        app.buttons["crew.entry"].tap()
        XCTAssertTrue(app.staticTexts["Stronger together."].waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["Join or create an account"].exists)
        XCTAssertEqual(app.textFields.count, 0) // no credential collection in the preview
        app.buttons["Done"].tap()
        XCTAssertTrue(app.staticTexts["Training history"].waitForExistence(timeout: 5))
    }

    func testLocalWorkoutPersistence() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US", "-gym.ios.language", "en"]
        app.launch()
        app.tabBars.buttons["Training"].tap()
        let start = app.buttons["workout.start"]
        XCTAssertTrue(start.waitForExistence(timeout: 20))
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
        app.buttons["workout.confirmSet"].tap()
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "workout.confirmedSet").firstMatch.waitForExistence(timeout: 5))
        app.buttons["workout.finish"].tap()
        XCTAssertTrue(start.waitForExistence(timeout: 5))
        app.tabBars.buttons["Progress"].tap()
        XCTAssertTrue(app.staticTexts["Volume: 500 kg"].firstMatch.waitForExistence(timeout: 5))
        app.terminate(); app.launch(); app.tabBars.buttons["Progress"].tap()
        XCTAssertTrue(app.staticTexts["Volume: 500 kg"].firstMatch.waitForExistence(timeout: 15))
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
