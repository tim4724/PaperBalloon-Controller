import XCTest

/// Acts as a display. The app under test looks up the room and connects independently.
struct RelayRoom {
    private let socket: URLSessionWebSocketTask
    private let keepAlive: Task<Void, Error>
    let code: String

    static func create() async throws -> Self {
        let socket = URLSession.shared.webSocketTask(with: URL(string: "wss://ws.paperballoon.games")!)
        socket.resume()
        do {
            // The static contract URL deliberately omits the room code.
            let request: [String: Any] = ["type": "create", "clientId": "controller-test-\(UUID())",
                                          "maxClients": 9, "url": ContractTests.page]
            let data = try JSONSerialization.data(withJSONObject: request)
            try await socket.send(.string(String(decoding: data, as: UTF8.self)))
            let event = try await receive("created", on: socket)
            let code = try XCTUnwrap(event["room"] as? String)
            // A slow simulator can spend longer than the relay's idle window
            // typing and navigating, with no pending receive on the host socket.
            let keepAlive = Task {
                while !Task.isCancelled {
                    try await Task.sleep(for: .seconds(4))
                    socket.sendPing { _ in }
                }
            }
            return Self(socket: socket, keepAlive: keepAlive, code: code)
        } catch {
            socket.cancel()
            throw error
        }
    }

    func peer(_ event: String, timeout: Int = 15) async throws -> Int {
        let reply = try await Self.receive(event, on: socket, timeout: timeout)
        return try XCTUnwrap(reply["index"] as? Int)
    }

    /// The relay confirms room removal by closing the host socket with code 4001.
    func close() async throws {
        keepAlive.cancel()
        defer { socket.cancel() }
        try await socket.send(.string(#"{"type":"close_room"}"#))
        do {
            _ = try await Self.receive("closed", on: socket)
            XCTFail("Expected the relay to close the socket")
        } catch {
            guard socket.closeCode.rawValue == 4001 else { throw error }
        }
    }

    private static func receive(_ type: String, on socket: URLSessionWebSocketTask,
                                timeout: Int = 15) async throws -> [String: Any] {
        let deadline = Task {
            try await Task.sleep(for: .seconds(timeout))
            socket.cancel()
        }
        defer { deadline.cancel() }
        let message = try await socket.receive()
        guard case .string(let text) = message else { throw URLError(.cannotDecodeContentData) }
        let event = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any])
        XCTAssertEqual(event["type"] as? String, type, event["message"] as? String ?? "")
        return event
    }
}
