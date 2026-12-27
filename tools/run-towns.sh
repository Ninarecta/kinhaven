#!/bin/sh
# 遠くの村を自然の地形で見て回って撮影する: sh tools/run-towns.sh <番号> <シード> <村の数>
timeout 580 ./gradlew runMapClientTest --offline -PmapPart=towns -PmapRepeat="$1" -PtownsSeed="$2" -PtownsMost="$3" > "results/towns-$1.log" 2>&1; echo "$1 exit $?"; grep -v "^     OK\|^     *$" "results/map-client-$1.txt" | cut -c1-330
python - "$1" <<'P'
from PIL import Image;import glob,sys
n=sys.argv[1];f=sorted(glob.glob(f'results/map-{n}-*-town-*.png'))
for k in range(0,len(f),4):
    o=Image.new('RGB',(1920,1200))
    for i,x in enumerate(f[k:k+4]):o.paste(Image.open(x).convert('RGB').resize((960,600)),(i%2*960,i//2*600))
    o.save(f'results/sheet-{n}-{k//4}.jpg',quality=85)
P
