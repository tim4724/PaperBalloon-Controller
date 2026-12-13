import XCTest

/// XcodeGen includes the JSON files from tests/ in the unit test bundle.
extension XCTestCase {
    func sharedSpecData(_ name: String) throws -> Data {
        let url = try XCTUnwrap(Bundle(for: type(of: self)).url(forResource: name, withExtension: "json"),
                                "Missing tests/\(name).json. Regenerate the Xcode project.")
        return try Data(contentsOf: url)
    }

    func sharedSpec<T: Decodable>(_ name: String, as type: T.Type) throws -> T {
        try JSONDecoder().decode(type, from: sharedSpecData(name))
    }
}
