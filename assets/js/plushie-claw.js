// Plushie claw machine — move the claw, drop it, and try to grab a plushie
// for your shelf. Free plays, no timer. Your collection saves on this
// device (per user); catches earn tokens through the same playful-award
// route the other games use, and that call just fails quietly on preview.

export const PLUSHIES = [
  { id: 'bear', emoji: '🧸', name: 'Teddy bear', rare: false },
  { id: 'bunny', emoji: '🐰', name: 'Bunny', rare: false },
  { id: 'cat', emoji: '🐱', name: 'Kitty', rare: false },
  { id: 'panda', emoji: '🐼', name: 'Panda', rare: false },
  { id: 'frog', emoji: '🐸', name: 'Froggy', rare: false },
  { id: 'pig', emoji: '🐷', name: 'Piggy', rare: false },
  { id: 'penguin', emoji: '🐧', name: 'Penguin', rare: false },
  { id: 'koala', emoji: '🐨', name: 'Koala', rare: false },
  { id: 'fox', emoji: '🦊', name: 'Fox', rare: false },
  { id: 'octopus', emoji: '🐙', name: 'Octopus', rare: false },
  { id: 'unicorn', emoji: '🦄', name: 'Unicorn', rare: true },
  { id: 'golden-bear', emoji: '🌟', name: 'Golden teddy', rare: true },
];

export const PILE_SIZE = 14;
export const CATCH_TOKENS = 1;
export const RARE_TOKENS = 5;

// Pick a plushie for the pile. Rares are uncommon but not impossible:
// each rare has a ~4% chance, the rest share the remainder.
export function pickPlushie(rng = Math.random) {
  const roll = rng();
  const rares = PLUSHIES.filter((p) => p.rare);
  const commons = PLUSHIES.filter((p) => !p.rare);
  if (roll < rares.length * 0.04) {
    return rares[Math.min(rares.length - 1, Math.floor((roll / 0.04)))];
  }
  return commons[Math.min(commons.length - 1, Math.floor(rng() * commons.length))];
}

// How likely the claw is to hold on, based on how centred it is over the
// plushie (distance in % of machine width). Dead centre always holds;
// a glancing grab usually slips. Generous on purpose — this is a treat,
// not a real arcade machine.
export function holdChance(distance) {
  const d = Math.abs(distance);
  if (d <= 3) return 1;
  if (d >= 12) return 0;
  return 1 - (d - 3) / 9 * 0.85;
}

export function grabSucceeds(distance, rng = Math.random) {
  return rng() < holdChance(distance);
}

export function tokensFor(plushie) {
  return plushie && plushie.rare ? RARE_TOKENS : CATCH_TOKENS;
}

// Collection is { [plushieId]: count }.
export function collectionTotals(collection) {
  const counts = collection || {};
  let total = 0;
  let unique = 0;
  for (const p of PLUSHIES) {
    const n = counts[p.id] || 0;
    if (n > 0) { total += n; unique += 1; }
  }
  return { total, unique, kinds: PLUSHIES.length };
}

if (typeof document !== 'undefined') {
  const user = (localStorage.getItem('charlotte-user') || 'Unknown').trim() || 'Unknown';
  const storageKey = 'charlotte-claw-collection-' + user.toLowerCase();

  const machineEl = document.getElementById('clawMachine');
  const pileEl = document.getElementById('clawPile');
  const clawEl = document.getElementById('clawAssembly');
  const cableEl = document.getElementById('clawCable');
  const heldEl = document.getElementById('clawHeld');
  const statusEl = document.getElementById('clawStatus');
  const dropBtn = document.getElementById('clawDrop');
  const leftBtn = document.getElementById('clawLeft');
  const rightBtn = document.getElementById('clawRight');
  const refillBtn = document.getElementById('clawRefill');
  const shelfEl = document.getElementById('clawShelf');
  const totalEl = document.getElementById('clawTotal');
  const uniqueEl = document.getElementById('clawUnique');
  const tokenEl = document.getElementById('tokenCount');

  let clawX = 50; // % across the machine
  let pile = []; // { plushie, x, row, el }
  let busy = false;
  let moveTimer = null;
  let tokenBalance = 0;
  let pendingTokens = 0;
  let flushTimer = null;

  let collection = {};
  try { collection = JSON.parse(localStorage.getItem(storageKey) || '{}') || {}; } catch (e) { collection = {}; }

  function saveCollection() {
    try { localStorage.setItem(storageKey, JSON.stringify(collection)); } catch (e) {}
  }

  function setStatus(text) { if (statusEl) statusEl.textContent = text; }
  function updateTokenCount() { if (tokenEl) tokenEl.textContent = tokenBalance; }

  function flushTokens() {
    if (pendingTokens <= 0) return;
    const amount = pendingTokens;
    pendingTokens = 0;
    if (flushTimer) { clearTimeout(flushTimer); flushTimer = null; }
    fetch('/api/question-room', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ action: 'playful-award', user, amount: Math.min(amount, 50) }) })
      .then((r) => r.json())
      .then((j) => { if (j && j.state) { tokenBalance = (j.state.tokens && j.state.tokens[user]) || 0; updateTokenCount(); } })
      .catch(() => { pendingTokens += amount; });
  }
  function addTokens(n) {
    tokenBalance += n;
    pendingTokens += n;
    updateTokenCount();
    if (flushTimer) clearTimeout(flushTimer);
    flushTimer = setTimeout(flushTokens, 800);
  }
  function loadTokens() {
    fetch('/api/question-room?view=playful-state', { cache: 'no-store' })
      .then((r) => r.json())
      .then((s) => { tokenBalance = (s.tokens && s.tokens[user]) || 0; updateTokenCount(); })
      .catch(() => {});
  }
  window.addEventListener('beforeunload', flushTokens);

  function renderShelf() {
    const totals = collectionTotals(collection);
    if (totalEl) totalEl.textContent = totals.total;
    if (uniqueEl) uniqueEl.textContent = totals.unique + ' of ' + totals.kinds;
    if (!shelfEl) return;
    shelfEl.innerHTML = '';
    if (totals.total === 0) {
      const empty = document.createElement('p');
      empty.className = 'claw-shelf-empty';
      empty.textContent = 'Your shelf is empty — grab your first plushie!';
      shelfEl.appendChild(empty);
      return;
    }
    for (const p of PLUSHIES) {
      const n = collection[p.id] || 0;
      if (!n) continue;
      const item = document.createElement('div');
      item.className = 'claw-shelf-item' + (p.rare ? ' rare' : '');
      item.title = p.name;
      item.innerHTML = '<span class="claw-shelf-emoji"></span><span class="claw-shelf-name"></span><span class="claw-shelf-count"></span>';
      item.querySelector('.claw-shelf-emoji').textContent = p.emoji;
      item.querySelector('.claw-shelf-name').textContent = p.name;
      item.querySelector('.claw-shelf-count').textContent = '×' + n;
      shelfEl.appendChild(item);
    }
  }

  function fillPile() {
    pile = [];
    pileEl.innerHTML = '';
    for (let i = 0; i < PILE_SIZE; i += 1) {
      const plushie = pickPlushie();
      const x = 8 + Math.random() * 84;
      const row = i % 3;
      const el = document.createElement('span');
      el.className = 'claw-plushie' + (plushie.rare ? ' rare' : '');
      el.textContent = plushie.emoji;
      el.style.left = x + '%';
      el.style.bottom = (6 + row * 34) + 'px';
      el.style.zIndex = String(3 - row);
      el.style.transform = 'translateX(-50%) rotate(' + (Math.random() * 24 - 12).toFixed(1) + 'deg)';
      pileEl.appendChild(el);
      pile.push({ plushie, x, row, el });
    }
  }

  function setClawX(x) {
    clawX = Math.max(6, Math.min(94, x));
    clawEl.style.left = clawX + '%';
  }

  function startMoving(dir) {
    if (busy) return;
    stopMoving();
    setClawX(clawX + dir * 2);
    moveTimer = setInterval(() => setClawX(clawX + dir * 1.6), 50);
  }
  function stopMoving() {
    if (moveTimer) { clearInterval(moveTimer); moveTimer = null; }
  }

  for (const [btn, dir] of [[leftBtn, -1], [rightBtn, 1]]) {
    if (!btn) continue;
    btn.addEventListener('pointerdown', (e) => { e.preventDefault(); startMoving(dir); });
    btn.addEventListener('pointerup', stopMoving);
    btn.addEventListener('pointerleave', stopMoving);
    btn.addEventListener('pointercancel', stopMoving);
  }
  document.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowLeft') startMoving(-1);
    if (e.key === 'ArrowRight') startMoving(1);
    if (e.key === ' ' || e.key === 'Enter') { e.preventDefault(); dropClaw(); }
  });
  document.addEventListener('keyup', (e) => {
    if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') stopMoving();
  });
  // Tap or drag on the glass to line the claw up.
  machineEl.addEventListener('pointerdown', (e) => {
    if (busy) return;
    const rect = machineEl.getBoundingClientRect();
    setClawX(((e.clientX - rect.left) / rect.width) * 100);
  });

  function wait(ms) { return new Promise((resolve) => setTimeout(resolve, ms)); }

  async function dropClaw() {
    if (busy) return;
    if (!pile.length) { setStatus('The machine is empty — tap Refill for more plushies!'); return; }
    busy = true;
    stopMoving();
    dropBtn.disabled = true;
    setStatus('Down it goes…');

    // Nearest plushie to the claw, preferring the top of the pile.
    let target = null;
    for (const item of pile) {
      const distance = Math.abs(item.x - clawX);
      const score = distance - item.row * 1.5;
      if (!target || score < target.score) target = { item, distance, score };
    }

    cableEl.style.height = 'calc(100% - 150px)';
    await wait(900);

    const caught = target && grabSucceeds(target.distance);
    if (caught) {
      heldEl.textContent = target.item.plushie.emoji;
      heldEl.style.opacity = '1';
      target.item.el.style.opacity = '0';
    }
    cableEl.style.height = '34px';
    await wait(900);

    if (caught) {
      // Carry it to the chute on the left and drop it in.
      const homeX = clawX;
      setClawX(10);
      await wait(700);
      heldEl.style.opacity = '0';
      pile = pile.filter((item) => item !== target.item);
      target.item.el.remove();
      const p = target.item.plushie;
      collection[p.id] = (collection[p.id] || 0) + 1;
      saveCollection();
      renderShelf();
      const tokens = tokensFor(p);
      addTokens(tokens);
      setStatus(p.rare
        ? '✨ A rare ' + p.name + '! +' + tokens + ' tokens — what a grab!'
        : 'You got the ' + p.name + ' ' + p.emoji + ' +' + tokens + ' token. It is on your shelf!');
      if (!pile.length) setStatus('You cleared the whole machine! Tap Refill for a fresh pile.');
      setClawX(homeX);
      await wait(500);
    } else if (target && target.distance < 12) {
      setStatus('So close — it slipped out! Line the claw up right over the middle and try again.');
    } else {
      setStatus('The claw grabbed air that time. Move it right over a plushie and drop again!');
    }

    busy = false;
    dropBtn.disabled = false;
  }

  dropBtn.addEventListener('click', dropClaw);
  refillBtn.addEventListener('click', () => {
    if (busy) return;
    fillPile();
    setStatus('Fresh pile of plushies loaded. Good luck!');
  });

  setClawX(50);
  fillPile();
  renderShelf();
  loadTokens();
}
