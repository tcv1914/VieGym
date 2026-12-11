// Ghép các trang pNNN.png thành ảnh lưới 3x2: node tile.js <dir> <from> <to>
const fs = require('fs'), path = require('path'), { PNG } = require('pngjs');
const [dir, a, b] = process.argv.slice(2);
const COLS = 3, ROWS = 2, GAP = 6;
for (let s = +a; s <= +b; s += COLS * ROWS) {
  const imgs = [];
  for (let p = s; p < s + COLS * ROWS && p <= +b; p++) {
    const f = path.join(dir, `p${String(p).padStart(3, '0')}.png`);
    if (fs.existsSync(f)) imgs.push(PNG.sync.read(fs.readFileSync(f)));
  }
  if (!imgs.length) continue;
  const w = imgs[0].width, h = Math.max(...imgs.map((i) => i.height));
  const out = new PNG({ width: COLS * w + (COLS + 1) * GAP, height: ROWS * h + (ROWS + 1) * GAP });
  out.data.fill(120);
  imgs.forEach((im, k) => PNG.bitblt(im, out, 0, 0, Math.min(im.width, w), im.height, GAP + (k % COLS) * (w + GAP), GAP + Math.floor(k / COLS) * (h + GAP)));
  const o = path.join(dir, `luoi-${String(s).padStart(3, '0')}.png`);
  fs.writeFileSync(o, PNG.sync.write(out));
  console.log(o);
}
