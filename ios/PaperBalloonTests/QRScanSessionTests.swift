import XCTest
@testable import PaperBalloon

final class QRScanSessionTests: XCTestCase {
    private struct Spec: Decodable {
        struct Session: Decodable { let name: String; let steps: [Step] }
        struct Step: Decodable { let codes: [String]?; let action: String?; let expect: String }
        let sessions: [Session]
    }

    func testScanSessions() throws {
        for scenario in try sharedSpec("qr-scan", as: Spec.self).sessions {
            let session = QRScanSession()
            for (index, step) in scenario.steps.enumerated() {
                let at = "\(scenario.name), step \(index)"
                var rejections = 0
                let result: QRScanResult?
                switch step.action {
                case "cancel": result = session.finish(.cancelled)
                case "manual": result = session.finish(.enterCode)
                case nil: result = session.scan(try XCTUnwrap(step.codes), games: []) { _ in rejections += 1 }
                default: XCTFail(at); continue
                }
                XCTAssertEqual(rejections, step.expect == "reject" ? 1 : 0, at)
                switch step.expect {
                case "reject", "ignore": XCTAssertNil(result, at)
                case "manual": XCTAssertEqual(result, .enterCode, at)
                case "cancel": XCTAssertEqual(result, .cancelled, at)
                default: XCTAssertEqual(result, .code(step.expect), at)
                }
            }
        }
    }
}
