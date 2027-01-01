#!/bin/sh
# Tests the Blood core, compiles it, and packs everything into site/index.html.
set -e
cd "$(dirname "$0")"
blood test
blood build hud.root --target wasm32-unknown-unknown --emit cdylib -o web/hud.wasm
python3 -c "import base64
p=open('web/page.html').read(); w=base64.b64encode(open('web/hud.wasm','rb').read()).decode()
open('site/index.html','w').write(p.replace('__WASM__',w).replace('/*WHEN*/',open('web/when.js').read()))"
