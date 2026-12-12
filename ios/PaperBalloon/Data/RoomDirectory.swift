import Foundation

// MARK: - Lookup result

/// How often the rooms on screen are re-checked against the relay. One cadence for both
/// card kinds — a rejoin card and a nearby card make the same promise ("you can enter
/// this"), so they go stale the same way and are refreshed by the same probe.
let roomPollInterval: Duration = .seconds(10)

enum RoomLookup: Equatable {
    /// Room exists. url = the host-declared §6 controller-URL template (nil if none/blank)
    /// and the only thing that says where the room lives — UNTRUSTED, so resolve it
    /// through the allow-list. Nil leaves nothing to resolve the code with.
    ///
    /// The display counts as one client. Missing occupancy counts default to zero.
    case found(url: String?, clients: Int, maxClients: Int)
    case notFound
    case error

    /// Home offers only live rooms. An unknown capacity does not hide a room.
    var hasSpace: Bool {
        guard case .found(_, let clients, let maxClients) = self else { return false }
        return maxClients <= 0 || clients < maxClients
    }
}

// MARK: - Directory probe

enum RoomDirectory {

    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 5
        config.timeoutIntervalForResource = 10
        return URLSession(configuration: config)
    }()

    /// GET {PB.relayBase}/room/{code}. Never throws.
    /// 200 + JSON object → .found; 404 → .notFound; anything else → .error.
    /// Invalid code → .notFound (no network).
    static func lookup(code: String) async -> RoomLookup {
        guard let room = originlessCode(code) else { return .notFound }
        guard let url = URL(string: PB.relayBase + "/room/" + room) else {
            return .error
        }
        do {
            let (data, response) = try await session.data(for: URLRequest(url: url))
            guard let http = response as? HTTPURLResponse else { return .error }
            switch http.statusCode {
            case 200:
                guard let body = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                    return .error
                }
                let template = (body["url"] as? String)
                    .flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 }
                return .found(url: template,
                              clients: body["clients"] as? Int ?? 0,
                              maxClients: body["maxClients"] as? Int ?? 0)
            case 404:
                return .notFound
            default:
                return .error
            }
        } catch {
            return .error
        }
    }
}

// MARK: - Join resolution

/// Only bare codes need a directory request. Nearby cards reuse the poll's answer via `resolveLookup`.
func resolveJoin(_ raw: String, games: [Game],
                 lookup: (String) async -> RoomLookup = RoomDirectory.lookup) async -> JoinOutcome {
    let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    if trimmed.isEmpty {
        return .failure(message: String(localized: "Enter a room code."))
    }
    guard validRoomCode(trimmed) else { return JoinResolver.resolve(trimmed, games: games) }
    return resolveLookup(await lookup(trimmed), code: trimmed, games: games)
}

/// Validate the display's URL with the same rules as a direct link.
func resolveLookup(_ lookup: RoomLookup, code: String, games: [Game]) -> JoinOutcome {
    // A full room can still take back a returning player. Only the home cards
    // check capacity before offering a seat. The relay decides on an explicit join.
    switch lookup {
    case .found(let url?, _, _):
        return JoinResolver.resolve(url, games: games, knownRoomCode: code)
    case .found:
        return .failure(message: String(localized: "This code can’t be matched to a game right now."))
    case .notFound:
        return .failure(message: String(localized: "Room not found."))
    case .error:
        return .failure(message: String(localized: "Couldn’t reach the server. Try again."))
    }
}
