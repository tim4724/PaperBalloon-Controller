import Foundation
import Observation

/// One pending join per home screen. Only the latest request may navigate or report an error.
@MainActor @Observable final class JoinCoordinator {
    private let lookup: (String) async -> RoomLookup
    @ObservationIgnored private var task: Task<Void, Never>?
    private(set) var joining = false
    var codeEntry: CodeEntry? {
        didSet {
            if oldValue?.loading == true, oldValue !== codeEntry {
                oldValue?.loading = false
                cancel()
            }
        }
    }

    init(lookup: @escaping (String) async -> RoomLookup = RoomDirectory.lookup) {
        self.lookup = lookup
    }

    func cancel() {
        task?.cancel()
        task = nil
        joining = false
        codeEntry?.loading = false
    }

    func resolve(_ raw: String, games: [Game], in entry: CodeEntry? = nil,
                 complete: @escaping (JoinOutcome) -> Void) {
        guard entry == nil || entry === codeEntry else { return }
        cancel()
        joining = entry == nil
        entry?.error = nil
        entry?.loading = true
        task = Task { [lookup] in
            let result = await resolveJoin(raw, games: games, lookup: lookup)
            guard !Task.isCancelled else { return }
            task = nil
            joining = false
            entry?.loading = false
            switch result {
            case .success: codeEntry = nil
            case .failure(let message): entry?.error = message
            }
            complete(result)
        }
    }

    /// iOS can reopen an App Clip with its last invocation URL. Check liveness
    /// silently and offer a rejoin card if the player already moved on.
    func resumeIfLive(_ link: String, code: String, games: [Game],
                      homeUntouched: @escaping () -> Bool,
                      onJoin: @escaping (JoinOutcome) -> Void,
                      onRemembered: @escaping () -> Void) {
        cancel()
        task = Task {
            let asked = ContinuousClock.now
            let answer = await lookup(code)
            guard !Task.isCancelled else { return }
            task = nil
            guard case .found = answer else { return }
            let target = originlessCode(link) == nil
                ? JoinResolver.resolve(link, games: games)
                : resolveLookup(answer, code: code, games: games)
            guard case .success(let game, let roomCode, let joinUrl) = target else { return }
            if ContinuousClock.now - asked < .seconds(1), codeEntry == nil, homeUntouched() {
                onJoin(target)
            } else {
                RecentRoomStore.remember(game: game, joinUrl: joinUrl, roomCode: roomCode)
                onRemembered()
            }
        }
    }
}
