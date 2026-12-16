// Runs the AI model off the main thread so the screen stays smooth.
import {
  AutoProcessor,
  AutoModelForImageTextToText,
  RawImage,
  TextStreamer,
  InterruptableStoppingCriteria,
  env,
} from '@huggingface/transformers';

const MODEL_ID = 'onnx-community/LFM2-VL-450M-ONNX';

env.allowLocalModels = false;
env.useBrowserCache = true;

let processor = null;
let model = null;
let device = 'wasm';
const stopper = new InterruptableStoppingCriteria();

function post(type, data = {}) {
  self.postMessage({ type, ...data });
}

// Ways to run the AI, fastest first:
//   gpu16: graphics chip, half precision (fastest, needs newest chips)
//   gpu32: graphics chip, full precision (works on more phones)
//   cpu:   phone processor (slowest, works everywhere)
// gpu32 and cpu use the same AI files, so stepping down between them downloads nothing.
const LEVELS = ['gpu16', 'gpu32', 'cpu'];

async function bestLevel() {
  try {
    if (!navigator.gpu) return 'cpu';
    const adapter = await navigator.gpu.requestAdapter();
    if (!adapter) return 'cpu';
    return adapter.features.has('shader-f16') ? 'gpu16' : 'gpu32';
  } catch {
    return 'cpu';
  }
}

function nextLevel(level) {
  return LEVELS[LEVELS.indexOf(level) + 1] || null;
}

function dtypeFor(level) {
  if (level === 'gpu16') return { vision_encoder: 'fp16', embed_tokens: 'fp16', decoder_model_merged: 'q4f16' };
  const d = (level === 'cpu' && cpuDtype) || 'q4';
  return { vision_encoder: d, embed_tokens: d, decoder_model_merged: d };
}
let cpuDtype = null;
let level = 'cpu';

function useLocalRuntime(dev) {
  if (self.crossOriginIsolated) {
    env.backends.onnx.wasm.numThreads = Math.max(1, Math.min(4, (navigator.hardwareConcurrency || 4) - 1));
  }
  // Serve the ONNX runtime from this app (not a CDN) so it works offline.
  const name = dev === 'webgpu' ? 'ort-wasm-simd-threaded.asyncify' : 'ort-wasm-simd-threaded';
  env.backends.onnx.wasm.wasmPaths = {
    mjs: new URL(`./ort/${name}.mjs`, self.location.href).href,
    wasm: new URL(`./ort/${name}.wasm`, self.location.href).href,
  };
}

const files = {};
function onProgress(info) {
  if (info.status === 'progress' && info.file) {
    files[info.name + '/' + info.file] = { loaded: info.loaded || 0, total: info.total || 0 };
    let loaded = 0, total = 0;
    for (const f of Object.values(files)) { loaded += f.loaded; total += f.total; }
    post('progress', { loaded, total });
  }
}

async function warmUp() {
  // Run one tiny question so a phone whose graphics chip can't run the AI
  // is caught now, during setup, and not on the first real question.
  const img = new RawImage(new Uint8ClampedArray(64 * 64 * 3).fill(200), 64, 64, 3);
  const messages = [{ role: 'user', content: [{ type: 'image' }, { type: 'text', text: 'Hi' }] }];
  const prompt = processor.apply_chat_template(messages, { add_generation_prompt: true });
  const inputs = await processor(img, prompt, { add_special_tokens: false });
  await model.generate({ ...inputs, do_sample: false, max_new_tokens: 2 });
}

async function dropModel() {
  try { await model?.dispose(); } catch {}
  model = null;
}

async function purgeGpuFiles() {
  // Free the space used by the graphics-chip version of the AI.
  try {
    const cache = await caches.open('transformers-cache');
    for (const req of await cache.keys()) {
      if (/_(fp16|q4f16)\.onnx/.test(req.url)) await cache.delete(req);
    }
  } catch {}
}

async function load({ startLevel = null } = {}) {
  if (model) { post('ready', { level }); return; }
  const best = await bestLevel();
  // Never start above what this phone supports, or above a level that already failed.
  level = LEVELS[Math.max(LEVELS.indexOf(best), LEVELS.indexOf(startLevel || best))];
  if (level !== 'gpu16') purgeGpuFiles();
  device = level === 'cpu' ? 'wasm' : 'webgpu';
  try {
    useLocalRuntime(device);
    post('status', { text: 'Getting the AI ready…' });
    processor = processor || await AutoProcessor.from_pretrained(MODEL_ID, { progress_callback: onProgress });
    model = await AutoModelForImageTextToText.from_pretrained(MODEL_ID, {
      device,
      dtype: dtypeFor(level),
      progress_callback: onProgress,
    });
    post('status', { text: 'Testing the AI on your phone…' });
    await warmUp();
    post('ready', { level });
  } catch (err) {
    console.error(err);
    await dropModel();
    const next = nextLevel(level);
    if (next && !/fetch|network|Failed to load|NetworkError/i.test(String(err && err.message || err))) {
      // This way of running failed on this phone: the app restarts the AI one step safer.
      post('fallback', { next });
      return;
    }
    post('error', { text: friendly(err) });
  }
}

function friendly(err) {
  // Turn technical errors into plain words. The details still go to the console.
  const msg = String((err && err.message) || err);
  if (/fetch|network|Failed to load|NetworkError|404|ERR_/i.test(msg)) {
    return "Couldn't download the AI. Check that you're on Wi‑Fi or mobile data, then tap Try again. You only need internet for this first download.";
  }
  if (/memory|allocat|OOM|out of range|RangeError/i.test(msg)) {
    return 'Your phone ran out of memory. Close some other apps, then try again.';
  }
  if (/quota|storage|space/i.test(msg)) {
    return "There isn't enough free space on your phone. The AI needs about 600 MB. Free up some space, then try again.";
  }
  if (/image|decode|RawImage/i.test(msg)) {
    return "Couldn't read that photo. Try taking a new one or picking a different picture.";
  }
  return 'Sorry, the AI had a problem with that. Please try again. If it keeps happening, close the app and open it again.';
}

const SYSTEM = 'You are Offline Lens, a sharp and friendly assistant that looks at the user\'s photo. '
  + 'Look carefully at the whole image, including small details and any text. '
  + 'Describe positions exactly as they appear (top, bottom, left, right). '
  + 'Only state what you can clearly see. Do not guess names, brands or apps, and only quote text you can actually read. '
  + 'Answer the question directly in one to three short sentences. If you are not sure, say so. '
  + 'Give more detail only if the user asks for it.';

async function ask({ id, image, question, history = [] }) {
  if (!model) { post('error', { id, text: 'The AI is not loaded yet.' }); return; }
  try {
    stopper.reset();
    let img = await RawImage.fromBlob(image);
    // Smaller pictures mean far less work for the phone's processor.
    // Limit the photo by area (not by its longest side), so tall phone screenshots
    // keep enough width for the AI to read text and see faces.
    const side = level === 'cpu' ? 448 : 768;
    const scale = Math.sqrt((side * side) / (img.width * img.height));
    if (scale < 1) img = await img.resize(Math.round(img.width * scale), Math.round(img.height * scale));
    // Earlier questions about the same photo, so follow-ups like "what color is it?" make sense.
    // (Fewer on the phone's processor, where every extra word costs time.)
    const past = history.slice(level === 'cpu' ? -2 : -4);
    const messages = [{ role: 'system', content: SYSTEM }];
    past.forEach((t, i) => {
      messages.push({ role: 'user', content: i === 0 ? [{ type: 'image' }, { type: 'text', text: t.q }] : [{ type: 'text', text: t.q }] });
      messages.push({ role: 'assistant', content: [{ type: 'text', text: t.a }] });
    });
    messages.push({ role: 'user', content: past.length ? [{ type: 'text', text: question }] : [{ type: 'image' }, { type: 'text', text: question }] });
    const prompt = processor.apply_chat_template(messages, { add_generation_prompt: true });
    const inputs = await processor(img, prompt, { add_special_tokens: false });
    let text = '';
    const streamer = new TextStreamer(processor.tokenizer, {
      skip_prompt: true,
      skip_special_tokens: true,
      callback_function: (chunk) => { text += chunk; post('token', { id, text }); },
    });
    await model.generate({
      ...inputs,
      do_sample: false,
      max_new_tokens: level === 'cpu' ? 96 : 256,
      repetition_penalty: 1.08,
      streamer,
      stopping_criteria: stopper,
    });
    post('done', { id, text: text.trim() });
  } catch (err) {
    console.error(err);
    if (level !== 'cpu') {
      // The graphics chip failed mid-answer: the app restarts the AI one step safer.
      await dropModel();
      post('gpuFailed', { id, next: nextLevel(level) });
      return;
    }
    post('error', { id, text: friendly(err) });
  }
}

self.addEventListener('message', (e) => {
  const m = e.data;
  if (m.type === 'load') { cpuDtype = m.cpuDtype || null; load({ startLevel: m.startLevel }); }
  else if (m.type === 'ask') ask(m);
  else if (m.type === 'stop') stopper.interrupt();
});
