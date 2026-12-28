#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.10"
# dependencies = ["skia-pathops", "fonttools"]
# ///
"""Draw the launcher icon for both apps from one geometry and write every file that carries it.

    uv run tools/app_icon.py

The icon is a folded-paper balloon carrying a phone held as a controller (the website's player
phone), over two paper hills: the top of the home screen, by day and by night. The balloon is
one colour, shaded in four folds, and the phone is the same colour. Android's icon is always the day one. The single-colour looks
(Android themed, iOS tinted) are the balloon alone, its folds parted by gaps cut with path
booleans. Authored on a 100-unit tile. The home sky and the splash fly the same balloon, one per
player colour.

Deliberately NOT a build step, like encode_artwork.sh: run it when the icon changes and commit
what it writes. Rasters are rendered with headless Google Chrome and ImageMagick (macOS paths).
"""
import json, math, os, subprocess, tempfile
from itertools import pairwise

import pathops
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.svgLib.path import parse_path

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'

INK, CREAM, CORAL, CORAL_DEEP = '#10263B', '#FFFAF0', '#FF7A59', '#D94C2E'
SKY = {'day': '#7CC6EE', 'night': '#143552'}
HILLS = {'day': ('#BCE3EC', '#FBFAF4'), 'night': ('#1C4458', '#0D1722')}  # far, near

# ---- geometry, in 100-unit tile coordinates ----

TOP, EQ, THROAT = 6, 31, 61      # heights of the crown, the widest point and the throat
EQ_HALF, THROAT_HALF = 30, 8.5   # half-widths at the widest point and the throat
SKIRT, SEAM = 53.5, 2.4          # height of the arc that opens the skirt; the gap above it
FOLDS = [-1, -0.52, 0, 0.52, 1]  # the folds' edges, -1 (left) to 1 (right)
# Lit from the left: the first fold is lightened, the last two take the colour's deep tone.
LIGHT, DEEP = 0.17, (0.42, 1)

def half_width(y):
    # half-width of the envelope at height y: elliptical dome, cosine taper to the throat
    if y <= EQ:
        return EQ_HALF * math.sqrt(max(0, 1 - ((EQ - y) / (EQ - TOP)) ** 2))
    s = (y - EQ) / (THROAT - EQ)
    return THROAT_HALF + (EQ_HALF - THROAT_HALF) * math.cos(math.pi / 2 * s) ** 1.1

def pt(u, y, up=0): return f'{50 + u * half_width(y):.3f} {y - up:.3f}'
def ys(a, b, n): return [a + (b - a) * k / n for k in range(n + 1)]
# down one side: the dome stepped by angle, not height, so the crown stays round
SIDE = [EQ - (EQ - TOP) * math.cos(math.pi / 2 * k / 40) for k in range(41)] + ys(EQ, SKIRT, 30)[1:-1]
def fold(a, b):  # the envelope between two edges; its foot bows up towards the middle
    foot = lambda u: pt(u, SKIRT, 1.6 * (1 - u * u))
    return 'M' + ' L'.join([pt(a, y) for y in SIDE] + [foot(a + (b - a) * k / 8) for k in range(9)]
                           + [pt(b, y) for y in reversed(SIDE)]) + ' Z'
LIP = SKIRT + SEAM
SKIRT_D = (f'M{pt(-1, LIP)} Q50 {LIP - 3.2} {pt(1, LIP)} L' + ' L'.join(pt(1, y) for y in ys(LIP, THROAT, 6)) + ' L'
           + ' L'.join(pt(-1, y) for y in ys(THROAT, LIP, 6)) + ' Z')
ROPES = 'M43 60 L38.5 73 M57 60 L61.5 70'  # ends run a little into the phone, so they join it

def path(d):
    p = pathops.Path()
    parse_path(d, p.getPen())
    return p

def stroked(d, width):
    p = path(d)
    p.stroke(width, pathops.LineCap.ROUND_CAP, pathops.LineJoin.ROUND_JOIN, 4)
    p.convertConicsToQuads()
    return p

UNION, CUT, KEEP = pathops.PathOp.UNION, pathops.PathOp.DIFFERENCE, pathops.PathOp.INTERSECTION
def union(*shapes):
    whole = shapes[0]
    for p in shapes[1:]:
        whole = pathops.op(whole, p, UNION)
    return whole

def d(p):
    pen = SVGPathPen(None, ntos=lambda v: f'{v:.2f}'.rstrip('0').rstrip('.'))
    p.draw(pen)
    return pen.getCommands()

# The phone, on its own grid round 0,0 and tilted onto the tile: one flat piece, with a plus on the
# left and two buttons on the right.
TILT = math.radians(-8)
def on_tile(p): return p.transform(math.cos(TILT), math.sin(TILT), -math.sin(TILT), math.cos(TILT), 50, 80.18)
def slab(w, h, r):  # a rounded rectangle: a smaller one with a wide round stroke
    x, y = w / 2 - r, h / 2 - r
    inner = f'M{-x} {-y} L{x} {-y} L{x} {y} L{-x} {y} Z'
    return on_tile(union(path(inner), stroked(inner, 2 * r)))
def dot(x, y, r): return path(f'M{x - r} {y} A{r} {r} 0 1 1 {x + r} {y} A{r} {r} 0 1 1 {x - r} {y} Z')
phone = slab(42, 22.5, 6.2)
keys = on_tile(union(stroked('M-10.2 -5.2 L-10.2 5.2 M-15.4 0 L-5 0', 4), dot(8, 3.1, 2.8), dot(13.2, -3.1, 2.8)))
# The skirt and the ropes, which only just reach over the phone's edge, so the two join without a seam.
rigging = pathops.op(union(path(SKIRT_D), stroked(ROPES, 2.6)), slab(41, 21.5, 5.7), CUT)

PAPER = d(union(path(fold(-1, 1)), phone))  # all that is in the player's colour, under the folds
FOLD_D = [fold(a, b) for a, b in pairwise(FOLDS)]
gaps = stroked(' '.join(f'M{pt(u, TOP - 1)} L' + ' L'.join(pt(u, y) for y in SIDE) + f' {pt(u, SKIRT)}' for u in FOLDS[1:-1]), SEAM)
MONO = d(union(pathops.op(path(fold(-1, 1)), gaps, CUT), rigging, pathops.op(phone, keys, CUT)))

# What goes over the paper, as (colour, path): the rigging turns light by night, the keys stay dark.
TRIM = {look: [(color, d(rigging)), (INK, d(keys))] for look, color in (('day', INK), ('night', CREAM))}
def mixed(color, over, a):
    return '#' + ''.join(f'{round(int(color[i:i + 2], 16) * (1 - a) + int(over[i:i + 2], 16) * a):02X}' for i in (1, 3, 5))
def balloon(look):
    folds = [mixed(CORAL, '#FFFFFF', LIGHT), CORAL, mixed(CORAL, CORAL_DEEP, DEEP[0]), CORAL_DEEP]
    return [(CORAL, PAPER), *zip(folds, FOLD_D, strict=True), *TRIM[look]]

SCENE_AT = (0.93, 3.5, 3)  # the balloon's scale and offset on the tile
# The hills run a quarter tile past either side, for Android's masks and parallax.
FAR = 'M-26 72C-16 72 -8 69 0 63C16 51 36 53 55 61S86 67 100 57C114 47 120 50 126 50V126H-26Z'
NEAR = 'M-26 92C-16 92 -8 89.2 0 84C20 71 44 73 64 80S90 83 100 78C112 72 120 73 126 73V126H-26Z'
def hills(look): return list(zip(HILLS[look], (FAR, NEAR), strict=True))

def write(rel, text):
    p = os.path.join(ROOT, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'w') as f:
        f.write(text)

# ---- Android adaptive icon ----

# The 100-unit tile fills the 72dp that masks leave visible.
FG_S = 0.72
FG_T = 54 - 50 * FG_S

def vector(comment, body):
    return (f'<?xml version="1.0" encoding="utf-8"?>\n{comment}\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="108dp"\n    android:height="108dp"\n    android:viewportWidth="108"\n    android:viewportHeight="108">\n'
            f'{body}</vector>\n')

def paths(layers, indent=8):
    pad = ' ' * indent
    # a layer's colour may be a shade: (colour, alpha)
    fill = lambda c: f'"{c}"' if isinstance(c, str) else f'"{c[0]}"\n{pad}    android:fillAlpha="{c[1]}"'
    return ''.join(f'{pad}<path\n{pad}    android:fillColor={fill(c)}\n{pad}    android:pathData="{p}" />\n' for c, p in layers)

def placed(layers, s, tx, ty):
    return (f'    <group\n        android:translateX="{tx:g}"\n        android:translateY="{ty:g}"\n'
            f'        android:scaleX="{s:g}"\n        android:scaleY="{s:g}">\n{paths(layers)}    </group>\n')

RES = 'android/app/src/main/res/'
K, KX, KY = SCENE_AT
for name, what, layers in (('foreground', 'balloon', balloon('day')),
                           ('monochrome', 'balloon in one colour, for themed icons', [('#000000', MONO)])):
    write(RES + f'drawable/ic_launcher_{name}.xml', vector(
        f'<!-- The launcher {what}, generated by tools/app_icon.py (edit that, not this). -->',
        placed(layers, round(FG_S * K, 4), round(FG_T + FG_S * KX, 2), round(FG_T + FG_S * KY, 2))))
write(RES + 'drawable/ic_launcher_background.xml', vector(
    '<!-- The sky and hills behind the launcher balloon, generated by tools/app_icon.py. -->',
    paths([(SKY['day'], 'M0,0h108v108h-108z')], 4) + placed(hills('day'), FG_S, FG_T, FG_T)))

# ---- iOS AppIcon.icon ----

HEAD = '<?xml version="1.0" encoding="UTF-8"?>\n<!-- Generated by tools/app_icon.py. -->\n'
SVG = '<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">'
ICON = 'ios/PaperBalloon/AppIcon.icon/'
def svg_paths(layers):
    fill = lambda c: f'"{c}"' if isinstance(c, str) else f'"{c[0]}" fill-opacity="{c[1]}"'
    return ''.join(f'<path fill={fill(c)} d="{p}"/>' for c, p in layers)
def scene(land, layers): return f'{svg_paths(land)}<g transform="translate({KX} {KY}) scale({K})">{svg_paths(layers)}</g>'
DAY, NIGHT = scene(hills('day'), balloon('day')), scene(hills('night'), balloon('night'))
TINTED = scene([], [('#FFFFFF', MONO)])  # iOS tints by lightness
for name, art in (('scene', DAY), ('scene-dark', NIGHT), ('scene-tinted', TINTED)):
    write(ICON + f'Assets/{name}.svg', f'{HEAD}{SVG}<g transform="scale(10.24)">{art}</g></svg>\n')

def srgb(c): return 'srgb:' + ','.join(f'{int(c[i:i + 2], 16) / 255:.5f}' for i in (1, 3, 5)) + ',1.00000'
def by_look(light, dark): return [{'value': light}, {'appearance': 'dark', 'value': dark}]
# Flat, like everything else cut from paper: no glass, no highlight, no shadow.
icon = {
  'fill-specializations': by_look({'solid': srgb(SKY['day'])}, {'solid': srgb(SKY['night'])}),
  'groups': [{'layers': [{'glass': False, 'name': 'scene',
                          'image-name-specializations': by_look('scene.svg', 'scene-dark.svg')
                          + [{'appearance': 'tinted', 'value': 'scene-tinted.svg'}]}],
              'shadow': {'kind': 'none', 'opacity': 0},
              'specular': False, 'translucency': {'enabled': False, 'value': 0}}],
  'supported-platforms': {'circles': ['watchOS'], 'squares': 'shared'},
}
write(ICON + 'icon.json', json.dumps(icon, indent=2, separators=(',', ' : ')) + '\n')

# ---- home-screen sky balloons ----

# The balloon cropped to its art, as three images laid over each other: the envelope with the
# phone, and the deep folds, filled black for the apps to tint, so the balloon colours live in the
# theme, not in assets; and over them the light fold and the trim, by day and by night.
FOLDS_DEEP = [(('#000000', a), f) for a, f in zip(DEEP, FOLD_D[2:], strict=True)]
OVERLAY = {look: [(('#FFFFFF', LIGHT), FOLD_D[0])] + TRIM[look] for look in TRIM}
X0, Y0, X1, Y1 = union(path(PAPER), rigging).bounds
VW, VH = f'{X1 - X0:.2f}', f'{Y1 - Y0:.2f}'
SETS = 'ios/PaperBalloon/Assets.xcassets/'
def sky_vector(rel, layers):
    write(RES + rel,
          '<?xml version="1.0" encoding="utf-8"?>\n'
          '<!-- Part of a home-sky balloon, generated by tools/app_icon.py; see SkyBackdrop. -->\n'
          '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
          f'    android:width="{VW}dp"\n    android:height="{VH}dp"\n'
          f'    android:viewportWidth="{VW}"\n    android:viewportHeight="{VH}">\n'
          f'    <group\n        android:translateX="{-X0:.2f}"\n        android:translateY="{-Y0:.2f}">\n'
          f'{paths(layers)}    </group>\n</vector>\n')
def imageset(name, files):
    images = []
    for file, layers, look in files:
        write(f'{SETS}{name}.imageset/{file}',
              f'{HEAD}<svg xmlns="http://www.w3.org/2000/svg" width="{VW}" height="{VH}" viewBox="{X0:.2f} {Y0:.2f} {VW} {VH}">'
              f'{svg_paths(layers)}</svg>\n')
        images.append({**({'appearances': [{'appearance': 'luminosity', 'value': 'dark'}]} if look == 'night' else {}),
                       'filename': file, 'idiom': 'universal'})
    write(f'{SETS}{name}.imageset/Contents.json', json.dumps({
      'images': images,
      'info': {'author': 'xcode', 'version': 1},
      'properties': {'preserves-vector-representation': True},
    }, indent=2, separators=(',', ' : ')) + '\n')

sky_vector('drawable/sky_balloon.xml', OVERLAY['day'])
sky_vector('drawable-night/sky_balloon.xml', OVERLAY['night'])
sky_vector('drawable/sky_balloon_paper.xml', [('#000000', PAPER)])
sky_vector('drawable/sky_balloon_folds.xml', FOLDS_DEEP)
imageset('SkyBalloonFolds', [('sky-balloon-folds.svg', FOLDS_DEEP, 'day')])
imageset('SkyBalloon', [('sky-balloon.svg', OVERLAY['day'], 'day'), ('sky-balloon-dark.svg', OVERLAY['night'], 'night')])
imageset('SkyBalloonPaper', [('sky-balloon-paper.svg', [('#000000', PAPER)], 'day')])

# The Android 12+ splash icon: the fleet's lead balloon on the home sky, floating up as the
# splash leaves (SplashLiftOff.kt). The balloon stands SPLASH_H tall in the 288-unit canvas, inside
# the 192-unit circle the splash keeps.
SPLASH_H = 140
for folder, look in (('drawable', 'day'), ('drawable-night', 'night')):
    s = SPLASH_H / (Y1 - Y0)
    write(RES + folder + '/splash_balloon.xml',
          '<?xml version="1.0" encoding="utf-8"?>\n'
          '<!-- The splash icon: the fleet\'s lead balloon, generated by tools/app_icon.py. -->\n'
          '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
          '    android:width="288dp"\n    android:height="288dp"\n'
          '    android:viewportWidth="288"\n    android:viewportHeight="288">\n'
          + placed(balloon(look), round(s, 4), round(144 - s * (X0 + X1) / 2, 2), round(144 - s * (Y0 + Y1) / 2, 2))
          + '</vector>\n')

# ---- rasters: iOS 17-18 appiconset, Android legacy mipmaps ----

def tile_svg(bg, art, clip='<rect width="100" height="100"/>'):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 100 100">'
            f'<defs><clipPath id="c">{clip}</clipPath></defs>'
            f'<g clip-path="url(#c)"><rect width="100" height="100" fill="{bg}"/>{art}</g></svg>')

with tempfile.TemporaryDirectory() as tmp:
    def render(name, svg):
        src, png = os.path.join(tmp, name + '.svg'), os.path.join(tmp, name + '.png')
        with open(src, 'w') as f:
            f.write(svg)
        subprocess.run([CHROME, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--force-device-scale-factor=1',
                        '--window-size=1024,1024', '--default-background-color=00000000', f'--user-data-dir={tmp}/chrome',
                        f'--screenshot={png}', 'file://' + src], check=True, capture_output=True)
        return png
    full = render('full', tile_svg(SKY['day'], DAY))
    dark = render('dark', tile_svg(SKY['night'], NIGHT))
    tinted = render('tinted', tile_svg('#000000', TINTED))
    square = render('square', tile_svg(SKY['day'], DAY, '<rect width="100" height="100" rx="14"/>'))
    round_ = render('round', tile_svg(SKY['day'], DAY, '<circle cx="50" cy="50" r="50"/>'))

    sets = os.path.join(ROOT, SETS + 'AppIcon.appiconset/')
    magick = lambda *a: subprocess.run(['magick', *a], check=True)
    stable = ('-define', 'png:exclude-chunks=date,time')  # no write timestamps, so a rerun leaves git clean
    magick(full, '-alpha', 'off', *stable, 'PNG24:' + sets + 'AppIcon.png')
    magick(dark, '-alpha', 'off', *stable, 'PNG24:' + sets + 'AppIcon-Dark.png')
    magick(tinted, '-alpha', 'off', '-colorspace', 'Gray', *stable, sets + 'AppIcon-Tinted.png')
    for dpi, px in (('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)):
        for src, name in ((square, 'ic_launcher'), (round_, 'ic_launcher_round')):
            magick(src, '-resize', f'{px}x{px}', '-define', 'webp:lossless=true',
                   os.path.join(ROOT, f'{RES}mipmap-{dpi}/{name}.webp'))
    for store in ('icon-512.png', 'developer-page/icon-512.png'):  # Play rounds the corners itself
        magick(full, '-resize', '512x512', '-alpha', 'off', *stable, 'PNG24:' + os.path.join(ROOT, 'store/play', store))
