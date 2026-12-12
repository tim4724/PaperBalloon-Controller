import XCTest
@testable import PaperBalloon

private final class MediaProtocol: URLProtocol {
    static let lock = NSLock()
    static var requests: [URL: Int] = [:]
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let url = request.url!
        Self.lock.withLock { Self.requests[url, default: 0] += 1 }
        let length = Int(url.pathComponents[1])!
        let bytes = Int(url.pathComponents[2])!
        let headers = length < 0 ? [:] : ["Content-Length": String(length)]
        let response = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        for _ in 0..<bytes { client?.urlProtocol(self, didLoad: Data([65])) }
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}

final class MediaCacheTests: XCTestCase {
    private struct Spec: Decodable {
        struct Case: Decodable { let length: Int; let bytes: Int; let accept: Bool }
        let limit: Int64
        let cases: [Case]
    }

    private let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    private var directory: URL { root.appendingPathComponent("media") }

    override func tearDown() {
        try? FileManager.default.removeItem(at: root)
        super.tearDown()
    }

    private func cache(limit: Int64) -> MediaCache {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MediaProtocol.self]
        return MediaCache(folder: "media", ext: "img", limit: limit, root: root, configuration: config)
    }

    func testBoundedTransfers() async throws {
        let file = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "media-cache", withExtension: "json"))
        let spec = try JSONDecoder().decode(Spec.self, from: Data(contentsOf: file))
        let cache = cache(limit: spec.limit)
        for c in spec.cases {
            let url = URL(string: "https://media.example/\(c.length)/\(c.bytes)")!
            let result = await cache.fetch(url)
            XCTAssertEqual(result != nil, c.accept, url.absoluteString)
            if let result { XCTAssertEqual(try Data(contentsOf: result).count, c.bytes) }
            let files = try FileManager.default.contentsOfDirectory(atPath: directory.path)
            XCTAssertFalse(files.contains { $0.hasSuffix(".part") })
        }
    }

    func testConcurrentMissesShareOneTransferAndPruningRemovesOrphans() async throws {
        let cache = cache(limit: 8)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        try Data([1]).write(to: directory.appendingPathComponent("abandoned.part"))
        let url = URL(string: "https://media.example/4/4/\(UUID())")!
        async let first = cache.fetch(url)
        async let second = cache.fetch(url)
        let files = await [first, second]
        let file = try XCTUnwrap(files[0])
        XCTAssertEqual(files[1], file)
        XCTAssertEqual(MediaProtocol.lock.withLock { MediaProtocol.requests[url] }, 1)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: directory.path), [file.lastPathComponent])
        await cache.prune(keeping: [url])
        XCTAssertTrue(FileManager.default.fileExists(atPath: file.path))
        // A cache hit must return the same file without a second request.
        let cached = await cache.fetch(url)
        XCTAssertEqual(cached, file)
        XCTAssertEqual(MediaProtocol.lock.withLock { MediaProtocol.requests[url] }, 1)
        await cache.prune(keeping: [])
        XCTAssertFalse(FileManager.default.fileExists(atPath: file.path))
    }
}
