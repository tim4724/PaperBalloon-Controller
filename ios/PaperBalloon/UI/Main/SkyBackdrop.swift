import SwiftUI
import UIKit

// MARK: - SkyBackdrop

/// The home sky behind the catalog, scrolling with it: a landscape cut from paper. The sun
/// stands behind three hills by day, a crescent moon and the stars over them by night; the
/// front hill is the page itself, which the first section stands on. Three balloons fly
/// beside the large title. The background of the scroll content, so it travels with the
/// title; placed in points from the top of the content (just under the large title;
/// negative is above it) and from the screen's edges. Android's SkyBackdrop
/// (SkyBackdrop.kt) draws the same sky around its own title.
///
/// It is alive while it's `moving`: the balloons bob on their strings, some stars
/// twinkle, and once a launch a shooting star may cross the night. A tapped balloon
/// swings; tap one five times running and it slips away, and a new one inflates in its
/// place. The bob and twinkle hold still with Reduce Motion and in Low Power Mode.
struct SkyBackdrop: View {
    /// Home is the visible top with nothing over it: the sky only moves while it's seen.
    let moving: Bool

    @Environment(\.colorScheme) private var scheme
    @Environment(\.pbPalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.displayScale) private var displayScale

    // Sky time runs only while the sky ticks and carries on from where it stopped, so the
    // hidden craft never jumps: `clockStart` is when sky time 0 would have been, `heldAt`
    // when it last stopped. (The fleet and the stars keep their own, `SkyMotionView`.)
    @State private var clockStart = Date.now
    @State private var heldAt: Date?
    @State private var shootingStarAt: Date?
    /// The hidden sky's craft flies only while a pull shows it: the seconds it flew in
    /// earlier pulls, and the sky time this one brought it into view.
    @State private var craftFlown: TimeInterval = 0
    @State private var hiddenSkyAt: TimeInterval?
    // Whether the fleet and the stars are on screen: scrolled past them, nothing moving shows.
    @State private var fleetInView = true
    @State private var starsInView = true
    @State private var lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
    // Per balloon: a tap's count (the swing's trigger) and which way it pushed, and its
    // slips (that animation's trigger) and when it last slipped.
    @State private var swings = [Int](repeating: 0, count: Self.fleet.count)
    @State private var pushes = [Double](repeating: 1, count: Self.fleet.count)
    @State private var slips = [Int](repeating: 0, count: Self.fleet.count)
    @State private var slippedAt = [Date](repeating: .distantPast, count: Self.fleet.count)
    // The run of taps on one balloon; a tap on another starts a new one.
    @State private var runBalloon = -1
    @State private var runTaps = 0
    @State private var lastTap = Date.distantPast
    /// Once a launch: a second visit to the night sky doesn't get another.
    @MainActor private static var shootingStarShown = false

    // How far the sky reaches above the content: past the top of the screen, with room to
    // spare for a pull-down bounce.
    private static let above: CGFloat = 1000
    // From the content top: where the screen's top sits on the phone the sky was drawn for,
    // and the hills, whose foot is the end of the sky.
    private static let screenTop: CGFloat = -193
    private static let hillsTop: CGFloat = 2
    static let hillsBottom: CGFloat = 74
    // The sun and the moon: the middle as a fraction of the width, top, diameter.
    private static let sun: (x: CGFloat, top: CGFloat, size: CGFloat) = (0.52, 0, 68)
    private static let moon: (x: CGFloat, top: CGFloat, size: CGFloat) = (0.53, 2, 26)
    // x as a fraction of the width, y, radius.
    private static let stars: [(x: CGFloat, y: CGFloat, r: CGFloat)] = [
        (0.08, -153, 1.2), (0.31, -103, 1), (0.51, -163, 1.3), (0.77, -123, 1), (0.92, -43, 1.2),
        (0.15, -173, 0.8), (0.41, -133, 1.2), (0.62, -73, 0.9), (0.87, -163, 1), (0.05, -83, 1.3),
        (0.74, -33, 1.1), (0.95, -93, 0.8),
    ]
    // The bigger, four-pointed ones: x as a fraction of the width, y, height.
    private static let sparkles: [(x: CGFloat, y: CGFloat, height: CGFloat)] = [
        (0.155, -113, 12), (0.385, -98, 9),
    ]
    // The fleet in colour order (`PBPalette.fleet`): width, end margin, top. The coral leads;
    // the rest fly smaller and further off.
    private static let fleet: [(width: CGFloat, end: CGFloat, top: CGFloat)] = [
        (50, 66, -47), (28, 31, -46), (17, 8, -34),
    ]
    private static let balloonAspect: CGFloat = 60 / 87.45  // SkyBalloon's viewBox
    /// Each balloon's bob, in seconds per cycle — no two alike, so the fleet never moves as one.
    private static let bobPeriods: [Double] = [6.2, 5.1, 7.3]
    /// How far a balloon bobs either way, as a share of its width.
    private static let bobDepth: CGFloat = 0.06
    /// How far below the content top the fleet reaches at the bottom of its bob, and the
    /// stars.
    private static let fleetReach = fleet.map { $0.top + $0.width / balloonAspect + $0.width * bobDepth }.max()!
    private static let starsReach = stars.map { $0.y + $0.r }.max()!
    /// The band the stars and the shooting star use, from the top of the content.
    private static let starBand: (top: CGFloat, height: CGFloat) = (-200, 200)
    /// The smallest target a balloon gets: the small ones are far narrower than a finger.
    private static let target: CGFloat = 48
    /// A slipped balloon's rise, slow off the knot and quickening (Android: SkyBackdrop.kt
    /// `SLIP_EASING`), and how long it is gone: the rise and a moment before a new one
    /// inflates.
    private static let slipRise: TimeInterval = 5
    private static let slipCurve = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.55, y: 0),
                                                    endControlPoint: UnitPoint(x: 1, y: 1))
    private static let slipAway: TimeInterval = 5.3
    private static let tapsToSlip = 5
    private static let tapRunGap: TimeInterval = 1.5
    /// Late enough that a quick visit never sees it, early enough that a lingering one might.
    private static let shootingStarAfter: ClosedRange<Double> = 10...40
    private static let shootingStarDuration: TimeInterval = 0.9
    private static let shootingStarAngle = 25 * Double.pi / 180
    // Where it starts: x as a fraction of the width, y below the top of the screen.
    @State private var shootingFrom = CGPoint(x: .random(in: 0.05...0.45), y: .random(in: 20...120))

    /// How wide the large title is: "Paper Balloon" at 34 points in the display face.
    @ScaledMetric(relativeTo: .largeTitle) private var titleWidth: CGFloat = 217
    @State private var width: CGFloat = 0
    /// How far in from the right edge the fleet reaches.
    private static let fleetReachIn = fleet.map { $0.width + $0.end }.max()!

    /// Not where the title, on a narrow screen or in large text, would reach the first balloon.
    private var showFleet: Bool { !typeSize.isAccessibilitySize && 16 + titleWidth <= width - Self.fleetReachIn }

    /// Only run while moving elements are visible.
    private var ticking: Bool {
        moving && ((showFleet && fleetInView) || (scheme == .dark && starsInView))
            && !reduceMotion && !lowPower
    }

    var body: some View {
        let dark = scheme == .dark
        let height = Self.above + Self.hillsBottom
        GeometryReader { geo in
            let width = geo.size.width
            ZStack(alignment: .topLeading) {
                skyGradient(palette.sky, above: (Self.above + Self.screenTop) / height)
                .frame(width: width, height: height)
                if dark { starField(width: width) }
                let orb = dark ? Self.moon : Self.sun
                Group {
                    if dark { Crescent().fill(palette.orb) } else { Circle().fill(palette.orb) }
                }
                .frame(width: orb.size, height: orb.size)
                .offset(x: orb.x * width - orb.size / 2, y: Self.above + orb.top)
                Hills()
                    .frame(width: width, height: Self.hillsBottom - Self.hillsTop)
                    .offset(y: Self.above + Self.hillsTop)
                ForEach(showFleet ? Self.fleet.indices : 0..<0, id: \.self) { i in
                    let balloon = Self.fleet[i]
                    let balloonHeight = balloon.width / Self.balloonAspect
                    BalloonBob(art: balloonArt(i, dark: dark), index: i,
                               moving: ticking && fleetInView)
                        .frame(width: balloon.width, height: balloonHeight)
                        .keyframeAnimator(initialValue: Swing(), trigger: swings[i]) { content, swing in
                            content
                                .rotationEffect(.degrees(swing.angle), anchor: .bottom)
                                .offset(y: swing.lift)
                        } keyframes: { _ in
                            // Pushed from the left it swings right, about its knot.
                            KeyframeTrack(\.angle) {
                                CubicKeyframe(pushes[i] * 9, duration: 0.12)
                                SpringKeyframe(0, duration: 1.6, spring: Spring(response: 0.45, dampingRatio: 0.25))
                            }
                            KeyframeTrack(\.lift) {
                                CubicKeyframe(-4, duration: 0.1)
                                SpringKeyframe(0, duration: 1.2, spring: Spring(response: 0.45, dampingRatio: 0.4))
                            }
                        }
                        .keyframeAnimator(initialValue: Slip(), trigger: slips[i]) { content, slip in
                            content
                                .scaleEffect(slip.scale, anchor: .bottom)
                                .offset(x: slip.sway, y: slip.rise)
                        } keyframes: { _ in
                            // Rising, swaying as it goes, out past the top of the sky, so a
                            // pull-down never finds it waiting up there; a moment later a
                            // new one inflates in its place.
                            KeyframeTrack(\.rise) {
                                LinearKeyframe(-(Self.above + balloon.top + balloonHeight), duration: Self.slipRise,
                                               timingCurve: Self.slipCurve)
                                LinearKeyframe(-(Self.above + balloon.top + balloonHeight), duration: Self.slipAway - Self.slipRise)
                                MoveKeyframe(0)
                            }
                            KeyframeTrack(\.sway) {
                                CubicKeyframe(balloon.width * 0.2, duration: Self.slipRise / 6)
                                CubicKeyframe(-balloon.width * 0.2, duration: Self.slipRise / 3)
                                CubicKeyframe(balloon.width * 0.2, duration: Self.slipRise / 3)
                                CubicKeyframe(0, duration: Self.slipRise / 6)
                            }
                            KeyframeTrack(\.scale) {
                                LinearKeyframe(1, duration: Self.slipAway)
                                MoveKeyframe(0)
                                SpringKeyframe(1, duration: 1.2, spring: Spring(response: 0.5, dampingRatio: 0.45))
                            }
                        }
                        .offset(x: width - balloon.end - balloon.width, y: Self.above + balloon.top)
                }
            }
            .offset(y: -Self.above)
            .allowsHitTesting(false)
            // Measure the slot without laying out the hidden banner or drawing
            // the craft until a pull actually brings it on screen.
            .overlay(alignment: .topLeading) {
                Color.clear
                    .frame(width: width, height: HiddenSky.height)
                    .overlay {
                        if let hiddenSkyAt {
                            TimelineView(.animation(paused: !ticking)) { timeline in
                                let t = (heldAt ?? timeline.date).timeIntervalSince(clockStart)
                                HiddenSky(dark: dark, flight: craftFlown + max(0, t - hiddenSkyAt))
                            }
                        }
                    }
                    .onGeometryChange(for: Bool.self) { $0.frame(in: .global).maxY > 0 } action: { revealed in
                        // The next pull finds it where this one left it.
                        let t = (heldAt ?? .now).timeIntervalSince(clockStart)
                        if !revealed, let at = hiddenSkyAt { craftFlown += t - at }
                        hiddenSkyAt = revealed ? t : nil
                    }
                    .position(x: width / 2, y: Self.screenTop + HiddenSky.center)
                    .allowsHitTesting(false)
            }
            // In the content's own space: y 0 is the top of the content.
            .background {
                if moving && showFleet && fleetInView && !reduceMotion {
                    WindowTaps { tapped(at: $0, width: width) }
                }
            }
        }
        .onGeometryChange(for: Bool.self) { $0.frame(in: .global).minY + Self.fleetReach > 0 } action: { fleetInView = $0 }
        .onGeometryChange(for: Bool.self) { $0.frame(in: .global).minY + Self.starsReach > 0 } action: { starsInView = $0 }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .accessibilityHidden(true)
        .onReceive(NotificationCenter.default.publisher(for: .NSProcessInfoPowerStateDidChange)) { _ in
            lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
        }
        .sensoryFeedback(.impact(flexibility: .soft, intensity: 0.7), trigger: swings)
        .onChange(of: ticking, initial: true) { _, isTicking in
            if !isTicking {
                heldAt = heldAt ?? .now
            } else if let held = heldAt {
                clockStart += Date.now.timeIntervalSince(held)
                heldAt = nil
            }
        }
        .task(id: dark && ticking) {
            guard dark, ticking, !Self.shootingStarShown else { return }
            try? await Task.sleep(for: .seconds(Double.random(in: Self.shootingStarAfter)))
            guard !Task.isCancelled else { return }
            shootingStarAt = .now
            Self.shootingStarShown = true
            // Cut short if the sky stops: it doesn't come back.
            try? await Task.sleep(for: .seconds(Self.shootingStarDuration))
            shootingStarAt = nil
        }
    }

    /// A balloon in its colour, as a bitmap drawn once per look:
    /// drawn in place, the vector assets were drawn again on every frame of the bob.
    private func balloonArt(_ i: Int, dark: Bool) -> UIImage? {
        let key = "\(i) \(dark) \(displayScale)"
        if let art = Self.balloonArt[key] { return art }
        let width = Self.fleet[i].width
        let renderer = ImageRenderer(content:
            PBPalette.fleet[i]
                .mask(Image("SkyBalloonPaper").resizable())
                .overlay { PBPalette.fleetDeep[i].mask(Image("SkyBalloonFolds").resizable()) }
                .overlay { Image("SkyBalloon").resizable() }
                .frame(width: width, height: width / Self.balloonAspect)
                .environment(\.colorScheme, dark ? .dark : .light))
        renderer.scale = displayScale
        let art = renderer.uiImage
        Self.balloonArt[key] = art
        return art
    }
    @MainActor private static var balloonArt: [String: UIImage] = [:]

    /// The stars twinkle on their own (`StarField`); a shooting star, once a launch, is
    /// drawn only while it crosses.
    private func starField(width: CGFloat) -> some View {
        let ink = palette.onSurface
        return StarField(stars: Self.stars, width: width, top: Self.starBand.top, ink: UIColor(ink),
                         moving: ticking && starsInView)
            .overlay(alignment: .topLeading) {
                ForEach(Self.sparkles.indices, id: \.self) { i in
                    let sparkle = Self.sparkles[i]
                    Sparkle()
                        .fill(palette.orb)
                        .frame(width: sparkle.height * 0.8, height: sparkle.height)
                        .position(x: sparkle.x * width, y: sparkle.y - Self.starBand.top)
                }
            }
            .overlay {
                if let at = shootingStarAt {
                    TimelineView(.animation(paused: !ticking)) { timeline in
                        Canvas { context, _ in
                            // A streak falling right at 25°: its tail grows as it goes, and it
                            // flares and fades.
                            let p = timeline.date.timeIntervalSince(at) / Self.shootingStarDuration
                            guard p > 0, p < 1 else { return }
                            let (dx, dy) = (cos(Self.shootingStarAngle), sin(Self.shootingStarAngle))
                            let head = CGPoint(x: shootingFrom.x * width + dx * 260 * p,
                                               y: Self.screenTop - Self.starBand.top + shootingFrom.y + dy * 260 * p)
                            let tailLength = min(1, p * 3) * 90
                            let tail = CGPoint(x: head.x - dx * tailLength, y: head.y - dy * tailLength)
                            var streak = Path()
                            streak.move(to: tail)
                            streak.addLine(to: head)
                            context.stroke(streak, with: .linearGradient(
                                Gradient(colors: [.clear, ink.opacity(sin(p * .pi))]),
                                startPoint: tail, endPoint: head),
                                style: StrokeStyle(lineWidth: 1.5, lineCap: .round))
                        }
                    }
                }
            }
            .frame(width: width, height: Self.starBand.height)
            .offset(y: Self.above + Self.starBand.top)
    }

    /// A balloon bobbing on its string and leaning about its knot, each on its own periods so
    /// the fleet never moves as one. Core Animation runs it, outside the app: driven from
    /// SwiftUI, every frame of it re-rendered the whole home screen.
    private struct BalloonBob: UIViewRepresentable {
        let art: UIImage?
        let index: Int
        let moving: Bool

        func makeUIView(context: Context) -> SkyMotionView {
            let view = SkyMotionView()
            let bob = CALayer()
            let lean = CALayer()
            lean.anchorPoint = CGPoint(x: 0.5, y: 1)  // the knot
            bob.addSublayer(lean)
            view.layer.addSublayer(bob)
            view.art = lean
            let period = bobPeriods[index]
            let depth = fleet[index].width * bobDepth
            SkyMotionView.wave(lean, "transform.rotation.z", by: 3 * .pi / 180, period: period * 1.4,
                               phase: Double(index))
            SkyMotionView.wave(bob, "transform.translation.y", by: depth, period: period, phase: Double(index) * 1.7)
            view.place = { bounds in
                bob.frame = bounds
                lean.bounds = bounds
                lean.position = CGPoint(x: bounds.midX, y: bounds.maxY)
            }
            return view
        }

        func updateUIView(_ view: SkyMotionView, context: Context) {
            if let lean = view.art, lean.contents as AnyObject? !== art?.cgImage {
                // At once: a fade would never play while the sky holds still (paused layer
                // time), leaving the other look's balloon in place.
                CATransaction.begin()
                CATransaction.setDisableActions(true)
                lean.contents = art?.cgImage
                lean.contentsScale = art?.scale ?? 1
                CATransaction.commit()
            }
            view.moving = moving
        }
    }

    private func tapped(at point: CGPoint, width: CGFloat) {
        // Ignore a tap that finishes as home is being covered.
        guard moving else { return }
        // A balloon's target is its whole outline, widened to a fingertip for the small
        // ones; where two overlap, the nearer middle wins.
        let targets = Self.fleet.map { balloon in
            let height = balloon.width / Self.balloonAspect
            return CGRect(x: width - balloon.end - balloon.width, y: balloon.top, width: balloon.width, height: height)
                .insetBy(dx: -max(Self.target - balloon.width, 0) / 2, dy: -max(Self.target - height, 0) / 2)
        }
        let distance = { (r: CGRect) in hypot(r.midX - point.x, r.midY - point.y) }
        guard let i = targets.indices.filter({ targets[$0].contains(point) })
            .min(by: { distance(targets[$0]) < distance(targets[$1]) }) else { return }
        // Gone off the top: nothing there to tap until its replacement starts to inflate.
        if Date.now.timeIntervalSince(slippedAt[i]) < Self.slipAway { return }
        pushes[i] = point.x < targets[i].midX ? 1 : -1
        swings[i] += 1
        runTaps = i == runBalloon && Date.now.timeIntervalSince(lastTap) < Self.tapRunGap ? runTaps + 1 : 1
        runBalloon = i
        lastTap = .now
        guard runTaps >= Self.tapsToSlip else { return }
        runTaps = 0
        slippedAt[i] = .now
        slips[i] += 1
        launcherHaptics.play(slipHaptic)
    }
}

/// The night's stars, a third of them twinkling, run by Core Animation like the fleet.
/// `top` is where the view's top sits in the stars' own y.
private struct StarField: UIViewRepresentable {
    let stars: [(x: CGFloat, y: CGFloat, r: CGFloat)]
    let width: CGFloat
    let top: CGFloat
    let ink: UIColor
    let moving: Bool

    func makeUIView(context: Context) -> SkyMotionView { SkyMotionView() }

    func updateUIView(_ view: SkyMotionView, context: Context) {
        let ink = ink.resolvedColor(with: view.traitCollection).cgColor
        if view.drawn != [width, ink] {
            view.drawn = [width, ink]
            view.layer.sublayers?.forEach { $0.removeFromSuperlayer() }
            let dots = stars.map { star in
                CGPath(ellipseIn: CGRect(x: star.x * width - star.r, y: star.y - top - star.r,
                                         width: star.r * 2, height: star.r * 2), transform: nil)
            }
            let fixed = CAShapeLayer()
            let path = CGMutablePath()
            for i in dots.indices where i % 3 != 0 { path.addPath(dots[i]) }
            fixed.path = path
            fixed.fillColor = ink.copy(alpha: 0.75)
            view.layer.addSublayer(fixed)
            for i in stride(from: 0, to: dots.count, by: 3) {
                let star = CAShapeLayer()
                star.path = dots[i]
                star.fillColor = ink
                SkyMotionView.wave(star, "opacity", around: 0.45, by: 0.3, period: 2.4 + Double(i % 4) * 0.6,
                                   phase: Double(i))
                view.layer.addSublayer(star)
            }
        }
        view.moving = moving
    }
}

/// Hosts sky layers whose Core Animation clock holds while the sky does not move and
/// carries on from there.
private final class SkyMotionView: UIView {
    /// Lays the layers out in the view's bounds.
    var place: (CGRect) -> Void = { _ in }
    /// A balloon's artwork.
    var art: CALayer?
    /// What the layers were last drawn for, so they're built again only when it changes.
    var drawn: [AnyHashable] = []

    var moving = true {
        didSet {
            guard moving != oldValue else { return }
            if moving {
                let held = layer.timeOffset
                layer.speed = 1
                layer.timeOffset = 0
                layer.beginTime = 0
                layer.beginTime = layer.convertTime(CACurrentMediaTime(), from: nil) - held
            } else {
                let now = layer.convertTime(CACurrentMediaTime(), from: nil)
                layer.speed = 0
                layer.timeOffset = now
            }
        }
    }

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        place(bounds)
        CATransaction.commit()
    }

    /// Sets `keyPath` of `layer` swinging for ever through `around + by · sin(2πt / period + phase)`.
    static func wave(_ layer: CALayer, _ keyPath: String, around: Double = 0, by: Double, period: Double,
                     phase: Double) {
        let wave = CABasicAnimation(keyPath: keyPath)
        wave.fromValue = around - by
        wave.toValue = around + by
        wave.duration = period / 2
        wave.autoreverses = true
        wave.repeatCount = .infinity
        // Close to a sine's easing, from trough to crest and back.
        wave.timingFunction = CAMediaTimingFunction(controlPoints: 0.37, 0, 0.63, 1)
        // The trough is a quarter turn before the phase's zero.
        wave.timeOffset = (phase / (2 * .pi) + 0.25).truncatingRemainder(dividingBy: 1) * period
        // Kept through the app's trips to the background.
        wave.isRemovedOnCompletion = false
        layer.add(wave, forKey: keyPath)
    }
}

/// Taps anywhere in the window, in this view's coordinates. The fleet flies beside the
/// large title, where the navigation bar takes every touch, so the sky listens at the
/// window instead: alongside everything else, cancelling and delaying nothing. A tap on
/// something presented over the navigation stack, a sheet, isn't the sky's.
private struct WindowTaps: UIViewRepresentable {
    let onTap: (CGPoint) -> Void

    func makeUIView(context: Context) -> TapView { TapView() }
    func updateUIView(_ view: TapView, context: Context) { view.onTap = onTap }

    final class TapView: UIView, UIGestureRecognizerDelegate {
        var onTap: (CGPoint) -> Void = { _ in }
        private lazy var recognizer: UITapGestureRecognizer = {
            let recognizer = UITapGestureRecognizer(target: self, action: #selector(tapped))
            recognizer.cancelsTouchesInView = false
            recognizer.delaysTouchesEnded = false
            recognizer.delegate = self
            return recognizer
        }()

        override func willMove(toWindow newWindow: UIWindow?) {
            window?.removeGestureRecognizer(recognizer)
            newWindow?.addGestureRecognizer(recognizer)
        }

        override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? { nil }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

        @objc private func tapped(_ recognizer: UITapGestureRecognizer) {
            guard let window else { return }
            var responder: UIResponder? = self
            while let next = responder, !(next is UINavigationController) { responder = next.next }
            if let stack = (responder as? UINavigationController)?.view,
               window.hitTest(recognizer.location(in: window), with: nil)?.isDescendant(of: stack) != true {
                return
            }
            onTap(recognizer.location(in: self))
        }
    }
}

/// Above the top of the screen, for a pull-down to find: a craft towing a banner just out
/// of sight, flying right a little further with each pull, among a few more stars by night.
/// It starts at the left: the toolbar pills a pull draws it past sit at the right, and the
/// name pill grows with the name. Laid out around its own middle, `center` points above the top of
/// the screen. Android: SkyBackdrop.kt's HiddenSky, which its RubberBand lets a pull show.
private struct HiddenSky: View {
    let dark: Bool
    /// Seconds the craft has flown while pulls showed it.
    let flight: TimeInterval

    /// Once a launch: which of each sky's craft tows the banner.
    private static let dayCraft = SkyCraft.allCases.filter { !$0.night }.randomElement()!
    private static let nightCraft = SkyCraft.allCases.filter(\.night).randomElement()!
    static let center: CGFloat = -105
    static let height: CGFloat = 190
    // From the top of this view: 36 points above the screen's top.
    private static let craftTop: CGFloat = 164
    /// Where the first pull finds the craft; it flies right from there, wrapping round once
    /// it has left on the right.
    private static let craftStart: CGFloat = 18
    /// Wider than any craft and its banner in any language, so it wraps out of sight.
    private static let craftRoom: CGFloat = 240
    // x as a fraction of the width, y and radius in points from the top of this view.
    private static let stars: [(x: CGFloat, y: CGFloat, r: CGFloat)] = [
        (0.08, 40, 1), (0.42, 22, 1.2), (0.55, 90, 0.9), (0.86, 46, 1.1), (0.94, 120, 0.8), (0.3, 112, 1),
    ]

    var body: some View {
        let craft = dark ? Self.nightCraft : Self.dayCraft
        GeometryReader { geo in
            let width = geo.size.width
            ZStack(alignment: .topLeading) {
                // Its own view, so the craft's every frame passes it by.
                if dark { Stars(width: width) }
                let flown = (Self.craftStart + Self.craftRoom + craft.speed * flight)
                    .truncatingRemainder(dividingBy: width + Self.craftRoom)
                TowedBanner(craft: craft, t: flight)
                    .offset(x: flown - Self.craftRoom, y: Self.craftTop + craft.bob(flight))
            }
        }
        .frame(height: Self.height)
    }

    private struct Stars: View {
        let width: CGFloat

        @Environment(\.pbPalette) private var palette

        var body: some View {
            ForEach(HiddenSky.stars.indices, id: \.self) { i in
                let star = HiddenSky.stars[i]
                Circle()
                    .fill(palette.onSurface.opacity(0.75))
                    .frame(width: star.r * 2, height: star.r * 2)
                    .position(x: star.x * width, y: star.y)
            }
        }
    }
}

/// A tapped balloon's swing (degrees) and bounce (points).
private struct Swing {
    var angle = 0.0
    var lift = 0.0
}

/// A balloon slipping its string: how far it has risen and swayed, and the new
/// one's inflation.
private struct Slip {
    var rise = 0.0
    var sway = 0.0
    var scale = 1.0
}

/// The launcher's own haptics, in CONTRACT.md §12's primitives (Android: SkyBackdrop.kt
/// `SLIP_HAPTIC`): a balloon slipping its string swells slowly.
@MainActor private let launcherHaptics = GameHaptics(idleShutdown: true)
private let slipHaptic = [HapticStep(primitive: .slowRise, scale: 0.5, delay: 0)]

/// The sky's colours down to the hills' foot: its lightest band is what shows behind them.
/// `above` is the share of the height that lies past the top of the screen.
func skyGradient(_ sky: [Color], above: CGFloat = 0) -> LinearGradient {
    LinearGradient(
        stops: zip(sky, [0, 0.5, 0.82]).map { .init(color: $0, location: above + (1 - above) * $1) },
        startPoint: .top,
        endPoint: .bottom
    )
}

struct Hills: View {
    @Environment(\.pbPalette) private var palette

    var body: some View {
        ZStack {
            ForEach(Hill.allCases, id: \.self) { hill in
                hill.fill((palette.hills + [palette.background])[hill.rawValue])
            }
        }
    }
}

/// The hills, back to front, each a curve across the site's 1440×320 landscape, stretched to
/// fit (Android: SkyBackdrop.kt `HILLS`).
private enum Hill: Int, CaseIterable, Shape {
    case back, middle, front

    /// Where it starts at the left edge, then the control points and end of each curve.
    private var curve: (start: CGFloat, bends: [[CGFloat]]) {
        switch self {
        case .back: (130, [[170, 40, 330, 40, 520, 120], [710, 200, 900, 170, 1090, 70], [1280, -30, 1370, 30, 1440, 70]])
        case .middle: (190, [[220, 230, 330, 110, 560, 150], [790, 190, 920, 260, 1120, 190], [1320, 120, 1380, 140, 1440, 170]])
        case .front: (250, [[180, 190, 390, 200, 610, 250], [830, 300, 1170, 280, 1440, 220]])
        }
    }

    func path(in rect: CGRect) -> Path {
        let point = { (x: CGFloat, y: CGFloat) in
            CGPoint(x: rect.minX + x / 1440 * rect.width, y: rect.minY + y / 320 * rect.height)
        }
        var path = Path()
        path.move(to: point(0, curve.start))
        for b in curve.bends {
            path.addCurve(to: point(b[4], b[5]), control1: point(b[0], b[1]), control2: point(b[2], b[3]))
        }
        path.addLine(to: point(1440, 320))
        path.addLine(to: point(0, 320))
        path.closeSubpath()
        return path
    }
}

/// The moon: a disc with another cut out of its upper right.
private struct Crescent: Shape {
    func path(in rect: CGRect) -> Path {
        let cut = rect.insetBy(dx: rect.width * 0.04, dy: rect.height * 0.04)
            .offsetBy(dx: rect.width * 0.2, dy: -rect.height * 0.21)
        return Path(ellipseIn: rect).subtracting(Path(ellipseIn: cut))
    }
}

/// A four-pointed star.
private struct Sparkle: Shape {
    func path(in rect: CGRect) -> Path {
        let middle = CGPoint(x: rect.midX, y: rect.midY)
        let near = { (dx: CGFloat, dy: CGFloat) in
            CGPoint(x: middle.x + dx * rect.width / 16, y: middle.y + dy * rect.height / 20)
        }
        var path = Path()
        path.move(to: CGPoint(x: rect.midX, y: rect.minY))
        path.addQuadCurve(to: CGPoint(x: rect.maxX, y: rect.midY), control: near(1, -1))
        path.addQuadCurve(to: CGPoint(x: rect.midX, y: rect.maxY), control: near(1, 1))
        path.addQuadCurve(to: CGPoint(x: rect.minX, y: rect.midY), control: near(-1, 1))
        path.addQuadCurve(to: CGPoint(x: rect.midX, y: rect.minY), control: near(-1, -1))
        path.closeSubpath()
        return path
    }
}
