import XCTest

final class KeyboardSheetTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUpWithError() throws {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = UITestProfile.arguments + ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
    }

    func testOneDragDismissesCodeSheetAndKeyboard() {
        let title = app.enterPartialRoomCode("A3KX9")
        XCTAssertEqual(app.textFields["Room code"].value as? String, "A3KX9")
        app.dismissWithOneDrag(from: title)
        XCTAssertTrue(app.buttons["Enter code manually"].firstMatch.isHittable)
    }

    #if targetEnvironment(simulator)
    func testUnavailableCameraOpensManualEntry() {
        let scan = app.buttons["Scan code"].firstMatch
        XCTAssertTrue(scan.waitForExistence(timeout: 10))
        scan.tap()
        XCTAssertTrue(app.staticTexts["Camera unavailable"].waitForExistence(timeout: 5))
        app.buttons["Enter code manually"].firstMatch.tap()
        XCTAssertTrue(app.textFields["Room code"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
    }
    #endif

    func testOneDragCancelsNameEdit() {
        let chip = app.buttons[UITestProfile.name].firstMatch
        XCTAssertTrue(chip.waitForExistence(timeout: 10))
        chip.tap()
        let title = app.editNameWithoutSaving()
        XCTAssertTrue(app.buttons["Generate a random name"].isHittable)
        app.dismissWithOneDrag(from: title)
        XCTAssertTrue(chip.isHittable)
    }
}
