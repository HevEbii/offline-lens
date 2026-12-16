const $ = (id) => document.getElementById(id);
const SETUP_KEY = 'offlineLens.setupDone';
const CPU_KEY = 'offlineLens.cpuMode';
const LEVEL_KEY = 'offlineLens.level';
const SUGGESTIONS = ['What is in this photo?', 'Read any text in it', 'Describe it in detail', 'What colors do you see?'];

let worker = null;
let photoBlob = null;
let busy = false;
let current = null;
let nextId = 1;
let history = []; // questions and answers about the current photo

function store(get, val, key = SETUP_KEY) {
  try { return get ? localStorage.getItem(key) : localStorage.setItem(key, val); } catch { return null; }
}
// The safest way of running the AI that worked on this phone so far.
// (Older versions saved only "safe mode": try the graphics chip once more in its safer setting.)
function startLevel() {
  if (new URLSearchParams(location.search).has('cpu')) return 'cpu';
  return store(true, null, LEVEL_KEY) || (store(true, null, CPU_KEY) === '1' ? 'gpu32' : null);
}
let pendingRetry = null;

// ---------- offline shell ----------
let updating = false;
if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('sw.js').then((reg) => {
    const offer = () => {
      // Only offer an update when a new version is downloaded and waiting.
      if (reg.waiting && navigator.serviceWorker.controller) $('updateBar').hidden = false;
    };
    offer();
    reg.addEventListener('updatefound', () => {
      const nw = reg.installing;
      nw?.addEventListener('statechange', () => { if (nw.state === 'installed') offer(); });
    });
    const check = () => { if (navigator.onLine) reg.update().catch(() => {}); };
    addEventListener('online', check);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) check(); });
    setInterval(check, 30 * 60 * 1000);
    $('updateBtn').addEventListener('click', () => {
      updating = true;
      $('updateBtn').disabled = true;
      $('updateBtn').textContent = 'Updating…';
      if (reg.waiting) reg.waiting.postMessage('skipWaiting');
      else location.reload();
    });
  }).catch(() => {});
  navigator.serviceWorker.addEventListener('controllerchange', () => {
    if (updating) { location.reload(); return; }
    // The first visit isn't served by the offline helper yet. Reload once it takes
    // over, so the AI can use all CPU cores.
    if (self.crossOriginIsolated) return;
    try {
      if (sessionStorage.getItem('offlineLens.reloaded') || worker) return;
      sessionStorage.setItem('offlineLens.reloaded', '1');
    } catch { return; }
    location.reload();
  });
}

// ---------- install help ----------
const isStandalone = matchMedia('(display-mode: standalone)').matches || navigator.standalone === true;
const isIOS = /iPhone|iPad|iPod/.test(navigator.userAgent) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
let installEvent = null;
if (isStandalone) {
  $('installStep').innerHTML = '<b>Installed on your home screen.</b> Nice.';
} else if (isIOS) {
  $('installHow').textContent = 'In Safari, tap the Share button, then "Add to Home Screen". Then open the app from your home screen and continue there.';
} else {
  $('installHow').textContent = 'In Chrome, tap the ⋮ menu, then "Add to Home screen" or "Install app".';
}
addEventListener('beforeinstallprompt', (e) => {
  e.preventDefault();
  installEvent = e;
  $('installBtn').hidden = false;
});
$('installBtn').addEventListener('click', async () => {
  if (!installEvent) return;
  installEvent.prompt();
  await installEvent.userChoice.catch(() => {});
  installEvent = null;
  $('installBtn').hidden = true;
});

// ---------- AI worker ----------
function startWorker() {
  if (worker) return;
  worker = new Worker('worker.js', { type: 'module' });
  worker.addEventListener('message', onWorker);
  worker.addEventListener('error', (e) => showSetupError("The AI couldn't start on this phone. Close the app, open it again, and tap Try again."));
  worker.postMessage({ type: 'load', startLevel: startLevel(), cpuDtype: new URLSearchParams(location.search).get('dtype') });
}

function mb(n) { return Math.round(n / 1048576); }

function onWorker(e) {
  const m = e.data;
  if (m.type === 'progress') {
    const pct = m.total ? Math.min(100, (m.loaded / m.total) * 100) : 0;
    $('bar').style.width = pct.toFixed(1) + '%';
    setIris(0.1 + pct / 100 * 0.9);
    $('irisNum').hidden = false;
    $('irisNum').textContent = Math.floor(pct) + '%';
    $('progressText').textContent = `Downloading the AI: ${mb(m.loaded)} MB of ${mb(m.total)} MB`;
    if (pendingRetry && current) current.el.textContent = `Switching to a safer mode. Downloading: ${mb(m.loaded)} MB of ${mb(m.total)} MB…`;
    setPill('Downloading…');
  } else if (m.type === 'status') {
    $('progressText').textContent = m.text;
    setPill(m.text.replace('…', ''));
  } else if (m.type === 'fallback' || m.type === 'gpuFailed') {
    // This way of running the AI failed on this phone: restart it one step safer.
    store(false, m.next, LEVEL_KEY);
    if (m.type === 'gpuFailed') {
      pendingRetry = { question: current?.question };
      if (current) current.el.textContent = 'Switching to a safer mode for your phone, one moment…';
    }
    $('progressText').textContent = 'Switching to a safer mode for your phone…';
    worker.terminate();
    worker = null;
    startWorker();
  } else if (m.type === 'ready') {
    store(false, '1');
    store(false, m.level, LEVEL_KEY);
    setPill(m.level === 'cpu' ? 'Ready offline (safe mode)' : 'Ready offline', true);
    setIris(1);
    showApp();
    if (pendingRetry && current) {
      const q = pendingRetry.question;
      pendingRetry = null;
      current.el.textContent = 'Thinking…';
      worker.postMessage({ type: 'ask', id: current.id, image: photoBlob, question: q, history });
    }
  } else if (m.type === 'token' && current && m.id === current.id) {
    // The answer is shown in one piece when it's finished, not word by word.
  } else if (m.type === 'done' && current && m.id === current.id) {
    current.el.classList.remove('thinking');
    current.el.style.animation = 'none';
    void current.el.offsetWidth;
    current.el.style.animation = '';
    current.el.textContent = m.text || 'No answer this time. Try asking in a different way.';
    if (m.text) history.push({ q: current.question, a: m.text });
    try { navigator.vibrate?.(18); } catch {}
    finish();
  } else if (m.type === 'error') {
    if (current && m.id === current.id) {
      current.el.classList.remove('thinking');
      current.el.classList.add('err');
      current.el.textContent = m.text;
      finish();
    } else if (pendingRetry && current) {
      current.el.classList.add('err');
      current.el.textContent = m.text;
      pendingRetry = null;
      finish();
    } else {
      showSetupError(m.text);
    }
  }
}

function setPill(text, ok = false) {
  $('pill').lastElementChild.textContent = text;
  $('pill').classList.toggle('ok', ok);
  $('pill').classList.toggle('busy', !ok && !/Not/.test(text));
}

// ---------- lens iris (opens as the AI downloads) ----------
const BLADES = 7;
$('blades').innerHTML = Array.from({ length: BLADES }, (_, i) =>
  `<path class="blade" style="--a:${(360 / BLADES) * i}deg" d="M-12 0 L120 -30 L120 90 L-12 70 Z"/>`).join('');
function setIris(open) {
  // open: 0 (closed) to 1 (wide open)
  const r = 4 + open * 62;
  document.querySelectorAll('.blade').forEach((b, i) => {
    const a = (360 / BLADES) * i;
    b.style.transform = `rotate(${a}deg) translate(${r}px, ${-r * 0.55}px) rotate(${-18 + open * 10}deg)`;
  });
}
setIris(0.25);

function showSetupError(text) {
  $('setup').hidden = false;
  $('app').hidden = true;
  $('askForm').hidden = true;
  $('setupError').hidden = false;
  $('setupError').textContent = text;
  $('downloadBtn').disabled = false;
  $('downloadBtn').textContent = 'Try again';
  $('progressWrap').hidden = true;
  setPill('Not ready');
  if (worker) { worker.terminate(); worker = null; }
}

function showApp() {
  $('setup').hidden = true;
  $('app').hidden = false;
  $('askForm').hidden = false;
}

$('downloadBtn').addEventListener('click', async () => {
  $('downloadBtn').disabled = true;
  $('setupError').hidden = true;
  $('progressWrap').hidden = false;
  $('iris').classList.add('breathe');
  try { await navigator.storage?.persist?.(); } catch {}
  startWorker();
});

// ---------- photos ----------
async function shrink(file) {
  // Make big camera photos smaller so the AI answers faster.
  const max = 768;
  try {
    const bmp = await createImageBitmap(file, { imageOrientation: 'from-image' });
    const scale = Math.min(1, max / Math.max(bmp.width, bmp.height));
    const c = document.createElement('canvas');
    c.width = Math.round(bmp.width * scale);
    c.height = Math.round(bmp.height * scale);
    c.getContext('2d').drawImage(bmp, 0, 0, c.width, c.height);
    bmp.close?.();
    return await new Promise((res) => c.toBlob((b) => res(b || file), 'image/jpeg', 0.9));
  } catch {
    return file;
  }
}

let fullUrl = null;

// ---------- full-screen photo viewer (tap the photo) ----------
const view = { s: 1, x: 0, y: 0, pts: new Map(), start: null, lastTap: 0 };
function applyView() {
  $('viewerImg').style.transform = `translate(${view.x}px, ${view.y}px) scale(${view.s})`;
}
function openViewer() {
  if (!fullUrl || $('photo').classList.contains('empty')) return;
  $('viewerImg').src = fullUrl;
  Object.assign(view, { s: 1, x: 0, y: 0 });
  applyView();
  $('viewer').hidden = false;
  document.body.style.overflow = 'hidden';
  $('viewerClose').focus();
}
function closeViewer() {
  $('viewer').hidden = true;
  document.body.style.overflow = '';
}
$('photo').addEventListener('click', openViewer);
$('viewerClose').addEventListener('click', closeViewer);
addEventListener('keydown', (e) => { if (e.key === 'Escape' && !$('viewer').hidden) closeViewer(); });
const stage = $('viewerStage');
stage.addEventListener('pointerdown', (e) => {
  stage.setPointerCapture(e.pointerId);
  view.pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
  const p = [...view.pts.values()];
  view.start = { s: view.s, x: view.x, y: view.y, p0: p[0], d: p.length > 1 ? Math.hypot(p[0].x - p[1].x, p[0].y - p[1].y) : 0, moved: false };
});
stage.addEventListener('pointermove', (e) => {
  if (!view.pts.has(e.pointerId) || !view.start) return;
  view.pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
  const p = [...view.pts.values()];
  const st = view.start;
  if (p.length > 1 && st.d) {
    // pinch to zoom
    view.s = Math.min(6, Math.max(1, st.s * Math.hypot(p[0].x - p[1].x, p[0].y - p[1].y) / st.d));
    st.moved = true;
  } else if (view.s > 1) {
    // drag to move around a zoomed photo
    view.x = st.x + (p[0].x - st.p0.x);
    view.y = st.y + (p[0].y - st.p0.y);
    st.moved = true;
  } else if (Math.hypot(p[0].x - st.p0.x, p[0].y - st.p0.y) > 8) {
    st.moved = true;
  }
  if (view.s === 1) { view.x = 0; view.y = 0; }
  applyView();
});
function endPointer(e) {
  const st = view.start;
  view.pts.delete(e.pointerId);
  if (view.pts.size) { const p = [...view.pts.values()]; view.start = { ...st, s: view.s, x: view.x, y: view.y, p0: p[0], d: 0 }; return; }
  if (st && !st.moved) {
    const now = Date.now();
    if (now - view.lastTap < 300) {
      // double-tap: zoom in, or back out
      Object.assign(view, view.s > 1 ? { s: 1, x: 0, y: 0 } : { s: 2.5, x: 0, y: 0 });
      $('viewerImg').classList.add('ease');
      applyView();
      setTimeout(() => $('viewerImg').classList.remove('ease'), 250);
      view.lastTap = 0;
    } else {
      view.lastTap = now;
    }
  }
  view.start = null;
}
stage.addEventListener('pointerup', endPointer);
stage.addEventListener('pointercancel', endPointer);

async function onPick(e) {
  const file = e.target.files && e.target.files[0];
  e.target.value = '';
  if (!file) return;
  photoBlob = await shrink(file);
  if (fullUrl) URL.revokeObjectURL(fullUrl);
  fullUrl = URL.createObjectURL(file); // full-size original for the viewer
  const url = URL.createObjectURL(photoBlob);
  const img = $('preview');
  if (img.src) URL.revokeObjectURL(img.src);
  img.src = url;
  $('photo').classList.add('empty');
  void img.offsetWidth; // restart the "develop" animation
  $('photo').classList.remove('empty');
  $('chat').textContent = '';
  history = [];
  $('question').focus({ preventScroll: true });
}
$('cameraInput').addEventListener('change', onPick);
$('galleryInput').addEventListener('change', onPick);

$('chips').innerHTML = SUGGESTIONS.map((s) => `<button type="button">${s}</button>`).join('');
$('chips').addEventListener('click', (e) => {
  if (e.target.tagName === 'BUTTON') ask(e.target.textContent);
});

// ---------- asking ----------
function bubble(cls, text) {
  const el = document.createElement('div');
  el.className = 'msg ' + cls;
  el.textContent = text;
  $('chat').appendChild(el);
  scrollDown();
  return el;
}
let follow = true;
addEventListener('scroll', () => {
  follow = innerHeight + scrollY >= document.documentElement.scrollHeight - 140;
}, { passive: true });
function scrollDown(force = false) {
  // Keep the newest words in view, unless the person scrolled up to read.
  if (force || follow) window.scrollTo({ top: document.documentElement.scrollHeight });
}

function ask(q) {
  q = (q || '').trim();
  if (!q || busy) return;
  if (!photoBlob) { bubble('ai err', 'First take a photo or choose one from your gallery.'); return; }
  follow = true;
  bubble('me', q);
  const el = bubble('ai thinking', '');
  el.innerHTML = '<span class="dots" aria-label="Thinking"><i></i><i></i><i></i></span><span class="wait"></span>';
  const started = Date.now();
  const tick = setInterval(() => {
    const w = el.querySelector('.wait');
    if (!w) { clearInterval(tick); return; }
    const sec = Math.round((Date.now() - started) / 1000);
    if (sec >= 5) w.textContent = `Thinking… ${sec}s`;
  }, 1000);
  $('photo').classList.add('scanning');
  current = { id: nextId++, el, question: q };
  busy = true;
  $('askBtn').hidden = true;
  $('stopBtn').hidden = false;
  $('question').value = '';
  worker.postMessage({ type: 'ask', id: current.id, image: photoBlob, question: q, history });
}

function finish() {
  if (current) current.el.classList.remove('caret', 'thinking');
  $('photo').classList.remove('scanning');
  busy = false;
  current = null;
  $('askBtn').hidden = false;
  $('stopBtn').hidden = true;
  scrollDown();
}

$('askForm').addEventListener('submit', (e) => { e.preventDefault(); ask($('question').value); });
$('newBtn').addEventListener('click', () => {
  if (busy) return;
  photoBlob = null;
  const img = $('preview');
  if (img.src) URL.revokeObjectURL(img.src);
  img.removeAttribute('src');
  if (fullUrl) { URL.revokeObjectURL(fullUrl); fullUrl = null; }
  $('photo').classList.add('empty');
  $('chat').textContent = '';
  history = [];
});
$('stopBtn').addEventListener('click', () => worker && worker.postMessage({ type: 'stop' }));

// ---------- start ----------
if (store(true) === '1') {
  // Already downloaded before: load straight from the phone.
  $('setup').hidden = false;
  $('downloadBtn').disabled = true;
  $('progressWrap').hidden = false;
  $('progressText').textContent = 'Loading the AI from your phone…';
  $('iris').classList.add('breathe');
  setPill('Loading');
  startWorker();
} else {
  $('setup').hidden = false;
}
