import XCTest

final class RoomJourneyTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUpWithError() throws {
        // Not false: XCTest interrupts a failed async test by exiting the runner, and the
        // run then skips its retry. `require` throws instead.
        continueAfterFailure = true
        XCUIDevice.shared.orientation = .portrait
        app.launchArguments = UITestProfile.arguments + [
            "-uitest.lanAsked", "YES", "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
        ]
    }

    private struct Unmet: Error, CustomStringConvertible { let description: String }

    /// Fails the test and ends it, as `continueAfterFailure = false` would.
    private func require(_ condition: Bool, _ message: String = "", line: UInt = #line) throws {
        if !condition { throw Unmet(description: "Failed at line \(line). \(message)") }
    }

    @MainActor
    func testExpiredCodeThenJoinLeaveAndRejoin() async throws {
        let expired = try await RelayRoom.create()
        try await expired.close()
        let live = try await RelayRoom.create()
        addTeardownBlock { try await live.close() }

        app.launch()
        app.buttons["Enter code manually"].tap()
        try require(app.keyboards.firstMatch.waitForExistence(timeout: 10))
        app.typeText(expired.code)
        try require(app.staticTexts["Room not found."].waitForExistence(timeout: 15))
        app.typeText(String(live.code.prefix(5)))
        XCTAssertEqual(app.textFields["Room code"].value as? String, String(live.code.prefix(5)))
        app.typeText(String(live.code.suffix(1)))

        let web = app.webViews.firstMatch
        app.waitForContractPage()
        web.buttons["Leave"].tap()
        try require(web.waitForNonExistence(timeout: 10))

        // The controller URL has its own six-letter path. The card must keep the typed code.
        let label = live.code.map(String.init).joined(separator: " ")
        let card = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", label)).firstMatch
        try require(card.waitForExistence(timeout: 20))
        card.tap()
        app.waitForContractPage()
        web.buttons["gameEnded + leave"].tap()
        try require(app.buttons["Room is full"].waitForExistence(timeout: 10))
        try require(card.waitForNonExistence(timeout: 5))
    }

    @MainActor
    func testLostRoomShowsRejoinInstructions() throws {
        let file = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "room-lost", withExtension: "html"))
        let page = try LoopbackPage(path: "/LOST01", html: String(contentsOf: file, encoding: .utf8))
        defer { page.stop() }
        app.launchArguments += ["-uitest.deepLink", "http://127.0.0.1:\(page.port)/LOST01"]
        app.launch()
        let lose = app.webViews.firstMatch.buttons["Lose room"]
        try require(lose.waitForExistence(timeout: 30))
        lose.tap()
        let banner = app.buttons["Connection lost. Scan your QR code on the big screen to rejoin."]
        try require(banner.waitForExistence(timeout: 10))
        try require(banner.isHittable)
        try require(banner.waitForNonExistence(timeout: 8))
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
        try require(web.staticTexts["Connected"].waitForExistence(timeout: 10))
        // A quick return can coalesce WebKit's visibility events. Stay away
        // longer on the second pass to exercise normal suspension as well.
        for trip in 1...2 {
            XCUIDevice.shared.press(.home)
            let disconnected = try await room.peer("peer_left", timeout: 10)
            XCTAssertEqual(disconnected, slot)
            if trip == 2 { try await Task.sleep(for: .seconds(4)) }
            app.activate()
            try require(web.staticTexts["Reconnected \(trip)"].waitForExistence(timeout: 15), web.debugDescription)
            let resumed = try await room.peer("peer_joined")
            XCTAssertEqual(resumed, slot)
        }
    }
}
