import SwiftUI
import AVFoundation
import UIKit

// MARK: - QRScanResult

enum QRScanResult: Equatable {
    case code(String)
    case cancelled
    case enterCode                 // manual entry chosen, scanning or denied
    case failure(message: String)
}

/// One session per presentation. All events, including camera callbacks, arrive on the main queue.
final class QRScanSession {
    private(set) var finished = false
    private var rejected = Set<String>()

    func finish(_ result: QRScanResult) -> QRScanResult? {
        guard !finished else { return nil }
        finished = true
        return result
    }

    /// The first usable QR wins. Only report an error if the entire frame failed.
    func scan(_ values: [String], games: [Game], reject: (String) -> Void) -> QRScanResult? {
        guard !finished else { return nil }
        var error: String?
        for value in values where !rejected.contains(value) {
            if PB.legalDocUrl(value) == nil, originlessCode(value) == nil,
               case .failure(let message) = JoinResolver.resolve(value, games: games) {
                rejected.insert(value)
                if error == nil { error = message }
            } else {
                return finish(.code(value))
            }
        }
        if let error { reject(error) }
        return nil
    }
}

// MARK: - QRScannerScreen

struct QRScannerScreen: View {
    let games: [Game]                      // to validate payloads in place — see handleCodes
    let onFinish: (QRScanResult) -> Void   // called exactly once; caller dismisses the cover

    init(games: [Game], onFinish: @escaping (QRScanResult) -> Void) {
        self.games = games
        self.onFinish = onFinish
    }

    @Environment(\.pbPalette) private var palette

    @State private var scanSession = QRScanSession()
    @State private var authorized = false
    @State private var denied = false
    @State private var cameraUnavailable = false
    // Why the last QR was refused, shown under the reticle while scanning continues.
    @State private var scanError: String? = nil

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            if authorized {
                CameraPreview(
                    onCodes: handleCodes,
                    onFailure: { message in
                        finish(.failure(message: message))
                    }
                )
                .ignoresSafeArea()

                RoundedRectangle(cornerRadius: 24)
                    .stroke(Color.white.opacity(0.9), lineWidth: 3)
                    .frame(width: 240, height: 240)
            } else if denied {
                // Not a dead end: point at Settings (the only place that can still
                // grant it) and keep the typed-code path in reach — mirrors Android's
                // PermissionDeniedContent.
                VStack(spacing: 20) {
                    Text("Allow camera access to scan the code on your TV, or type the room code instead.")
                        .font(.pbBodyMedium)
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                    // Same verb-only wording as the nearby slot's denied button — the
                    // rationale line above already says what to allow.
                    Button("Open Settings") {
                        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
                        UIApplication.shared.open(url)
                    }
                    .buttonStyle(.borderedProminent)
                    Button("Enter code manually") { finish(.enterCode) }
                        .foregroundStyle(.white)
                }
                .padding(.horizontal, 32)
            }

            // Top and bottom scrims keep the white controls (and the status-bar
            // icons) legible over a bright camera image — same recipe as Android.
            VStack(spacing: 0) {
                LinearGradient(colors: [.black.opacity(0.5), .clear],
                               startPoint: .top, endPoint: .bottom)
                    .frame(height: 140)
                Spacer(minLength: 0)
                LinearGradient(colors: [.clear, .black.opacity(0.6)],
                               startPoint: .top, endPoint: .bottom)
                    .frame(height: 200)
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)

            VStack(spacing: 0) {
                HStack {
                    puckButton("xmark", label: String(localized: "Close scanner")) {
                        finish(.cancelled)
                    }
                    Spacer()
                }
                Spacer(minLength: 0)
                if authorized || cameraUnavailable {
                    VStack(spacing: 12) {
                        Text(cameraUnavailable ? String(localized: "Camera unavailable") : String(localized: "Scan the room QR code"))
                            .font(.pbBodyLarge)
                            .foregroundStyle(.white)
                            .multilineTextAlignment(.center)
                        if let scanError {
                            Text(scanError)
                                .font(.pbBodyMedium)
                                .multilineTextAlignment(.center)
                                // The palette's error tone flips light/dark, so pick
                                // the label against it rather than assuming white.
                                .foregroundStyle(contentColorOn(palette.error))
                                .padding(.horizontal, 16)
                                .padding(.vertical, 10)
                                .background(Capsule().fill(palette.error))
                        }
                        // The scan can always fail (a scratched code, a glossy TV);
                        // without this the only way out is backing all the way home.
                        SecondaryButton(action: { finish(.enterCode) }) {
                            Text("Enter code manually")
                        }
                        // On the dimmed camera in either theme: a white label on a white
                        // wash, as the white controls around it (the app's tint is dark
                        // in light mode).
                        .tint(.white)
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 8)
                    .animation(.easeInOut(duration: 0.2), value: scanError)
                }
            }
            .padding(8)
        }
        .statusBarHidden(false)
        // A refusal explains itself for a moment, then gets out of the way — the
        // hint underneath is what the player needs while they keep scanning.
        .task(id: scanError) {
            guard scanError != nil else { return }
            do { try await Task.sleep(for: .seconds(3)) } catch { return }
            scanError = nil
        }
        .task {
            // Device discovery can be slow on first use. Keep it off the main
            // thread and out of the view initializer during presentation.
            let available = await Task.detached(priority: .userInitiated) {
                AVCaptureDevice.default(for: .video) != nil
            }.value
            guard !Task.isCancelled, !scanSession.finished else { return }
            guard available else { cameraUnavailable = true; return }
            switch AVCaptureDevice.authorizationStatus(for: .video) {
            case .authorized:
                authorized = true
            case .notDetermined:
                if await AVCaptureDevice.requestAccess(for: .video) {
                    authorized = true
                } else {
                    denied = true
                }
            default:
                denied = true
            }
        }
        // A grant made in Settings backgrounds the app — pick it up on return so the
        // camera comes up without reopening the scanner.
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willEnterForegroundNotification)) { _ in
            if denied, AVCaptureDevice.authorizationStatus(for: .video) == .authorized {
                denied = false
                authorized = true
            }
        }
    }

    /// The close button sits on live video — give it a constant dark puck so it
    /// reads on any background.
    private func puckButton(_ systemName: String, label: String,
                            action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 44, height: 44)
                .background(Color.black.opacity(0.35), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    private func handleCodes(_ values: [String]) {
        let result = scanSession.scan(values, games: games) { message in
            UINotificationFeedbackGenerator().notificationOccurred(.error)
            scanError = message
        }
        if let result {
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
            onFinish(result)
        }
    }

    private func finish(_ result: QRScanResult) {
        if let result = scanSession.finish(result) { onFinish(result) }
    }
}

// MARK: - CameraPreview (private)

private struct CameraPreview: UIViewRepresentable {
    let onCodes: ([String]) -> Void
    let onFailure: (String) -> Void

    final class PreviewView: UIView {
        override static var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var previewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }

        /// The scan region is derived from the view's bounds, so it has to be re-derived
        /// whenever they change (rotation, resize) — the one case the session-start
        /// retry can't cover, since it has already succeeded by then.
        var onLayout: (() -> Void)?

        override func layoutSubviews() {
            super.layoutSubviews()
            onLayout?()
        }
    }

    final class Coordinator: NSObject, AVCaptureMetadataOutputObjectsDelegate {
        var onCodes: ([String]) -> Void
        var onFailure: (String) -> Void

        let session = AVCaptureSession()
        private let sessionQueue = DispatchQueue(label: "games.paperballoon.controller.qr-session")
        private var configured = false
        // Session-queue state: the scanner has gone (so a late error restarts nothing),
        // and a media services reset has had its one restart.
        private var stopped = false
        private var restarted = false
        // Main-thread state: the running output, published from the session queue only
        // once it is live, and the view whose bounds define the scan region.
        private var qrOutput: AVCaptureMetadataOutput?
        private weak var previewView: PreviewView?
        // Retained so the coordinator keeps reporting the preview's upright angle.
        private var rotation: AVCaptureDevice.RotationCoordinator?
        private var rotationObservation: NSKeyValueObservation?

        init(onCodes: @escaping ([String]) -> Void, onFailure: @escaping (String) -> Void) {
            self.onCodes = onCodes
            self.onFailure = onFailure
        }

        private struct SetupError: LocalizedError {
            let message: String
            var errorDescription: String? { message }
        }

        func start() {
            guard !configured else { return }
            configured = true
            NotificationCenter.default.addObserver(
                self, selector: #selector(sessionFailed),
                name: AVCaptureSession.runtimeErrorNotification, object: session)
            sessionQueue.async { [weak self] in
                guard let self else { return }
                do {
                    guard let device = AVCaptureDevice.default(for: .video) else {
                        throw SetupError(message: String(localized: "No camera available"))
                    }
                    let input = try AVCaptureDeviceInput(device: device)
                    Self.applyCenterMetering(device)
                    self.session.beginConfiguration()
                    guard self.session.canAddInput(input) else {
                        self.session.commitConfiguration()
                        throw SetupError(message: String(localized: "Unable to use the camera"))
                    }
                    self.session.addInput(input)
                    let output = AVCaptureMetadataOutput()
                    guard self.session.canAddOutput(output) else {
                        self.session.commitConfiguration()
                        throw SetupError(message: String(localized: "Unable to scan with this camera"))
                    }
                    self.session.addOutput(output)
                    output.setMetadataObjectsDelegate(self, queue: .main)
                    guard output.availableMetadataObjectTypes.contains(.qr) else {
                        self.session.commitConfiguration()
                        throw SetupError(message: String(localized: "QR scanning is not supported on this device"))
                    }
                    output.metadataObjectTypes = [.qr]
                    self.session.commitConfiguration()
                    self.session.startRunning()
                    // Only now can the preview layer have a connection to convert
                    // through, so the scan region is derived here (and on every layout).
                    DispatchQueue.main.async {
                        self.qrOutput = output
                        self.followRotation(of: device)
                        self.applyScanRegionWhenReady()
                    }
                } catch {
                    let message = error.localizedDescription
                    DispatchQueue.main.async { self.onFailure(message) }
                }
            }
        }

        /// The running session died, which leaves the last frame frozen on screen. A
        /// media services reset is the one error a restart recovers from, as Apple's AVCam
        /// does; once, so a restart that fails the same way can't loop. Anything else ends
        /// the scan the way a failed setup does, in our words rather than AVFoundation's;
        /// opening the scanner again starts a fresh session. An interruption (a call, the
        /// app in the background) is not this — iOS resumes those itself.
        @objc private func sessionFailed(_ notification: Notification) {
            let code = (notification.userInfo?[AVCaptureSessionErrorKey] as? AVError)?.code
            sessionQueue.async { [weak self] in
                guard let self, !self.stopped else { return }
                if code == .mediaServicesWereReset, !self.restarted {
                    self.restarted = true
                    self.session.startRunning()
                    return
                }
                DispatchQueue.main.async { self.onFailure(String(localized: "Unable to use the camera")) }
            }
        }

        // Mirror the Android scanner's center-weighted metering: bias continuous
        // AF/AE toward the viewfinder center so clutter at the frame edges can't
        // pull focus or exposure off the code. AVFoundation only takes a point of
        // interest (no rect); the point must be set BEFORE the mode — changing the
        // mode is what makes the new point take effect. Best-effort: a lock
        // failure just leaves the system defaults in place.
        private static func applyCenterMetering(_ device: AVCaptureDevice) {
            guard (try? device.lockForConfiguration()) != nil else { return }
            defer { device.unlockForConfiguration() }
            let center = CGPoint(x: 0.5, y: 0.5)
            if device.isFocusPointOfInterestSupported {
                device.focusPointOfInterest = center
            }
            if device.isFocusModeSupported(.continuousAutoFocus) {
                device.focusMode = .continuousAutoFocus
            }
            if device.isExposurePointOfInterestSupported {
                device.exposurePointOfInterest = center
            }
            if device.isExposureModeSupported(.continuousAutoExposure) {
                device.exposureMode = .continuousAutoExposure
            }
        }

        /// Keeps the preview upright where the scanner turns: the iPhone Duo's inner
        /// screen, which locks no orientation (`RootHostingController.locksOrientation`).
        /// Asked of the camera rather than derived from the interface orientation,
        /// because how a camera is mounted differs per device. Main thread only, where
        /// the coordinator also reports.
        private func followRotation(of device: AVCaptureDevice) {
            guard let layer = previewView?.previewLayer else { return }
            let rotation = AVCaptureDevice.RotationCoordinator(device: device, previewLayer: layer)
            self.rotation = rotation
            rotationObservation = rotation.observe(\.videoRotationAngleForHorizonLevelPreview) { [weak self] _, _ in
                self?.applyScanRegion()
            }
        }

        /// Confine decoding to the frame the player can actually see. `.resizeAspectFill`
        /// crops the camera frame to the screen, so without this a code sitting just
        /// outside the preview — the TV next to the one they're aiming at, a poster on
        /// the wall — decodes and joins a room they never pointed at. Android gets the
        /// same guarantee from its CameraX ViewPort (ScanScreen.kt).
        ///
        /// Main thread only. Deliberately conservative: until the session is running
        /// there is no layer-to-frame mapping, and a conversion that lands outside the
        /// unit square or degenerate is discarded rather than applied — a bad region
        /// scans nothing at all. Reports whether a region was actually installed.
        ///
        /// The preview's rotation goes in first: the region is converted through it, and
        /// both wait on the same things. That includes a window — off screen the
        /// coordinator reports 0°, which would turn the preview on its side.
        @discardableResult
        func applyScanRegion() -> Bool {
            guard let output = qrOutput, let view = previewView, view.window != nil,
                  let connection = view.previewLayer.connection,
                  view.bounds.width > 0, view.bounds.height > 0 else { return false }
            applyRotation(to: connection)
            let unit = CGRect(x: 0, y: 0, width: 1, height: 1)
            let region = view.previewLayer
                .metadataOutputRectConverted(fromLayerRect: view.previewLayer.bounds)
                .intersection(unit)
            guard !region.isNull, region.width > 0.05, region.height > 0.05 else { return false }
            output.rectOfInterest = region
            return true
        }

        private func applyRotation(to connection: AVCaptureConnection) {
            guard let angle = rotation?.videoRotationAngleForHorizonLevelPreview,
                  connection.videoRotationAngle != angle,
                  connection.isVideoRotationAngleSupported(angle) else { return }
            connection.videoRotationAngle = angle
        }

        /// Keeps trying until the region lands, because the fallback for one that never
        /// does is the whole camera frame — the exact thing it exists to prevent, and
        /// invisible when it happens. Layout is not a dependable second chance: the view
        /// is normally laid out well before the session comes up, so the attempt right
        /// after `startRunning` can be the last one anything triggers.
        func applyScanRegionWhenReady(attemptsLeft: Int = 10) {
            if applyScanRegion() || attemptsLeft == 0 { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { [weak self] in
                self?.applyScanRegionWhenReady(attemptsLeft: attemptsLeft - 1)
            }
        }

        func attach(_ view: PreviewView) {
            previewView = view
            view.onLayout = { [weak self] in self?.applyScanRegion() }
        }

        func stop() {
            // Keep the session alive until the queue has stopped it, even if
            // SwiftUI releases the coordinator immediately after dismantling.
            sessionQueue.async {
                self.stopped = true
                if self.session.isRunning {
                    self.session.stopRunning()
                }
            }
        }

        // Every decoded QR in the frame goes up — the screen decides which ones end
        // the scan (see handleCodes), so the session keeps running until dismantle.
        func metadataOutput(_ output: AVCaptureMetadataOutput,
                            didOutput metadataObjects: [AVMetadataObject],
                            from connection: AVCaptureConnection) {
            let values = metadataObjects.compactMap { object -> String? in
                guard let code = object as? AVMetadataMachineReadableCodeObject, code.type == .qr else { return nil }
                return code.stringValue
            }
            if !values.isEmpty { onCodes(values) }
        }
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(onCodes: onCodes, onFailure: onFailure)
    }

    func makeUIView(context: Context) -> PreviewView {
        let view = PreviewView()
        view.backgroundColor = .black
        view.previewLayer.session = context.coordinator.session
        view.previewLayer.videoGravity = .resizeAspectFill
        context.coordinator.attach(view)
        context.coordinator.start()
        return view
    }

    func updateUIView(_ uiView: PreviewView, context: Context) {
        context.coordinator.onCodes = onCodes
        context.coordinator.onFailure = onFailure
    }

    static func dismantleUIView(_ uiView: PreviewView, coordinator: Coordinator) {
        coordinator.stop()
    }
}
