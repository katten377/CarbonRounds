import XCTest

final class CarbonRoundsUITests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    private func launch(light: Bool = false, largeType: Bool = false) -> XCUIApplication {
        let app = XCUIApplication()
        // The Debug-only fixture uses no network, disk state, account, or notification permissions.
        app.launchArguments = ["--ui-testing"]
        if light { app.launchArguments.append("--light") }
        if largeType {
            app.launchArguments += ["-UIPreferredContentSizeCategoryName",
                                    "UICTContentSizeCategoryAccessibilityXXXL"]
        }
        app.launch()
        XCTAssertTrue(app.buttons["tab.rounds"].waitForExistence(timeout: 10))
        return app
    }

    private func capture(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    private func visible(_ element: XCUIElement, in app: XCUIApplication) {
        for _ in 0..<6 {
            if element.exists && element.isHittable { return }
            app.swipeUp()
        }
        XCTAssertTrue(element.isHittable, "Control should be visible after scrolling")
    }

    func testSkipRestoreAndCountdown() {
        let app = launch()
        let skip = app.buttons["contest.101.skip"]
        XCTAssertTrue(skip.waitForExistence(timeout: 5))
        XCTAssertTrue(skip.label.contains("Пропустить"))
        let countdown = app.descendants(matching: .any)["countdown"].firstMatch
        XCTAssertTrue(countdown.exists)
        capture("01-dark-rounds")

        skip.tap()
        XCTAssertTrue(skip.label.contains("Вернуть"))
        capture("02-skipped-round")
        skip.tap()
        XCTAssertTrue(skip.label.contains("Пропустить"))

        app.buttons["tab.settings"].tap()
        XCTAssertTrue(app.buttons["theme.dark"].waitForExistence(timeout: 5))
        capture("03-dark-settings")
    }

    func testLightThemeAndAccent() {
        let app = launch(light: true)
        capture("04-light-rounds")
        app.buttons["tab.settings"].tap()
        let light = app.buttons["theme.light"]
        XCTAssertTrue(light.waitForExistence(timeout: 5))
        capture("05-light-settings")
        app.buttons["theme.dark"].tap()

        let accent = app.buttons["accent.menu"]
        XCTAssertTrue(accent.exists)
        accent.tap()
        let mint = app.buttons["Мята"]
        XCTAssertTrue(mint.waitForExistence(timeout: 5))
        mint.tap()
        XCTAssertEqual(accent.value as? String, "Мята")
        capture("06-dark-mint-settings")

        app.buttons["tab.rounds"].tap()
        XCTAssertTrue(app.buttons["contest.101.skip"].waitForExistence(timeout: 5))
        capture("07-dark-mint-rounds")
    }

    func testReminderEditorRejectsZeroAndSavesValidIntervals() {
        let app = launch()
        app.buttons["tab.settings"].tap()
        let edit = app.buttons["reminders.edit"]
        visible(edit, in: app)
        edit.tap()

        let input = app.descendants(matching: .any)["reminders.input"].firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 5))
        let clear = app.buttons["reminders.clear"]
        XCTAssertTrue(clear.isHittable)
        clear.tap()
        input.tap()
        input.typeText("0")
        XCTAssertEqual(input.value as? String, "0", "Exercise validation with an actual invalid value")

        let save = app.buttons["reminders.save"]
        visible(save, in: app)
        save.tap()
        XCTAssertTrue(app.staticTexts["reminders.error"].waitForExistence(timeout: 5))
        capture("08-invalid-reminder-interval")

        clear.tap()
        input.tap()
        input.typeText("60, 10")
        XCTAssertEqual(input.value as? String, "60, 10")
        visible(save, in: app)
        save.tap()
        XCTAssertTrue(edit.waitForExistence(timeout: 5))
        XCTAssertEqual(edit.value as? String, "60, 10", "Settings must reflect the saved intervals")
    }

    func testAccessibilitySizeControlsRemainReachable() {
        let app = launch(largeType: true)
        let skip = app.buttons["contest.101.skip"]
        visible(skip, in: app)
        capture("09-accessibility-rounds")
        app.buttons["tab.settings"].tap()
        XCTAssertTrue(app.buttons["theme.system"].waitForExistence(timeout: 5))
        capture("10-accessibility-settings")
    }
}
