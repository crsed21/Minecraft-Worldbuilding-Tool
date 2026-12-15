// Renders docs/guide.html into a PDF with Electron (already installed for NPC Studio).
// Usage (from the editor folder):  npx electron ../docs/make-pdf.cjs
// (If ELECTRON_RUN_AS_NODE is set in your environment, unset it first.)
const {app, BrowserWindow} = require('electron');
const fs = require('fs');
const path = require('path');

const input = path.join(__dirname, 'guide.html');
const output = path.join(__dirname, 'Руководство NPC Studio.pdf');
const MM = 96 / 25.4;
const CONTENT_W = (210 - 32) * MM, CONTENT_H = (297 - 16 - 18) * MM; // must match @page margins in guide.html

app.whenReady().then(async () => {
  const win = new BrowserWindow({show: false, width: Math.round(CONTENT_W), height: 1200, useContentSize: true});
  await win.loadFile(input);
  const run = js => win.webContents.executeJavaScript(js);

  // Page numbers for the contents: every chapter starts a new page, so measure each one in print layout.
  const dbg = win.webContents.debugger;
  dbg.attach('1.3');
  await dbg.sendCommand('Emulation.setEmulatedMedia', {media: 'print'});
  await new Promise(r => setTimeout(r, 300));
  const total = await run(`(() => {
    const H = ${CONTENT_H};
    const pages = el => Math.max(1, Math.ceil((el.getBoundingClientRect().height - 1) / H));
    let page = 1 + 1;                                   // cover, then contents
    page += pages(document.querySelector('.toc'));
    const at = {};
    // Lay each chapter out block by block like the printer: a block that must not be split
    // (recipe card, hint box, diagram, code) moves to the next page whole if it does not fit.
    const keep = el => getComputedStyle(el).breakInside === 'avoid';
    for (const ch of document.querySelectorAll('section.chapter')) {
      at[ch.id] = page;
      const kids = [...ch.children], bottom = ch.getBoundingClientRect().bottom;
      let used = 0;
      kids.forEach((k, i) => {
        const top = k.getBoundingClientRect().top;
        const h = (i + 1 < kids.length ? kids[i + 1].getBoundingClientRect().top : bottom) - top;
        if (used + h <= H) used += h;
        else if (keep(k) && h <= H) { page++; used = h; }
        else { used += h; while (used > H) { page++; used -= H; } }
        const startPage = keep(k) || used >= h ? page : page - Math.floor((h - used) / H) - 1;
        if (k.id) at[k.id] = startPage;
        for (const sub of k.querySelectorAll('[id]')) at[sub.id] ??= startPage;
      });
      page++;
    }
    for (const a of document.querySelectorAll('.toc a')) {
      const p = a.querySelector('.p'), id = a.getAttribute('href').slice(1);
      if (p) p.textContent = at[id] ?? '';
    }
    return page - 1;
  })()`);
  await dbg.sendCommand('Emulation.setEmulatedMedia', {media: ''});
  dbg.detach();

  const pdf = await win.webContents.printToPDF({
    printBackground: true,
    preferCSSPageSize: true,
    displayHeaderFooter: true,
    headerTemplate: '<div></div>',
    footerTemplate: '<div style="width:100%;font:8px Segoe UI,Arial;color:#8b96a5;padding:0 16mm;display:flex;justify-content:space-between">' +
      '<span>NPC Studio · руководство</span><span><span class="pageNumber"></span> / <span class="totalPages"></span></span></div>',
  });
  fs.writeFileSync(output, pdf);
  // The page tree may be nested; the root carries the largest /Count.
  const real = Math.max(0, ...[...pdf.toString('latin1').matchAll(/\/Count\s+(\d+)/g)].map(m => Number(m[1])));
  console.log(`PDF: ${output} · ${Math.round(pdf.length / 1024)} KB · страниц ${real} (по расчёту оглавления ${total})`);
  if (real && real !== total) console.log('ВНИМАНИЕ: номера страниц в оглавлении могут быть неточны');
  app.quit();
});
