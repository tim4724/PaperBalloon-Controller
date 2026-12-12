import XCTest

final class KeyboardSheetTests: XCTestCase {
    private let app = XCUIApplication()
    private let playerName = "Alex"

    override func setUpWithError() throws {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = ["-pb_profile.name", playerName, "-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
    }

    func testOneDragDismissesCodeSheetAndKeyboard() {
        let title = app.enterPartialRoomCode("A3KX9")
        app.dismissWithOneDrag(from: title)
        XCTAssertTrue(app.buttons["Enter code manually"].firstMatch.isHittable)
    }

    func testOneDragCancelsNameEdit() {
        let chip = app.buttons[playerName].firstMatch
        XCTAssertTrue(chip.waitForExistence(timeout: 10))
        chip.tap()
        let title = app.editNameWithoutSaving()
        app.dismissWithOneDrag(from: title)
        XCTAssertTrue(chip.isHittable)
    }
}
