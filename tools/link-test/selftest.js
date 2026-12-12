// The pretend phone against the pretend laptop, on this computer only.   node selftest.js [--verbose]
const fs = require('node:fs'), path = require('node:path'), crypto = require('node:crypto');
const P = require('./protocol.js');
const { startLaptop } = require('./fake-laptop.js'), { runPhone } = require('./fake-phone.js');

const verbose = process.argv.includes('--verbose');
const PORT = 42235; // not the real port, so a running PuppeTier is left alone
const dir = fs.mkdtempSync(path.join(__dirname, '.selftest-'));
const files = { phone: path.join(dir, 'phone.json'), laptop: path.join(dir, 'laptop.json') };
const forget = () => { for (const f of Object.values(files)) fs.rmSync(f, { force: true }); };
let failed = 0;

/** One phone run against one laptop. `dialAfter`: the laptop connects by address after that many ms. */
async function run({ dialAfter, ...laptopOpts }, phoneOpts) {
  const r = { laptopCodes: [], laptopAuth: [], laptopClosed: [], error: null };
  const say = (who) => (t) => verbose && console.log(`   ${who} ${t}`);
  const laptop = startLaptop({
    loopback: true, every: 300, 'phone-port': PORT, 'allow-after': 0.2, state: files.laptop, log: say('laptop'),
    onCode: (c) => r.laptopCodes.push(c), onAuth: (s) => r.laptopAuth.push(s), onClosed: (w) => r.laptopClosed.push(w), ...laptopOpts,
  });
  if (dialAfter) setTimeout(() => laptop.dial('127.0.0.1', PORT, null), dialAfter);
  try { r.phone = await runPhone({ loopback: true, port: PORT, find: 5, patience: 5, state: files.phone, log: say('phone '), ...phoneOpts }); } catch (e) { r.error = e.message; }
  await new Promise((ok) => setTimeout(ok, 100));
  laptop.stop();
  return r;
}

async function test(name, body) {
  if (verbose) console.log(`-- ${name}`);
  let why; try { why = await body(); } catch (e) { why = e.stack; }
  if (why) failed++;
  console.log(why ? `FAIL  ${name}: ${why}` : `PASS  ${name}`);
}
/** The first check that isn't true, or undefined. */
const need = (...checks) => checks.find(([ok]) => !ok)?.[1];

(async () => {
  await test('first time: asked once, both show the same code, a whole talk works', async () => {
    const r = await run({}, { do: 'wait:view,expect:slides=6,start,expect:ready=true,next,next,expect:slide=3,next,expect:step=1,thumbs,goto:4,blank,expect:blank=true,blank,back,reset,timer,stop,expect:ready=false' });
    return r.error || need([r.phone.code === r.laptopCodes[0], `codes differ: ${r.phone.code} / ${r.laptopCodes[0]}`], [/^\d{4}$/.test(r.phone.code), 'the code is not 4 digits'], [r.phone.states.join() === 'pending,ok', `auth was ${r.phone.states}`]);
  });
  await test('second time: proof accepted, no question', async () => {
    const r = await run({}, { do: 'wait:view,start' });
    return r.error || need([r.phone.states.join() === 'ok', `auth was ${r.phone.states}`]);
  });
  await test('wrong proof: the laptop asks again', async () => {
    const r = await run({ 'never-allow': true }, { 'bad-proof': true, patience: 1 });
    return need([r.laptopAuth.join() === 'pending', `auth was ${r.laptopAuth}`], [/nobody clicked/.test(r.error), `unexpected: ${r.error}`]);
  });
  await test('the link drops mid-talk: reconnects without a question', async () => {
    const r = await run({ 'drop-after': 1 }, { reconnect: true, do: 'wait:view,start,next,wait:1.2,next,expect:slide=3' });
    return r.error || need([r.phone.reconnects >= 1, 'it never reconnected'], [!r.laptopAuth.includes('pending'), 'the laptop asked again']);
  });
  await test('tampered frame from the laptop: the phone hangs up', async () => {
    const r = await run({ 'tamper-frame': true }, { do: 'wait:view,wait:close' });
    return r.error || need([r.laptopClosed.length, 'still open']);
  });
  await test('oversized frame from the laptop: the phone hangs up', async () => {
    const r = await run({ 'huge-frame': true }, { do: 'wait:view,wait:close' });
    return r.error || need([r.laptopClosed.length, 'still open']);
  });
  for (const [flag, name] of [['garbage', 'garbage'], ['huge-frame', 'an oversized frame'], ['replay-frame', 'a repeated frame']])
    await test(`${name} from the phone: the laptop hangs up`, async () => (await run({}, { [flag]: true })).error);
  for (const [flag, name] of [['bad-proof', 'a fake proof'], ['no-proof', 'no proof at all']])
    await test(`laptop says ok with ${name}: the phone hangs up`, async () => {
      const r = await run({ [flag]: true }, {});
      return need([/without proving/.test(r.error), `unexpected: ${r.error}`]);
    });
  await test("laptop's key doesn't match its commit: the phone hangs up", async () => {
    const r = await run({ 'wrong-commit': true }, {});
    return need([/commit/.test(r.error), `unexpected: ${r.error}`]);
  });
  await test('connect by address', async () => (await run({ 'no-announce': true, dialAfter: 400 }, { 'wait-dial': true, tap: 0.3 })).error);
  forget();
  await test('Block: denied, and denied again without asking', async () => {
    const a = await run({ block: true }, {}), b = await run({}, {});
    return need([a.laptopAuth.join() === 'pending,denied', `first: ${a.laptopAuth}`], [b.laptopAuth.join() === 'denied', `second: ${b.laptopAuth}`], [/denied/.test(b.error), `unexpected: ${b.error}`]);
  });
  forget();
  await test('keys mode with a browser in front: Start explains itself', async () => {
    const r = await run({ keys: true }, { lenient: true, do: 'wait:view,expect:source=keys,expect:canStart=false,next,start' });
    return r.error || need([/start the slideshow on the laptop/.test(r.phone.lastError), `said: ${r.phone.lastError}`]);
  });
  await test('vectors.json round trip', () => {
    writeVectors();
    const v = JSON.parse(fs.readFileSync(path.join(__dirname, 'vectors.json'))), b = (x) => Buffer.from(x, 'hex');
    const Z = P.sharedSecret(crypto.createPrivateKey({ key: b(v.phone.pkcs8), type: 'pkcs8', format: 'der' }), b(v.laptop.spki));
    const f = v.frames.laptopToPhone1;
    return need([Z.toString('hex') === v.Z, 'Z differs'], [P.unseal(b(v.keyLaptopToPhone), f.counter, b(f.body)).toString('hex') === f.plain, 'frame differs']);
  });
  fs.rmSync(dir, { recursive: true, force: true });
  console.log(failed ? `\n${failed} FAILED` : '\nAll passed');
  process.exit(failed ? 1 : 0);
})();

/** Fixed keys in, every derived value out, so another implementation can be checked step by step. Always the same file. */
function writeVectors() {
  const keyFrom = (label) => { // a fixed P-256 key made from a label: for tests only
    const ecdh = crypto.createECDH('prime256v1'); ecdh.setPrivateKey(P.sha256(Buffer.from(label)));
    const pub = ecdh.getPublicKey(), b64 = (x) => x.toString('base64url');
    const privateKey = crypto.createPrivateKey({ format: 'jwk', key: { kty: 'EC', crv: 'P-256', d: b64(P.sha256(Buffer.from(label))), x: b64(pub.subarray(1, 33)), y: b64(pub.subarray(33)) } });
    return { privateKey, spki: crypto.createPublicKey(privateKey).export({ type: 'spki', format: 'der' }), pkcs8: privateKey.export({ type: 'pkcs8', format: 'der' }) };
  };
  const L = keyFrom('puppetier test laptop'), Ph = keyFrom('puppetier test phone'), linkKey = P.sha256(Buffer.from('puppetier test link key'));
  const b1 = JSON.stringify({ app: 'pptier', v: 1, t: 'lan1', id: '0011223344556677', name: 'Orange Guava', color: '#FF8F1F', pc: 'REIN', n: '8899aabbccddeeff', commit: P.sha256(L.spki).toString('base64') });
  const b2 = JSON.stringify({ t: 'lan2', v: 1, pub: Ph.spki.toString('base64') }), b3 = JSON.stringify({ t: 'lan3', pub: L.spki.toString('base64') });
  const T = P.transcript(Buffer.from(b1), Buffer.from(b2), Buffer.from(b3)), Z = P.sharedSecret(L.privateKey, Ph.spki);
  const toLaptop = P.derive(Z, T, 'phone>laptop', 32), toPhone = P.derive(Z, T, 'laptop>phone', 32), hex = (x) => x.toString('hex');
  const frame = (key, counter) => { const plain = Buffer.from('\x01{"t":"ping"}'); return { counter, plain: hex(plain), body: hex(P.seal(key, counter, plain)) }; };
  fs.writeFileSync(path.join(__dirname, 'vectors.json'), JSON.stringify({
    about: 'Fixed test keys for docs/specs/wifi-link.md. Hex, except body1..3 (the exact text sent) and code. Never use these keys for anything real.',
    laptop: { spki: hex(L.spki), pkcs8: hex(L.pkcs8) }, phone: { spki: hex(Ph.spki), pkcs8: hex(Ph.pkcs8) },
    body1: b1, body2: b2, body3: b3, T: hex(T), Z: hex(Z), keyPhoneToLaptop: hex(toLaptop), keyLaptopToPhone: hex(toPhone),
    codeBytes: hex(P.derive(Z, T, 'code', 4)), code: P.codeOf(Z, T),
    linkKey: hex(linkKey), proofPhone: hex(P.proof(linkKey, 'phone', T)), proofLaptop: hex(P.proof(linkKey, 'laptop', T)),
    frames: { phoneToLaptop0: frame(toLaptop, 0), laptopToPhone0: frame(toPhone, 0), laptopToPhone1: frame(toPhone, 1) },
  }, null, 2) + '\n');
}
