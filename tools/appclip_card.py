#!/usr/bin/env python3
"""Draw the App Clip's default card: the games' bundled covers over the night sky.

    python3 tools/appclip_card.py

Run it after either cover changes, commit what it writes and upload it to App Store Connect: a
release copies the previous version's card, not this file. It adds no text to the covers, as
Apple advises. Needs Google Chrome and ImageMagick (macOS paths). The other cards in store/appclip/
are each game's own render, copied here: HexStacker-Party's artwork/generate-appclip.js and
Tiny-Track-Party's scripts/bake-appclip.mjs.
"""
import json, random, re, subprocess, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
OUT = ROOT / 'store/appclip/paperballoon-appclip-gamenight-3000x2000.jpg'
W, H = 1500, 1000  # rendered at 2x
SKY = ('radial-gradient(120% 60% at 50% 112%,rgba(255,79,134,.5),rgba(255,150,64,.1) 45%,rgba(28,23,37,0) 70%),'
       'radial-gradient(55% 50% at 50% 56%,rgba(160,124,255,.14),rgba(28,23,37,0) 70%),#1C1725')
SVG = (ROOT / 'ios/PaperBalloon/Assets.xcassets/SkyBalloon.imageset/sky-balloon.svg').read_text()
VIEWBOX = re.search(r'viewBox="([^"]+)"', SVG).group(1)
PATH = re.search(r' d="([^"]+)"', SVG).group(1)


def cover(game_id):
    games = json.loads((ROOT / 'catalog/games-manifest.json').read_text())['games']
    url = next(g for g in games if g['id'] == game_id)['art']
    # strict: Chrome would draw a missing cover as an empty box and still succeed.
    return (ROOT / 'catalog/artwork' / url.rsplit('/', 1)[-1]).resolve(strict=True).as_uri()


def poster(game_id, x, y, rot):
    return (f'<img src="{cover(game_id)}" style="left:{x}px;top:{y}px;width:800px;height:450px;border-radius:30px;'
            f'transform:rotate({rot}deg);box-shadow:0 34px 80px rgba(0,0,0,.55),0 0 0 2px rgba(255,255,255,.14),'
            f'0 0 70px rgba(160,124,255,.14)">')


def balloon(top, bottom, x, y, h, rot, opacity):
    gid = f'g{x}'
    return (f'<svg viewBox="{VIEWBOX}" style="left:{x}px;top:{y}px;height:{h}px;transform:rotate({rot}deg);opacity:{opacity}">'
            f'<linearGradient id="{gid}" x2="0" y2="1"><stop stop-color="{top}"/><stop offset="1" stop-color="{bottom}"/>'
            f'</linearGradient><path fill="url(#{gid})" d="{PATH}"/></svg>')


def stars():
    rng = random.Random(12)
    return ''.join(f'<i style="left:{rng.randrange(W)}px;top:{rng.randrange(620)}px;width:{s}px;height:{s}px;'
                   f'opacity:{rng.choice([.3, .5, .7])}"></i>' for s in rng.choices([3, 3, 4, 5], k=90))


html = (f'<!doctype html><meta charset="utf-8"><style>body{{margin:0;width:{W}px;height:{H}px;overflow:hidden;background:{SKY}}}'
        'body>*{position:absolute}i{border-radius:50%;background:#fff}</style>'
        + stars()
        + balloon('#FF4F86', '#FF9640', 1210, 56, 180, 5, .95) + balloon('#F07A00', '#FFC23D', 1080, 176, 64, 8, .9)
        + balloon('#A07CFF', '#E48BF7', 150, 736, 124, -4, .9) + balloon('#0F8F9E', '#3CC29A', 352, 818, 66, -7, .85)
        + poster('hexstacker', 110, 180, -3) + poster('tinytrack', 590, 420, 3))

with tempfile.TemporaryDirectory() as tmp:
    page, shot = Path(tmp, 'card.html'), Path(tmp, 'card.png')
    page.write_text(html)
    subprocess.run([CHROME, '--headless=new', '--hide-scrollbars', '--force-device-scale-factor=2', f'--window-size={W},{H}',
                    '--virtual-time-budget=6000', f'--screenshot={shot}', page.as_uri()], check=True, capture_output=True)
    subprocess.run(['magick', shot, '-quality', '92', '-strip', OUT], check=True)
print('wrote', OUT.relative_to(ROOT))
