import XCTest

/// The name a player is asked for before their first game.
final class NameScreenTests: XCTestCase {
    private let app = XCUIApplication()
    private var field: XCUIElement { app.textFields["Name"] }
    /// An empty field reports its placeholder as its value.
    private var typed: String {
        let value = field.value as? String ?? ""
        return value == field.placeholderValue ? "" : value
    }

    override func setUpWithError() throws {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = [
            "-uitest.playerName", "", "-uitest.lanAsked", "YES", "-uitest.deepLink", ContractTests.page,
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
        ]
        app.launch()
        XCTAssertTrue(field.waitForExistence(timeout: 15))
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 10))
        XCTAssertEqual(typed, "")
        XCTAssertFalse(app.buttons["Play"].isEnabled)
        XCTAssertTrue(app.staticTexts["Paper Balloon"].exists, "The game's name")
    }

    func testDiceEnablesPlayAfterBlankInput() {
        app.typeText("   ")
        XCTAssertFalse(app.buttons["Play"].isEnabled)
        app.buttons["Generate a random name"].tap()
        XCTAssertFalse(typed.trimmingCharacters(in: .whitespaces).isEmpty)
        XCTAssertTrue(app.buttons["Play"].isEnabled)
    }

    func testFirstGameJoinsUnderTheTypedName() {
        app.typeText("Sam")
        XCTAssertEqual(field.value as? String, "Sam")
        app.buttons["Play"].tap()
        app.waitForContractPage()
        let web = app.webViews.firstMatch
        XCTAssertTrue(web.staticTexts["\"Sam\""].waitForExistence(timeout: 5))
        XCTAssertFalse(app.keyboards.firstMatch.exists)
        // The swipe back belongs to the page once it is up (§9).
        web.switches["off"].tap()
        let window = app.windows.firstMatch
        window.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5))
            .press(forDuration: 0.05, thenDragTo: window.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)))
        XCTAssertFalse(app.staticTexts["HexStacker"].waitForExistence(timeout: 2))
        web.buttons["Leave"].tap()
        XCTAssertTrue(app.buttons["Sam"].firstMatch.waitForExistence(timeout: 10))
    }

    func testBackGoesHomeWithoutJoining() {
        app.navigationBars.buttons.firstMatch.tap()
        XCTAssertTrue(app.buttons["Scan code"].firstMatch.waitForExistence(timeout: 10))
        XCTAssertFalse(field.exists)
        XCTAssertFalse(app.webViews.firstMatch.exists)
        app.buttons["Name"].firstMatch.tap()
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        XCTAssertEqual(typed, "")
    }
}
