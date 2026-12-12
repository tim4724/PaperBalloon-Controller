import SwiftUI
import UIKit

// MARK: - SkyBackdrop

/// The home sky behind the catalog, scrolling with it. One dusk: lilac at the zenith,
/// peach at the horizon, fading into the paper by the first card — with flat white
/// clouds by day; by night its afterglow, a faint rose low and wide at the horizon, with
/// the clouds gone and the stars out.
/// The fleet flies beside the large title: the sunset balloon leads, sea, gold and dusk
/// follow. The background of the scroll content, so it travels with the title; placed in
/// points from the top of the content (just under the large title; negative is above
/// it) and from the screen's edges. Android's SkyBackdrop (SkyBackdrop.kt) draws the
/// same sky around its own title.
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
    /// Once a launch: which of each sky's craft tows the banner.
    private static let dayCraft = SkyCraft.allCases.filter { !$0.night }.randomElement()!
    private static let nightCraft = SkyCraft.allCases.filter(\.night).randomElement()!

    // How far the sky reaches above the content: past the top of the screen, with room to
    // spare for a pull-down bounce.
    private static let above: CGFloat = 1000
    // The sky's stops, from the content top: where the screen's top sits on the phone
    // the language was drawn for, the horizon (peach), the night's halfway colour and its
    // rose horizon, lower and wider than the day's, and where either sky has become the
    // paper.
    private static let screenTop: CGFloat = -193
    private static let horizon: CGFloat = 27
    private static let nightMid: CGFloat = -43
    private static let nightHorizon: CGFloat = 137
    private static let paper: CGFloat = 327
    // x as a fraction of the width, y, radius.
    private static let stars: [(x: CGFloat, y: CGFloat, r: CGFloat)] = [
        (0.08, -153, 1.2), (0.31, -103, 1), (0.51, -163, 1.3), (0.77, -123, 1), (0.92, -43, 1.2),
        (0.18, -3, 1), (0.64, 17, 1.1), (0.85, 107, 1), (0.10, 137, 1.2), (0.46, 197, 1),
        (0.15, -173, 0.8), (0.41, -133, 1.2), (0.62, -73, 0.9), (0.87, -163, 1), (0.05, -83, 1.3),
        (0.28, -43, 0.8), (0.74, -33, 1.1), (0.95, 17, 0.9), (0.38, 37, 1), (0.21, 67, 1.2),
        (0.56, 87, 0.8), (0.77, 57, 1.3), (0.08, 177, 0.9), (0.33, 147, 1.1), (0.67, 157, 0.8),
        (0.90, 187, 1.2), (0.49, 217, 0.9), (0.95, -93, 0.8),
    ]
    // Clouds: left (from the screen's right edge when `fromRight`), top, width. One
    // overflows the left edge, one drifts behind the fleet at the right — never behind
    // the toolbar pills or over the status line below.
    private static let clouds: [(x: CGFloat, y: CGFloat, width: CGFloat, fromRight: Bool)] = [
        (-12, -140, 118, false), (-10, -100, 150, true), (118, -162, 54, false),
    ]
    // The fleet in colour order (sunset, sea, gold, dusk): width, end margin, top. The
    // sunset is the biggest; the rest fly smaller and further off.
    private static let fleet: [(width: CGFloat, end: CGFloat, top: CGFloat)] = [
        (40, 48, -75), (24, 104, -43), (15, 20, -81), (17, 5, -45),
    ]
    private static let balloonAspect: CGFloat = 58 / 82.43  // SkyBalloon's viewBox
    /// Each balloon's bob, in seconds per cycle — no two alike, so the fleet never moves as one.
    private static let bobPeriods: [Double] = [6.2, 5.1, 7.3, 5.7]
    /// How far a balloon bobs either way, as a share of its width.
    private static let bobDepth: CGFloat = 0.06
    /// How far below the content top the fleet reaches at the bottom of its bob, and the
    /// stars.
    private static let fleetReach = fleet.map { $0.top + $0.width / balloonAspect + $0.width * bobDepth }.max()!
    private static let starsReach = stars.map { $0.y + $0.r }.max()!
    /// The band the stars and the shooting star use, from the top of the content.
    private static let starBand: (top: CGFloat, height: CGFloat) = (-200, 430)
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

    // The enlarged navigation title occupies the fleet's usual space.
    private var showFleet: Bool { !typeSize.isAccessibilitySize }

    /// Only run while moving elements are visible.
    private var ticking: Bool {
        moving && ((showFleet && fleetInView) || (scheme == .dark && starsInView))
            && !reduceMotion && !lowPower
    }

    var body: some View {
        let dark = scheme == .dark
        let fleetColors = [
            dark ? PBPalette.fleetSunsetNight : PBPalette.fleetSunset,
            PBPalette.fleetSea,
            PBPalette.fleetGold,
            dark ? PBPalette.fleetDuskNight : PBPalette.fleetDusk,
        ]
        let height = Self.above + Self.paper
        GeometryReader { geo in
            let width = geo.size.width
            ZStack(alignment: .topLeading) {
                LinearGradient(
                    stops: dark ? [
                        .init(color: PBPalette.skyNight[0], location: (Self.above + Self.screenTop) / height),
                        .init(color: PBPalette.skyNight[1], location: (Self.above + Self.nightMid) / height),
                        .init(color: PBPalette.skyNight[2], location: (Self.above + Self.nightHorizon) / height),
                        .init(color: palette.background, location: 1),
                    ] : [
                        .init(color: PBPalette.skyLight[0], location: (Self.above + Self.screenTop) / height),
                        .init(color: PBPalette.skyLight[1], location: (Self.above + Self.horizon) / height),
                        .init(color: palette.background, location: 1),
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(width: width, height: height)
                if dark {
                    starField(width: width)
                } else {
                    ForEach(Self.clouds.indices, id: \.self) { i in
                        let cloud = Self.clouds[i]
                        Puff()
                            .fill(.white)
                            .frame(width: cloud.width, height: cloud.width * 0.45)
                            .offset(x: cloud.fromRight ? width + cloud.x - cloud.width : cloud.x,
                                    y: Self.above + cloud.y)
                    }
                }
                ForEach(showFleet ? Self.fleet.indices : 0..<0, id: \.self) { i in
                    let balloon = Self.fleet[i]
                    let balloonHeight = balloon.width / Self.balloonAspect
                    BalloonBob(art: balloonArt(i, colors: fleetColors[i], dark: dark), index: i,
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
                                HiddenSky(dark: dark, craft: dark ? Self.nightCraft : Self.dayCraft,
                                          flight: craftFlown + max(0, t - hiddenSkyAt))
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

    /// A balloon's gradient through its silhouette, as a bitmap drawn once per look:
    /// masked in place, the vector asset was drawn again on every frame of the bob.
    private func balloonArt(_ i: Int, colors: [Color], dark: Bool) -> UIImage? {
        let key = "\(i) \(dark) \(displayScale)"
        if let art = Self.balloonArt[key] { return art }
        let width = Self.fleet[i].width
        let renderer = ImageRenderer(content:
            LinearGradient(colors: colors, startPoint: .top, endPoint: .bottom)
                .mask(Image("SkyBalloon").resizable())
                .frame(width: width, height: width / Self.balloonAspect))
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
/// of sight, flying right a little further with each pull, and above it, for a firmer
/// pull, the sun by day or a crescent moon among a few more stars by night. Both start at
/// the left: the toolbar pills a pull draws them past sit at the right, and the name pill
/// grows with the name. Laid out around its own middle, `center` points above the top of
/// the screen. Android: SkyBackdrop.kt's HiddenSky, which its RubberBand lets a pull show.
private struct HiddenSky: View {
    let dark: Bool
    let craft: SkyCraft
    /// Seconds the craft has flown while pulls showed it.
    let flight: TimeInterval

    static let center: CGFloat = -105
    static let height: CGFloat = 190
    // From the top of this view: the craft's top edge 36 points above the screen's top,
    // the sun or moon's middle 80.
    private static let craftTop: CGFloat = 164
    private static let orbMiddle: CGFloat = 120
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
        GeometryReader { geo in
            let width = geo.size.width
            ZStack(alignment: .topLeading) {
                // Its own view, so the craft's every frame passes it by.
                Lights(dark: dark, width: width)
                let flown = (Self.craftStart + Self.craftRoom + craft.speed * flight)
                    .truncatingRemainder(dividingBy: width + Self.craftRoom)
                TowedBanner(craft: craft, t: flight)
                    .offset(x: flown - Self.craftRoom, y: Self.craftTop + craft.bob(flight))
            }
        }
        .frame(height: Self.height)
    }

    /// The stars and the sun, or the moon: a crescent cut from a full disc.
    private struct Lights: View {
        let dark: Bool
        let width: CGFloat

        @Environment(\.pbPalette) private var palette

        var body: some View {
            ZStack(alignment: .topLeading) {
                if dark {
                    ForEach(HiddenSky.stars.indices, id: \.self) { i in
                        let star = HiddenSky.stars[i]
                        Circle()
                            .fill(palette.onSurface.opacity(0.75))
                            .frame(width: star.r * 2, height: star.r * 2)
                            .position(x: star.x * width, y: star.y)
                    }
                    Circle()
                        .subtracting(Circle().offset(x: 12, y: -9))
                        .fill(palette.onSurface)
                        .frame(width: 38, height: 38)
                        .position(x: width * 0.13, y: HiddenSky.orbMiddle)
                } else {
                    ZStack {
                        Circle().fill(PBPalette.fleetGold[1].opacity(0.25)).frame(width: 66, height: 66)
                        Circle()
                            .fill(LinearGradient(colors: [PBPalette.fleetGold[1], PBPalette.fleetGold[0]],
                                                 startPoint: .top, endPoint: .bottom))
                            .frame(width: 44, height: 44)
                    }
                    .position(x: width * 0.13, y: HiddenSky.orbMiddle)
                }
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

/// A flat cloud: a rounded bar with three circles rising from it, on a 200×90 grid.
private struct Puff: Shape {
    func path(in rect: CGRect) -> Path {
        let s = rect.width / 200
        var path = Path()
        path.addRoundedRect(in: CGRect(x: rect.minX + 16 * s, y: rect.minY + 52 * s, width: 168 * s, height: 34 * s),
                            cornerSize: CGSize(width: 17 * s, height: 17 * s))
        for (cx, cy, r) in [(62.0, 54.0, 30.0), (106.0, 44.0, 38.0), (150.0, 58.0, 24.0)] {
            path.addEllipse(in: CGRect(x: rect.minX + (cx - r) * s, y: rect.minY + (cy - r) * s,
                                       width: 2 * r * s, height: 2 * r * s))
        }
        return path
    }
}
