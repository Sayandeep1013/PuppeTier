// PPTier laptop helper. Your Android phone controls either PowerPoint or the interactive web slides through it.
// Zero dependencies. Usage: node server.js [path/to/slides.json]
const http = require('http');
const dgram = require('dgram');
const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const { stepsOf, titleOf, stepLabel, nextPress } = require('./public/deck-logic.js');
const { PowerPoint } = require('./ppt.js');

const PORT = +process.env.PORT || 3000;
const DISCOVERY_PORT = 41234;
const PUB = path.join(__dirname, 'public');
const DECK_FILE = path.resolve(process.argv[2] || path.join(__dirname, 'slides.json'));
const PIN = process.env.PIN || String(crypto.randomInt(1000, 10000));

const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.json': 'application/json', '.webmanifest': 'application/manifest+json', '.svg': 'image/svg+xml',
  '.png': 'image/png', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.gif': 'image/gif', '.webp': 'image/webp',
  '.mp4': 'video/mp4', '.webm': 'video/webm', '.ico': 'image/x-icon',
};

// ---------- interactive deck ----------
let deck = loadDeck();
let deckVersion = 1;
const state = { slide: 0, step: 0, pollEndsAt: null, blank: false };
let startedAt = null; // talk timer, shared by both sources
let source = process.env.SOURCE === 'ppt' ? 'ppt' : 'deck';
const clients = new Set(); // { res, role }

function loadDeck() {
  const d = JSON.parse(fs.readFileSync(DECK_FILE, 'utf8'));
  if (!Array.isArray(d.slides) || !d.slides.length) throw new Error('slides.json needs a non-empty "slides" array');
  return d;
}

fs.watchFile(DECK_FILE, { interval: 800 }, () => {
  try {
    deck = loadDeck();
    deckVersion++;
    state.slide = Math.min(state.slide, deck.slides.length - 1);
    state.step = Math.min(state.step, stepsOf(deck.slides[state.slide]) - 1);
    broadcast('deck', deck);
    broadcastState();
    console.log('↻ slides.json reloaded');
  } catch (e) {
    console.error('✗ slides.json not reloaded:', e.message);
  }
});

function go(slide, step) {
  state.slide = slide;
  state.step = step;
  const s = deck.slides[slide];
  state.pollEndsAt = s.type === 'poll' && step === 2 ? Date.now() + (s.seconds || 10) * 1000 : null;
}

const deckCommands = {
  next() {
    if (state.blank) return void (state.blank = false);
    const s = deck.slides[state.slide];
    if (state.step < stepsOf(s) - 1) go(state.slide, state.step + 1);
    else if (state.slide < deck.slides.length - 1) go(state.slide + 1, 0);
  },
  back() {
    if (state.blank) return void (state.blank = false);
    if (state.step > 0) go(state.slide, state.step - 1);
    else if (state.slide > 0) go(state.slide - 1, stepsOf(deck.slides[state.slide - 1]) - 1);
  },
  goto({ slide }) {
    state.blank = false;
    go(Math.max(0, Math.min(deck.slides.length - 1, slide | 0)), 0);
  },
  blank() { state.blank = !state.blank; },
  reset() { state.blank = false; go(0, 0); },
};

// ---------- PowerPoint ----------
const ppt = new PowerPoint(() => { if (source === 'ppt') broadcastView(); });

// ---------- one view of "what is happening" that the phone app renders ----------
function counts() {
  let stages = 0, remotes = 0;
  for (const c of clients) c.role === 'stage' ? stages++ : remotes++;
  return { stages, remotes };
}

function pptSummary() {
  const p = ppt.state;
  return { available: ppt.available, running: !!p.running, name: p.name || null, inShow: !!p.inShow };
}

function view() {
  const { stages, remotes } = counts();
  const base = {
    source, startedAt, now: Date.now(), remotes, host: os.hostname(),
    sources: { deck: { available: true, name: deck.title || 'Interactive slides' }, ppt: pptSummary() },
  };

  if (source === 'deck') {
    const s = deck.slides[state.slide];
    const opts = s.type === 'poll' ? (s.options || []).map((o) => (typeof o === 'string' ? o : o.text)) : null;
    return {
      ...base,
      ready: stages > 0,
      hint: stages > 0 ? '' : `Open http://localhost:${PORT} on the laptop and press F for fullscreen`,
      canStart: false,
      slide: state.slide, total: deck.slides.length,
      title: titleOf(s), onScreen: stepLabel(s, state.step),
      step: state.step, steps: stepsOf(s) - 1,
      nextLabel: state.blank ? 'Un-blank the screen' : nextPress(deck, state.slide, state.step),
      notes: s.notes || '', blank: state.blank,
      slides: deck.slides.map((x) => ({ title: titleOf(x), kind: x.type })),
      slidesKey: `deck-${deckVersion}`, thumbs: false,
      poll: opts ? { phase: state.step, seconds: s.seconds || 10, endsAt: state.pollEndsAt, options: opts, answer: s.answer } : null,
    };
  }

  const p = ppt.state;
  const titles = ppt.titles;
  let hint = '';
  if (!ppt.available) hint = 'PowerPoint control needs the laptop to run Windows';
  else if (!p.running) hint = 'Open PowerPoint on the laptop';
  else if (!p.hasPresentation) hint = 'Open your presentation in PowerPoint';
  else if (!p.inShow) hint = 'Tap Start slideshow';
  const i = Math.max(0, (p.slide || 1) - 1);
  const total = p.total || 0;
  const clickIndex = p.clickIndex || 0, clickCount = p.clickCount || 0;
  let nextLabel = 'End of presentation';
  if (p.blank) nextLabel = 'Un-blank the screen';
  else if (clickIndex < clickCount) nextLabel = `Animation ${clickIndex + 1} of ${clickCount}`;
  else if (i + 1 < total) nextLabel = `Next slide · ${titles[i + 1] || `Slide ${i + 2}`}`;
  return {
    ...base,
    ready: !!(p.running && p.hasPresentation && p.inShow),
    hint, canStart: !!(p.running && p.hasPresentation && !p.inShow),
    slide: i, total,
    title: titles[i] || (total ? `Slide ${i + 1}` : 'No presentation'),
    onScreen: titles[i] || '',
    step: clickIndex, steps: clickCount,
    nextLabel, notes: p.notes || '', blank: !!p.blank,
    slides: titles.map((t) => ({ title: t, kind: 'ppt' })),
    slidesKey: `ppt-${p.key || ''}`, thumbs: !!ppt.thumbDir && ppt.thumbKey === p.key,
    poll: null,
  };
}

// ---------- realtime (Server-Sent Events) ----------
function sse(res, event, data) { res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`); }
function broadcast(event, data, role) { for (const c of clients) if (!role || c.role === role) sse(c.res, event, data); }
function broadcastView() { broadcast('view', view(), 'app'); }
function broadcastState() {
  broadcast('state', { state: { ...state, startedAt }, now: Date.now() }, 'stage');
  broadcast('state', { state: { ...state, startedAt }, now: Date.now() }, 'remote');
  broadcastView();
}
function presence() {
  const c = counts();
  broadcast('presence', c);
  broadcastView();
}
setInterval(() => { for (const c of clients) c.res.write(': hb\n\n'); }, 15000);

// ---------- commands ----------
async function runCommand(msg) {
  const cmd = msg.cmd;
  if (cmd === 'ping') return { ok: true };
  if (cmd === 'source') {
    if (msg.source !== 'deck' && msg.source !== 'ppt') return { ok: false, error: 'unknown source' };
    source = msg.source;
    broadcastView();
    return { ok: true };
  }
  if (cmd === 'timer') { startedAt = Date.now(); broadcastState(); return { ok: true }; }
  if ((cmd === 'next' || cmd === 'goto') && !startedAt) startedAt = Date.now();

  if (source === 'deck') {
    const fn = deckCommands[cmd];
    if (!fn) return { ok: false, error: 'unknown command' };
    if (cmd === 'reset') startedAt = null;
    fn(msg);
    broadcastState();
    return { ok: true };
  }

  const map = { next: 'next', back: 'back', goto: 'goto', blank: 'blank', start: 'start', stop: 'stop', reset: 'goto' };
  if (!map[cmd]) return { ok: false, error: 'unknown command' };
  if (cmd === 'reset') startedAt = null;
  const r = await ppt.call(map[cmd], cmd === 'goto' ? { slide: (msg.slide | 0) + 1 } : cmd === 'reset' ? { slide: 1 } : {});
  broadcastView();
  return r.ok ? { ok: true } : { ok: false, error: r.error };
}

// ---------- http ----------
const isLocal = (req) => ['127.0.0.1', '::1', '::ffff:127.0.0.1'].includes(req.socket.remoteAddress);
const authed = (req, pin) => isLocal(req) || String(pin) === PIN;

function lanAddresses() {
  const ips = [];
  for (const list of Object.values(os.networkInterfaces()))
    for (const a of list || []) if (a.family === 'IPv4' && !a.internal) ips.push(a.address);
  // Real Wi-Fi/LAN ranges first; 172.x is often a WSL/Hyper-V/VPN adapter the phone can't reach.
  const rank = (ip) => (ip.startsWith('192.168.') ? 0 : ip.startsWith('10.') ? 1 : 2);
  return ips.sort((a, b) => rank(a) - rank(b));
}

function json(res, code, body) {
  res.writeHead(code, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify(body));
}

function sendFile(res, file, root) {
  const f = path.normalize(file);
  if (!f.startsWith(root + path.sep)) return json(res, 403, { error: 'forbidden' });
  fs.stat(f, (err, st) => {
    if (err || !st.isFile()) return json(res, 404, { error: 'not found' });
    res.writeHead(200, { 'Content-Type': MIME[path.extname(f).toLowerCase()] || 'application/octet-stream', 'Cache-Control': 'no-cache' });
    fs.createReadStream(f).pipe(res);
  });
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://x');
  const p = url.pathname;
  const k = url.searchParams.get('k');

  if (p === '/api/events') {
    const role = ['stage', 'remote', 'app'].includes(url.searchParams.get('role')) ? url.searchParams.get('role') : 'stage';
    if (role !== 'stage' && !authed(req, k)) return json(res, 401, { error: 'wrong pin' });
    res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-store', Connection: 'keep-alive' });
    const c = { res, role };
    clients.add(c);
    if (role === 'app') sse(res, 'view', view());
    else sse(res, 'hello', { deck, state: { ...state, startedAt }, now: Date.now() });
    presence();
    req.on('close', () => { clients.delete(c); presence(); });
    return;
  }

  if (p === '/api/info') {
    return json(res, 200, { app: 'pptier', name: os.hostname(), urls: lanAddresses().map((ip) => `http://${ip}:${PORT}/r`), port: PORT, pin: isLocal(req) ? PIN : undefined });
  }

  if (p === '/api/view') {
    if (!authed(req, k)) return json(res, 401, { error: 'wrong pin' });
    return json(res, 200, view());
  }

  const thumb = p.match(/^\/api\/thumb\/(\d+)\.png$/);
  if (thumb) {
    if (!authed(req, k)) return json(res, 401, { error: 'wrong pin' });
    if (!ppt.thumbDir) return json(res, 404, { error: 'no thumbnails' });
    return sendFile(res, path.join(ppt.thumbDir, `${+thumb[1]}.png`), path.normalize(ppt.thumbDir));
  }

  if (p === '/api/cmd' && req.method === 'POST') {
    let body = '';
    req.on('data', (d) => { body += d; if (body.length > 4096) req.destroy(); });
    req.on('end', async () => {
      let msg;
      try { msg = JSON.parse(body || '{}'); } catch { return json(res, 400, { error: 'bad json' }); }
      if (!authed(req, msg.pin)) return json(res, 401, { error: 'wrong pin' });
      json(res, 200, await runCommand(msg));
    });
    return;
  }

  if (p === '/' || p === '/stage') return sendFile(res, path.join(PUB, 'stage.html'), PUB);
  if (p === '/r' || p === '/remote') return sendFile(res, path.join(PUB, 'remote.html'), PUB);
  return sendFile(res, path.join(PUB, decodeURIComponent(p)), PUB);
});

// ---------- discovery: the phone app shouts on the Wi-Fi, the laptop answers ----------
const udp = dgram.createSocket({ type: 'udp4', reuseAddr: true });
udp.on('message', (msg, rinfo) => {
  if (msg.toString().trim() !== 'PPTIER_DISCOVER') return;
  const reply = Buffer.from(JSON.stringify({ app: 'pptier', name: os.hostname(), port: PORT }));
  udp.send(reply, rinfo.port, rinfo.address);
});
udp.on('error', (e) => console.error('  (auto-discovery off: ' + e.message + ')'));
udp.bind(DISCOVERY_PORT);

server.listen(PORT, '0.0.0.0', () => {
  const ips = lanAddresses();
  console.log('\n  PPTier laptop helper is running\n');
  console.log(`  Phone app:  open PPTier on your phone (same Wi-Fi). It finds "${os.hostname()}" by itself.`);
  console.log(`              If it doesn't, type this address in the app: ${ips[0] || '(no Wi-Fi address found)'}`);
  console.log(`  PIN:        ${PIN}   (fix it with PIN=1234)\n`);
  console.log(`  PowerPoint: ${ppt.available ? 'open your .pptx in PowerPoint; start the show from the phone' : 'not available (Windows only)'}`);
  console.log(`  Interactive slides: open http://localhost:${PORT} on this laptop, press F for fullscreen\n`);
});
