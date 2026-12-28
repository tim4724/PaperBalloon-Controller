import XCTest
@testable import PaperBalloon

private final class ManifestProtocol: URLProtocol {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let url = request.url!
        let limit = 1 << 20
        let headers = url.lastPathComponent == "declared" ? ["Content-Length": String(limit + 1)] : [:]
        let response = HTTPURLResponse(url: url, statusCode: url.lastPathComponent == "missing" ? 404 : 200, httpVersion: "HTTP/1.1", headerFields: headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(repeating: 32, count: limit))
        if url.lastPathComponent == "oversized" { client?.urlProtocol(self, didLoad: Data([32])) }
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}

final class ManifestDownloadTests: XCTestCase {
    func testRefreshPersistsOnlyValidCatalogs() async throws {
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: file) }
        let data = Data(#"{"games":[{"id":"demo","name":"Demo"}]}"#.utf8)
        let games = try XCTUnwrap(GamesManifest.parse(data))
        let first = await ManifestStore.refreshedGames(data, current: [], cacheFile: file)
        XCTAssertEqual(first, games)
        XCTAssertEqual(try Data(contentsOf: file), data)

        // A sentinel distinguishes reusing the current list from reparsing.
        let same = await ManifestStore.refreshedGames(data, current: [], cacheFile: file)
        XCTAssertEqual(same, [])
        let invalid = await ManifestStore.refreshedGames(Data("{}".utf8), current: games, cacheFile: file)
        XCTAssertNil(invalid)
        XCTAssertEqual(try Data(contentsOf: file), data)
    }

    func testDeclaredAndStreamedLimits() async throws {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [ManifestProtocol.self]
        let session = URLSession(configuration: config)
        defer { session.invalidateAndCancel() }
        for (path, expected) in [("exact", 1 << 20), ("oversized", nil), ("declared", nil), ("missing", nil)] {
            let url = URL(string: "https://manifest.example/")!.appendingPathComponent(path)
            let response = try await session.jsonResponse(from: url)
            XCTAssertEqual(response.status, path == "missing" ? 404 : 200, path)
            XCTAssertEqual(response.body?.count, expected, path)
        }
    }
}
