import XCTest
@testable import PaperBalloon

final class GameNavigationTests: XCTestCase {
    private struct Spec: Decodable {
        struct Case: Decodable {
            let url: URL
            let tap: Bool
            let action: String
        }
        let allowedDomains: [String]
        let cases: [Case]
    }

    func testNavigationPolicy() throws {
        let spec = try sharedSpec("game-navigation", as: Spec.self)
        for c in spec.cases {
            let action = gameNavigation(c.url, allowedDomains: spec.allowedDomains, tappedMainFrame: c.tap)
            XCTAssertEqual(action.rawValue, c.action, c.url.absoluteString)
        }
    }
}
