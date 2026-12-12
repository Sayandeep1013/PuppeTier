// Pretends to be the PuppeTier phone app on the Wi-Fi link, so the laptop app can be tested without a phone.
//   node fake-phone.js --state phone.json --do "wait:view,start,next,thumb:1,goto:3,stop"        See README.md.
const net = require('node:net'), dgram = require('node:dgram'), fs = require('node:fs'), crypto = require('node:crypto');
const P = require('./protocol.js');

const stamp = () => new Date().toISOString().slice(11, 23);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
function within(promise, ms, what) {
  let timer;
  const late = new Promise((_, no) => { timer = setTimeout(() => no(new Error(`${what} (waited ${ms / 1000} s)`)), ms); });
  return Promise.race([promise, late]).finally(() => clearTimeout(timer));
}
function deferred() { const d = {}; d.promise = new Promise((resolve, reject) => Object.assign(d, { resolve, reject })); d.promise.catch(() => {}); return d; }

/** Runs the pretend phone until its script ends. Resolves to a summary; rejects with the reason when something failed. */
async function runPhone(o = {}) {
  const log = o.log || ((t) => console.log(`${stamp()} ${t}`));
  const state = o.state && fs.existsSync(o.state) ? JSON.parse(fs.readFileSync(o.state, 'utf8')) : {};
  state.id ||= crypto.randomUUID();
  state.name = o.name || state.name || 'Green Radish';
  state.keys ||= {};
  const save = () => { if (o.state) fs.writeFileSync(o.state, JSON.stringify(state, null, 2)); };
  save();

  const port = +(o.port || P.PORT), bindTo = o.loopback ? '127.0.0.1' : '0.0.0.0';
  const seen = new Map(), sum = { states: [], code: null, views: 0, pings: 0, times: [], reconnects: 0 };
  let call = null, session = null, arrived = null, onSeen = null, tcpPort = port;

  // ---- hearing laptops, and asking one to call

  const udp = dgram.createSocket({ type: 'udp4', reuseAddr: true });
  const ring = () => {
    const l = call && !call.answered && seen.get(call.id);
    if (l) udp.send(JSON.stringify({ app: 'pptier', v: 1, t: 'call', id: call.id, port: tcpPort, n: call.n }), l.from.port, l.from.address);
  };
  udp.on('message', (m, from) => {
    let h; try { h = JSON.parse(m); } catch { return; }
    if (h.app !== 'pptier' || h.t !== 'here') return;
    if (!seen.has(h.id)) log(`laptop nearby: "${h.name}" (${h.pc}) id ${h.id} at ${from.address}:${from.port}`);
    seen.set(h.id, { ...h, from });
    onSeen?.(h);
    if (call?.id === h.id) ring();
  });
  await new Promise((ok, no) => { udp.once('error', no); udp.bind(port, bindTo, ok); });

  const server = net.createServer((socket) => {
    const frames = new P.Frames(socket);
    P.phoneHandshake(frames, async (one) => {
      log(`"${one.name}" (${one.pc}) is calling${one.n ? '' : ' by address'}`);
      if (one.n) {
        if (one.n !== call?.n || one.id !== call.id) throw new Error("a laptop we didn't ask to call");
        call.answered = true;
      } else if (!o['wait-dial']) throw new Error('a laptop dialled by address, but this phone only expects that with --wait-dial');
      else if (o.tap) await sleep(o.tap * 1000);
    }).then((hs) => arrived?.resolve({ frames, ...hs }), (e) => { frames.close(e.message); log(`handshake failed: ${e.message}`); arrived?.reject(e); });
  });
  await new Promise((ok, no) => {
    server.once('error', () => { server.once('error', no); server.listen(0, bindTo, ok); });
    server.listen(port, bindTo, ok);
  });
  tcpPort = server.address().port;
  if (tcpPort !== port) log(`port ${port} is taken, listening on ${tcpPort}`);

  // ---- one link

  async function connect() {
    const t0 = Date.now();
    arrived = deferred();
    if (o['wait-dial']) log(`waiting for a laptop to dial this phone on port ${tcpPort}`);
    else {
      const want = o.call?.toLowerCase(), match = (h) => !want || [h.name, h.id, h.pc].some((x) => (x || '').toLowerCase() === want);
      const target = [...seen.values()].find(match)
        || await within(new Promise((r) => { onSeen = (h) => { if (match(h)) { onSeen = null; r(h); } }; }), (o.find || 15) * 1000, `no laptop ${o.call ? `called "${o.call}" ` : ''}announced itself`);
      call = { id: target.id, n: crypto.randomBytes(8).toString('hex'), answered: false };
      ring();
    }
    const hs = await within(arrived.promise, o['wait-dial'] ? 70000 : 10000, "the laptop didn't dial back");
    log(`secure link up in ${Date.now() - t0} ms, code ${hs.code}`);
    sum.code = hs.code; o.onCode?.(hs.code);

    const saved = state.keys[hs.laptop.id];
    const s = session = { ...hs, key: saved && Buffer.from(saved, 'base64'), rid: 0, replies: new Map(), pictures: new Map(), view: null, slides: [], viewWaiters: [], wasPending: false, closed: null, auth: deferred(), gone: deferred() };
    s.frames.onClosed = (why) => {
      s.closed = why; log(`link closed: ${why}`);
      for (const d of [...s.replies.values(), ...s.pictures.values(), s.auth]) d.reject(new Error(`link closed: ${why}`));
      s.gone.resolve(why);
    };
    s.channel.start((m, pic) => (pic ? onPicture(s, pic) : onMessage(s, m)));
    // Its real id is only for Bluetooth: here every laptop gets its own disguised one.
    const id = crypto.createHash('sha256').update(`puppetier-phone|${state.id}|${hs.laptop.id}`).digest('hex').slice(0, 32);
    const hello = { t: 'hello', id, name: state.name, device: 'Pretend Phone' };
    if (s.key || o['bad-proof']) {
      const p = P.proof(s.key || Buffer.alloc(32), 'phone', s.T);
      if (o['bad-proof']) p[0] ^= 1;
      hello.proof = p.toString('base64');
    }
    s.channel.json(hello);
    if (!o.silent) { const t = setInterval(() => s.channel.json({ t: 'ping' }), 5000); s.gone.promise.then(() => clearInterval(t)); }
    await within(s.auth.promise, (o.patience || 90) * 1000, 'nobody clicked Allow or Block');
    return s;
  }

  function onAuth(s, m) {
    sum.states.push(m.state);
    log(`auth: ${m.state}${m.state === 'pending' ? `. Check the laptop shows ${s.code}` : ''}`);
    if (m.state === 'pending') { s.wasPending = true; return; }
    if (m.state === 'denied') return s.auth.reject(new Error('the laptop said no (denied)'));
    const proven = s.key && m.proof && P.same(P.proof(s.key, 'laptop', s.T), Buffer.from(m.proof, 'base64'));
    if (s.wasPending && m.key) {
      s.key = Buffer.from(m.key, 'base64');
      if (s.key.length !== 32) return s.frames.close("the key from the laptop isn't 32 bytes");
      state.keys[s.laptop.id] = m.key; save();
    } else if (!proven) return s.frames.close('the laptop said ok without proving itself');
    s.auth.resolve();
  }

  function onView(s, m) {
    sum.views++;
    if (m.slides) s.slides = m.slides;
    s.view = m;
    const bits = [m.source, m.ready ? 'LIVE' : m.canStart ? 'can start' : 'not ready', m.source === 'keys' ? `app ${m.keys?.app}` : `slide ${m.slide + 1}/${m.total} "${m.title}"`];
    if (m.source === 'keys' && !m.canStart) bits.push('no Start');
    if (m.steps) bits.push(`step ${m.step}/${m.steps}`);
    if (m.blank) bits.push('BLANK');
    if (m.nextLabel) bits.push(`next: ${m.nextLabel}`);
    if (m.hint) bits.push(`hint: ${m.hint}`);
    if (m.note) bits.push(`note: ${m.note}`);
    if (m.notes) bits.push(`notes ${m.notes.length} chars`);
    if (m.slides) bits.push(`${m.slides.length} titles`);
    if (m.startedAt) bits.push(`timer ${Math.round((m.now - m.startedAt) / 1000)} s`);
    log(`view: ${bits.join(' | ')}`);
    s.viewWaiters.splice(0).forEach((f) => f());
  }

  function onMessage(s, m) {
    if (m.t === 'auth') onAuth(s, m);
    else if (m.t === 'view') onView(s, m);
    else if (m.t === 'ping') { sum.pings++; if (o.verbose) log('<- ping'); }
    else if (m.t === 'res') { s.replies.get(m.rid)?.resolve(m.error ?? null); s.replies.delete(m.rid); }
    else log(`unknown message: ${JSON.stringify(m).slice(0, 200)}`);
  }

  function onPicture(s, b) {
    const n = b[2], k = `${b.subarray(3, 3 + n)}#${b.readUInt16BE(0)}`;
    if (!s.pictures.has(k)) return log(`a picture nobody asked for: ${k}`);
    s.pictures.get(k).resolve(Buffer.from(b.subarray(3 + n))); s.pictures.delete(k);
  }

  // ---- the script

  const nextView = (s) => new Promise((r) => s.viewWaiters.push(r));

  async function command(s, cmd, extra = {}) {
    const rid = ++s.rid, t0 = performance.now(), d = deferred();
    s.replies.set(rid, d);
    s.channel.json({ t: 'cmd', rid, cmd, ...extra });
    const error = await within(d.promise, 8000, `no answer to ${cmd}`), ms = Math.round(performance.now() - t0);
    sum.times.push(ms);
    log(`${cmd}${extra.slide != null ? ` ${extra.slide + 1}` : ''}: ${ms} ms${error ? `, laptop says: ${error}` : ''}`);
    if (error) { sum.lastError = error; if (!o.lenient) throw new Error(`${cmd} failed: ${error}`); }
  }

  async function picture(s, n) {
    const key = s.view?.slidesKey ?? '', t0 = performance.now(), d = deferred();
    s.pictures.set(`${key}#${n - 1}`, d);
    s.channel.json({ t: 'thumb', slide: n - 1, key });
    const jpeg = await within(d.promise, 10000, `no picture of slide ${n}`), ok = jpeg[0] === 0xff && jpeg[1] === 0xd8;
    log(`picture of slide ${n}: ${jpeg.length} bytes in ${Math.round(performance.now() - t0)} ms${ok ? '' : ' (not a picture)'}`);
    if (!ok) throw new Error(`slide ${n} has no picture`);
    if (o.save) { fs.mkdirSync(o.save, { recursive: true }); fs.writeFileSync(`${o.save}/slide-${n}.jpg`, jpeg); }
  }

  async function expect(s, arg) {
    const [k, want] = arg.split('='), got = () => String(k === 'slide' ? s.view?.slide + 1 : k === 'slides' ? s.slides.length : s.view?.[k]);
    for (const end = Date.now() + 3000; got() !== want && Date.now() < end;) await Promise.race([nextView(s), sleep(200)]);
    if (got() !== want) throw new Error(`expected ${k}=${want}, it is ${got()}`);
    log(`ok: ${k}=${want}`);
  }

  async function step(s, text) {
    const at = text.indexOf(':'), what = at < 0 ? text : text.slice(0, at), arg = at < 0 ? '' : text.slice(at + 1);
    if (text === 'wait:view') return s.view ? undefined : within(nextView(s), 8000, 'no view arrived');
    if (text === 'wait:close') return within(s.gone.promise, 60000, 'the link stayed open');
    if (what === 'wait') return Promise.race([sleep(+arg * 1000), s.gone.promise]);
    if (what === 'expect') return expect(s, arg);
    if (what === 'thumb') return picture(s, +arg);
    if (what === 'thumbs') { for (let i = 1; i <= s.view.total; i++) await picture(s, i); return; }
    if (what === 'goto') return command(s, 'goto', { slide: +arg - 1 });
    if (what === 'source') return command(s, 'source', { source: arg });
    return command(s, what);
  }

  async function misbehave(s) {
    await sleep(300);
    if (o.garbage) s.frames.write(crypto.randomBytes(200));
    if (o['huge-frame']) { const h = Buffer.alloc(4); h.writeUInt32BE(P.OPEN_MAX + 1); s.frames.socket.write(h); }
    if (o['replay-frame']) { s.channel.json({ t: 'ping' }); s.frames.write(s.channel.lastFrame); }
    log('misbehaved; the laptop should hang up now');
    sum.hungUp = await within(s.gone.promise, 5000, 'the laptop kept the link open after a bad frame');
  }

  async function again() {
    const t0 = Date.now();
    log('reconnecting…');
    for (let tries = 1; ; tries++) {
      try {
        const s = await connect();
        sum.reconnects++; log(`reconnected after ${Date.now() - t0} ms`);
        await step(s, 'wait:view');
        return s;
      } catch (e) { if (tries >= 6) throw e; log(`not yet: ${e.message}`); }
    }
  }

  try {
    let s = await connect();
    if (o.garbage || o['huge-frame'] || o['replay-frame']) { await misbehave(s); return sum; }
    const steps = (o.do || 'wait:view').split(',').map((x) => x.trim()).filter(Boolean);
    for (let i = 0; i < steps.length;) {
      if (s.closed && steps[i] !== 'wait:close') {
        if (!o.reconnect) throw new Error(`link closed: ${s.closed}`);
        s = await again();
      }
      try { await step(s, steps[i]); i++; } catch (e) { if (!(o.reconnect && s.closed)) throw e; } // the link broke mid-step: do that step again
    }
    return sum;
  } finally {
    session?.frames.close('script finished');
    server.close();
    try { udp.close(); } catch {}
  }
}

module.exports = { runPhone };

if (require.main === module) {
  const o = P.args(process.argv.slice(2), {
    list: null, port: null, state: null, name: null, call: null, do: null, find: null, patience: null, tap: null, save: null, lenient: true, reconnect: true, verbose: true,
    'bad-proof': true, garbage: true, 'huge-frame': true, 'replay-frame': true, silent: true, 'wait-dial': true,
  });
  if (o.list) { // only show who is announcing, for N seconds
    const u = dgram.createSocket({ type: 'udp4', reuseAddr: true }), seen = new Set();
    u.on('message', (m, f) => { const k = `${f.address}:${f.port} ${m}`; if (!seen.has(k)) { seen.add(k); console.log(k); } });
    u.bind(+(o.port || P.PORT));
    setTimeout(() => process.exit(seen.size ? 0 : 1), o.list * 1000);
  } else runPhone(o).then((s) => {
    const t = [...s.times].sort((a, b) => a - b);
    console.log(`\nDONE. ${s.views} views, ${s.pings} pings, ${t.length} commands${t.length ? ` (answers: median ${t[t.length >> 1]} ms, slowest ${t[t.length - 1]} ms)` : ''}${s.hungUp ? `. The laptop hung up, as it should: ${s.hungUp}` : ''}`);
    process.exit(0);
  }, (e) => { console.error(`\nFAILED: ${e.message}`); process.exit(1); });
}
