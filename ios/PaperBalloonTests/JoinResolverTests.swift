import XCTest
@testable import PaperBalloon

/// Runs the shared cases in tests/join-resolver.json (bundled as a resource by
/// project.yml) — the Android port runs the same file (JoinResolverTest.kt).
final class JoinResolverTests: XCTestCase {

    private struct Cases: Decodable {
        struct GameCase: Decodable { let id: String; let hosts: [String] }
        struct Resolve: Decodable { let input: String; let reject: Bool?; let game: String?; let room: String? }
        struct Originless: Decodable { let input: String; let code: String? }
        struct Edit: Decodable {
            let old: String
            let new: String
            let shown: String?
            let submit: String?
            let reject: Bool?
        }
        struct RoomResponse: Decodable {
            let body: String
            let url: String?
            let clients: Int?
            let maxClients: Int?
            let error: Bool?
        }
        struct LookupCase: Decodable {
            struct Lookup: Decodable { let kind: String; let url: String?; let clients: Int?; let maxClients: Int? }
            let code: String
            let lookup: Lookup
            let hasSpace: Bool?
            let game: String?
            let url: String?
            let fail: String?
        }
        let codeEdits: [Edit]
        let games: [GameCase]
        let resolve: [Resolve]
        let roomResponses: [RoomResponse]
        let resolveLookup: [LookupCase]
        let originlessCode: [Originless]
    }

    private func loadCases() throws -> Cases {
        return try sharedSpec("join-resolver", as: Cases.self)
    }

    func testResolve() throws {
        let cases = try loadCases()
        let games = cases.games.map { Game(id: $0.id, name: $0.id, status: "live", hosts: $0.hosts) }
        for c in cases.resolve {
            let outcome = JoinResolver.resolve(c.input, games: games)
            if c.reject == true {
                guard case .failure = outcome else {
                    XCTFail("\(c.input): expected a rejection, got \(outcome)")
                    continue
                }
            } else {
                guard case let .success(game, roomCode, joinUrl) = outcome else {
                    XCTFail("\(c.input): expected a join, got \(outcome)")
                    continue
                }
                XCTAssertEqual(game.id, c.game, c.input)
                XCTAssertEqual(roomCode, c.room, c.input)
                XCTAssertEqual(joinUrl, c.input.trimmingCharacters(in: .whitespacesAndNewlines), c.input)
            }
        }
    }

    func testRoomResponses() throws {
        for c in try loadCases().roomResponses {
            let expected: RoomLookup = c.error == true ? .error
                : .found(url: c.url, clients: c.clients ?? 0, maxClients: c.maxClients ?? 0)
            XCTAssertEqual(RoomDirectory.parse(Data(c.body.utf8)), expected, c.body)
        }
    }

    func testResolveLookup() throws {
        let cases = try loadCases()
        let games = cases.games.map { Game(id: $0.id, name: $0.id, status: "live", hosts: $0.hosts) }
        let failures = [
            "notARoom": String(localized: "That code isn’t a Paper Balloon room."),
            "unmatched": String(localized: "This code can’t be matched to a game right now."),
            "notFound": String(localized: "Room not found."),
            "unreachable": String(localized: "Couldn’t reach the server. Try again."),
        ]
        for (i, c) in cases.resolveLookup.enumerated() {
            let l = c.lookup
            let lookup: RoomLookup
            switch l.kind {
            case "found": lookup = .found(url: l.url, clients: l.clients ?? 0, maxClients: l.maxClients ?? 0)
            case "notFound": lookup = .notFound
            case "error": lookup = .error
            default: throw NSError(domain: "unknown lookup kind \(l.kind)", code: 0)
            }
            if let expected = c.hasSpace { XCTAssertEqual(lookup.hasSpace, expected, "case \(i)") }
            let outcome = resolveLookup(lookup, code: c.code, games: games)
            if let fail = c.fail {
                XCTAssertEqual(outcome, .failure(message: try XCTUnwrap(failures[fail], "unknown failure \(fail)")), "case \(i)")
            } else {
                guard case let .success(game, code, joinUrl) = outcome else {
                    XCTFail("case \(i): expected a join, got \(outcome)")
                    continue
                }
                XCTAssertEqual(game.id, c.game, "case \(i)")
                XCTAssertEqual(code, c.code, "case \(i)")
                XCTAssertEqual(joinUrl, c.url, "case \(i)")
            }
        }
    }

    func testCodeEdits() throws {
        for c in try loadCases().codeEdits {
            let expected = c.reject == true ? nil : CodeEdit(shown: try XCTUnwrap(c.shown), submit: c.submit)
            XCTAssertEqual(roomCodeEdit(old: c.old, new: c.new), expected, c.new)
        }
    }

    func testOriginlessCode() throws {
        for c in try loadCases().originlessCode {
            XCTAssertEqual(originlessCode(c.input), c.code, c.input)
        }
    }
}
