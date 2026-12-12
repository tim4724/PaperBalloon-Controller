import XCTest
@testable import PaperBalloon

@MainActor final class HomeRoomTests: XCTestCase {
    func testRelayUpdatesOnlyTheRememberedRoom() throws {
        let game = Game.syntheticLauncher
        let code = "ABCDEF"
        let url = "https://demo.paperballoon.games/\(code)"
        let open = RoomLookup.found(url: url + "?pbp=web", clients: 0, maxClients: 0)
        let full = RoomLookup.found(url: url + "?pbp=web", clients: 4, maxClients: 4)
        RecentRoomStore.remember(game: game, joinUrl: url, roomCode: code)
        defer { RecentRoomStore.clear() }
        RecentRoomStore.putTitle("  Party   time ")
        var expected = try XCTUnwrap(RecentRoomStore.current())
        XCTAssertEqual(expected.title, "Party time")
        XCTAssertEqual(RecentRoomStore.applyLookup(code: code, answer: full), expected)
        XCTAssertEqual(RecentRoomStore.applyLookup(code: code, answer: .error), expected)
        expected.platform = platformWeb
        XCTAssertEqual(RecentRoomStore.applyLookup(code: code, answer: open), expected)
        let tv = RoomLookup.found(url: url + "?pbp=tvos", clients: 1, maxClients: 4)
        XCTAssertEqual(RecentRoomStore.applyLookup(code: code, answer: tv), expected)

        RecentRoomStore.remember(game: game, joinUrl: "https://demo.paperballoon.games/UVWXYZ", roomCode: "UVWXYZ")
        XCTAssertNil(RecentRoomStore.applyLookup(code: code, answer: .notFound))
        let next = try XCTUnwrap(RecentRoomStore.current())
        XCTAssertEqual(next.roomCode, "UVWXYZ")
        XCTAssertNil(next.title)
        XCTAssertNil(next.platform)
        XCTAssertNil(RecentRoomStore.applyLookup(code: next.roomCode, answer: .notFound))
        XCTAssertNil(RecentRoomStore.current())
    }

    func testDiscoveryChangesShareOutstandingAndFreshAnswers() async {
        let started = expectation(description: "first lookup started")
        var release: CheckedContinuation<Void, Never>?
        var calls: [String] = []
        let poll = HomeRoomPoll { code in
            calls.append(code)
            if code == "ABCDEF" {
                await withCheckedContinuation { release = $0; started.fulfill() }
            }
            return .found(url: "https://demo.paperballoon.games/\(code)", clients: 1, maxClients: 4)
        }
        defer { poll.stop() }
        let phone = NearbyAdvert(label: "Phone", code: "ABCDEF", relayed: true)
        let tv = NearbyAdvert(label: "TV", code: phone.code, relayed: false)
        let other = NearbyAdvert(label: "Other", code: "UVWXYZ", relayed: false)
        poll.update([phone])
        await fulfillment(of: [started], timeout: 2)
        poll.update([phone, tv, other, phone, NearbyAdvert(label: "Invalid", code: "BAD", relayed: false)])
        // The new room can appear while the first lookup is still pending.
        let otherVisible = NSPredicate { _, _ in poll.rooms(games: []).map(\.label) == ["Other"] }
        await fulfillment(of: [expectation(for: otherVisible, evaluatedWith: nil)], timeout: 3)
        release?.resume()
        let bothVisible = NSPredicate { _, _ in Set(poll.rooms(games: []).map(\.label)) == ["TV", "Other"] }
        await fulfillment(of: [expectation(for: bothVisible, evaluatedWith: nil)], timeout: 3)
        poll.update([phone, other])
        XCTAssertEqual(Set(poll.rooms(games: []).map(\.label)), ["", "Other"])
        XCTAssertEqual(calls, ["ABCDEF", "UVWXYZ"])
    }
}
