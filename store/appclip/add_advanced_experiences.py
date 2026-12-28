# Run once the App Clip is approved (ASC rejects advanced experiences before that):
#   python3 -m pip install -r requirements.txt
#   python3 add_advanced_experiences.py
from pathlib import Path
import re
import sys

from asc import CLIP, call, upload

HERE = Path(__file__).resolve().parent
SUB = 'Your phone is the controller'
# Game hosts only. An experience matches by URL prefix, so one on paperballoon.games would
# open the clip for the website and its legal pages too (ios/README.md).
for link, title, f in [('https://hexstacker.com', 'HexStacker', 'hexstacker-appclip-3000x2000.png'),
                       ('https://tinytrack.paperballoon.games', 'Tiny Track', 'tinytrack-appclip-3000x2000.jpg')]:
    try:
        try:
            iid = upload('appClipAdvancedExperienceImages', HERE / f)['id']
        except RuntimeError as ex:  # identical bytes were uploaded before
            duplicate = re.search(r'already exists with id - ([0-9a-f-]{36})', str(ex))
            if not duplicate:
                raise
            iid = duplicate.group(1)
        e = call('POST', '/v1/appClipAdvancedExperiences', {'data': {'type': 'appClipAdvancedExperiences',
            'attributes': {'link': link, 'action': 'OPEN', 'defaultLanguage': 'EN', 'isPoweredBy': False},
            'relationships': {'appClip': {'data': {'type': 'appClips', 'id': CLIP}},
                              'headerImage': {'data': {'type': 'appClipAdvancedExperienceImages', 'id': iid}},
                              'localizations': {'data': [{'type': 'appClipAdvancedExperienceLocalizations', 'id': '${loc}'}]}}},
            'included': [{'type': 'appClipAdvancedExperienceLocalizations', 'id': '${loc}',
                          'attributes': {'language': 'EN', 'title': title, 'subtitle': SUB}}]})['data']
        print(title, e['id'], e['attributes'].get('status'))
    except SystemExit:  # call() already printed the API error; try the next link
        print(title, 'FAILED', file=sys.stderr)
