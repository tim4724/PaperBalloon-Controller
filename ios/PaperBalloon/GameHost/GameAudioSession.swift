import AVFAudio
import Foundation

/// Configures the shared audio session. Deferred out of didFinishLaunching: the call
/// round-trips to the audio server (tens of ms) and nothing needs it until something
/// can actually play.
enum GameAudioSession {
    /// Every category write goes through this one serial queue, and both latches below
    /// are ITS state — read and written nowhere else. Two writers on two queues would
    /// order by whichever dispatch happened to finish first, so a trailer that passed
    /// its check just as a game host claimed the session could land `.ambient` last and
    /// leave a live controller muted by the ringer switch. Enqueue order decides here,
    /// and [gameConfigured] makes the game host's claim final however the race went.
    ///
    /// Off-main for the same reason it's deferred at all: the nav push into a game
    /// never drops a frame on the audio-server round trip.
    private static let queue = DispatchQueue(label: "games.paperballoon.controller.audio-session",
                                             qos: .userInitiated)
    /// Set once the session is claimed for playback (a game host, or an unmuted
    /// trailer) — the muted trailer's weaker category must never downgrade it from
    /// under a live controller.
    private static var gameConfigured = false
    /// Set once the trailer category is in force; only [gameConfigured] outranks it.
    private static var trailerConfigured = false

    /// Claims the session for game audio, on the first game host (or when the user
    /// unmutes a trailer). A game page needs seconds of network + boot before it can
    /// make any sound, so for games the category is in force long before first playback.
    static func configureOnce() {
        queue.async {
            guard !gameConfigured else { return }
            gameConfigured = true
            // .playback so WebView game sound is audible even with the silent switch
            // on; .mixWithOthers so it layers over the user's music/podcasts instead
            // of stopping them.
            try? AVAudioSession.sharedInstance().setCategory(.playback, options: [.mixWithOthers])
        }
    }

    /// Before the info sheet's gameplay loop plays. The clip starts muted, but AVPlayer
    /// still activates the shared session, and the default `.soloAmbient` category is
    /// non-mixing — browsing the catalog would stop the player's music for a clip they
    /// can't hear. `.ambient` mixes by definition and follows the ringer switch.
    /// Android's trailer MediaPlayer takes no audio focus, to the same end.
    ///
    /// Awaited, so the category is in force before a player exists — which is why it
    /// latches too: every sheet open would otherwise pay the audio-server round trip
    /// this enum exists to defer, to set the category it already holds.
    static func configureForMutedTrailer() async {
        await onQueue {
            guard !gameConfigured, !trailerConfigured else { return }
            trailerConfigured = true
            try? AVAudioSession.sharedInstance().setCategory(.ambient)
        }
    }

    /// The fullscreen trailer: the user asked to watch, so its sound interrupts theirs
    /// for the duration — `.playback` without mixing (Android: transient audio focus).
    /// Awaited, so the category is in force before the player starts.
    static func beginFullscreenTrailer() async {
        await onQueue {
            let session = AVAudioSession.sharedInstance()
            try? session.setCategory(.playback)
            try? session.setActive(true)
        }
    }

    /// Hands the user's audio back — deactivating with notifyOthersOnDeactivation is
    /// what lets their music resume — and restores the category that was in force.
    /// Deactivating stops every player still running, so await it before resuming one.
    static func endFullscreenTrailer() async {
        await onQueue {
            let session = AVAudioSession.sharedInstance()
            try? session.setActive(false, options: .notifyOthersOnDeactivation)
            if gameConfigured {
                try? session.setCategory(.playback, options: [.mixWithOthers])
            } else {
                try? session.setCategory(.ambient)
            }
        }
    }

    private static func onQueue(_ work: @escaping () -> Void) async {
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            queue.async {
                work()
                continuation.resume()
            }
        }
    }
}
