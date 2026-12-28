"""Small App Store Connect client shared by the App Clip release scripts.

The release workflow installs the key where altool looks for it.
"""
import hashlib
import os
from pathlib import Path
import sys
import time

import jwt
import requests

APP = '6825072879'
CLIP = '14177ea9-dbcb-4490-b36d-fb4cc2a4e337'
KEY_ID = os.environ['ASC_API_KEY_ID']
ISSUER = os.environ['ASC_API_ISSUER_ID']
KEY = (Path.home() / '.appstoreconnect/private_keys' / f'AuthKey_{KEY_ID}.p8').read_bytes()
session = requests.Session()


def token():
    now = int(time.time())
    claims = {'iss': ISSUER, 'iat': now, 'exp': now + 1100, 'aud': 'appstoreconnect-v1'}
    return jwt.encode(claims, KEY, algorithm='ES256', headers={'kid': KEY_ID, 'typ': 'JWT'})


def call(method, path, body=None):
    url = 'https://api.appstoreconnect.apple.com' + path
    for attempt in range(6):
        response = session.request(method, url, headers={'Authorization': 'Bearer ' + token()},
                                   json=body, timeout=60)
        if response.status_code in (200, 201, 204):
            return response.json() if response.content else {}
        if attempt == 5 or (response.status_code < 500 and response.status_code != 429):
            break
        time.sleep(30 if response.status_code == 429 else 5)
    print(method, path, response.status_code, response.text[:3000], file=sys.stderr)
    raise SystemExit(1)


def upload(rtype, path, relationships=None):
    """Reserve an asset, send each requested slice and commit the complete file."""
    path = Path(path)
    data = path.read_bytes()
    asset = {'type': rtype, 'attributes': {'fileName': path.name, 'fileSize': len(data)}}
    if relationships:
        asset['relationships'] = relationships
    reservation = call('POST', f'/v1/{rtype}', {'data': asset})['data']
    for op in reservation['attributes']['uploadOperations']:
        headers = {h['name']: h['value'] for h in op.get('requestHeaders', [])}
        start = op['offset']
        response = requests.request(op['method'], op['url'], headers=headers,
                                    data=data[start:start + op['length']], timeout=120)
        if not 200 <= response.status_code < 300:
            raise RuntimeError(f'Upload failed ({response.status_code}): {response.text[:300]}')

    asset_id = reservation['id']
    attributes = {'sourceFileChecksum': hashlib.md5(data).hexdigest(), 'uploaded': True}
    return call('PATCH', f'/v1/{rtype}/{asset_id}', {
        'data': {'type': rtype, 'id': asset_id, 'attributes': attributes},
    })['data']
