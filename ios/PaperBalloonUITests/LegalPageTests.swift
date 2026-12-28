import XCTest

final class LegalPageTests: XCTestCase {
    func testRetryLoadsTheOriginalDocumentAfterServiceRecovers() throws {
        let page = try LoopbackPage(path: "/privacy", html: "<p>Recovered document</p>", available: false)
        defer { page.stop() }

        let app = XCUIApplication()
        app.launchArguments = UITestProfile.arguments + [
            "-uitest.privacyPort", String(page.port),
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US",
        ]
        app.launch()
        app.buttons["About"].tap()
        app.buttons["Privacy Policy"].tap()
        let retry = app.buttons["Try again"]
        guard retry.waitForExistence(timeout: webKitStartupTimeout) else {
            return XCTFail("The initial 503 response never showed the retry button")
        }
        page.recover()
        retry.tap()
        XCTAssertTrue(app.webViews.staticTexts["Recovered document"].waitForExistence(timeout: 15))
        XCTAssertFalse(retry.exists)
    }
}
