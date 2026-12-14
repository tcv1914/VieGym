// Ghép do-an/noi-dung/*.md thành do-an/DoAn-VieGym.docx theo khung đồ án PTIT.
// Chạy: node do-an/tools/build.js   (từ F:\VieGym)
const fs = require('fs'), path = require('path');
const d = require('docx');
const {
  Document, Packer, Paragraph, TextRun, ImageRun, Table, TableRow, TableCell, WidthType, BorderStyle,
  AlignmentType, HeadingLevel, PageBreak, Footer, PageNumber, TableOfContents, StyleLevel, ShadingType,
  LevelFormat, VerticalAlign, TableLayoutType,
} = d;

const ROOT = path.resolve(__dirname, '..');
const SRC = path.join(ROOT, 'noi-dung');
const OUT = path.join(ROOT, 'DoAn-VieGym.docx');
const FONT = 'Times New Roman';
const SZ = 26; // 13pt
const LINE = 360; // 1.5 dòng
const TEXT_W = 11906 - 1701 - 1134; // A4 - lề trái 3cm - lề phải 2cm = 9071 DXA
const TITLE = 'XÂY DỰNG ỨNG DỤNG DI ĐỘNG HỖ TRỢ LUYỆN TẬP VÀ DINH DƯỠNG VIEGYM TÍCH HỢP TRỢ LÝ AI';

// ---------- inline ----------
function runs(text, base = {}) {
  const out = [];
  for (const part of String(text).split(/(\*\*[^*]+\*\*|`[^`]+`)/)) {
    if (!part) continue;
    if (part.startsWith('**') && part.endsWith('**') && part.length > 4) out.push(new TextRun({ text: part.slice(2, -2), bold: true, ...base }));
    else if (part.startsWith('`') && part.endsWith('`') && part.length > 2) out.push(new TextRun({ text: part.slice(1, -1), font: 'Consolas', size: (base.size || SZ) - 4, ...omit(base, ['font', 'size']) }));
    else out.push(new TextRun({ text: part, ...base }));
  }
  return out;
}
const omit = (o, ks) => Object.fromEntries(Object.entries(o).filter(([k]) => !ks.includes(k)));
const P = (text, opt = {}, rb = {}) => new Paragraph({ children: runs(text, rb), indent: { firstLine: 0 }, ...opt });
const center = (text, rb = {}, opt = {}) => P(text, { alignment: AlignmentType.CENTER, ...opt }, rb);
const blank = (n = 1) => Array.from({ length: n }, () => new Paragraph({ children: [] }));
const pageBreak = () => new Paragraph({ children: [new PageBreak()] });

// ---------- images ----------
function pngSize(buf) { return { w: buf.readUInt32BE(16), h: buf.readUInt32BE(20) }; }
function jpgSize(buf) {
  let i = 2;
  while (i < buf.length) {
    if (buf[i] !== 0xff) { i++; continue; }
    const m = buf[i + 1], len = buf.readUInt16BE(i + 2);
    if (m >= 0xc0 && m <= 0xc3) return { h: buf.readUInt16BE(i + 5), w: buf.readUInt16BE(i + 7) };
    i += 2 + len;
  }
  return { w: 800, h: 600 };
}
function image(file) {
  const buf = fs.readFileSync(file);
  const isPng = file.toLowerCase().endsWith('.png');
  let { w, h } = isPng ? pngSize(buf) : jpgSize(buf);
  // sơ đồ render ở scale 2 → hiển thị 1/2; ảnh khác giữ nguyên rồi co theo khung
  if (file.includes(`${path.sep}diagrams${path.sep}`)) { const f = w < 1200 ? 0.65 : 1 / 3; w *= f; h *= f; }
  const maxW = 600, maxH = 900; // px @96dpi ~ 15.6cm x 21cm
  const k = Math.min(1, maxW / w, maxH / h);
  return new ImageRun({ type: isPng ? 'png' : 'jpg', data: buf, transformation: { width: Math.round(w * k), height: Math.round(h * k) } });
}

// ---------- counters ----------
let chap = 0, fig = 0, tab = 0, listInstance = 0;
const ROMAN = { I: 1, II: 2, III: 3, IV: 4, V: 5 };
const figLabel = () => `Hình ${chap}.${++fig}. `;
const tabLabel = () => `Bảng ${chap}.${++tab}. `;
const captionFig = (t) => new Paragraph({ style: 'HinhCaption', children: [new TextRun(figLabel() + t)] });
const captionTab = (t) => new Paragraph({ style: 'BangCaption', children: [new TextRun(tabLabel() + t)] });

// ---------- tables ----------
const border = { style: BorderStyle.SINGLE, size: 4, color: '000000' };
const borders = { top: border, bottom: border, left: border, right: border };
const noB = { style: BorderStyle.NONE, size: 0, color: 'FFFFFF' };
const noBorders = { top: noB, bottom: noB, left: noB, right: noB, insideHorizontal: noB, insideVertical: noB };

function splitRow(line) {
  let s = line.trim();
  if (s.startsWith('|')) s = s.slice(1);
  if (s.endsWith('|') && !s.endsWith('\\|')) s = s.slice(0, -1);
  return s.split(/(?<!\\)\|/).map((c) => c.trim().replace(/\\\|/g, '|'));
}
function colWidths(rows) {
  const n = rows[0].length;
  const len = Array(n).fill(4);
  for (const r of rows) r.forEach((c, i) => {
    const longest = Math.max(...c.split(/<br\s*\/?>/i).map((x) => x.replace(/\*\*|`/g, '').length));
    len[i] = Math.max(len[i], Math.min(longest, 60));
  });
  // độ rộng tối thiểu để từ dài nhất (vd. TIMESTAMPTZ, NUMERIC(5,1)) không bị bẻ giữa chừng
  const word = Array(n).fill(3);
  for (const r of rows) r.forEach((c, i) => {
    for (const t of c.replace(/\*\*|`|<br\s*\/?>/gi, ' ').split(/\s+/)) word[i] = Math.max(word[i], Math.min(t.length, 18));
  });
  const mins = word.map((w) => Math.max(680, w * 136 + 260));
  const wts = len.map((l) => Math.max(l, 5) ** 0.8);
  const sum = wts.reduce((a, b) => a + b, 0);
  let ws = wts.map((w, i) => Math.max(mins[i], Math.floor((w / sum) * TEXT_W)));
  const over = ws.reduce((a, b) => a + b, 0) - TEXT_W;
  if (over > 0) {
    // lấy bớt từ các cột đang rộng hơn mức tối thiểu, theo tỷ lệ phần dư
    const slack = ws.map((w, i) => w - mins[i]);
    const tot = slack.reduce((a, b) => a + b, 0);
    if (tot > over) ws = ws.map((w, i) => Math.floor(w - (slack[i] / tot) * over));
  }
  const diff = TEXT_W - ws.reduce((a, b) => a + b, 0);
  ws[ws.indexOf(Math.max(...ws))] += diff;
  return ws;
}
function cellParas(text, header) {
  const lines = text.split(/<br\s*\/?>/i);
  return lines.map((l) => new Paragraph({
    spacing: { before: 40, after: 40, line: 276 }, indent: { firstLine: 0 },
    alignment: header ? AlignmentType.CENTER : AlignmentType.LEFT,
    children: runs(l, header ? { bold: true, size: 24 } : { size: 24 }),
  }));
}
function mdTable(rows) {
  const header = rows[0];
  const body = rows.slice(1).filter((r) => !r.every((c) => /^:?-{2,}:?$/.test(c)));
  const all = [header, ...body].map((r) => { const x = r.slice(0, header.length); while (x.length < header.length) x.push(''); return x; });
  const ws = colWidths(all);
  return new Table({
    width: { size: TEXT_W, type: WidthType.DXA }, columnWidths: ws, layout: TableLayoutType.FIXED,
    rows: all.map((r, ri) => new TableRow({
      tableHeader: ri === 0, cantSplit: false,
      children: r.map((c, ci) => new TableCell({
        borders, width: { size: ws[ci], type: WidthType.DXA },
        shading: ri === 0 ? { type: ShadingType.CLEAR, fill: 'D9E2F3', color: 'auto' } : undefined,
        margins: { top: 40, bottom: 40, left: 100, right: 100 },
        children: cellParas(c, ri === 0),
      })),
    })),
  });
}
function placeholder(caption, desc) {
  const t = new Table({
    width: { size: TEXT_W, type: WidthType.DXA }, columnWidths: [TEXT_W],
    rows: [new TableRow({
      height: { value: 3000, rule: 'atLeast' },
      children: [new TableCell({
        width: { size: TEXT_W, type: WidthType.DXA }, verticalAlign: VerticalAlign.CENTER,
        borders: { top: { style: BorderStyle.DASHED, size: 8, color: '7F7F7F' }, bottom: { style: BorderStyle.DASHED, size: 8, color: '7F7F7F' }, left: { style: BorderStyle.DASHED, size: 8, color: '7F7F7F' }, right: { style: BorderStyle.DASHED, size: 8, color: '7F7F7F' } },
        shading: { type: ShadingType.CLEAR, fill: 'F2F2F2', color: 'auto' },
        margins: { top: 200, bottom: 200, left: 300, right: 300 },
        children: [
          center('[CHÈN ẢNH CHỤP MÀN HÌNH]', { bold: true, color: '7F7F7F', size: 24 }),
          center(desc || caption, { italics: true, color: '7F7F7F', size: 22 }),
        ],
      })],
    })],
  });
  return [t, captionFig(caption)];
}

// ---------- markdown body ----------
function convert(md, file) {
  const out = [];
  const lines = md.replace(/\r/g, '').split('\n');
  let i = 0, pendingTableCaption = null, listKind = null;
  const endList = () => { listKind = null; };
  while (i < lines.length) {
    const raw = lines[i], line = raw.trimEnd();
    if (!line.trim()) { i++; endList(); continue; }
    let m;
    if ((m = line.match(/^# (.+)/))) {
      endList();
      const t = m[1].trim();
      const cm = t.match(/^CHƯƠNG ([IVX]+)/);
      if (cm) { chap = ROMAN[cm[1]] || chap + 1; fig = 0; tab = 0; }
      out.push(new Paragraph({ heading: HeadingLevel.HEADING_1, pageBreakBefore: true, children: [new TextRun(t)] }));
      i++; continue;
    }
    if ((m = line.match(/^(#{2,4}) (.+)/))) {
      endList();
      const lv = m[1].length;
      out.push(new Paragraph({ heading: [null, null, HeadingLevel.HEADING_2, HeadingLevel.HEADING_3, HeadingLevel.HEADING_4][lv], children: runs(m[2].replace(/\*\*/g, '')) }));
      i++; continue;
    }
    if (line.startsWith('```')) {
      endList(); i++;
      const code = [];
      while (i < lines.length && !lines[i].startsWith('```')) code.push(lines[i++]);
      i++;
      out.push(...code.map((c, k) => new Paragraph({
        shading: { type: ShadingType.CLEAR, fill: 'F2F2F2', color: 'auto' },
        spacing: { before: k === 0 ? 120 : 0, after: k === code.length - 1 ? 120 : 0, line: 240 },
        children: [new TextRun({ text: c || ' ', font: 'Consolas', size: 20 })],
      })));
      continue;
    }
    if ((m = line.match(/^Bảng:\s*(.+)/))) { endList(); pendingTableCaption = m[1].trim(); i++; continue; }
    if (line.trim().startsWith('|')) {
      endList();
      const rows = [];
      while (i < lines.length && lines[i].trim().startsWith('|')) rows.push(splitRow(lines[i++]));
      if (pendingTableCaption) { out.push(captionTab(pendingTableCaption)); pendingTableCaption = null; }
      out.push(mdTable(rows));
      out.push(new Paragraph({ spacing: { after: 120 }, children: [] }));
      continue;
    }
    if ((m = line.match(/^!\[(?:Hình:\s*)?(.*?)\]\((.+?)\)/))) {
      endList();
      const p = path.resolve(file ? path.dirname(file) : ROOT, '..', m[2]);
      const alt = path.resolve(ROOT, m[2]);
      const real = fs.existsSync(alt) ? alt : fs.existsSync(p) ? p : path.resolve(SRC, m[2]);
      if (!fs.existsSync(real)) { console.warn('THIẾU ẢNH:', m[2]); out.push(...placeholder(m[1], 'Thiếu file ' + m[2])); }
      else {
        out.push(new Paragraph({ alignment: AlignmentType.CENTER, keepNext: true, spacing: { before: 120 }, children: [image(real)] }));
        out.push(captionFig(m[1]));
      }
      i++; continue;
    }
    if ((m = line.match(/^\[\[ẢNH:\s*(.+?)(?:\s*\|\s*(.+?))?\s*\]\]/))) { endList(); out.push(...placeholder(m[1], m[2])); i++; continue; }
    if ((m = raw.match(/^(\s*)([-+*])\s+(.+)/))) {
      const level = m[1].length >= 2 || m[2] === '+' ? 1 : 0;
      out.push(new Paragraph({ numbering: { reference: 'dash', level }, alignment: AlignmentType.JUSTIFIED, children: runs(m[3]) }));
      listKind = 'b'; i++; continue;
    }
    if ((m = raw.match(/^(\s*)(\d+)[.)]\s+(.+)/))) {
      if (listKind !== 'n') { listInstance++; listKind = 'n'; }
      out.push(new Paragraph({ numbering: { reference: 'num', level: m[1].length >= 2 ? 1 : 0, instance: listInstance }, alignment: AlignmentType.JUSTIFIED, children: runs(m[3]) }));
      i++; continue;
    }
    endList();
    // dòng đậm đứng riêng (VD: **1. Bảng users**) → không thụt đầu dòng
    const solo = /^\*\*[^*]+\*\*:?$/.test(line.trim());
    out.push(new Paragraph({ alignment: AlignmentType.JUSTIFIED, indent: solo ? { firstLine: 0 } : undefined, keepNext: solo, children: runs(line.trim()) }));
    i++;
  }
  return out;
}

// ---------- trang bìa & phiếu đề tài ----------
function cover() {
  const b = (t, size = 28, opt = {}) => center(t, { bold: true, size }, opt);
  const info = [['Giảng viên hướng dẫn', ':'], ['Sinh viên thực hiện', ':'], ['Mã sinh viên', ':'], ['Lớp', ':'], ['Khóa', ':'], ['Hệ', ': Chính quy']];
  return [
    b('HỌC VIỆN CÔNG NGHỆ BƯU CHÍNH VIỄN THÔNG', 28, { spacing: { before: 240 } }),
    b('KHOA CÔNG NGHỆ THÔNG TIN 1', 28),
    ...blank(1),
    center('[Chèn logo PTIT tại đây]', { italics: true, color: '7F7F7F' }, { spacing: { before: 600, after: 600 } }),
    ...blank(1),
    b('ĐỒ ÁN TỐT NGHIỆP ĐẠI HỌC', 36, { spacing: { after: 240 } }),
    b('ĐỀ TÀI: ' + TITLE, 32, { spacing: { line: 360 } }),
    ...blank(2),
    new Table({
      width: { size: 7000, type: WidthType.DXA }, columnWidths: [3000, 4000], alignment: AlignmentType.CENTER, borders: noBorders,
      rows: info.map(([k, v]) => new TableRow({ children: [
        new TableCell({ width: { size: 3000, type: WidthType.DXA }, borders: noBorders, children: [P(k, { spacing: { before: 60, after: 60 } }, { bold: true, size: 28 })] }),
        new TableCell({ width: { size: 4000, type: WidthType.DXA }, borders: noBorders, children: [P(v, { spacing: { before: 60, after: 60 } }, { bold: true, size: 28 })] }),
      ] })),
    }),
    ...blank(2),
    center('Hà Nội, năm 20…', { bold: true, size: 26 }),
  ];
}
function phieuDeTai() {
  const two = (rows, w = [4835, 4236]) => new Table({
    width: { size: TEXT_W, type: WidthType.DXA }, columnWidths: w, borders: noBorders,
    rows: rows.map((r) => new TableRow({ children: r.map((c, k) => new TableCell({ width: { size: w[k], type: WidthType.DXA }, borders: noBorders, children: (Array.isArray(c) ? c : [c]) })) })),
  });
  const lbl = (k, v) => new Paragraph({ spacing: { before: 60, after: 60 }, indent: { firstLine: 0 }, children: [new TextRun({ text: k, bold: true }), new TextRun(v)] });
  const item = (t) => new Paragraph({ numbering: { reference: 'dash', level: 0 }, spacing: { after: 40, line: 312 }, children: runs(t) });
  return [
    two([[
      [center('HỌC VIỆN CÔNG NGHỆ BƯU CHÍNH VIỄN THÔNG', { size: 20 }), center('KHOA CÔNG NGHỆ THÔNG TIN 1', { bold: true, size: 20 })],
      [center('CỘNG HÒA XÃ HỘI CHỦ NGHĨA VIỆT NAM', { bold: true, size: 20 }), center('Độc lập – Tự do – Hạnh phúc', { bold: true, italics: true, size: 20 })],
    ]]),
    center('ĐỀ TÀI ĐỒ ÁN TỐT NGHIỆP ĐẠI HỌC', { bold: true, size: 28 }, { spacing: { before: 360, after: 240 } }),
    two([
      [lbl('Họ và tên: ', ''), lbl('Mã SV: ', '')],
      [lbl('Lớp: ', ''), lbl('Khóa: ', '')],
      [lbl('Ngành đào tạo: ', 'Công nghệ thông tin'), lbl('Hệ đào tạo: ', 'Đại học chính quy')],
      [lbl('Email: ', ''), lbl('Số điện thoại: ', '')],
    ]),
    new Paragraph({ spacing: { before: 240 }, alignment: AlignmentType.JUSTIFIED, children: [new TextRun({ text: '1/ Tên đồ án tốt nghiệp: ', bold: true }), new TextRun(TITLE)] }),
    new Paragraph({ children: [new TextRun({ text: '2/ Nội dung chính của đồ án:', bold: true })] }),
    item('Tìm hiểu yêu cầu của ứng dụng hỗ trợ luyện tập và dinh dưỡng cho người Việt.'),
    item('Tìm hiểu công nghệ: Flutter, Spring Boot, PostgreSQL, FastAPI, mô hình ngôn ngữ lớn Gemini và các công cụ AI hỗ trợ phát triển.'),
    item('Phân tích, thiết kế hệ thống: use case, kịch bản, biểu đồ lớp, biểu đồ tuần tự (kèm API), cơ sở dữ liệu.'),
    item('Cài đặt ứng dụng di động, máy chủ, dịch vụ AI và trang quản trị.'),
    new Paragraph({ children: [new TextRun({ text: '3/ Cơ sở dữ liệu ban đầu: ', bold: true }), new TextRun('dữ liệu dinh dưỡng món ăn Việt Nam (Viện Dinh dưỡng Quốc gia), thư viện bài tập có hình minh họa.')] }),
    new Paragraph({ children: [new TextRun({ text: '4/ Ngày giao đồ án: ', bold: true })] }),
    new Paragraph({ children: [new TextRun({ text: '5/ Ngày nộp đồ án: ', bold: true })] }),
    two([
      [center('GIẢNG VIÊN HƯỚNG DẪN', { bold: true }), center('SINH VIÊN THỰC HIỆN', { bold: true })],
      [center('(Ký, ghi rõ họ tên)', { italics: true }), center('(Ký, ghi rõ họ tên)', { italics: true })],
    ]),
    ...blank(1),
    P('TRƯỞNG KHOA (duyệt)', { indent: { left: 567 } }, { bold: true }),
    P('(Ký, ghi rõ họ tên)', { indent: { left: 567 } }, { italics: true }),
  ];
}
// inToc: dùng Heading 1 để mục này hiện trong MỤC LỤC (danh mục hình, bảng, từ viết tắt)
function frontTitle(t, inToc = true) {
  if (inToc) return new Paragraph({ heading: HeadingLevel.HEADING_1, pageBreakBefore: true, children: [new TextRun(t)] });
  return new Paragraph({ alignment: AlignmentType.CENTER, pageBreakBefore: true, spacing: { after: 240 }, children: [new TextRun({ text: t, bold: true, size: 28 })] });
}
const ABBR = [
  ['AI', 'Artificial Intelligence – Trí tuệ nhân tạo'], ['API', 'Application Programming Interface – Giao diện lập trình ứng dụng'],
  ['APK', 'Android Package – Gói cài đặt ứng dụng Android'], ['BMI', 'Body Mass Index – Chỉ số khối cơ thể'],
  ['BMR', 'Basal Metabolic Rate – Tỷ lệ trao đổi chất cơ bản'], ['CRUD', 'Create, Read, Update, Delete – Thêm, đọc, sửa, xóa'],
  ['CSDL', 'Cơ sở dữ liệu'], ['DTO', 'Data Transfer Object – Đối tượng truyền dữ liệu'], ['HTTP', 'Hypertext Transfer Protocol'],
  ['JPA', 'Jakarta Persistence API'], ['JSON', 'JavaScript Object Notation'], ['JWT', 'JSON Web Token'],
  ['LLM', 'Large Language Model – Mô hình ngôn ngữ lớn'], ['RAG', 'Retrieval-Augmented Generation – Truy xuất tăng cường sinh văn bản'], ['REST', 'Representational State Transfer'],
  ['SDK', 'Software Development Kit – Bộ công cụ phát triển phần mềm'], ['SQL', 'Structured Query Language – Ngôn ngữ truy vấn có cấu trúc'], ['TDEE', 'Total Daily Energy Expenditure – Tổng năng lượng tiêu hao mỗi ngày'],
  ['UC', 'Use case – Ca sử dụng'], ['UI', 'User Interface – Giao diện người dùng'], ['UML', 'Unified Modeling Language – Ngôn ngữ mô hình hóa thống nhất'],
];
function abbrTable() {
  const ws = [700, 1700, TEXT_W - 2400];
  const row = (cells, h) => new TableRow({ tableHeader: h, children: cells.map((c, k) => new TableCell({ borders, width: { size: ws[k], type: WidthType.DXA }, shading: h ? { type: ShadingType.CLEAR, fill: 'D9E2F3', color: 'auto' } : undefined, margins: { left: 100, right: 100 }, children: cellParas(c, h) })) });
  return new Table({ width: { size: TEXT_W, type: WidthType.DXA }, columnWidths: ws, rows: [row(['STT', 'Viết tắt', 'Ý nghĩa'], true), ...ABBR.map((a, k) => row([String(k + 1), a[0], a[1]], false))] });
}

// ---------- build ----------
function main() {
  const files = fs.readdirSync(SRC).filter((f) => /^\d\d.*\.md$/.test(f)).sort();
  const read = (f) => fs.readFileSync(path.join(SRC, f), 'utf8');
  const moDau = files.find((f) => f.startsWith('00'));
  const body = files.filter((f) => !f.startsWith('00'));
  console.log('Ghép:', files.join(', '));

  const front = [
    ...phieuDeTai(),
    frontTitle('MỤC LỤC', false),
    new TableOfContents('Mục lục', { hyperlink: true, headingStyleRange: '1-3' }),
    frontTitle('DANH MỤC HÌNH ẢNH'),
    new TableOfContents('Danh mục hình', { hyperlink: true, stylesWithLevels: [new StyleLevel('Hinh Caption', 1)] }),
    frontTitle('DANH MỤC BẢNG BIỂU'),
    new TableOfContents('Danh mục bảng', { hyperlink: true, stylesWithLevels: [new StyleLevel('Bang Caption', 1)] }),
    frontTitle('DANH MỤC TỪ VIẾT TẮT'),
    abbrTable(),
    ...(moDau ? convert(read(moDau), path.join(SRC, moDau)) : []),
  ];
  chap = 0;
  const main = [];
  for (const f of body) main.push(...convert(read(f), path.join(SRC, f)));

  const pageProps = { page: { size: { width: 11906, height: 16838 }, margin: { top: 1134, bottom: 1134, left: 1701, right: 1134, footer: 567 } } };
  const footer = { default: new Footer({ children: [new Paragraph({ alignment: AlignmentType.CENTER, children: [new TextRun({ children: [PageNumber.CURRENT], size: 24 })] })] }) };
  const H = (size, extra = {}) => ({ run: { font: FONT, size, bold: true, color: '000000', ...extra.run }, paragraph: { spacing: { before: 240, after: 120, line: LINE }, keepNext: true, keepLines: true, ...extra.paragraph } });

  const doc = new Document({
    creator: 'VieGym', title: 'Đồ án tốt nghiệp – VieGym',
    features: { updateFields: true },
    styles: {
      default: {
        document: { run: { font: FONT, size: SZ }, paragraph: { spacing: { after: 80, line: LINE }, indent: { firstLine: 567 } } },
        heading1: H(28, { paragraph: { alignment: AlignmentType.CENTER, spacing: { before: 0, after: 360, line: LINE }, indent: { firstLine: 0 } } }),
        heading2: H(26, { paragraph: { indent: { firstLine: 0 } } }),
        heading3: H(26, { paragraph: { indent: { firstLine: 0, left: 284 } } }),
        heading4: H(26, { run: { italics: true }, paragraph: { indent: { firstLine: 0, left: 284 } } }),
      },
      paragraphStyles: [
        { id: 'HinhCaption', name: 'Hinh Caption', basedOn: 'Normal', quickFormat: true, run: { italics: true, size: 24 }, paragraph: { alignment: AlignmentType.CENTER, indent: { firstLine: 0 }, spacing: { before: 60, after: 200 } } },
        { id: 'BangCaption', name: 'Bang Caption', basedOn: 'Normal', quickFormat: true, run: { italics: true, size: 24 }, paragraph: { alignment: AlignmentType.CENTER, indent: { firstLine: 0 }, spacing: { before: 120, after: 80 }, keepNext: true } },
      ],
    },
    numbering: { config: [
      { reference: 'dash', levels: [
        { level: 0, format: LevelFormat.BULLET, text: '–', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 851, hanging: 284 } } } },
        { level: 1, format: LevelFormat.BULLET, text: '+', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 1418, hanging: 284 } } } },
      ] },
      { reference: 'num', levels: [
        { level: 0, format: LevelFormat.DECIMAL, text: '%1.', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 851, hanging: 360 } } } },
        { level: 1, format: LevelFormat.LOWER_LETTER, text: '%2)', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 1418, hanging: 360 } } } },
      ] },
    ] },
    sections: [
      { properties: { ...pageProps, page: { ...pageProps.page, borders: { pageBorderTop: { style: BorderStyle.THICK_THIN_LARGE_GAP, size: 24, color: '1F3864', space: 24 }, pageBorderBottom: { style: BorderStyle.THIN_THICK_LARGE_GAP, size: 24, color: '1F3864', space: 24 }, pageBorderLeft: { style: BorderStyle.THICK_THIN_LARGE_GAP, size: 24, color: '1F3864', space: 24 }, pageBorderRight: { style: BorderStyle.THIN_THICK_LARGE_GAP, size: 24, color: '1F3864', space: 24 } } } }, children: cover().map(noIndent) },
      { properties: pageProps, footers: footer, children: [...front, ...main] },
    ],
  });
  Packer.toBuffer(doc).then((b) => { fs.writeFileSync(OUT, b); console.log('Đã ghi', OUT, `(${(b.length / 1024).toFixed(0)} KB)`); });
}
function noIndent(x) { return x; }
main();
