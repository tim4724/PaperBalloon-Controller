#!/usr/bin/env python3
"""Draw the App Clip's default card: the games' bundled covers over the night sky.

    python3 tools/appclip_card.py

Run it after either cover changes and commit what it writes; the next release uploads it
(store/appclip/prepare_release.py). It adds no text to the covers, as Apple advises. Needs
Google Chrome and ImageMagick (macOS paths). The other cards in store/appclip/ are each game's
own render, copied here: HexStacker-Party's artwork/generate-appclip.js and Tiny-Track-Party's
scripts/bake-appclip.mjs.
"""
import json, random, subprocess, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
OUT = ROOT / 'store/appclip/paperballoon-appclip-gamenight-3000x2000.jpg'
W, H = 1500, 1000  # rendered at 2x
SKY = 'linear-gradient(#08111C,#102A40 57%,#1C4458)'
BALLOON = [(ROOT / 'ios/PaperBalloon/Assets.xcassets' / name).read_text().split('?>', 1)[1] for name in (
    'SkyBalloonPaper.imageset/sky-balloon-paper.svg', 'SkyBalloonFolds.imageset/sky-balloon-folds.svg',
    'SkyBalloon.imageset/sky-balloon-dark.svg')]


def cover(game_id):
    games = json.loads((ROOT / 'catalog/games-manifest.json').read_text())['games']
    url = next(g for g in games if g['id'] == game_id)['art']
    # strict: Chrome would draw a missing cover as an empty box and still succeed.
    return (ROOT / 'catalog/artwork' / url.rsplit('/', 1)[-1]).resolve(strict=True).as_uri()


def poster(game_id, x, y, rot):
    return (f'<img src="{cover(game_id)}" style="left:{x}px;top:{y}px;width:800px;height:450px;border-radius:30px;'
            f'transform:rotate({rot}deg);box-shadow:0 0 0 8px #0B1826">')


def balloon(paper, fold, x, y, h, rot, rigging=BALLOON[2]):
    """The app's sky balloon: its paper and folds in the player's colour, then the rigging and keys."""
    layers = (BALLOON[0].replace('#000000', paper), BALLOON[1].replace('#000000', fold), rigging)
    return f'<div class="balloon" style="left:{x}px;top:{y}px;height:{h}px;transform:rotate({rot}deg)">{"".join(layers)}</div>'


def stars(w=W, h=620, n=90):
    rng = random.Random(12)
    return ''.join(f'<i style="left:{rng.randrange(w)}px;top:{rng.randrange(h)}px;width:{s}px;height:{s}px;'
                   f'opacity:{rng.choice([.3, .5, .7])}"></i>' for s in rng.choices([3, 3, 4, 5], k=n))


if __name__ == '__main__':
    html = (f'<!doctype html><meta charset="utf-8"><style>body{{margin:0;width:{W}px;height:{H}px;overflow:hidden;background:{SKY}}}'
            'body>*{position:absolute}i{border-radius:50%;background:#FFFAF0}.balloon{aspect-ratio:60/87.45}'
            '.balloon svg{position:absolute;width:100%;height:100%}</style>'
            + stars()
            + balloon('#FF7A59', '#D94C2E', 1210, 46, 200, 5) + balloon('#FFC247', '#E2961A', 1080, 150, 92, 8)
            + balloon('#4CC790', '#239463', 150, 746, 150, -4) + balloon('#58B4F0', '#2A83C4', 330, 800, 92, -7)
            + poster('hexstacker', 110, 180, -3) + poster('tinytrack', 590, 420, 3))

    with tempfile.TemporaryDirectory() as tmp:
        page, shot = Path(tmp, 'card.html'), Path(tmp, 'card.png')
        page.write_text(html)
        subprocess.run([CHROME, '--headless=new', '--hide-scrollbars', '--force-device-scale-factor=2', f'--window-size={W},{H}',
                        '--virtual-time-budget=6000', f'--screenshot={shot}', page.as_uri()], check=True, capture_output=True)
        subprocess.run(['magick', shot, '-quality', '92', '-strip', OUT], check=True)
    print('wrote', OUT.relative_to(ROOT))
