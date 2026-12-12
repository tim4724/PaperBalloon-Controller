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
        let file = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "game-navigation", withExtension: "json"))
        let spec = try JSONDecoder().decode(Spec.self, from: Data(contentsOf: file))
        for c in spec.cases {
            let action = gameNavigation(c.url, allowedDomains: spec.allowedDomains, tappedMainFrame: c.tap)
            XCTAssertEqual(action.rawValue, c.action, c.url.absoluteString)
        }
    }
}
