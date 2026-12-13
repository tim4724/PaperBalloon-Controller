import XCTest
@testable import PaperBalloon

final class GamesManifestTests: XCTestCase {
    // Preserve malformed field types until the app's parser sees them.
    private func cases(_ key: String) throws -> [[String: Any]] {
        let data = try sharedSpecData("manifest-parsing")
        let spec = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        return try XCTUnwrap(spec[key] as? [[String: Any]])
    }

    func testInvalidCatalogsAreRejectedWhole() throws {
        for input in try cases("reject") {
            XCTAssertNil(GamesManifest.parse(try JSONSerialization.data(withJSONObject: input)), "\(input)")
        }
    }

    func testAcceptsWholeNumberDecimals() throws {
        // Preserve the decimal point that JSONSerialization would strip.
        struct Sample: Decodable { let wholeNumberDecimal: String }
        let raw = try sharedSpec("manifest-parsing", as: Sample.self).wholeNumberDecimal
        XCTAssertEqual(GamesManifest.parse(Data(raw.utf8))?.first?.maxPlayers, 8)
    }

    func testOptionalFieldsAreParsedWithoutCoercion() throws {
        let expected = try cases("accept")
        let entries = try expected.map { try XCTUnwrap($0["game"] as? [String: Any]) }
        let data = try JSONSerialization.data(withJSONObject: ["games": entries])
        let games = try XCTUnwrap(GamesManifest.parse(data))
        XCTAssertEqual(games.count, expected.count)
        for (index, game) in games.enumerated() {
            XCTAssertEqual(game.id, entries[index]["id"] as? String)
            XCTAssertEqual(game.status, expected[index]["status"] as? String)
            XCTAssertEqual(game.minPlayers, expected[index]["minPlayers"] as? Int)
            XCTAssertEqual(game.maxPlayers, expected[index]["maxPlayers"] as? Int)
            XCTAssertEqual(game.art, expected[index]["art"] as? String)
            XCTAssertEqual(game.icon, expected[index]["icon"] as? String)
            XCTAssertEqual(game.video, expected[index]["video"] as? String)
            XCTAssertEqual(game.hosts, expected[index]["hosts"] as? [String] ?? [])
        }
    }
}
