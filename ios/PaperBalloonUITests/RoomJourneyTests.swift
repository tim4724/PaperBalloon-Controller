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

    @MainActor
    func testBackgroundDisconnectsAndReturnReclaimsThePlayerSlot() async throws {
        let room = try await RelayRoom.create()
        addTeardownBlock { try await room.close() }
        let file = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "reconnect", withExtension: "html"))
        let page = try LoopbackPage(path: "/controller", html: String(contentsOf: file, encoding: .utf8))
        defer { page.stop() }
        app.launchArguments += ["-uitest.deepLink", "http://127.0.0.1:\(page.port)/controller#\(room.code)"]
        app.launch()

        let slot = try await room.peer("peer_joined", timeout: 30)
        let web = app.webViews.firstMatch
        XCTAssertTrue(web.staticTexts["Connected"].waitForExistence(timeout: 10))
        // A quick return can coalesce WebKit's visibility events. Stay away
        // longer on the second pass to exercise normal suspension as well.
        for trip in 1...2 {
            XCUIDevice.shared.press(.home)
            let disconnected = try await room.peer("peer_left", timeout: 10)
            XCTAssertEqual(disconnected, slot)
            if trip == 2 { try await Task.sleep(for: .seconds(4)) }
            app.activate()
            XCTAssertTrue(web.staticTexts["Reconnected \(trip)"].waitForExistence(timeout: 15), web.debugDescription)
            let resumed = try await room.peer("peer_joined")
            XCTAssertEqual(resumed, slot)
        }
    }
}
