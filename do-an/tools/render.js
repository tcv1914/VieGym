// Render diagrams/*.mmd -> diagrams/*.png using local mermaid + Edge headless, then auto-crop.
const fs = require('fs'), path = require('path'), { execFileSync } = require('child_process');
const { PNG } = require('pngjs');
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
const dir = path.resolve(__dirname, '../diagrams');
const mm = path.resolve(__dirname, 'node_modules/mermaid/dist/mermaid.min.js').split(path.sep).join('/');
const only = process.argv.slice(2);
for (const f of fs.readdirSync(dir).filter(f => f.endsWith('.mmd'))) {
  const name = f.slice(0, -4);
  if (only.length && !only.includes(name)) continue;
  const src = fs.readFileSync(path.join(dir, f), 'utf8');
  const html = `<!doctype html><html><head><meta charset="utf-8"><style>body{margin:0;background:#fff}#d{display:inline-block;padding:16px}</style>
<script src="file:///${mm}"></script></head><body><div id="d"><pre class="mermaid">${src.replace(/&/g,'&amp;').replace(/</g,'&lt;')}</pre></div>
<script>mermaid.initialize({startOnLoad:true,theme:'default',themeVariables:{fontFamily:'Times New Roman',fontSize:'16px'},useMaxWidth:false,flowchart:{htmlLabels:true,useMaxWidth:false},sequence:{useMaxWidth:false},class:{useMaxWidth:false},classDiagram:{useMaxWidth:false},er:{useMaxWidth:false}});</script></body></html>`;
  const tmpHtml = path.join(dir, `_${name}.html`);
  fs.writeFileSync(tmpHtml, html);
  const out = path.join(dir, `${name}.png`);
  try { fs.unlinkSync(out); } catch {}
  execFileSync(EDGE, ['--headless', '--disable-gpu', '--hide-scrollbars', '--allow-file-access-from-files',
    '--force-device-scale-factor=3', '--window-size=1800,2800', '--virtual-time-budget=8000',
    `--screenshot=${out}`, 'file:///' + tmpHtml.split(path.sep).join('/')], { stdio: 'ignore' });
  fs.unlinkSync(tmpHtml);
  // crop white margins
  const png = PNG.sync.read(fs.readFileSync(out));
  let x0 = png.width, y0 = png.height, x1 = 0, y1 = 0;
  for (let y = 0; y < png.height; y++) for (let x = 0; x < png.width; x++) {
    const i = (y * png.width + x) * 4;
    if (png.data[i] < 245 || png.data[i + 1] < 245 || png.data[i + 2] < 245) {
      if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
    }
  }
  if (x1 <= x0) { console.log(`${name}: EMPTY (syntax error?)`); continue; }
  const pad = 20; x0 = Math.max(0, x0 - pad); y0 = Math.max(0, y0 - pad);
  x1 = Math.min(png.width - 1, x1 + pad); y1 = Math.min(png.height - 1, y1 + pad);
  const w = x1 - x0 + 1, h = y1 - y0 + 1, c = new PNG({ width: w, height: h });
  PNG.bitblt(png, c, x0, y0, w, h, 0, 0);
  fs.writeFileSync(out, PNG.sync.write(c));
  const hitEdge = x1 >= png.width - 1 || y1 >= png.height - 1;
  console.log(`${name}: ${w}x${h}${hitEdge ? '  WARNING: touches window edge, may be clipped' : ''}`);
}
