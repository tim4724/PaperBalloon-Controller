import XCTest

final class RoomJourneyTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUpWithError() throws {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = UITestProfile.arguments + [
            "-uitest.lanAsked", "YES", "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
        ]
    }

    @MainActor
    func testExpiredCodeThenJoinLeaveAndRejoin() async throws {
        let expired = try await RelayRoom.create()
        try await expired.close()
        let live = try await RelayRoom.create()
        addTeardownBlock { try await live.close() }

        app.launch()
        app.buttons["Enter code manually"].tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 10))
        app.typeText(expired.code)
        XCTAssertTrue(app.staticTexts["Room not found."].waitForExistence(timeout: 15))
        app.typeText(String(live.code.prefix(5)))
        XCTAssertEqual(app.textFields["Room code"].value as? String, String(live.code.prefix(5)))
        app.typeText(String(live.code.suffix(1)))

        let web = app.webViews.firstMatch
        app.waitForContractPage()
        web.buttons["Leave"].tap()
        XCTAssertTrue(web.waitForNonExistence(timeout: 10))

        // The controller URL has its own six-letter path. The card must keep the typed code.
        let label = live.code.map(String.init).joined(separator: " ")
        let card = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", label)).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 20))
        card.tap()
        app.waitForContractPage()
        web.buttons["gameEnded + leave"].tap()
        XCTAssertTrue(app.buttons["Room is full"].waitForExistence(timeout: 10))
        XCTAssertTrue(card.waitForNonExistence(timeout: 5))
    }
}
