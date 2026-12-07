const $ = (s) => document.querySelector(s);
const D = DeckLogic;
const PIN_KEY = 'pptier-pin';

// A ?k=1234 link (printed by the server) stores the PIN so it is never typed again.
const params = new URLSearchParams(location.search);
if (params.get('k')) {
  localStorage.setItem(PIN_KEY, params.get('k'));
  history.replaceState(null, '', location.pathname);
}
let pin = localStorage.getItem(PIN_KEY) || '';

let deck = null, state = null, offset = 0, online = false, stages = 0;
let picked = null; // slide index being previewed
let lastTap = 0;

// ---------- commands ----------
async function send(cmd, extra = {}) {
  try {
    const r = await fetch('/api/cmd', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ cmd, pin, ...extra }),
    });
    if (r.status === 401) showPin('That PIN didn’t work. Check the laptop’s terminal.');
    return r.ok;
  } catch {
    setOnline(false);
    return false;
  }
}

function buzz(ms = 12) { if (navigator.vibrate) navigator.vibrate(ms); }

function press(btn, cmd) {
  const now = Date.now();
  if (now - lastTap < 140) return; // swallow accidental double taps
  lastTap = now;
  buzz();
  btn.classList.add('pressed');
  setTimeout(() => btn.classList.remove('pressed'), 120);
  send(cmd);
  wakeUp();
}

$('#next').addEventListener('pointerdown', (e) => { e.preventDefault(); press(e.currentTarget, 'next'); });
$('#back').addEventListener('pointerdown', (e) => { e.preventDefault(); press(e.currentTarget, 'back'); });
$('#blankBtn').addEventListener('click', () => { buzz(); send('blank'); });
$('#resetBtn').addEventListener('click', () => { if (confirm('Go back to slide 1 and restart the timer?')) send('reset'); });
$('#timer').addEventListener('click', () => { if (confirm('Restart the talk timer?')) send('timer'); });
$('#fsBtn').addEventListener('click', () => {
  document.fullscreenElement ? document.exitFullscreen() : document.documentElement.requestFullscreen().catch(() => {});
});

// Bluetooth keyboards / clickers paired to the phone
addEventListener('keydown', (e) => {
  if (e.target.tagName === 'INPUT') return;
  if (['ArrowRight', 'PageDown', ' ', 'Enter'].includes(e.key)) { press($('#next'), 'next'); e.preventDefault(); }
  if (['ArrowLeft', 'PageUp'].includes(e.key)) { press($('#back'), 'back'); e.preventDefault(); }
});

// ---------- realtime ----------
let es = null;
function connect() {
  if (es) es.close();
  es = new EventSource('/api/events?role=remote&k=' + encodeURIComponent(pin));
  es.onopen = () => setOnline(true);
  es.onerror = () => setOnline(false); // EventSource retries by itself
  es.addEventListener('hello', (e) => {
    const d = JSON.parse(e.data);
    deck = d.deck; state = d.state; offset = d.now - Date.now();
    buildStrip(); render();
  });
  es.addEventListener('state', (e) => {
    const d = JSON.parse(e.data);
    const changedSlide = !state || state.slide !== d.state.slide;
    state = d.state; offset = d.now - Date.now();
    render(changedSlide);
  });
  es.addEventListener('deck', (e) => { deck = JSON.parse(e.data); buildStrip(); render(true); });
  es.addEventListener('presence', (e) => { stages = JSON.parse(e.data).stages; renderConn(); });
}

function setOnline(v) { online = v; renderConn(); }

function renderConn() {
  const pill = $('#conn');
  $('#dot').classList.toggle('ok', online);
  if (!online) { pill.textContent = 'Reconnecting…'; pill.className = 'pill bad'; }
  else if (!stages) { pill.textContent = 'Slides screen not open'; pill.className = 'pill warn'; }
  else { pill.textContent = 'Connected to the slides'; pill.className = 'pill ok'; }
}

// ---------- rendering ----------
function render(slideChanged = true) {
  if (!deck || !state) return;
  const s = deck.slides[state.slide];
  const total = D.stepsOf(s) - 1;
  $('#count').textContent = `${state.slide + 1} / ${deck.slides.length}`;
  $('#onNow').textContent = state.step > 0 ? `${D.titleOf(s)} · ${D.stepLabel(s, state.step)}` : D.titleOf(s);
  $('#nextShows').textContent = state.blank ? 'Un-blank the screen' : D.nextPress(deck, state.slide, state.step);
  $('#dots').innerHTML = Array.from({ length: total }, (_, i) => `<i class="${i < state.step ? 'done' : ''}"></i>`).join('');
  $('#progress').textContent = total ? `This slide: ${state.step} of ${total} presses done` : 'No builds on this slide';
  $('#blankBtn').classList.toggle('on', !!state.blank);
  $('#blankBtn').textContent = state.blank ? 'Unblank' : 'Blank';
  const notes = $('#notes');
  notes.hidden = !s.notes;
  notes.textContent = s.notes || '';

  document.querySelectorAll('.th').forEach((t) => t.classList.toggle('current', +t.dataset.i === state.slide));
  if (slideChanged) {
    const cur = document.querySelector(`.th[data-i="${state.slide}"]`);
    if (cur) cur.scrollIntoView({ behavior: 'smooth', inline: 'center', block: 'nearest' });
  }
  renderConn();
}

function miniSlide(s, width) {
  const wrap = document.createElement('div');
  wrap.className = 'mini';
  wrap.innerHTML = D.render(s);
  D.applyStep(wrap, D.stepsOf(s) - 1); // thumbnails show the fully built slide
  wrap.style.transform = `scale(${width / 1920})`;
  return wrap;
}

function buildStrip() {
  applyTheme();
  const strip = $('#strip');
  strip.innerHTML = '';
  deck.slides.forEach((s, i) => {
    const b = document.createElement('button');
    b.className = 'th';
    b.dataset.i = i;
    strip.appendChild(b);
    b.appendChild(miniSlide(s, b.clientWidth || 128));
    b.insertAdjacentHTML('beforeend', `<span class="num">${i + 1}</span>`);
    b.addEventListener('click', () => onThumb(i));
  });
  measureStrip();
}

function applyTheme() {
  for (const [k, v] of Object.entries(deck.theme || {})) document.documentElement.style.setProperty('--' + k, v);
}

// tap once to preview, tap the same slide again to show it to everyone
function onThumb(i) {
  buzz(8);
  if (picked === i) return goPicked();
  picked = i;
  const s = deck.slides[i];
  $('#pvLabel').textContent = `Preview · slide ${i + 1} of ${deck.slides.length}`;
  const frame = $('#pvFrame');
  $('#preview').hidden = false;
  frame.innerHTML = '';
  frame.appendChild(miniSlide(s, frame.clientWidth));
  document.querySelectorAll('.th').forEach((t) => t.classList.toggle('picked', +t.dataset.i === i));
}
function closePreview() {
  picked = null;
  $('#preview').hidden = true;
  document.querySelectorAll('.th.picked').forEach((t) => t.classList.remove('picked'));
}
function goPicked() {
  const i = picked;
  closePreview();
  buzz(25);
  send('goto', { slide: i });
}
$('#pvGo').addEventListener('click', goPicked);
$('#pvCancel').addEventListener('click', closePreview);

function measureStrip() {
  const h = $('.stripwrap').getBoundingClientRect().height;
  document.documentElement.style.setProperty('--strip-h', `${h + 14}px`);
}
addEventListener('resize', () => {
  if (!deck) return;
  buildStrip();
  render();
  if (picked != null) { const i = picked; picked = null; onThumb(i); }
});

// talk timer + clock
setInterval(() => {
  if (!state) return;
  const ms = state.startedAt ? Date.now() + offset - state.startedAt : 0;
  const t = Math.max(0, Math.floor(ms / 1000));
  const h = Math.floor(t / 3600), m = Math.floor((t % 3600) / 60), sec = String(t % 60).padStart(2, '0');
  $('#timer').textContent = h ? `${h}:${String(m).padStart(2, '0')}:${sec}` : `${m}:${sec}`;
  $('#clock').textContent = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
}, 500);

// ---------- keep the phone screen on ----------
let lock = null;
async function wakeUp() {
  try {
    if ('wakeLock' in navigator) {
      if (!lock) { lock = await navigator.wakeLock.request('screen'); lock.addEventListener('release', () => (lock = null)); }
      return;
    }
  } catch {}
  // Over plain http on a LAN the Wake Lock API is unavailable; a muted looping video keeps Android awake instead.
  const v = $('#keepAwake');
  if (v.paused) v.play().catch(() => {});
}
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') wakeUp(); });
document.addEventListener('pointerdown', wakeUp, { once: true });

// ---------- PIN ----------
function showPin(msg = '') {
  $('#pinScreen').hidden = false;
  $('#pinErr').textContent = msg;
  $('#pinInput').value = '';
  setTimeout(() => $('#pinInput').focus(), 50);
}
$('#pinForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  pin = $('#pinInput').value.trim();
  if (await send('ping')) {
    localStorage.setItem(PIN_KEY, pin);
    $('#pinScreen').hidden = true;
    connect();
  }
});

// ---------- start ----------
send('ping').then((ok) => { if (ok) connect(); }); // shows the PIN screen if needed
