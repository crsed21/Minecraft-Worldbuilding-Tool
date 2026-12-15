# Cuts skill-particles-sheet.png into one texture per drawing and writes particles/index.json.
# Usage (from mod/art):  python cut-particles.py ../src/main/resources/assets/npcstudio/textures/gui/skills/particles [preview.png]
#
# The sheet has 10 groups (2 rows × 5), one per skill. Every separate drawing becomes its own particle; the
# group is the nearest group centre. Drawings are listed biggest first. Nearly transparent junk pixels (alpha < 16, often pure red/yellow) are
# cleared first so they neither glue drawings together nor bleed colour at the edges.
import json, os, sys
from PIL import Image
import numpy as np
from PIL import ImageFilter
from collections import deque


def dilate(mask, r):
    # Binary dilation by a (2r+1) square.
    img = Image.fromarray(mask.astype(np.uint8) * 255).filter(ImageFilter.MaxFilter(2 * r + 1))
    return np.array(img) > 0


def label(mask):
    # 4-connected components: (labels, list of (ys slice, xs slice)) like scipy's label + find_objects.
    lab = np.zeros(mask.shape, np.int32)
    boxes = []
    h, w = mask.shape
    for y0, x0 in zip(*np.nonzero(mask)):
        if lab[y0, x0]: continue
        n = len(boxes) + 1
        lab[y0, x0] = n
        q = deque([(y0, x0)])
        ya, yb, xa, xb = y0, y0, x0, x0
        while q:
            y, x = q.popleft()
            ya, yb, xa, xb = min(ya, y), max(yb, y), min(xa, x), max(xb, x)
            for ny, nx in ((y + 1, x), (y - 1, x), (y, x + 1), (y, x - 1)):
                if 0 <= ny < h and 0 <= nx < w and mask[ny, nx] and not lab[ny, nx]:
                    lab[ny, nx] = n
                    q.append((ny, nx))
        boxes.append((slice(ya, yb + 1), slice(xa, xb + 1)))
    return lab, boxes

out = sys.argv[1]
preview = sys.argv[2] if len(sys.argv) > 2 else None
os.makedirs(out, exist_ok=True)
for f in os.listdir(out):
    if f.endswith('.png') or f.endswith('.mcmeta') or f == 'index.json': os.remove(os.path.join(out, f))

A = np.array(Image.open('skill-particles-sheet.png').convert('RGBA'))
A[A[..., 3] < 16] = 0
H, W = A.shape[:2]

ROWS = 470  # y of the gap between the two rows
CENTRES = {
    0: [('logic', 160), ('encyclopedia', 495), ('perception', 830), ('persuasion', 1170), ('authority', 1510)],
    1: [('deception', 155), ('empathy', 470), ('intuition', 800), ('occultism', 1145), ('luck', 1500)],
}
# The big drawing that plays alone in the centre (see SkillEffects): a point inside it.
HEROES = {'authority': (1430, 80), 'deception': (60, 550), 'occultism': (1030, 560)}
MAX_SIDE, HERO_SIDE, MIN_AREA, PER_SKILL = 96, 160, 90, 28

solid = A[..., 3] >= 70
labels, boxes = label(dilate(solid, 2))
groups = {name: [] for row in CENTRES.values() for name, _ in row}
for i, sl in enumerate(boxes, start=1):
    mask = labels[sl] == i
    area = int((solid[sl] & mask).sum())
    if area < MIN_AREA: continue
    ys, xs = sl
    cy, cx = (ys.start + ys.stop) / 2, (xs.start + xs.stop) / 2
    name = min(CENTRES[0 if cy < ROWS else 1], key=lambda c: abs(c[1] - cx))[0]
    groups[name].append((area, sl, mask))

index, tiles = {}, []
for name, items in groups.items():
    hero_pt = HEROES.get(name)
    items.sort(key=lambda t: -t[0])
    chosen = items[:PER_SKILL]
    entries = []
    for k, (area, (ys, xs), mask) in enumerate(chosen):
        # Soft edges: everything in the box that belongs to this drawing (its dilated mask grown a little more).
        grow = dilate(mask, 4)
        crop = A[ys, xs].copy()
        crop[~grow] = 0
        img = Image.fromarray(crop)
        src = max(img.size)  # size on the sheet: the game keeps small drawings small
        hero = hero_pt is not None and ys.start <= hero_pt[1] < ys.stop and xs.start <= hero_pt[0] < xs.stop
        side = HERO_SIDE if hero else MAX_SIDE
        if max(img.size) > side:
            f = side / max(img.size)
            img = img.resize((max(1, round(img.width * f)), max(1, round(img.height * f))), Image.LANCZOS)
        file = f'{name}_{k}'
        img.save(os.path.join(out, file + '.png'))
        # Smooth (linear) filtering: small rotating particles do not shimmer.
        open(os.path.join(out, file + '.png.mcmeta'), 'w').write('{"texture": {"blur": true}}')
        entries.append({'file': file, 'w': img.width, 'h': img.height, 'hero': bool(hero), 'src': src})
        tiles.append((name, img, hero))
    index[name] = entries
    print(name, len(items), 'drawings,', len(entries), 'used', '(hero)' if any(e['hero'] for e in entries) else '')
json.dump(index, open(os.path.join(out, 'index.json'), 'w'), indent=1)

if preview:  # contact sheet: one row per skill on a dark background
    rowh = HERO_SIDE + 8
    sheet = Image.new('RGBA', (2200, rowh * len(index)), (34, 30, 26, 255))
    for r, name in enumerate(index):
        x = 0
        for nm, img, hero in tiles:
            if nm != name: continue
            sheet.alpha_composite(img, (x, r * rowh + 4))
            if hero: sheet.paste((255, 215, 0, 255), (x, r * rowh + 2, x + img.width, r * rowh + 4))
            x += img.width + 6
    sheet.save(preview)
