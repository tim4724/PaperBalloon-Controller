import XCTest
@testable import PaperBalloon

/// Apple's default App Clip link carries its join URL in `url` (ios/README.md). iOS
/// only: Android carries the room through the Play referrer instead.
final class IncomingJoinLinkTests: XCTestCase {

    private let join = "https://hexstacker.com/A3KX9p#fra-1"

    func testUnwrapsTheDefaultAppClipLink() throws {
        // As a page builds it: encodeURIComponent(joinUrl).
        let link = try XCTUnwrap(URL(string: "https://appclip.apple.com/id?p=games.paperballoon.controller.Clip"
            + "&url=https%3A%2F%2Fhexstacker.com%2FA3KX9p%23fra-1"))
        XCTAssertEqual(incomingJoinLink(link), join)
    }

    func testADefaultLinkWithoutARoomJoinsNothing() throws {
        let link = try XCTUnwrap(URL(string: "https://appclip.apple.com/id?p=games.paperballoon.controller.Clip"))
        XCTAssertNil(incomingJoinLink(link))
    }

    func testAnyOtherLinkIsItsOwnJoinLink() throws {
        XCTAssertEqual(incomingJoinLink(try XCTUnwrap(URL(string: join))), join)
    }

    @MainActor func testRouterRejectsJoinsWhileLinkIsPendingOrGameIsOpen() throws {
        let router = AppRouter()
        let game = Game(id: "demo", name: "Demo", status: "live", icon: "artwork/demo.png")
        let first = "https://demo.example/ABCDEF"
        let second = "https://demo.example/UVWXYZ"
        RecentRoomStore.clear()
        defer { RecentRoomStore.clear() }

        router.handleIncomingURL(try XCTUnwrap(URL(string: second)))
        XCTAssertFalse(router.join(game: game, roomCode: "ABCDEF", url: first))
        XCTAssertNil(RecentRoomStore.current())
        router.consumeDeepLink()
        XCTAssertTrue(router.join(game: game, roomCode: "UVWXYZ", url: second))
        XCTAssertFalse(router.join(game: game, roomCode: "ABCDEF", url: first))
        XCTAssertEqual(RecentRoomStore.current()?.joinUrl, second)
        let params = GameHostParams(joinUrl: second, title: "Demo", icon: "artwork/demo.png", allowedHosts: [])
        XCTAssertEqual(router.path, [ProfileStore.picked() == nil ? .chooseName(params) : .gameHost(params)])
    }
}
