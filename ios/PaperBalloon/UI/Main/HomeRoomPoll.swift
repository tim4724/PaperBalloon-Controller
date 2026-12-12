import Foundation
import Observation

/// Each visible room has its own relay request and refresh interval. The view can
/// update labels or resolve the latest manifest against an answer without a new request.
@MainActor @Observable final class HomeRoomPoll {
    private let linger = AdvertLinger()
    private let membershipInterval: Duration
    private let lookup: (String) async -> RoomLookup
    @ObservationIgnored private var jobs: [String: Task<Void, Never>] = [:]
    @ObservationIgnored private var membership: Task<Void, Never>?
    private var answers: [String: RoomLookup] = [:]
    private var held: [NearbyAdvert] = []
    private var recent: RecentRoom?

    init(membershipInterval: Duration = roomPollInterval,
         lookup: @escaping (String) async -> RoomLookup = RoomDirectory.lookup) {
        self.membershipInterval = membershipInterval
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
        // Dictionary order can change even when every advert is unchanged.
        let next = linger.hold(adverts).sorted { $0.code < $1.code }
        if held != next { held = next }
        let remembered = RecentRoomStore.current().flatMap { $0.roomCode.isEmpty ? nil : $0 }
        if recent != remembered { recent = remembered }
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
                    if answers[code] != answer { answers[code] = answer }
                    if recent?.roomCode == code {
                        let updated = RecentRoomStore.applyLookup(code: code, answer: answer)
                        if recent != updated { recent = updated }
                    }
                    do { try await Task.sleep(for: roomPollInterval) } catch { return }
                }
            }
        }

        // Only a held advert or a remembered room can expire. When neither
        // exists, discovery or a new rejoin will call update directly.
        membership?.cancel()
        membership = nil
        guard !codes.isEmpty else { return }
        membership = Task { [weak self, membershipInterval] in
            do { try await Task.sleep(for: membershipInterval) } catch { return }
            guard !Task.isCancelled else { return }
            self?.update(adverts)
        }
    }

    func stop() {
        membership?.cancel()
        membership = nil
        for job in jobs.values { job.cancel() }
        jobs.removeAll()
        answers.removeAll()
        held = []
        recent = nil
    }
}
