// Cuts the dialogue UI sheets in this folder into separate textures with tight bounds.
// Usage (from the editor folder, ELECTRON_RUN_AS_NODE unset):
//   npx electron ../mod/art/cut-sprites.cjs ../mod/art ../mod/src/main/resources/assets/npcstudio/textures/gui/dialogue
const {app, nativeImage} = require('electron');
const fs = require('fs'), path = require('path');
const at = process.argv.findIndex(a => a.endsWith('cut-sprites.cjs'));
const [artDir, outDir] = process.argv.slice(at + 1);

/** Rough boxes (x, y, w, h) of each sprite on its sheet; tightened to the visible pixels below. */
const SHEETS = {
  'dialogue-ui-sheet.png': {
    frame_large: [24, 56, 1068, 432], frame_square: [1112, 100, 328, 304], plate: [1108, 416, 336, 88],
    bar_dark: [20, 516, 888, 108], bar_gold: [20, 636, 888, 104], bar_red: [20, 752, 888, 104],
    slider_ornate: [932, 520, 440, 52], slider_rope: [940, 584, 420, 36], scrollbar: [1384, 532, 60, 324],
    banner_double: [936, 660, 268, 200], banner_single: [1232, 652, 124, 212],
    icon_dots: [1464, 100, 92, 80], icon_exclaim: [1568, 100, 88, 80], icon_question: [1464, 192, 92, 88], icon_heart: [1568, 200, 84, 76],
    icon_heart_broken: [1468, 296, 88, 80], icon_bag: [1572, 288, 80, 88], icon_scroll: [1464, 388, 88, 84], icon_book: [1556, 388, 100, 84],
    icon_feather: [1476, 480, 80, 100], icon_ink: [1572, 484, 76, 76], icon_crown: [1520, 568, 92, 72],
    button_check: [1460, 676, 96, 96], button_cross: [1568, 676, 96, 96],
  },
  'dialogue-icons-sheet.png': {
    tile_lock: [80, 72, 252, 256], tile_dice: [352, 72, 260, 256], tile_check: [624, 72, 252, 256], tile_cross: [892, 72, 252, 256], tile_eye: [1156, 72, 252, 256],
    bubble_dots: [1432, 96, 216, 220], bubble_exclaim: [1668, 92, 212, 224], bubble_question: [1900, 92, 212, 224],
    tile_coins: [72, 388, 248, 244], tile_scroll: [344, 388, 248, 244], tile_book: [616, 388, 244, 244], tile_gear: [880, 388, 244, 244],
    tile_tools: [1144, 388, 232, 244], tile_hourglass: [1396, 388, 220, 244], tile_potion: [1632, 388, 212, 244], tile_feather: [1868, 388, 232, 244],
  },
};

app.whenReady().then(() => {
  fs.mkdirSync(outDir, {recursive: true});
  const report = {};
  for (const [sheet, sprites] of Object.entries(SHEETS)) {
    const img = nativeImage.createFromPath(path.join(artDir, sheet));
    if (img.isEmpty()) { console.log('missing sheet', sheet); continue; }
    const {width: W, height: H} = img.getSize(), px = img.toBitmap();
    const solid = (x, y) => px[(y * W + x) * 4 + 3] >= 16;
    for (const [name, [bx, by, bw, bh]] of Object.entries(sprites)) {
      let x0 = 1e9, y0 = 1e9, x1 = -1, y1 = -1;
      for (let y = Math.max(0, by - 3); y < Math.min(H, by + bh + 3); y++)
        for (let x = Math.max(0, bx - 3); x < Math.min(W, bx + bw + 3); x++)
          if (solid(x, y)) { x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y); }
      const rect = {x: x0, y: y0, width: x1 - x0 + 1, height: y1 - y0 + 1};
      fs.writeFileSync(path.join(outDir, name + '.png'), img.crop(rect).toPNG());
      report[name] = [rect.width, rect.height];
    }
  }
  console.log(JSON.stringify(report));
  app.quit();
});
