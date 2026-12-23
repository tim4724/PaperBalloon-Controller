#!/bin/sh
# Encode a game's 16:9 cover art for both apps.
#
#   tools/encode_artwork.sh master1.png [master2.webp ...]
#
# Not a build step: artwork changes once per game, and building it would put libwebp on
# every dev machine and CI runner. Run it when the art changes and commit what it writes.
#
# 1280x720 is the ceiling both apps' ArtCache decodes to, so anything larger is download
# weight no screen shows. Pass MASTERS, not the shipped copies: each run is another lossy
# re-encode. Icons are not covered; they are already under the ceiling.
set -eu

QUALITY=85
MAX_WIDTH=1280

root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
artwork="$root/catalog/artwork"

if [ $# -eq 0 ]; then
  echo "usage: tools/encode_artwork.sh MASTER...   (masters, not the shipped copies)" >&2
  exit 2
fi
command -v cwebp >/dev/null || { echo "cwebp not found (brew install webp)" >&2; exit 1; }

for master in "$@"; do
  name=$(basename "$master")
  name="${name%.*}.webp"
  # Height 0 = keep the aspect ratio, so a cover that isn't exactly 16:9 is
  # width-capped rather than squashed.
  cwebp -quiet -q "$QUALITY" -m 6 -resize "$MAX_WIDTH" 0 "$master" -o "$artwork/$name"
  # Report what actually landed — the one thing worth eyeballing is that the
  # source was bigger than the ceiling, not smaller (cwebp would upscale it).
  size=$(wc -c < "$artwork/$name" | tr -d ' ')
  dims=$(webpinfo "$artwork/$name" | awk '/Width:/{w=$2} /Height:/{h=$2} END{print w"x"h}')
  printf '%-30s %s  %7s bytes\n' "$name" "$dims" "$size"
done
