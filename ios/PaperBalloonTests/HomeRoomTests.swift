import UIKit
import XCTest
@testable import PaperBalloon

@MainActor final class HomeRoomTests: XCTestCase {
    func testSceneDisconnectRestoresRejoinExpiry() throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first)
        // A code-less link exercises the same lifetime without advertising on the LAN.
        RecentRoomStore.remember(game: .syntheticLauncher, joinUrl: "https://demo.paperballoon.games/", roomCode: "")
        defer { RecentRoomStore.leave(); RecentRoomStore.clear() }
        RecentRoomStore.enter()
        let later = Date(timeIntervalSinceNow: 21 * 60)
        XCTAssertNotNil(RecentRoomStore.current(at: later))
        SceneDelegate().sceneDidDisconnect(scene)
        XCTAssertNotNil(RecentRoomStore.current())
        XCTAssertNil(RecentRoomStore.current(at: later))
    }

    func testSharedControllerUrlKeepsDistinctRooms() throws {
        let url = "https://demo.paperballoon.games/controller"
        let rooms = try ["UVWXYZ", "ABCDEF"].map { code in
            try XCTUnwrap(nearbyRoom(NearbyAdvert(label: "", code: code, relayed: true),
                                     lookup: .found(url: url, clients: 1, maxClients: 4), games: []))
        }
        let recent = RecentRoom(game: .syntheticLauncher, joinUrl: url, roomCode: "ABCDEF")
        let home = homeRooms(rooms, rejoin: recent)
        XCTAssertEqual(home.rejoinAdvert?.roomCode, "ABCDEF")
        XCTAssertEqual(home.nearby.map(\.id), ["UVWXYZ"])
        XCTAssertEqual(home.nearby.first?.joinUrl, url)
    }

    func testDismissedAndSupersededJoinsIgnoreLateAnswers() async {
        let started = (0..<3).map { expectation(description: "lookup \($0)") }
        var pending: [CheckedContinuation<RoomLookup, Never>] = []
        let joins = JoinCoordinator { _ in
            await withCheckedContinuation { reply in
                started[pending.count].fulfill()
                pending.append(reply)
            }
        }
        let entry = CodeEntry()
        joins.codeEntry = entry
        joins.resolve("ABCDEF", games: [], in: entry) { _ in XCTFail("dismissed join completed") }
        await fulfillment(of: [started[0]], timeout: 2)
        XCTAssertTrue(entry.loading)
        joins.codeEntry = nil
        XCTAssertFalse(entry.loading)
        pending[0].resume(returning: .notFound)

        joins.resolve("ABCDEF", games: []) { _ in XCTFail("superseded join completed") }
        await fulfillment(of: [started[1]], timeout: 2)
        let done = expectation(description: "newest join completed")
        joins.resolve("UVWXYZ", games: []) { result in
            if case .success(_, let code, _) = result { XCTAssertEqual(code, "UVWXYZ") }
            else { XCTFail("expected successful join") }
            done.fulfill()
        }
        await fulfillment(of: [started[2]], timeout: 2)
        let answer = RoomLookup.found(url: "https://demo.paperballoon.games/controller", clients: 1, maxClients: 4)
        pending[1].resume(returning: answer)
        XCTAssertTrue(joins.joining)
        pending[2].resume(returning: answer)
        await fulfillment(of: [done], timeout: 2)
        XCTAssertFalse(joins.joining)
        XCTAssertNil(entry.error)
    }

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

    func testMembershipRefreshDropsClearedRoomWithoutDiscoveryChanges() async {
        let url = "https://demo.paperballoon.games/ABCDEF"
        RecentRoomStore.remember(game: .syntheticLauncher, joinUrl: url, roomCode: "ABCDEF")
        let poll = HomeRoomPoll(membershipInterval: .milliseconds(50)) { _ in
            .found(url: url, clients: 1, maxClients: 4)
        }
        defer { poll.pause(); RecentRoomStore.clear() }
        poll.update([])
        let visible = NSPredicate { _, _ in poll.rejoin?.roomCode == "ABCDEF" }
        await fulfillment(of: [expectation(for: visible, evaluatedWith: nil)], timeout: 3)
        RecentRoomStore.clear()
        let gone = NSPredicate { _, _ in poll.rejoin == nil }
        await fulfillment(of: [expectation(for: gone, evaluatedWith: nil)], timeout: 3)
    }

    func testPendingLookupDoesNotKeepPollAlive() async {
        let started = expectation(description: "lookup started")
        var reply: CheckedContinuation<RoomLookup, Never>?
        var poll: HomeRoomPoll? = HomeRoomPoll { _ in
            await withCheckedContinuation { reply = $0; started.fulfill() }
        }
        weak let owner = poll
        poll?.update([NearbyAdvert(label: "TV", code: "ABCDEF", relayed: false)])
        await fulfillment(of: [started], timeout: 2)
        poll = nil
        XCTAssertNil(owner)
        reply?.resume(returning: .notFound)
    }

    func testPauseKeepsCardsAndResumeProbesAgain() async {
        var calls = 0
        let poll = HomeRoomPoll { code in
            calls += 1
            return .found(url: "https://demo.paperballoon.games/\(code)", clients: 1, maxClients: 4)
        }
        defer { poll.pause() }
        poll.update([NearbyAdvert(label: "TV", code: "ABCDEF", relayed: false)])
        let visible = NSPredicate { _, _ in poll.rooms(games: []).map(\.label) == ["TV"] }
        await fulfillment(of: [expectation(for: visible, evaluatedWith: nil)], timeout: 3)
        poll.pause()
        XCTAssertEqual(poll.rooms(games: []).map(\.label), ["TV"])
        // The browser restarts empty; the room stays and is probed again.
        poll.update([])
        XCTAssertEqual(poll.rooms(games: []).map(\.label), ["TV"])
        let probed = NSPredicate { _, _ in calls == 2 }
        await fulfillment(of: [expectation(for: probed, evaluatedWith: nil)], timeout: 3)
    }

    func testEndedRoomLeavesHomeUntilJoinedAgain() async {
        let url = "https://demo.paperballoon.games/ABCDEF"
        let tv = NearbyAdvert(label: "TV", code: "ABCDEF", relayed: false)
        // The relay still lists the room as joinable.
        let poll = HomeRoomPoll { _ in .found(url: url, clients: 1, maxClients: 4) }
        defer { poll.pause(); RecentRoomStore.clear() }
        RecentRoomStore.remember(game: .syntheticLauncher, joinUrl: url, roomCode: "ABCDEF")
        RecentRoomStore.end()
        // Ending a second room keeps the first one ended.
        RecentRoomStore.remember(game: .syntheticLauncher, joinUrl: url, roomCode: "QRSTUV")
        RecentRoomStore.end()
        poll.update([tv, NearbyAdvert(label: "Other", code: "QRSTUV", relayed: false)])
        try? await Task.sleep(for: .milliseconds(100))
        XCTAssertNil(poll.rejoin)
        XCTAssertTrue(poll.rooms(games: []).isEmpty)
        RecentRoomStore.remember(game: .syntheticLauncher, joinUrl: url, roomCode: "ABCDEF")
        poll.update([tv])
        let back = NSPredicate { _, _ in poll.rejoin?.roomCode == "ABCDEF" }
        await fulfillment(of: [expectation(for: back, evaluatedWith: nil)], timeout: 3)
    }

    func testLeavingALoadedGameOffersRejoinBeforeTheRelayAnswers() async {
        let url = "https://demo.paperballoon.games/ABCDEF"
        var answer = RoomLookup.error
        var calls = 0
        let poll = HomeRoomPoll { _ in calls += 1; return answer }
        defer {
            poll.pause()
            // Un-ends the code for other tests.
            RecentRoomStore.remember(game: .syntheticLauncher, joinUrl: url, roomCode: "ABCDEF")
            RecentRoomStore.clear()
        }
        // Each update after a pause probes again, like a return to home.
        func probe(_ next: RoomLookup) async {
            answer = next
            let before = calls
            poll.pause()
            poll.update([NearbyAdvert(label: "TV", code: "ABCDEF", relayed: false)])
            let probed = NSPredicate { _, _ in calls == before + 1 }
            await fulfillment(of: [expectation(for: probed, evaluatedWith: nil)], timeout: 3)
            try? await Task.sleep(for: .milliseconds(50))
        }
        // The page never loaded: only the relay can say the room is there.
        RecentRoomStore.remember(game: .syntheticLauncher, joinUrl: url, roomCode: "ABCDEF")
        poll.offerRejoin()
        XCTAssertNil(poll.rejoin)

        RecentRoomStore.putTitle("Demo")
        poll.offerRejoin()
        XCTAssertEqual(poll.rejoin?.roomCode, "ABCDEF")
        await probe(.error)
        XCTAssertEqual(poll.rejoin?.roomCode, "ABCDEF")
        // The first count can still include the player who left, a later one can't.
        let full = RoomLookup.found(url: url, clients: 4, maxClients: 4)
        await probe(full)
        XCTAssertEqual(poll.rejoin?.roomCode, "ABCDEF")
        // That benefit of the doubt is the leaver's alone, not a seat for anyone nearby.
        XCTAssertTrue(poll.rooms(games: []).isEmpty)
        await probe(full)
        XCTAssertNil(poll.rejoin)

        poll.offerRejoin()
        await probe(.notFound)
        XCTAssertNil(poll.rejoin)

        RecentRoomStore.remember(game: .syntheticLauncher, joinUrl: url, roomCode: "ABCDEF")
        RecentRoomStore.putTitle("Demo")
        RecentRoomStore.end()
        poll.offerRejoin()
        XCTAssertNil(poll.rejoin)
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
        defer { poll.pause() }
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
