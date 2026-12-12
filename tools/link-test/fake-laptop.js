// Pretends to be PuppeTier for Windows on the Wi-Fi link, with a 6-slide deck "open in PowerPoint".
//   node fake-laptop.js --name "Orange Guava" --allow-after 3        See README.md.
const net = require('node:net'), dgram = require('node:dgram'), os = require('node:os'), fs = require('node:fs'), crypto = require('node:crypto');
const P = require('./protocol.js');
const { slidePicture } = require('./jpeg.js');

// title, notes, animations, colour
const SLIDES = [
  ['Welcome to PuppeTier', 'Say hello. Wait for the room to settle.', 0, [79, 70, 229]],
  ['Why a phone remote?', 'Three reasons:\n1. Nothing to carry\n2. Your notes in your hand\n3. Walk around', 0, [0, 168, 107]],
  ['How it works', 'This slide has two animations.', 2, [229, 57, 59]],
  ['বাংলা নোট', 'এই স্লাইডে বাংলা নোট আছে। ধীরে বলুন, তারপর পরের স্লাইডে যান।', 0, [255, 143, 31]],
  ['हिन्दी नोट्स', 'इस स्लाइड में हिन्दी नोट्स हैं। धीरे बोलिए, फिर अगली स्लाइड पर जाइए।', 0, [142, 92, 247]],
  ['Thank you', '', 0, [59, 167, 245]],
];
const DECK_KEY = 'linktest0001', BROWSER = 'Google Chrome';

class Deck {
  constructor(o, pc) { Object.assign(this, { keys: !!o.keys, note: o.note, pc, i: 0, step: 0, inShow: false, ended: false, blank: false, startedAt: null, pin: 'auto' }); }

  /** Runs a command; returns null or the message the phone shows. */
  run(cmd, slide, source) {
    if (cmd === 'timer') { this.startedAt = Date.now(); return null; }
    if (cmd === 'source') {
      this.pin = source === 'slides' || source === 'ppt' ? 'slides' : source === 'keys' ? 'keys' : 'auto';
      if (this.pin !== 'auto') this.keys = this.pin === 'keys';
      return null;
    }
    if (['next', 'start', 'startHere', 'goto'].includes(cmd)) this.startedAt ??= Date.now();
    if (this.keys) {
      if (cmd === 'start' || cmd === 'startHere') return `In ${BROWSER}, start the slideshow on the laptop once. Then Next and Back work from here.`;
      if (cmd === 'blank') this.blank = !this.blank;
      return null;
    }
    const go = (i) => Object.assign(this, { i: Math.max(0, Math.min(SLIDES.length - 1, i)), step: 0, inShow: true, ended: false, blank: false });
    if (cmd === 'start') { go(0); return null; }
    if (cmd === 'startHere') { if (!this.inShow) go(this.i); return null; }
    if (cmd === 'goto') { if (slide != null) go(slide); return null; }
    if (!this.inShow) return 'Start the slideshow first (tap Start on the phone).';
    const steps = SLIDES[this.i][2];
    if (cmd === 'next') {
      if (this.ended) this.inShow = this.ended = false;
      else if (this.step < steps) this.step++;
      else if (this.i < SLIDES.length - 1) { this.i++; this.step = 0; }
      else this.ended = true;
    } else if (cmd === 'back') {
      if (this.ended) this.ended = false;
      else if (this.step) this.step--;
      else if (this.i) { this.i--; this.step = SLIDES[this.i][2]; }
    } else if (cmd === 'reset') go(0);
    else if (cmd === 'stop') this.inShow = this.ended = this.blank = false;
    else if (cmd === 'blank') this.blank = !this.blank;
    return null;
  }

  /** The same fields as Presenter.Build in the Windows app. */
  view(withSlides) {
    const [title, notes, steps] = SLIDES[this.i];
    const v = {
      t: 'view', now: Date.now(), source: this.keys ? 'keys' : 'ppt', pin: this.pin, startedAt: this.startedAt, host: this.pc, poll: null,
      sources: {
        deck: { available: false, name: '' },
        ppt: { available: true, running: true, open: !this.keys || this.pin === 'keys', app: 'PowerPoint', name: 'Link test.pptx', inShow: this.inShow },
        keys: { app: BROWSER },
      },
    };
    if (this.keys) {
      Object.assign(v, { ready: true, hint: '', canStart: false, slide: 0, total: 0, title: '', onScreen: BROWSER, step: 0, steps: 0, nextLabel: '', notes: '', blank: this.blank, thumbs: false, keys: { app: BROWSER }, slidesKey: 'keys' });
    } else {
      Object.assign(v, {
        ready: this.inShow && !this.ended, app: 'PowerPoint', deckName: 'Link test.pptx',
        hint: !this.inShow ? 'Ready when you are' : this.ended ? 'The slideshow has ended' : '', canStart: !this.inShow || this.ended,
        slide: this.i, total: SLIDES.length, title, onScreen: title, step: this.step, steps: this.inShow ? steps : 0,
        nextLabel: !this.inShow ? '' : this.ended ? 'Nothing: the slideshow has ended'
          : this.step < steps ? `Next animation on this slide (${this.step + 1} of ${steps})`
          : this.i < SLIDES.length - 1 ? `Slide ${this.i + 2}: ${SLIDES[this.i + 1][0]}` : 'End of the slideshow',
        notes, blank: this.blank, thumbs: true, slidesKey: DECK_KEY,
      });
    }
    if (this.note) v.note = this.note;
    if (withSlides) v.slides = this.keys ? [] : SLIDES.map(([t]) => ({ title: t, kind: 'ppt' }));
    return v;
  }
}

const num = (ip) => ip.split('.').reduce((a, b) => a * 256 + +b, 0) >>> 0;
const dotted = (n) => [24, 16, 8, 0].map((s) => (n >>> s) & 255).join('.');
const stamp = () => new Date().toISOString().slice(11, 23);

function networks(loopback) {
  if (loopback) return [{ address: '127.0.0.1', netmask: '255.0.0.0' }];
  return Object.values(os.networkInterfaces()).flat().filter((a) => a.family === 'IPv4' && !a.internal && !a.address.startsWith('169.254.') && +a.cidr.split('/')[1] <= 30);
}

/**
 * Starts the pretend laptop. Options are the command line ones, plus for selftest.js:
 * loopback, every (ms between announcements), log(text), onCode(code), onAuth(state), onClosed(why).
 */
function startLaptop(o = {}) {
  const log = o.log || ((t) => console.log(`${stamp()} ${t}`));
  const state = o.state && fs.existsSync(o.state) ? JSON.parse(fs.readFileSync(o.state, 'utf8')) : {};
  state.id ||= crypto.randomBytes(8).toString('hex');
  state.phones ||= {};
  const save = () => { if (o.state) fs.writeFileSync(o.state, JSON.stringify(state, null, 2)); };
  save();
  const me = { id: state.id, name: o.name || 'Orange Guava', color: o.color || '#FF8F1F', pc: o.pc || 'TEST-LAPTOP' };
  const deck = new Deck(o, me.pc), phonePort = +(o['phone-port'] || P.PORT);
  const here = Buffer.from(JSON.stringify({ app: 'pptier', v: 1, t: 'here', ...me }));
  const sockets = new Map(), links = new Set(), handled = [];
  let dialing = 0;

  // ---- announcing, and being asked to call

  function announce() {
    const nets = networks(o.loopback), alive = new Set(nets.map((n) => n.address));
    for (const [a, s] of sockets) if (!alive.has(a)) { s.close(); sockets.delete(a); log(`network gone: ${a}`); }
    for (const n of nets) {
      const s = sockets.get(n.address);
      if (s) { if (s.up) shout(s, n); continue; }
      const fresh = dgram.createSocket('udp4');
      sockets.set(n.address, fresh);
      fresh.on('error', (e) => { log(`announcing on ${n.address}: ${e.message}`); try { fresh.close(); } catch {} sockets.delete(n.address); });
      fresh.on('message', (m, from) => onCall(m, from, n));
      fresh.bind(0, n.address, () => { fresh.setBroadcast(true); fresh.up = true; log(`announcing "${me.name}" on ${n.address}`); shout(fresh, n); });
    }
  }

  function shout(s, n) {
    const mask = num(n.netmask), everyone = dotted(((num(n.address) & mask) | ~mask) >>> 0);
    for (const to of o.loopback ? ['127.0.0.1'] : [everyone, '255.255.255.255']) s.send(here, phonePort, to, () => {});
  }

  function onCall(m, from, n) {
    let c; try { c = JSON.parse(m); } catch { return; }
    if (c.app !== 'pptier' || c.t !== 'call') return;
    if (c.id !== me.id) return log(`ignored a call for another laptop (${c.id}) from ${from.address}`);
    if (((num(from.address) ^ num(n.address)) & num(n.netmask)) !== 0) return log(`ignored a call from outside this network: ${from.address}`);
    if (from.port !== phonePort) log(`note: the call came from port ${from.port}, not ${phonePort}`);
    if (!c.n || handled.includes(c.n)) return;
    if (!(c.port > 0 && c.port < 65536)) return log(`ignored a call with port ${c.port}`);
    if (dialing >= 4) return log('too many dials at once, ignored a call');
    handled.push(c.n); if (handled.length > 64) handled.shift();
    dial(from.address, c.port, c.n);
  }

  function dial(host, port, n) {
    dialing++;
    log(`dialling ${host}:${port}${n ? '' : ' (by address)'}`);
    const s = net.connect({ host, port });
    let dialled = false;
    const done = () => { clearTimeout(timer); if (!dialled) { dialled = true; dialing--; } };
    const timer = setTimeout(() => { log(`no answer from ${host}:${port}`); done(); s.destroy(); }, 4000);
    s.once('error', (e) => { if (!dialled) log(`couldn't reach ${host}:${port}: ${e.code}`); done(); });
    s.once('connect', () => { done(); serve(s, n).catch((e) => { log(`handshake failed: ${e.message}`); s.destroy(); o.onClosed?.(e.message); }); });
  }

  // ---- one phone

  async function serve(socket, n) {
    const frames = new P.Frames(socket);
    const { T, code, channel } = await P.laptopHandshake(frames, me, n, { commit: o['wrong-commit'] });
    log(`secure link up with ${socket.remoteAddress}, code ${code}`);
    o.onCode?.(code);
    const link = { frames, channel, T, code, heard: Date.now(), authed: false, slidesSent: null, id: null, name: 'a phone' };
    links.add(link);
    frames.onClosed = (why) => { links.delete(link); clearTimeout(link.timer); log(`link with ${link.name} closed: ${why}`); o.onClosed?.(why); };
    channel.start((m) => { link.heard = Date.now(); if (m) onMessage(link, m); });
    if (o['drop-after']) setTimeout(() => { if (!frames.closed) { log('dropping the link on purpose'); frames.close('dropped on purpose'); } }, o['drop-after'] * 1000);
  }

  function auth(link, what, extra = {}) {
    log(`${link.name}: ${what}${what === 'pending' ? `. Check the phone shows ${link.code}` : ''}`);
    o.onAuth?.(what);
    link.channel.json({ t: 'auth', state: what, laptop: me.name, color: me.color, pc: me.pc, ...extra });
  }

  function sendView(link) {
    const key = deck.view(false).slidesKey, first = link.slidesSent !== key;
    link.slidesSent = key;
    link.channel.json(deck.view(first));
  }

  function accept(link, extra) {
    link.authed = true;
    auth(link, 'ok', extra);
    sendView(link);
    if (o['tamper-frame']) setTimeout(() => {
      const f = P.seal(link.channel.sendKey, link.channel.sent++, Buffer.from('\x01{"t":"ping"}'));
      f[3] ^= 1; link.frames.write(f); log('sent a tampered frame');
    }, 300);
    if (o['huge-frame']) setTimeout(() => {
      const h = Buffer.alloc(4); h.writeUInt32BE(P.OPEN_MAX + 1);
      if (!link.frames.closed) link.frames.socket.write(h); log('sent an oversized frame');
    }, 300);
  }

  function onHello(link, m) {
    if (!m.id) return;
    for (const l of [...links]) if (l !== link && l.id === m.id) l.frames.close('the same phone connected again');
    link.id = m.id; link.name = m.name || 'A phone'; link.slidesSent = null;
    const rec = (state.phones[m.id] ||= {});
    Object.assign(rec, { name: link.name, device: m.device });
    const key = rec.key && Buffer.from(rec.key, 'base64');
    const good = !!(key && m.proof && P.same(P.proof(key, 'phone', link.T), Buffer.from(m.proof, 'base64')));
    log(`hello from ${link.name} (${m.device || 'unknown device'}), proof: ${m.proof ? (good ? 'good' : 'WRONG') : 'none'}`);
    if (rec.blocked) return auth(link, 'denied');
    if (o['no-proof']) return accept(link, {});
    if (o['bad-proof']) return accept(link, { proof: crypto.randomBytes(32).toString('base64') });
    if (good && rec.allowed) return accept(link, { proof: P.proof(key, 'laptop', link.T).toString('base64') });
    auth(link, 'pending');
    if (o['never-allow']) return;
    link.timer = setTimeout(() => {
      if (o.block) { Object.assign(rec, { blocked: true, allowed: false }); delete rec.key; save(); return auth(link, 'denied'); }
      rec.allowed = true; rec.key = crypto.randomBytes(32).toString('base64'); save();
      accept(link, { key: rec.key });
    }, (o['allow-after'] === undefined ? 1 : +o['allow-after']) * 1000);
  }

  function onMessage(link, m) {
    if (m.t === 'hello') return onHello(link, m);
    if (m.t === 'ping') { if (o.verbose) log(`<- ping from ${link.name}`); return; }
    if (m.t === 'cmd') {
      log(`<- ${m.cmd}${m.slide != null ? ` slide ${m.slide}` : ''}${m.source ? ` ${m.source}` : ''} (rid ${m.rid})`);
      if (!link.authed) return link.channel.json({ t: 'res', rid: m.rid, error: 'Click Allow on the laptop first.' });
      const error = deck.run(m.cmd, m.slide, m.source);
      for (const l of links) if (l.authed) sendView(l);
      return link.channel.json({ t: 'res', rid: m.rid, error });
    }
    if (m.t === 'thumb' && link.authed) {
      const key = Buffer.from(m.key || ''), jpeg = m.key === DECK_KEY && SLIDES[m.slide] ? slidePicture(m.slide + 1, SLIDES[m.slide][3]) : Buffer.alloc(0);
      log(`<- picture of slide ${m.slide}: ${jpeg.length} bytes`);
      return link.channel.picture(Buffer.concat([Buffer.from([m.slide >> 8, m.slide & 255, key.length]), key, jpeg]));
    }
    log(`<- unknown message: ${JSON.stringify(m).slice(0, 200)}`);
  }

  const timers = [setInterval(() => {
    for (const l of [...links]) {
      if (l.id && !o['no-ping']) l.channel.json({ t: 'ping' });
      if (Date.now() - l.heard > 20000) l.frames.close('nothing heard from the phone for 20 s');
    }
  }, 3000)];
  if (!o['no-announce']) { announce(); timers.push(setInterval(announce, o.every || 2000)); }
  if (o.dial) { const [h, p] = o.dial.split(':'); dial(h, +(p || phonePort), null); }

  return {
    me, dial,
    stop() {
      timers.forEach(clearInterval);
      for (const l of [...links]) l.frames.close('laptop stopped');
      for (const s of sockets.values()) try { s.close(); } catch {}
      sockets.clear();
    },
  };
}

module.exports = { startLaptop };

if (require.main === module) {
  const o = P.args(process.argv.slice(2), {
    name: null, color: null, pc: null, state: null, 'allow-after': null, block: true, 'never-allow': true, keys: true, note: null, 'drop-after': null, dial: null, 'phone-port': null,
    'wrong-commit': true, 'bad-proof': true, 'no-proof': true, 'tamper-frame': true, 'huge-frame': true, 'no-ping': true, 'no-announce': true, loopback: true, seconds: null, verbose: true,
  });
  const laptop = startLaptop(o);
  console.log(`Pretend laptop "${laptop.me.name}" (id ${laptop.me.id}). Ctrl+C to stop.`);
  const quit = () => { laptop.stop(); process.exit(0); };
  process.on('SIGINT', quit); process.on('SIGTERM', quit);
  if (o.seconds) setTimeout(quit, o.seconds * 1000);
}
