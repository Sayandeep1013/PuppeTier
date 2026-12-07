// Shared by the server (require), the stage page and the phone remote.
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory();
  else root.DeckLogic = factory();
})(typeof self !== 'undefined' ? self : this, function () {
  const LETTERS = ['A', 'B', 'C', 'D', 'E', 'F'];

  const esc = (v) =>
    String(v == null ? '' : v).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  const opt = (o) => (typeof o === 'string' ? { text: o } : o || { text: '' });
  const itemText = (it) => (typeof it === 'string' ? it : [it.big, it.small].filter(Boolean).join(' '));

  // How many states a slide has. Each NEXT press moves one state forward.
  function stepsOf(s) {
    if (!s) return 1;
    if (s.type === 'poll') return 4; // question -> options -> countdown -> reveal
    if (s.type === 'stats' || s.type === 'list') return (s.items || []).length + 1;
    return 1;
  }

  function titleOf(s) {
    if (!s) return '';
    return s.title || s.question || s.text || s.caption || s.type;
  }

  // What the audience sees once `step` is reached.
  function stepLabel(s, step) {
    if (s.type === 'poll') {
      const o = (s.options || []).map(opt);
      const win = o[s.answer] || { text: '?' };
      return [
        s.question,
        `Answer options A–${LETTERS[Math.max(0, o.length - 1)]}`,
        `${s.seconds || 10}s voting countdown`,
        `Reveal: ${LETTERS[s.answer]} · ${win.text}` + (s.reveal && s.reveal.caption ? ` / ${s.reveal.caption}` : ''),
      ][step];
    }
    if ((s.type === 'stats' || s.type === 'list') && step > 0) return itemText(s.items[step - 1]);
    return titleOf(s);
  }

  function nextPress(deck, slide, step) {
    const s = deck.slides[slide];
    if (s && step < stepsOf(s) - 1) return stepLabel(s, step + 1);
    const n = deck.slides[slide + 1];
    return n ? `Next slide · ${titleOf(n)}` : 'End of deck';
  }

  const show = (n, hide) => `data-show="${n}"` + (hide != null ? ` data-hide="${hide}"` : '');

  // Renders every element of a slide; applyStep() decides what is visible.
  function render(s) {
    if (!s) return '<div class="slide"></div>';
    const kicker = s.kicker ? `<div class="kicker">${esc(s.kicker)}</div>` : '';
    const sub = (t) => (t ? `<p class="sub">${esc(t)}</p>` : '');
    let inner = '';
    switch (s.type) {
      case 'title':
        inner = `${kicker}<h1 class="mega">${esc(s.title)}</h1>${sub(s.subtitle)}`;
        break;
      case 'statement':
        inner = `${kicker}<h1 class="big">${esc(s.text)}</h1>${sub(s.sub)}`;
        break;
      case 'stats':
        inner = `${kicker}${s.title ? `<h2>${esc(s.title)}</h2>` : ''}<div class="stats">${(s.items || [])
          .map((it, i) => `<div class="stat" ${show(i + 1)}><b>${esc(it.big)}</b><span>${esc(it.small)}</span></div>`)
          .join('')}</div>`;
        break;
      case 'list':
        inner = `${kicker}${s.title ? `<h2>${esc(s.title)}</h2>` : ''}<ul class="list">${(s.items || [])
          .map((it, i) => `<li ${show(i + 1)}><span class="n">${i + 1}</span>${esc(itemText(it))}</li>`)
          .join('')}</ul>`;
        break;
      case 'poll': {
        const o = (s.options || []).map(opt);
        inner = `${kicker}<h1>${esc(s.question)}</h1>${sub(s.prompt)}
          <div class="opts" ${show(1)}>
            ${o
              .map(
                (x, i) => `<div class="opt c${i % 4} ${i === s.answer ? 'win' : 'lose'}" ${show(3)}>
                  <span class="L">${LETTERS[i]}</span>
                  <span class="t">${esc(x.text)}${x.sub ? `<small>${esc(x.sub)}</small>` : ''}</span>
                  <span class="tick">✓</span></div>`
              )
              .join('')}
            <div class="cd" ${show(2, 3)}><span class="cd-num">${s.seconds || 10}</span></div>
          </div>
          <div class="foot" ${show(2, 3)}>Voting time. Hands up for your letter.</div>
          ${
            s.reveal
              ? `<div class="reveal ${s.reveal.image ? 'has-img' : ''}" ${show(3)}>${
                  s.reveal.image ? `<img src="${esc(s.reveal.image)}" alt="">` : ''
                }${s.reveal.caption ? `<p>${esc(s.reveal.caption)}</p>` : ''}</div>`
              : ''
          }`;
        break;
      }
      case 'image':
        inner = `${s.image ? `<img class="full" src="${esc(s.image)}" alt="">` : ''}${
          s.caption ? `<p class="caption">${esc(s.caption)}</p>` : ''
        }`;
        break;
      default:
        inner = `${kicker}<h1>${esc(titleOf(s))}</h1>`;
    }
    return `<div class="slide t-${esc(s.type)}">${inner}</div>`;
  }

  function applyStep(el, step) {
    el.querySelectorAll('[data-show]').forEach((n) => {
      const on = step >= +n.dataset.show && (n.dataset.hide == null || step < +n.dataset.hide);
      n.classList.toggle('on', on);
    });
  }

  return { LETTERS, esc, stepsOf, titleOf, stepLabel, nextPress, render, applyStep };
});
