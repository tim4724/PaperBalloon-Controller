import Network
import XCTest

/// A single document served to the device's real WebView, with optional HTTP 503 responses.
final class LoopbackPage {
    private let queue = DispatchQueue(label: "test-page")
    private let server: NWListener
    private var available: Bool
    private(set) var port: UInt16 = 0

    init(path: String, html: String, available: Bool = true) throws {
        self.available = available
        let parameters = NWParameters.tcp
        parameters.requiredLocalEndpoint = .hostPort(host: .ipv4(.loopback), port: .any)
        let listener = try NWListener(using: parameters)
        server = listener
        let ready = XCTestExpectation(description: "Loopback server is listening")
        listener.stateUpdateHandler = { state in
            if case .ready = state { ready.fulfill() }
        }
        let queue = self.queue
        let requestPrefix = Data("GET \(path) ".utf8)
        listener.newConnectionHandler = { [weak self] connection in
            connection.start(queue: queue)
            connection.receive(minimumIncompleteLength: requestPrefix.count, maximumLength: 8192) { data, _, _, _ in
                guard let data else { connection.cancel(); return }
                let success = data.starts(with: requestPrefix) && self?.available == true
                let status = success ? "200 OK" : "503 Service Unavailable"
                let body = success ? html : "<p>Failed document</p>"
                let response = "HTTP/1.1 \(status)\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\n"
                    + "Content-Length: \(body.utf8.count)\r\nConnection: close\r\n\r\n\(body)"
                connection.send(content: Data(response.utf8), completion: .contentProcessed { _ in
                    connection.cancel()
                })
            }
        }
        listener.start(queue: queue)
        XCTAssertEqual(XCTWaiter.wait(for: [ready], timeout: 5), .completed)
        port = try XCTUnwrap(listener.port).rawValue
    }

    func recover() { queue.sync { available = true } }
    func stop() { server.cancel() }
}
