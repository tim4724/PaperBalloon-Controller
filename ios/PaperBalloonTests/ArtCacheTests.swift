import XCTest
@testable import PaperBalloon

@MainActor final class ArtCacheTests: XCTestCase {
    func testPosterResolutionAndBitmapSize() throws {
        let small = ArtCache.posterLimit(width: 375, scale: 2)
        let large = ArtCache.posterLimit(width: 430, scale: 3)
        XCTAssertEqual(small, CGSize(width: 752, height: 423))
        XCTAssertEqual(large, CGSize(width: 1280, height: 720))

        let art = try XCTUnwrap(GamesManifest.load().lazy.compactMap(\.art).first)
        let file = try XCTUnwrap(Bundle.main.url(forResource: (art as NSString).lastPathComponent,
                                                 withExtension: nil))
        let data = try Data(contentsOf: file)
        let thumbnail = try XCTUnwrap(ArtCache.decode(data: data, maxPixelSize: small)?.cgImage)
        let original = try XCTUnwrap(ArtCache.decode(data: data, maxPixelSize: large)?.cgImage)
        XCTAssertEqual(thumbnail.width, Int(small.width))
        // The native WebP decoder can round an odd height down to an even pixel.
        XCTAssertEqual(thumbnail.height, Int(small.height), accuracy: 1)
        XCTAssertLessThan(thumbnail.bytesPerRow * thumbnail.height, original.bytesPerRow * original.height / 2)
    }

    func testConcurrentRequestsShareDecodedImage() async throws {
        let path = try XCTUnwrap(GamesManifest.load().lazy.compactMap(\.icon).first)
        async let first = ArtCache.uiImage(forArt: path)
        async let second = ArtCache.uiImage(forArt: path)
        let images = await [first, second]
        let icon = try XCTUnwrap(images[0])
        XCTAssertTrue(icon === images[1])
        XCTAssertTrue(icon === ArtCache.cached(forArt: path))
    }
}
