import Foundation

// MARK: - Outcome

enum JoinOutcome: Equatable {
    case success(game: Game, roomCode: String, joinUrl: String)
    case failure(message: String)
}

/// Only a complete, bare room code belongs in a directory request.
func originlessCode(_ raw: String?) -> String? {
    guard let code = raw?.trimmingCharacters(in: .whitespacesAndNewlines), validRoomCode(code) else { return nil }
    return code
}

/// The join link an incoming link carries: the `url` inside Apple's default App Clip link
/// (ios/README.md), or nil if it has none. Every other link is its own join link.
func incomingJoinLink(_ url: URL) -> String? {
    guard url.host?.lowercased() == "appclip.apple.com" else { return url.absoluteString }
    return URLComponents(url: url, resolvingAgainstBaseURL: false)?
        .queryItems?.first(where: { $0.name == "url" })?.value
}

// MARK: - Resolver

enum JoinResolver {

    /// Turns a scanned QR value or typed string into a join target. Never throws.
    static func resolve(_ raw: String?, games: [Game], knownRoomCode: String? = nil) -> JoinOutcome {
        let trimmed = (raw ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            return .failure(message: String(localized: "Empty code."))
        }

        guard let components = URLComponents(string: trimmed),
              let scheme = components.scheme?.lowercased(),
              let host = components.host, !host.isEmpty else {
            return .failure(message: String(localized: "That code isn’t a Paper Balloon room."))
        }

        var schemeOk = scheme == "https"
        #if DEBUG
        schemeOk = schemeOk || (scheme == "http" && isPrivateHost(host))
        #endif
        guard schemeOk, components.user == nil, components.password == nil else {
            return .failure(message: String(localized: "That code isn’t a Paper Balloon room."))
        }

        let lowerHost = host.lowercased()

        // A game's own domain (or a launcher preview subdomain): the scanned URL
        // IS the controller — load it verbatim, don't presume its layout. The launcher
        // domain itself (and www) is the website: no room lives there.
        let game: Game
        if let matched = games.first(where: { g in g.hosts.contains(where: { hostInDomain(host, $0) }) }) {
            game = matched
        } else if hostInDomain(host, PB.launcherHost),
                  lowerHost != PB.launcherHost, lowerHost != "www." + PB.launcherHost {
            game = games.first(where: { lowerHost.hasPrefix($0.id) }) ?? Game.syntheticLauncher
        } else {
            #if DEBUG
            guard isPrivateHost(host) else {
                return .failure(message: String(localized: "That code isn’t a Paper Balloon room."))
            }
            game = .syntheticLauncher
            #else
            return .failure(message: String(localized: "That code isn’t a Paper Balloon room."))
            #endif
        }

        // A directory lookup already identified the room, even for a static controller URL.
        let code = knownRoomCode ?? components.controllerPathSegments.first(where: validRoomCode)
            ?? components.queryItems?.compactMap(\.value).first(where: validRoomCode) ?? ""
        return .success(game: game, roomCode: code, joinUrl: trimmed)
    }
}

extension URLComponents {
    // Split before decoding so an encoded slash stays inside its segment.
    var controllerPathSegments: [String] {
        percentEncodedPath.split(separator: "/", omittingEmptySubsequences: false)
            .dropFirst().map { $0.removingPercentEncoding ?? "" }
    }
}

// Compare bytes because Swift considers some non-ASCII characters equivalent to Base58 letters.
private func isBase58(_ code: String) -> Bool {
    code.utf8.allSatisfy { PB.base58.utf8.contains($0) }
}

/// The suite's room-code shape: exact length, Base58, case-SENSITIVE.
func validRoomCode(_ code: String) -> Bool {
    code.utf8.count == PB.roomCodeLength && isBase58(code)
}

struct CodeEdit: Equatable {
    let shown: String
    let submit: String?
}

/// A complete paste replaces a partial code. Reject other invalid edits whole.
/// Filtering or truncating could silently submit a different room.
func roomCodeEdit(old: String, new: String) -> CodeEdit? {
    let inserted = (new.hasPrefix(old) ? String(new.dropFirst(old.count)) : new)
        .trimmingCharacters(in: .whitespacesAndNewlines)
    if validRoomCode(inserted) { return CodeEdit(shown: inserted, submit: inserted) }
    if new.utf8.count <= PB.roomCodeLength, isBase58(new) {
        return CodeEdit(shown: new, submit: new.utf8.count == PB.roomCodeLength ? new : nil)
    }
    guard let url = URLComponents(string: inserted), url.scheme != nil, url.host?.isEmpty == false else { return nil }
    return CodeEdit(shown: old, submit: inserted)
}
