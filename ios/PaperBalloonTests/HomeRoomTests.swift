import XCTest
@testable import PaperBalloon

@MainActor final class HomeRoomTests: XCTestCase {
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
        poll.update([phone, tv, other])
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
