import Foundation
import Observation

/// Each visible room has its own relay request and refresh interval. The view can
/// update labels or resolve the latest manifest against an answer without a new request.
@MainActor @Observable final class HomeRoomPoll {
    private let linger = AdvertLinger()
    private let lookup: (String) async -> RoomLookup
    @ObservationIgnored private var jobs: [String: Task<Void, Never>] = [:]
    private var answers: [String: RoomLookup] = [:]
    private var held: [NearbyAdvert] = []
    private var recent: RecentRoom?

    init(lookup: @escaping (String) async -> RoomLookup = RoomDirectory.lookup) {
        self.lookup = lookup
    }

    var rejoin: RecentRoom? {
        guard let recent, answers[recent.roomCode]?.hasSpace == true else { return nil }
        return recent
    }

    func rooms(games: [Game]) -> [NearbyRoom] {
        held.compactMap { advert in
            answers[advert.code].flatMap { nearbyRoom(advert, lookup: $0, games: games) }
        }
    }

    func update(_ adverts: [NearbyAdvert]) {
        held = linger.hold(adverts)
        recent = RecentRoomStore.current().flatMap { $0.roomCode.isEmpty ? nil : $0 }
        var codes = Set(held.map(\.code))
        if let recent { codes.insert(recent.roomCode) }
        for code in Set(jobs.keys).subtracting(codes) {
            jobs.removeValue(forKey: code)?.cancel()
            answers.removeValue(forKey: code)
        }
        for code in codes.subtracting(jobs.keys) {
            jobs[code] = Task {
                while !Task.isCancelled {
                    let answer = await lookup(code)
                    guard !Task.isCancelled else { return }
                    answers[code] = answer
                    if recent?.roomCode == code {
                        recent = RecentRoomStore.applyLookup(code: code, answer: answer)
                    }
                    do { try await Task.sleep(for: roomPollInterval) } catch { return }
                }
            }
        }
    }

    func stop() {
        for job in jobs.values { job.cancel() }
        jobs.removeAll()
        answers.removeAll()
        held = []
        recent = nil
    }
}
