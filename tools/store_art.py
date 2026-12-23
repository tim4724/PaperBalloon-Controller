#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.10"
# dependencies = ["playwright"]
# ///
"""Draw the stores' artwork, everything in store/ that isn't a capture of the app:

    uv run tools/store_art.py

- 03-your-phone-is-the-controller and 04-made-for-game-night, for both stores in en and de
- Play's feature graphic, en and de, and the developer page's header

Run it after a game's cover or the look changes, and upload the result by hand. The phone shows
Tiny Track's live controller. Its steering and the phone's tilt are Mia's on the bundled cover,
so read STEER off a new cover (her bar's offset from the middle over half its width). Needs
Google Chrome and ImageMagick (macOS paths).
"""
import subprocess, tempfile
from pathlib import Path
from playwright.sync_api import sync_playwright
from appclip_card import BALLOON, ROOT, balloon, cover, stars

STEER = 0.57
TILT = 24 * (STEER * 0.94 + 0.06)  # degrees: STEER in Tiny Track's protocol.js
CONTROLLER = 'https://tinytrack.paperballoon.games/A3KX9p?scenario=playing&color=0&name=Mia'
PHONE = (780, 360)

DAY = 'linear-gradient(#69BDEB,#A5DAF3 50%,#E6F4F3 82%)'
NIGHT = 'linear-gradient(#08111C,#102A40 57%,#1C4458 86%)'
HILLS = {'day': ('#BFE2E8', '#DCEFEC', '#FAFCFC'), 'night': ('#173346', '#0E1E2C', '#090F18')}
DAY_RIGGING = (ROOT / 'ios/PaperBalloon/Assets.xcassets/SkyBalloon.imageset/sky-balloon.svg').read_text().split('?>', 1)[-1]
CORAL, GOLD, GREEN, BLUE = (('#FF7A59', '#D94C2E'), ('#FFC247', '#E2961A'), ('#4CC790', '#239463'), ('#58B4F0', '#2A83C4'))

WORDS = {
    'en': {'phone': 'Your phone is<br>the controller', 'night': 'Made for<br>game night', 'beta': 'Beta', 'soon': 'Coming soon'},
    'de': {'phone': 'Dein Handy ist<br>der Controller', 'night': 'Partyspiele<br>für die Couch', 'beta': 'Beta', 'soon': 'Bald verfügbar'},
}
STYLE = f'''
@font-face {{ font-family: Outfit; src: url({(ROOT / 'ios/PaperBalloon/Resources/outfit_semibold.ttf').as_uri()}); }}
body {{ margin: 0; overflow: hidden; font-family: Outfit; color: #10263B; }}
body > * {{ position: absolute; }}
i {{ border-radius: 50%; background: #FFFAF0; }}
.balloon {{ aspect-ratio: 60/87.45; }}
.balloon svg {{ position: absolute; width: 100%; height: 100%; }}
.words {{ letter-spacing: -0.035em; line-height: 1.06; white-space: nowrap; }}
.dark {{ background: #0B1826; box-sizing: border-box; }}
img {{ display: block; width: 100%; height: 100%; }}
.label {{ display: flex; align-items: center; gap: 14px; height: 40px; padding: 0 8px 14px; color: #FFFAF0; font-size: 34px; }}
.label b {{ font-weight: inherit; font-size: 22px; padding: 5px 14px; border-radius: 20px; background: #2A333E; }}
'''


def hills(look, w, top, h):
    """The site's three hills; the nearest is the ground and runs to the bottom edge."""
    far, mid, near = HILLS[look]
    return (f'<svg style="left:0;top:{top}px" width="{w}" height="{h}" viewBox="0 0 1440 330" preserveAspectRatio="none">'
            f'<path fill="{far}" d="M0 130C170 40 330 40 520 120S900 170 1090 70s280-40 350 0V330H0Z"/>'
            f'<path fill="{mid}" d="M0 190C220 230 330 110 560 150s360 110 560 40 260-50 320-20V330H0Z"/>'
            f'<path fill="{near}" d="M0 250c180-60 390-50 610 0s560 30 830-30V330H0Z"/></svg>')


def sun(x, y, d):
    return f'<div style="left:{x}px;top:{y}px;width:{d}px;height:{d}px;border-radius:50%;background:#FFE08A"></div>'


def fleet(rigging, *flown):
    return ''.join(balloon(*paper, x, y, h, rot, rigging) for paper, x, y, h, rot in flown)


def words(text, size, x, y, w, align='center', color='inherit'):
    return f'<div class="words" style="left:{x}px;top:{y}px;width:{w}px;text-align:{align};font-size:{size}px;color:{color}">{text}</div>'


def tv(x, y, w, stand=True):
    b = w * 0.014
    h = (w - 2 * b) * 9 / 16 + 2 * b
    foot = (f'<div class="dark" style="left:{x + w * .455}px;top:{y + h - 2}px;width:{w * .09}px;height:{w * .05}px"></div>'
            f'<div class="dark" style="left:{x + w * .34}px;top:{y + h + w * .046}px;width:{w * .32}px;height:{w * .018}px;'
            f'border-radius:{w * .009}px"></div>') if stand else ''
    return foot + (f'<div class="dark" style="left:{x}px;top:{y}px;width:{w}px;height:{h}px;padding:{b}px;border-radius:{w * .026}px">'
                   f'<img src="{cover("tinytrack")}" style="border-radius:{w * .013}px"></div>')


def phone(screen, x, y, w):
    b = w * 0.022
    h = (w - 2 * b) * PHONE[1] / PHONE[0] + 2 * b
    return (f'<div class="dark" style="left:{x}px;top:{y}px;width:{w}px;height:{h}px;padding:{b}px;border-radius:{w * .075}px;'
            f'transform:rotate({TILT:.1f}deg)"><img src="{screen}" style="border-radius:{w * .053}px"></div>')


def poster(game_id, name, tag, x, y, w):
    """The name goes above the cover, clear of HexStacker's phones and the racers' steering bars."""
    tag = f'<b>{tag}</b>' if tag else ''
    return (f'<div style="left:{x}px;top:{y}px;width:{w}px"><div class="label">{name}{tag}</div>'
            f'<img src="{cover(game_id)}" style="height:{w * 9 / 16}px;border-radius:30px"></div>')


def your_phone(t, screen, h):
    """1080 wide; [h] is 1920 on Play, 2337 on the App Store."""
    top = h * 0.115
    tv_y = top + 350
    phone_y = tv_y + 700 + (h - 1920) * 0.35
    return DAY, (sun(118, tv_y - 128, 210) + hills('day', 1080, h - 560, 560) + words(t['phone'], 100, 0, top, 1080)
                 + fleet(DAY_RIGGING, (CORAL, 902, top - 92, 178, 6), (GREEN, 56, top - 58, 108, -6), (GOLD, 806, top - 142, 72, 8),
                         (BLUE, 196, top - 134, 64, -5))
                 + tv(80, tv_y, 920) + phone(screen, 140, phone_y, 800))


def game_night(t, screen, h):
    w = 660 if h < 2000 else 820
    gap = 34 if h < 2000 else 60
    each = w * 9 / 16 + 54  # the label and its cover
    top = h * 0.07
    y = top + 276
    return NIGHT, (stars(1080, int(h * 0.7), 110) + hills('night', 1080, h - 460, 460) + words(t['night'], 100, 0, top, 1080, color='#FFFAF0')
                   + fleet(BALLOON[2], (CORAL, 62, top - 14, 172, -5), (GOLD, 250, top - 70, 76, 7), (GREEN, 906, top + 30, 112, 6),
                           (BLUE, 818, top - 62, 70, -6))
                   + ''.join(poster(g, name, tag, (1080 - w) / 2, y + n * (each + gap), w) for n, (g, name, tag) in enumerate(
                       (('hexstacker', 'HexStacker', ''), ('tinytrack', 'Tiny Track', t['beta']), ('powder', 'Powder', t['soon'])))))


def feature(t, screen, h):
    return DAY, (sun(872, 16, 104) + hills('day', 1024, 296, 204) + words('Paper Balloon', 25, 72, 158, 400, 'left', '#40566A')
                 + words(t['phone'], 60, 72, 194, 460, 'left')
                 + fleet(DAY_RIGGING, (CORAL, 366, 34, 104, 6), (GREEN, 296, 92, 58, -6), (GOLD, 470, 24, 40, 8), (BLUE, 254, 46, 36, -5))
                 + tv(536, 56, 432, stand=False) + phone(screen, 588, 262, 326))


def header(t, screen, h):
    """4096×2304, drawn at a quarter. Play crops it, so the fleet keeps to the middle."""
    return DAY, (sun(620, 334, 128) + hills('day', 1024, 330, 246)
                 + fleet(DAY_RIGGING, (CORAL, 452, 116, 236, 5), (GREEN, 268, 236, 138, -6), (GOLD, 680, 122, 112, 7), (BLUE, 780, 262, 92, -5),
                         (GOLD, 386, 104, 56, -4)))


JOBS = [
    (your_phone, '{store}/03-your-phone-is-the-controller.png'),
    (game_night, '{store}/04-made-for-game-night.png'),
]
STORES = {('en', 1080, 1920): 'store/play/screenshots', ('de', 1080, 1920): 'store/play/de/screenshots',
          ('en', 1284, 2778): 'store/appstore/screenshots-6.5', ('de', 1284, 2778): 'store/appstore/de/screenshots-6.5'}


def main():
    with sync_playwright() as p, tempfile.TemporaryDirectory() as tmp:
        chrome = p.chromium.launch(channel='chrome')
        page = chrome.new_context(viewport={'width': PHONE[0], 'height': PHONE[1]}, device_scale_factor=3, has_touch=True,
                                  is_mobile=True, locale='en-US').new_page()
        page.goto(CONTROLLER, wait_until='load')
        page.wait_for_selector('#steer-fill')
        page.wait_for_timeout(1500)  # fonts, and the harness settles
        page.evaluate('''steer => {
            document.getElementById('steer-fill').style.transform = `translateX(${steer * 50}%)`;
            document.getElementById('latency').style.visibility = 'hidden';
        }''', STEER)
        page.wait_for_timeout(300)
        screen = Path(tmp, 'screen.png')
        page.screenshot(path=screen)

        def draw(make, lang, size, out, width):
            """Draws [make] [width] CSS pixels wide and writes it at exactly [size]."""
            scale = size[0] / width
            h = round(size[1] / scale)
            sky, art = make(WORDS[lang], screen.as_uri(), h)
            sheet, shot = Path(tmp, 'art.html'), Path(tmp, 'art.png')
            sheet.write_text(f'<!doctype html><meta charset="utf-8"><style>{STYLE}body{{width:{width}px;height:{h}px;background:{sky}}}</style>{art}')
            tab = chrome.new_page(viewport={'width': width, 'height': h}, device_scale_factor=scale)
            tab.goto(sheet.as_uri(), wait_until='load')
            tab.evaluate('document.fonts.ready')
            tab.screenshot(path=shot)
            tab.close()
            final = ('-quality', '92') if out.endswith('.jpg') else ('-define', 'png:exclude-chunks=date,time')
            subprocess.run(['magick', shot, '-crop', f'{size[0]}x{size[1]}+0+0', '+repage', '-alpha', 'off', '-strip', *final,
                            ('' if out.endswith('.jpg') else 'PNG24:') + str(ROOT / out)], check=True)
            print('wrote', out)

        for (lang, w, h), store in STORES.items():
            for make, name in JOBS:
                draw(make, lang, (w, h), name.format(store=store), 1080)
        draw(feature, 'en', (1024, 500), 'store/play/feature-graphic.png', 1024)
        draw(feature, 'de', (1024, 500), 'store/play/de/feature-graphic.png', 1024)
        draw(header, 'en', (4096, 2304), 'store/play/developer-page/header-1-fleet.jpg', 1024)


if __name__ == '__main__':
    main()
