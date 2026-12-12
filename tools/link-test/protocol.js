// The Wi-Fi link of docs/specs/wifi-link.md: framing, handshake maths and the encrypted channel.
// Written from the spec, not from the apps, so a mistake in an app can't hide here too.
const crypto = require('node:crypto');

const PORT = 41235;
const HANDSHAKE_MAX = 8 * 1024, OPEN_MAX = 4 * 1024 * 1024;
const JSON_KIND = 1, PICTURE_KIND = 2;

const sha256 = (...parts) => { const h = crypto.createHash('sha256'); for (const p of parts) h.update(p); return h.digest(); };
const hmac = (key, ...parts) => { const h = crypto.createHmac('sha256', key); for (const p of parts) h.update(p); return h.digest(); };
const same = (a, b) => a.length === b.length && crypto.timingSafeEqual(a, b);

function newKeys() {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'P-256' });
  return { privateKey, pub: publicKey.export({ type: 'spki', format: 'der' }) };
}

function sharedSecret(privateKey, peerPub) {
  const publicKey = crypto.createPublicKey({ key: peerPub, type: 'spki', format: 'der' });
  if (publicKey.asymmetricKeyDetails?.namedCurve !== 'prime256v1') throw new Error('the other side sent a key that is not P-256');
  return crypto.diffieHellman({ privateKey, publicKey }); // the raw 32-byte X coordinate
}

const transcript = (b1, b2, b3) => sha256(Buffer.from('puppetier-lan-1'), sha256(b1), sha256(b2), sha256(b3));
const derive = (Z, T, info, n) => Buffer.from(crypto.hkdfSync('sha256', Z, T, Buffer.from(info), n));
const codeOf = (Z, T) => String(derive(Z, T, 'code', 4).readUInt32BE(0) % 10000).padStart(4, '0');
/** who = "phone" or "laptop" */
const proof = (linkKey, who, T) => hmac(linkKey, Buffer.from(who), T);

function nonce(counter) { const n = Buffer.alloc(12); n.writeBigUInt64BE(BigInt(counter), 4); return n; }

function seal(key, counter, plain) {
  const c = crypto.createCipheriv('aes-256-gcm', key, nonce(counter));
  return Buffer.concat([c.update(plain), c.final(), c.getAuthTag()]);
}

function unseal(key, counter, body) {
  if (body.length < 17) throw new Error('frame too short');
  const d = crypto.createDecipheriv('aes-256-gcm', key, nonce(counter));
  d.setAuthTag(body.subarray(body.length - 16));
  return Buffer.concat([d.update(body.subarray(0, body.length - 16)), d.final()]);
}

/** Length-prefixed frames over a TCP socket. read() waits for the next one; once onFrame is set, it gets them all. */
class Frames {
  constructor(socket) {
    this.socket = socket; this.max = HANDSHAKE_MAX;
    this.chunks = Buffer.alloc(0); this.waiting = null; this.onFrame = null;
    this.closed = null; this.onClosed = null;
    socket.setNoDelay(true);
    socket.on('data', (d) => { this.chunks = this.chunks.length ? Buffer.concat([this.chunks, d]) : d; this.pump(); });
    socket.on('error', (e) => this.close(e.code || e.message));
    socket.on('close', () => this.close('the other side hung up'));
    socket.on('end', () => this.close('the other side hung up'));
  }

  // One frame at a time: the limit and the reader can change between two frames that arrive together.
  pump() {
    while (!this.closed && (this.onFrame || this.waiting) && this.chunks.length >= 4) {
      const n = this.chunks.readUInt32BE(0);
      if (n > this.max) return this.close(`frame of ${n} bytes is over the ${this.max} limit`);
      if (this.chunks.length < 4 + n) return;
      const body = Buffer.from(this.chunks.subarray(4, 4 + n));
      this.chunks = this.chunks.subarray(4 + n);
      if (this.waiting) {
        const w = this.waiting; this.waiting = null; clearTimeout(w.timer);
        w.resolve(body);
        return;
      }
      this.onFrame(body);
    }
  }

  read(ms, what) {
    return new Promise((resolve, reject) => {
      if (this.closed) return reject(new Error(this.closed));
      const timer = setTimeout(() => { this.waiting = null; reject(new Error(`no ${what} within ${ms / 1000} s`)); }, ms);
      this.waiting = { resolve, reject, timer };
      this.pump();
    });
  }

  write(body) {
    if (this.closed) return false;
    const head = Buffer.alloc(4); head.writeUInt32BE(body.length);
    this.socket.write(Buffer.concat([head, body]));
    return true;
  }

  close(why) {
    if (this.closed) return;
    this.closed = why || 'closed';
    this.socket.destroy();
    if (this.waiting) { clearTimeout(this.waiting.timer); this.waiting.reject(new Error(this.closed)); this.waiting = null; }
    this.onClosed?.(this.closed);
  }
}

/** The encrypted part. start(onMessage): called with (json, null) or (null, pictureBytes). */
class Channel {
  constructor(frames, sendKey, receiveKey) { Object.assign(this, { frames, sendKey, receiveKey, sent: 0, received: 0 }); }

  start(onMessage) {
    this.frames.max = OPEN_MAX;
    this.frames.onFrame = (body) => {
      let plain;
      try { plain = unseal(this.receiveKey, this.received, body); } catch { return this.frames.close("a frame didn't decrypt"); }
      this.received++;
      if (plain[0] === JSON_KIND) {
        let o; try { o = JSON.parse(plain.subarray(1).toString('utf8')); } catch { return this.frames.close('bad JSON inside an encrypted frame'); }
        onMessage(o, null);
      } else if (plain[0] === PICTURE_KIND) onMessage(null, plain.subarray(1));
    };
    this.frames.pump();
  }

  sendRaw(plain) { this.lastFrame = seal(this.sendKey, this.sent++, plain); return this.frames.write(this.lastFrame); }
  json(o) { return this.sendRaw(Buffer.concat([Buffer.from([JSON_KIND]), Buffer.from(JSON.stringify(o))])); }
  picture(payload) { return this.sendRaw(Buffer.concat([Buffer.from([PICTURE_KIND]), payload])); }
}

function parse(body, t) {
  let o; try { o = JSON.parse(body.toString('utf8')); } catch { throw new Error(`${t} isn't JSON`); }
  if (o.t !== t) throw new Error(`expected ${t}, got ${o.t}`);
  return o;
}

/** Laptop side of the handshake (it opened the connection). tamper.commit: promise the wrong key on purpose. */
async function laptopHandshake(frames, me, n, tamper = {}) {
  const mine = newKeys();
  const commit = tamper.commit ? sha256(crypto.randomBytes(8)) : sha256(mine.pub);
  const b1 = Buffer.from(JSON.stringify({ app: 'pptier', v: 1, t: 'lan1', id: me.id, name: me.name, color: me.color, pc: me.pc, n, commit: commit.toString('base64') }));
  frames.write(b1);
  const b2 = await frames.read(n == null ? 60000 : 10000, 'answer from the phone (lan2)');
  const peer = Buffer.from(parse(b2, 'lan2').pub || '', 'base64');
  const b3 = Buffer.from(JSON.stringify({ t: 'lan3', pub: mine.pub.toString('base64') }));
  const T = transcript(b1, b2, b3), Z = sharedSecret(mine.privateKey, peer);
  frames.write(b3);
  return { T, code: codeOf(Z, T), channel: new Channel(frames, derive(Z, T, 'laptop>phone', 32), derive(Z, T, 'phone>laptop', 32)) };
}

/** Phone side. approve(lan1) is awaited before answering: the presenter's tap for "connect by address". */
async function phoneHandshake(frames, approve) {
  const b1 = await frames.read(10000, 'first message from the laptop (lan1)');
  const one = parse(b1, 'lan1');
  if (one.app !== 'pptier') throw new Error('not PuppeTier');
  await approve(one);
  const mine = newKeys();
  const b2 = Buffer.from(JSON.stringify({ t: 'lan2', v: 1, pub: mine.pub.toString('base64') }));
  frames.write(b2);
  const b3 = await frames.read(10000, "key from the laptop (lan3)");
  const peer = Buffer.from(parse(b3, 'lan3').pub || '', 'base64');
  if (!same(sha256(peer), Buffer.from(one.commit || '', 'base64'))) throw new Error("the laptop's key doesn't match what it promised (commit)");
  const T = transcript(b1, b2, b3), Z = sharedSecret(mine.privateKey, peer);
  return { laptop: one, T, code: codeOf(Z, T), channel: new Channel(frames, derive(Z, T, 'phone>laptop', 32), derive(Z, T, 'laptop>phone', 32)) };
}

/** Command line options: `known` maps each name to true (a switch) or null (takes a value). */
function args(argv, known) {
  const o = {};
  for (let i = 0; i < argv.length; i++) {
    const k = argv[i].replace(/^--/, '');
    if (k === argv[i] || !(k in known)) { console.error(`Unknown option ${argv[i]}. Options: ${Object.keys(known).map((f) => '--' + f).join(' ')}`); process.exit(2); }
    if (known[k] === true) { o[k] = true; continue; }
    o[k] = argv[++i];
    if (o[k] === undefined) { console.error(`--${k} needs a value`); process.exit(2); }
  }
  return o;
}

module.exports = { PORT, HANDSHAKE_MAX, OPEN_MAX, JSON_KIND, PICTURE_KIND, sha256, hmac, same, newKeys, sharedSecret, transcript, derive, codeOf, proof, seal, unseal, Frames, Channel, laptopHandshake, phoneHandshake, args };
