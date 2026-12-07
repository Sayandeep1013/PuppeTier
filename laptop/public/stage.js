const canvas = document.getElementById('canvas');
const connectEl = document.getElementById('connect');
let deck = null, state = null, offset = 0, shownSlide = -1, everConnected = false;

function fit() {
  const s = Math.min(innerWidth / 1920, innerHeight / 1080);
  canvas.style.transform = `translate(-50%, -50%) scale(${s})`;
}
addEventListener('resize', fit);
fit();

function applyTheme() {
  const t = deck.theme || {};
  for (const [k, v] of Object.entries(t)) document.documentElement.style.setProperty('--' + k, v);
}

function draw() {
  if (!deck || !state) return;
  const s = deck.slides[state.slide];
  if (state.slide !== shownSlide) {
    canvas.innerHTML = DeckLogic.render(s);
    const el = canvas.firstElementChild;
    DeckLogic.applyStep(el, state.step);
    el.classList.add('enter');
    shownSlide = state.slide;
  } else {
    DeckLogic.applyStep(canvas, state.step);
  }
  document.body.classList.toggle('blank', !!state.blank);
  document.title = `${state.slide + 1}/${deck.slides.length} · ${DeckLogic.titleOf(s)}`;
}

// countdown ring for poll slides
setInterval(() => {
  const cd = canvas.querySelector('.cd');
  if (!cd || !state) return;
  const total = (deck.slides[state.slide].seconds || 10) * 1000;
  const left = state.pollEndsAt ? Math.max(0, state.pollEndsAt - (Date.now() + offset)) : total;
  cd.querySelector('.cd-num').textContent = Math.ceil(left / 1000);
  cd.style.setProperty('--p', (left / total).toFixed(3));
  cd.classList.toggle('done', left === 0);
}, 100);

// realtime
const es = new EventSource('/api/events?role=stage');
es.addEventListener('hello', (e) => {
  const d = JSON.parse(e.data);
  deck = d.deck; state = d.state; offset = d.now - Date.now(); shownSlide = -1;
  applyTheme(); draw();
});
es.addEventListener('state', (e) => {
  const d = JSON.parse(e.data);
  state = d.state; offset = d.now - Date.now(); draw();
});
es.addEventListener('deck', (e) => { deck = JSON.parse(e.data); shownSlide = -1; applyTheme(); draw(); });
es.addEventListener('presence', (e) => {
  const { remotes } = JSON.parse(e.data);
  const st = document.getElementById('status');
  st.innerHTML = remotes ? `<span class="ok">● ${remotes} remote${remotes > 1 ? 's' : ''} connected</span>` : 'Waiting for a phone…';
  if (remotes && !everConnected) { everConnected = true; setTimeout(() => connectEl.classList.add('hide'), 1500); }
  if (!remotes && !everConnected) connectEl.classList.remove('hide');
});

fetch('/api/info').then((r) => r.json()).then((info) => {
  document.getElementById('urls').innerHTML =
    (info.urls.length ? info.urls : [`http://${info.host}:${info.port}/r`]).map((u) => `<code>${u}</code>`).join('');
  if (info.pin) document.getElementById('pin').textContent = info.pin;
});

// keyboard + presentation clickers (they send arrows / PageUp / PageDown)
const pin = new URLSearchParams(location.search).get('k') || '';
function send(cmd, extra = {}) {
  fetch('/api/cmd', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ cmd, pin, ...extra }) });
}
addEventListener('keydown', (e) => {
  const k = e.key;
  if (['ArrowRight', 'ArrowDown', 'PageDown', ' ', 'Enter'].includes(k)) send('next');
  else if (['ArrowLeft', 'ArrowUp', 'PageUp', 'Backspace'].includes(k)) send('back');
  else if (k === 'b' || k === 'B' || k === '.') send('blank');
  else if (k === 'Home') send('goto', { slide: 0 });
  else if (k === 'End') send('goto', { slide: deck.slides.length - 1 });
  else if (k === 'c' || k === 'C') connectEl.classList.toggle('hide');
  else if (k === 'f' || k === 'F') toggleFs();
  else return;
  e.preventDefault();
});
function toggleFs() {
  document.fullscreenElement ? document.exitFullscreen() : document.documentElement.requestFullscreen();
}
addEventListener('dblclick', toggleFs);

// hide the mouse cursor when idle
let idleT;
addEventListener('mousemove', () => {
  document.body.classList.remove('idle');
  clearTimeout(idleT);
  idleT = setTimeout(() => document.body.classList.add('idle'), 2000);
});
