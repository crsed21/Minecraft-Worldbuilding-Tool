# Cuts the level bar sprites from skill-bar-sheet.png and the level-up glow from levelup-glow.gif.
# Usage (from mod/art):  python cut-skill-bar.py ../src/main/resources/assets/npcstudio/textures/gui/skills
#
# The sheet shows a bar at levels 1, 5 and 9. The empty bar is the level-5 bar with cells 1–5 replaced by
# copies of the empty cells 6–10 (that also wipes the level marker above cell 5). Filled, current and locked
# cells are cut from the level-9 bar, so they fit the slots exactly.
import json, sys
from PIL import Image, ImageSequence
import numpy as np

out = sys.argv[1]
sheet = Image.open('skill-bar-sheet.png').convert('RGBA')
S = np.array(sheet)

# Bar rows on the sheet (top of the box incl. marker, bottom) and cell columns (outer x, incl. the thin border).
BAR_X0, BAR_X1 = 48, 1271
LEVEL5_TOP, LEVEL9_TOP = 666, 862
CELLS = [(154, 247), (263, 354), (370, 460), (474, 564), (579, 671), (686, 776), (791, 879), (893, 982), (996, 1086), (1101, 1184)]
CELL_Y0, CELL_Y1 = 39, 132          # cell rows relative to the bar box top (same for every bar on the sheet)
SEP = 7                             # half of the gap between cells, copied with each cell

base = S[LEVEL5_TOP:LEVEL5_TOP + 153, BAR_X0:BAR_X1 + 1].copy()
for k in range(5):
    (tx0, tx1), (sx0, sx1) = CELLS[k], CELLS[k + 5]
    src = Image.fromarray(S[LEVEL5_TOP:LEVEL5_TOP + 153, sx0 - SEP:sx1 + SEP + 1])
    src = np.array(src.resize((tx1 - tx0 + 1 + 2 * SEP, src.height), Image.LANCZOS))
    base[:, tx0 - SEP - BAR_X0:tx1 + SEP + 1 - BAR_X0] = src
# The divider between cells 5 and 6 marked the end of the filled part; replace it with a plain one (cells 7–8).
(_, g0), (g1, _) = CELLS[4], CELLS[5]
(_, h0), (h1, _) = CELLS[6], CELLS[7]
src = Image.fromarray(S[LEVEL5_TOP:LEVEL5_TOP + 153, h0 + 1:h1])
base[:, g0 + 1 - BAR_X0:g1 - BAR_X0] = np.array(src.resize((g1 - g0 - 1, src.height), Image.LANCZOS))
# Trim the empty rows at the top (where the marker was) so the texture is just the bar.
alpha_rows = np.where((base[..., 3] > 40).sum(1) > 50)[0]
top, bottom = int(alpha_rows[0]), int(alpha_rows[-1])
base = base[top:bottom + 1]
Image.fromarray(base).save(f'{out}/bar_base.png')

def cell(i, name):
    x0, x1 = CELLS[i]
    Image.fromarray(S[LEVEL9_TOP + CELL_Y0:LEVEL9_TOP + CELL_Y1 + 1, x0:x1 + 1]).save(f'{out}/{name}.png')
cell(0, 'cell_filled'); cell(8, 'cell_current'); cell(9, 'cell_locked')

# Level marker (small gold triangle) — the loose one at the top right of the sheet.
ys, xs = np.where(S[140:200, 1330:1420, 3] > 40)
Image.fromarray(S[140 + ys.min():140 + ys.max() + 1, 1330 + xs.min():1330 + xs.max() + 1]).save(f'{out}/marker.png')

# Slots in bar_base coordinates, for the Java code.
slots = [[x0 - BAR_X0, CELL_Y0 - top, x1 - x0 + 1, CELL_Y1 - CELL_Y0 + 1] for x0, x1 in CELLS]
print(json.dumps({'bar': [base.shape[1], base.shape[0]], 'slots': slots,
                  'marker': list(Image.open(f'{out}/marker.png').size), 'cell': list(Image.open(f'{out}/cell_filled.png').size)}))

# Level-up glow: 8 frames on black → one horizontal strip with alpha taken from brightness.
frames = [f.convert('RGB') for f in ImageSequence.Iterator(Image.open('levelup-glow.gif'))]
F = 256
strip = np.zeros((F, F * len(frames), 4), np.uint8)
for i, f in enumerate(frames):
    rgb = np.array(f.resize((F, F), Image.LANCZOS)).astype(float)
    a = rgb.max(2)
    col = np.where(a[..., None] > 0, rgb * 255 / np.maximum(a[..., None], 1), 0)
    strip[:, i * F:(i + 1) * F, :3] = np.clip(col, 0, 255)
    strip[:, i * F:(i + 1) * F, 3] = np.clip(a, 0, 255)
Image.fromarray(strip).save(f'{out}/levelup_glow.png')
open(f'{out}/levelup_glow.png.mcmeta', 'w').write('{"texture": {"blur": true}}')
print('glow frames', len(frames))
