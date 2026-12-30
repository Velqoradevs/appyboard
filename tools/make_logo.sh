#!/bin/bash
# Makes the AppyBoard logo and the film of the opening with "Apple Music, Made by Code" by Travis Fischer (MIT).
# Needs git, Node 24, ffmpeg, Google Chrome and Python with Pillow. Usage, from the project folder: tools/make_logo.sh WORKDIR
set -e
here=$(pwd); mkdir -p "$1"; cd "$1"
[ -d oil ] || git clone -q https://github.com/transitive-bullshit/apple-music-effect.git oil
cd oil; git checkout -q -f e31a676; rm -f pnpm-workspace.yaml
npm install --ignore-scripts --no-audit --no-fund --legacy-peer-deps
python - "$here" <<'P'
import sys
from PIL import Image
i = Image.open(sys.argv[1] + '/docs/logo/appyboard-symbol.png'); i.resize((i.width * 4, i.height * 4), Image.LANCZOS).save('public/demo/appy.png')
p = 'src/brand.ts'; s = open(p, encoding='utf8').read()       # the keyboard is a little smaller than their note
s = s.replace('center: [-0.0143, -0.0038], box: [0.56, 0.624]', 'center: [0, 0], box: [0.45, 0.624]'); open(p, 'w', encoding='utf8').write(s)
p = 'src/scene.ts'; s = open(p, encoding='utf8').read()       # without the thin lines that leave the tile
s = s.replace("""        [0.42, 0],
        [0.5, 0],
        [0.62, 0.012],
        [0.85, 0.008],
        [1.0, 0]
""", "        [0.42, 0]\n"); open(p, 'w', encoding='utf8').write(s)
P
look="icon=demo/appy.png&p0.dispersion=115&p0.dome=0.84"
npx tsx scripts/render.ts --stills 0.45 --w 3840 --h 2160 --query "$look" --out renders/logo
npx tsx scripts/render.ts --from 0 --to 1.2 --fps 60 --w 1280 --h 720 --query "$look" --out renders/intro.mp4
python - "$here" <<'P'
import sys
from PIL import Image
here = sys.argv[1]; i = Image.open('renders/logo/still-0.450.png').convert('RGB'); r = 990
c = i.crop((1920 - r, 1080 - r, 1920 + r, 1080 + r)); res = here + '/app/src/main/res/'
c.resize((864, 864), Image.LANCZOS).save(res + 'drawable-nodpi/ic_art.png', optimize=True)
c.resize((1024, 1024), Image.LANCZOS).save(here + '/docs/logo/appyboard-1.0-1024.png', optimize=True)
old = Image.open(res + 'mipmap-xxhdpi/ic_launcher.png').getchannel('A')
q = c.crop((330, 330, 1650, 1650)).resize((192, 192), Image.LANCZOS).convert('RGBA'); q.putalpha(old); q.save(res + 'mipmap-xxhdpi/ic_launcher.png', optimize=True)
P
# The film of the opening, cut square and faded to black at the borders so that it melts into the screen.
python "$here/tools/pack_film.py" renders/intro.mp4 "$here/app/src/main/res/raw/opening.bin"
