import Foundation

extension URLSession {
    /// The catalog and room directory both serve small JSON documents. Keep the
    /// status so a missing room remains distinct from an unavailable directory.
    func jsonResponse(from url: URL) async throws -> (status: Int, body: Data?) {
        let limit = 1 << 20
        let (bytes, response) = try await self.bytes(from: url)
        defer { bytes.task.cancel() }
        guard let http = response as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        guard http.statusCode == 200, http.expectedContentLength <= limit else {
            return (http.statusCode, nil)
        }
        // Compressed or chunked bodies can exceed their declared length.
        var data = Data(capacity: max(0, Int(http.expectedContentLength)))
        for try await byte in bytes {
            guard data.count < limit else { return (http.statusCode, nil) }
            data.append(byte)
        }
        return (http.statusCode, data)
    }
}
