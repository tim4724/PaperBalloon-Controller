import XCTest
@testable import PaperBalloon

/// Runs the shared cases in tests/legal-links.json (bundled as a resource by
/// project.yml) — the Android port runs the same file (LegalLinksTest.kt).
final class LegalLinksTests: XCTestCase {

    private struct Cases: Decodable {
        struct Case: Decodable { let input: String; let legal: Bool }
        struct Response: Decodable { let mainFrame: Bool; let status: Int; let retry: Bool }
        let cases: [Case]
        let responses: [Response]
    }

    private func load() throws -> Cases {
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "legal-links", withExtension: "json"))
        return try JSONDecoder().decode(Cases.self, from: Data(contentsOf: url))
    }

    func testDocumentErrors() throws {
        for c in try load().responses {
            XCTAssertEqual(shouldRetryDocument(mainFrame: c.mainFrame, status: c.status), c.retry)
        }
    }

    func testScannedLegalUrl() throws {
        for c in try load().cases {
            XCTAssertEqual(PB.legalDocUrl(c.input), c.legal ? c.input : nil, c.input)
        }
    }
}
