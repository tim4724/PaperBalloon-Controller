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
    /// The room the player just left, known open until the relay says otherwise.
    private var justLeft: String?
    /// The page closes only after the pop animation, so the first count can still hold
    /// the player's own seat.
    @ObservationIgnored private var ownSeatCounted = false
    @ObservationIgnored private var pausedAt: Date?

    init(membershipInterval: Duration = roomPollInterval,
         lookup: @escaping (String) async -> RoomLookup = RoomDirectory.lookup) {
        self.membershipInterval = membershipInterval
        self.lookup = lookup
    }

    deinit {
        membership?.cancel()
        for job in jobs.values { job.cancel() }
    }

    // An ended room leaves on the first frame back, before `update` runs.
    var rejoin: RecentRoom? {
        guard let recent, !RecentRoomStore.isEnded(recent.roomCode),
              recent.roomCode == justLeft || answers[recent.roomCode]?.hasSpace == true
        else { return nil }
        return recent
    }

    func rooms(games: [Game]) -> [NearbyRoom] {
        held.compactMap { advert in
            guard !RecentRoomStore.isEnded(advert.code) else { return nil }
            return answers[advert.code].flatMap { nearbyRoom(advert, lookup: $0, games: games) }
        }
    }

    /// Call when a game hands back to home, after recording how it ended. If its page
    /// loaded (it gave the room a title), the rejoin card needn't wait for the relay.
    /// Without a page only a relay answer says the room exists.
    func offerRejoin() {
        refreshRecent()
        justLeft = recent?.title == nil ? nil : recent?.roomCode
        ownSeatCounted = true
    }

    private func refreshRecent() {
        let remembered = RecentRoomStore.current().flatMap { $0.roomCode.isEmpty ? nil : $0 }
        if recent != remembered { recent = remembered }
    }

    func update(_ adverts: [NearbyAdvert]) {
        // The browser was off, not the rooms: the pause doesn't count against their
        // grace period.
        if let pausedAt {
            linger.postpone(by: Date().timeIntervalSince(pausedAt))
            self.pausedAt = nil
        }
        // Dictionary order can change even when every advert is unchanged.
        let next = linger.hold(adverts)
            .filter { !RecentRoomStore.isEnded($0.code) }
            .sorted { $0.code < $1.code }
        if held != next { held = next }
        refreshRecent()
        var codes = Set(held.map(\.code))
        if let recent { codes.insert(recent.roomCode) }
        for code in Set(jobs.keys).subtracting(codes) {
            jobs.removeValue(forKey: code)?.cancel()
        }
        // Not keyed on jobs: a pause cancels them all but keeps the answers.
        for code in Set(answers.keys).subtracting(codes) {
            answers.removeValue(forKey: code)
        }
        for code in codes.subtracting(jobs.keys) {
            jobs[code] = Task { [weak self, lookup] in
                while !Task.isCancelled {
                    let answer = await lookup(code)
                    guard !Task.isCancelled else { return }
                    self?.apply(answer, for: code)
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

    private func apply(_ answer: RoomLookup, for code: String) {
        // A failed request says nothing about the room just left.
        if code == justLeft, answer != .error {
            let full = answer != .notFound && !answer.hasSpace
            if !full || !ownSeatCounted { justLeft = nil }
            ownSeatCounted = false
        }
        if answers[code] != answer { answers[code] = answer }
        guard recent?.roomCode == code else { return }
        let updated = RecentRoomStore.applyLookup(code: code, answer: answer)
        if recent != updated { recent = updated }
    }

    /// Stops polling but keeps the cards, so leaving for a game and coming back shows
    /// home as it was. The next `update` probes every room again.
    func pause() {
        membership?.cancel()
        membership = nil
        for job in jobs.values { job.cancel() }
        jobs.removeAll()
        if pausedAt == nil { pausedAt = Date() }
    }
}
