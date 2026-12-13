import Foundation
import UIKit

#if DEBUG
/// UI tests exercise real edits without writing to the player’s defaults,
/// the shared App Clip group or the Local Network marker.
final class UITestSession {
    static let current = UserDefaults.standard.string(forKey: "uitest.playerName").map {
        UITestSession(name: $0, lanAsked: UserDefaults.standard.bool(forKey: "uitest.lanAsked"))
    }

    var profile: Profile
    var lanAsked: Bool

    init(name: String, lanAsked: Bool) {
        profile = Profile(name: name)
        self.lanAsked = lanAsked
    }
}
#endif

// MARK: - ProfileStore

enum ProfileStore {

    private static let nameKey = "pb_profile.name"
    /// The App Group shared by the app and its App Clip (project.yml), so the name a
    /// player typed in the clip is waiting when the full app replaces it. Mirrored on
    /// every save; read only when .standard has no name, i.e. on a fresh install.
    private static let shared = UserDefaults(suiteName: "group.games.paperballoon.controller")

    /// Last loaded/saved profile. load() is a @State default expression on the main
    /// screens, so it re-runs on every struct init (each parent body re-eval).
    /// Main-thread only.
    private static var cached: Profile?

    /// Get-or-create: returns the stored name, or on first launch mints a `FunnyName`
    /// and persists it — so every screen's load() reads the same identity instead of
    /// each minting its own.
    static func load() -> Profile {
        #if DEBUG
        if let test = UITestSession.current { return test.profile }
        #endif
        if let cached {
            return cached
        }
        let profile: Profile
        var stored = UserDefaults.standard.string(forKey: nameKey) ?? ""
        if stored.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            stored = shared?.string(forKey: nameKey) ?? ""
        }
        // Earlier builds capped at 16 characters, which could hold more units.
        stored = Profile.capped(stored)
        if !stored.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            profile = Profile(name: stored)
        } else {
            profile = Profile(name: FunnyName.random())
            save(profile)
        }
        cached = profile
        return profile
    }

    /// Writes the name verbatim — no trimming on save.
    static func save(_ profile: Profile) {
        #if DEBUG
        if let test = UITestSession.current {
            test.profile = profile
            return
        }
        #endif
        cached = profile
        shared?.set(profile.name, forKey: nameKey)
        UserDefaults.standard.set(profile.name, forKey: nameKey)
    }
}

// MARK: - ManifestStore

/// The games list the launcher renders: the last manifest fetched from
/// paperballoon.games (persisted verbatim), seeded from the bundled copy until a
/// fetch has ever succeeded. `refresh()` pulls at most once per process launch —
/// a launch-fresh list is fresh enough, and every failure silently keeps the
/// current list. Persisted in Caches, not UserDefaults, so a backup restore can't
/// resurrect a stale list naming art the installed build doesn't ship.
/// Served art paths may name files this build didn't ship; ArtCache pulls those
/// through ArtworkCache.
@MainActor final class ManifestStore: ObservableObject {

    static let shared = ManifestStore()

    @Published private(set) var games: [Game]

    private static let cacheFile = FileManager.default
        .urls(for: .cachesDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("games-manifest.json")
    private static let manifestURL = URL(string: "https://\(PB.launcherHost)/games-manifest.json")!
    /// Sanity cap for a served manifest (ours is ~1 KB) — a deploy mistake must not balloon memory.
    nonisolated private static let maxBytes = 1 << 20

    private var refreshed = false

    private init() {
        if let data = try? Data(contentsOf: Self.cacheFile),
           let cached = GamesManifest.parse(data) {
            games = cached
        } else {
            games = GamesManifest.load()
        }
    }

    /// Check both the advertised length and the bytes delivered. Chunked responses
    /// may omit the length and compressed responses can expand beyond it.
    nonisolated static func fetchManifest(from url: URL, session: URLSession = .shared) async throws -> Data? {
        let (bytes, response) = try await session.bytes(from: url)
        defer { bytes.task.cancel() }
        guard (response as? HTTPURLResponse)?.statusCode == 200,
              response.expectedContentLength <= maxBytes else { return nil }
        var data = Data()
        for try await byte in bytes {
            guard data.count < maxBytes else { return nil }
            data.append(byte)
        }
        return data
    }

    /// Keep disk access and parsing off the main actor during the launch refresh.
    /// Persist valid bytes even if only formatting or unknown fields changed.
    nonisolated static func refreshedGames(_ data: Data, current: [Game], cacheFile: URL) async -> [Game]? {
        if data == (try? Data(contentsOf: cacheFile)) { return current }
        guard let fresh = GamesManifest.parse(data) else { return nil }
        try? data.write(to: cacheFile, options: .atomic)
        return fresh
    }

    /// Fetches the served manifest and publishes changes to the catalog.
    func refresh() async {
        guard !refreshed else { return }
        refreshed = true
        guard let data = try? await Self.fetchManifest(from: Self.manifestURL),
              let fresh = await Self.refreshedGames(data, current: games, cacheFile: Self.cacheFile)
        else { return }
        if games != fresh { games = fresh }
        // Every launch, not only on a change: a download the old list started can
        // land after the prune that orphaned it.
        let current = games
        Task.detached(priority: .utility) { await pruneDownloadCaches(keeping: current) }
    }
}

// MARK: - RecentRoom

/// The rejoin card learns the title from the page and the platform from the first
/// URL that declares it (the join link or the relay's controller template).
struct RecentRoom: Equatable {
    let game: Game
    let joinUrl: String
    let roomCode: String
    var title: String?
    var platform: String?
}

/// One room per process. Keep it throughout play and for 20 minutes after leaving.
@MainActor enum RecentRoomStore {
    private static let ttl: TimeInterval = 20 * 60
    private static let maxTitleLength = 64

    private static var room: RecentRoom?
    private static var savedAt = Date.distantPast
    private static var inRoom = false
    /// Rooms whose game said they were over. The relay can list a room for a while
    /// after that, so home keeps these codes' cards off rather than wait for it.
    private static var endedCodes: Set<String> = []

    static func remember(game: Game, joinUrl: String, roomCode: String) {
        endedCodes.remove(roomCode)
        room = RecentRoom(game: game, joinUrl: joinUrl, roomCode: roomCode,
                          title: nil, platform: devicePlatform(fromUrl: joinUrl))
        savedAt = Date()
    }

    static func putTitle(_ raw: String) {
        let clean = raw
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .prefix(maxTitleLength)
        if !clean.isEmpty { room?.title = String(clean) }
    }

    /// A late answer may only update the room it probed. Keep full or unreachable
    /// rooms so their card can return when a subsequent probe finds space.
    static func applyLookup(code: String, answer: RoomLookup) -> RecentRoom? {
        guard current()?.roomCode == code else { return nil }
        switch answer {
        case .notFound: room = nil
        case .found(let url?, _, _) where answer.hasSpace && room?.platform == nil:
            room?.platform = devicePlatform(fromUrl: url)
        default: break
        }
        return room
    }

    static func enter() {
        inRoom = true
    }

    static func leave() {
        inRoom = false
        savedAt = Date()
    }

    static func current() -> RecentRoom? {
        if !inRoom, Date().timeIntervalSince(savedAt) > ttl { room = nil }
        return room
    }

    static func clear() {
        room = nil
    }

    static func end() {
        if let code = room?.roomCode, !code.isEmpty { endedCodes.insert(code) }
        room = nil
    }

    static func isEnded(_ code: String) -> Bool {
        endedCodes.contains(code)
    }
}
