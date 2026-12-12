// A tiny JPEG encoder: one flat colour per 8x8 block, with the slide number drawn in blocks.
// Enough to tell slide pictures apart without needing an image library.
const DIGITS = ['111101101101111', '010110010010111', '111001111100111', '111001111001111', '101101111001001', '111100111001111', '111100111101111', '111001001001001', '111101111101111', '111101111001111']; // 3x5
const DC_BITS = [0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0], DC_VALS = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11];
const DC_CODES = {};
{ let code = 0, k = 0; DC_BITS.forEach((n, i) => { for (let j = 0; j < n; j++) DC_CODES[DC_VALS[k++]] = [code++, i + 1]; code <<= 1; }); }

function slidePicture(number, [r, g, b], w = 320, h = 180) {
  const cols = Math.ceil(w / 8), rows = Math.ceil(h / 8), text = String(number), scale = 3, ink = new Set();
  const left = Math.floor((cols - (text.length * 4 - 1) * scale) / 2), top = Math.floor((rows - 5 * scale) / 2);
  [...text].forEach((ch, d) => [...DIGITS[+ch]].forEach((on, i) => {
    if (on !== '1') return;
    for (let y = 0; y < scale; y++) for (let x = 0; x < scale; x++) ink.add(`${left + (d * 4 + (i % 3)) * scale + x},${top + Math.floor(i / 3) * scale + y}`);
  }));

  const bytes = []; let acc = 0, used = 0;
  const bits = (v, n) => {
    for (let i = n - 1; i >= 0; i--) {
      acc = (acc << 1) | ((v >> i) & 1);
      if (++used === 8) { bytes.push(acc); if (acc === 255) bytes.push(0); acc = 0; used = 0; }
    }
  };
  const last = [0, 0, 0];
  for (let y = 0; y < rows; y++) for (let x = 0; x < cols; x++) {
    const [R, G, B] = ink.has(`${x},${y}`) ? [255, 255, 255] : [r, g, b].map((c) => c * (1 - 0.35 * y / rows));
    const ycc = [0.299 * R + 0.587 * G + 0.114 * B - 128, -0.1687 * R - 0.3313 * G + 0.5 * B, 0.5 * R - 0.4187 * G - 0.0813 * B];
    ycc.forEach((v, c) => {
      const dc = Math.round(v), diff = dc - last[c]; last[c] = dc; // the quantiser is 8, so DC = 8 * v / 8
      const size = diff === 0 ? 0 : Math.floor(Math.log2(Math.abs(diff))) + 1;
      bits(...DC_CODES[size]);
      if (size) bits(diff > 0 ? diff : diff + (1 << size) - 1, size);
      bits(0, 1); // the AC table has a single code: end of block
    });
  }
  while (used) bits(1, 1);

  const seg = (marker, body) => Buffer.from([0xff, marker, (body.length + 2) >> 8, (body.length + 2) & 255, ...body]);
  return Buffer.concat([
    Buffer.from([0xff, 0xd8]),
    seg(0xe0, [0x4a, 0x46, 0x49, 0x46, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0]),
    seg(0xdb, [0, ...Array(64).fill(8)]),
    seg(0xc0, [8, h >> 8, h & 255, w >> 8, w & 255, 3, 1, 0x11, 0, 2, 0x11, 0, 3, 0x11, 0]),
    seg(0xc4, [0x00, ...DC_BITS, ...DC_VALS]),
    seg(0xc4, [0x10, 1, ...Array(15).fill(0), 0]),
    seg(0xda, [3, 1, 0, 2, 0, 3, 0, 0, 63, 0]),
    Buffer.from(bytes), Buffer.from([0xff, 0xd9]),
  ]);
}

module.exports = { slidePicture };
