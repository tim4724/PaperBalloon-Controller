import XCTest
@testable import PaperBalloon

private final class ManifestProtocol: URLProtocol {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let url = request.url!
        let limit = 1 << 20
        let headers = url.lastPathComponent == "declared" ? ["Content-Length": String(limit + 1)] : [:]
        let response = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(repeating: 32, count: limit))
        if url.lastPathComponent == "oversized" { client?.urlProtocol(self, didLoad: Data([32])) }
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}

final class ManifestDownloadTests: XCTestCase {
    func testDeclaredAndStreamedLimits() async throws {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [ManifestProtocol.self]
        let session = URLSession(configuration: config)
        defer { session.invalidateAndCancel() }
        for (path, expected) in [("exact", 1 << 20), ("oversized", nil), ("declared", nil)] {
            let url = URL(string: "https://manifest.example/")!.appendingPathComponent(path)
            let data = try await ManifestStore.fetchManifest(from: url, session: session)
            XCTAssertEqual(data?.count, expected, path)
        }
    }
}
