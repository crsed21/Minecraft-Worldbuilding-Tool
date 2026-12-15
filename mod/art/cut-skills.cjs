// Cuts mod/art/skills-sheet.png (10 skill cards on black, 2 rows × 5) into one texture per skill,
// with the black around the card made transparent.
// Usage (from the editor folder, ELECTRON_RUN_AS_NODE unset):
//   npx electron ../mod/art/cut-skills.cjs ../mod/art ../mod/src/main/resources/assets/npcstudio/textures/gui/skills
const {app, nativeImage} = require('electron');
const fs = require('fs'), path = require('path');
const at = process.argv.findIndex(a => a.endsWith('cut-skills.cjs'));
const [artDir, outDir] = process.argv.slice(at + 1);
const ORDER = ['logic', 'encyclopedia', 'perception', 'persuasion', 'authority', 'deception', 'empathy', 'intuition', 'occultism', 'luck'];

app.whenReady().then(() => {
  fs.mkdirSync(outDir, {recursive: true});
  const img = nativeImage.createFromPath(path.join(artDir, 'skills-sheet.png'));
  const {width: W, height: H} = img.getSize(), px = img.toBitmap(); // BGRA
  const lum = (x, y) => { const i = (y * W + x) * 4; return Math.max(px[i], px[i + 1], px[i + 2]); };
  const BG = 28;
  /** Runs of indices where the projection has enough bright pixels. */
  const runs = (len, bright, min) => { const out = []; let s = -1;
    for (let i = 0; i <= len; i++) { const on = i < len && bright(i) >= min;
      if (on && s < 0) s = i; if (!on && s >= 0) { if (i - s > 40) out.push([s, i - 1]); s = -1; } }
    return out; };
  const rows = runs(H, y => { let c = 0; for (let x = 0; x < W; x++) if (lum(x, y) > BG) c++; return c; }, 20);
  const cards = [];
  for (const [y0, y1] of rows) {
    const cols = runs(W, x => { let c = 0; for (let y = y0; y <= y1; y++) if (lum(x, y) > BG) c++; return c; }, 8);
    for (const [x0, x1] of cols) cards.push({x0, x1, y0, y1});
  }
  const report = {rows: rows.length, cards: cards.length, sizes: {}};
  cards.slice(0, ORDER.length).forEach((c, k) => {
    const w = c.x1 - c.x0 + 1, h = c.y1 - c.y0 + 1, out = Buffer.alloc(w * h * 4);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const s = ((c.y0 + y) * W + c.x0 + x) * 4, d = (y * w + x) * 4; px.copy(out, d, s, s + 4); out[d + 3] = 255; }
    // Flood fill the dark background from the border: it becomes transparent, dark pixels inside the card stay.
    // The wooden frame: rows/columns that are bright across most of the card. Its inside is never cleared.
    const bright = (x, y) => { const d = (y * w + x) * 4; return Math.max(out[d], out[d + 1], out[d + 2]) > BG; };
    const rowsOn = [...Array(h).keys()].filter(y => { let n = 0; for (let x = 0; x < w; x++) if (bright(x, y)) n++; return n > w * 0.7; });
    const colsOn = [...Array(w).keys()].filter(x => { let n = 0; for (let y = 0; y < h; y++) if (bright(x, y)) n++; return n > h * 0.7; });
    const inset = 16, fx0 = colsOn[0] + inset, fx1 = colsOn.at(-1) - inset, fy0 = rowsOn[0] + inset, fy1 = rowsOn.at(-1) - inset;
    const inside = i => { const x = i % w, y = (i / w) | 0; return x >= fx0 && x <= fx1 && y >= fy0 && y <= fy1; };
    const seen = new Uint8Array(w * h), stack = [];
    for (let x = 0; x < w; x++) stack.push(x, (h - 1) * w + x);
    for (let y = 0; y < h; y++) stack.push(y * w, y * w + w - 1);
    while (stack.length) { const i = stack.pop(); if (seen[i]) continue; seen[i] = 1;
      const d = i * 4; if (inside(i) || Math.max(out[d], out[d + 1], out[d + 2]) > BG) continue;
      out[d + 3] = 0; const x = i % w, y = (i / w) | 0;
      if (x > 0) stack.push(i - 1); if (x < w - 1) stack.push(i + 1); if (y > 0) stack.push(i - w); if (y < h - 1) stack.push(i + w); }
    let x0 = w, y0 = h, x1 = 0, y1 = 0;
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) if (out[(y * w + x) * 4 + 3]) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
    const rect = {x: x0, y: y0, width: x1 - x0 + 1, height: y1 - y0 + 1};
    fs.writeFileSync(path.join(outDir, ORDER[k] + '.png'), nativeImage.createFromBitmap(out, {width: w, height: h}).crop(rect).toPNG());
    report.sizes[ORDER[k]] = [rect.width, rect.height, 'frame', fx0 - inset - x0, fy0 - inset - y0];
  });
  // Blank card for skills added in the editor: the luck card with the picture darkened and the name plate wiped.
  {
    const card = nativeImage.createFromPath(path.join(outDir, 'luck.png')), {width: w, height: h} = card.getSize(), b = Buffer.from(card.toBitmap());
    const get = (x, y) => (y * w + x) * 4;
    // Banners hang over the picture: per column, keep everything down to the lowest red pixel of the banner.
    const red = (x, y) => { const d = get(x, y); return b[d + 2] > 70 && b[d + 2] > b[d + 1] * 2.2 && b[d + 2] > b[d] * 2; };
    const bannerEnd = new Map();
    for (let x = 0; x < w; x++) if (x < w * 0.2 || x > w * 0.8) { let end = -1; for (let y = 0; y < h * 0.48; y++) if (red(x, y)) end = y; bannerEnd.set(x, end); }
    const inBanner = (x, y) => y <= (bannerEnd.get(x) ?? -1);
    // Picture area: inside the wooden frame (found by scanning from the centre for the frame's bright wood).
    const PIC = {x0: 0.07, x1: 0.93, y0: 0.10, y1: 0.835};
    for (let y = Math.round(h * PIC.y0); y < Math.round(h * PIC.y1); y++)
      for (let x = Math.round(w * PIC.x0); x < Math.round(w * PIC.x1); x++) {
        if (inBanner(x, y)) continue;
        const dx = (x / w - 0.5) / 0.45, dy = (y / h - 0.45) / 0.38, v = Math.max(0, 1 - Math.sqrt(dx * dx + dy * dy));
        const d = get(x, y); b[d] = 20 + 14 * v; b[d + 1] = 24 + 18 * v; b[d + 2] = 28 + 24 * v; b[d + 3] = 255;
      }
    // Name plate: copy a text-free column of the plate across its middle.
    const src = Math.round(w * 0.2);
    for (let y = Math.round(h * 0.865); y < Math.round(h * 0.945); y++)
      for (let x = Math.round(w * 0.22); x < Math.round(w * 0.78); x++) b.copy(b, get(x, y), get(src, y), get(src, y) + 4);
    fs.writeFileSync(path.join(outDir, 'blank.png'), nativeImage.createFromBitmap(b, {width: w, height: h}).toPNG());
    report.sizes.blank = [w, h];
  }
  console.log(JSON.stringify(report));
  app.quit();
});
