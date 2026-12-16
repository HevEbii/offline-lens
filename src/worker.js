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

async function pickDevice() {
  try {
    if (!navigator.gpu) return { device: 'wasm' };
    const adapter = await navigator.gpu.requestAdapter();
    if (!adapter) return { device: 'wasm' };
    return { device: 'webgpu', f16: adapter.features.has('shader-f16') };
  } catch {
    return { device: 'wasm' };
  }
}

function dtypeFor(choice) {
  if (choice.device === 'webgpu' && choice.f16) {
    return { vision_encoder: 'fp16', embed_tokens: 'fp16', decoder_model_merged: 'q4f16' };
  }
  if (choice.device === 'webgpu') {
    return { vision_encoder: 'q4', embed_tokens: 'q4', decoder_model_merged: 'q4' };
  }
  const d = cpuDtype || 'q4';
  return { vision_encoder: d, embed_tokens: d, decoder_model_merged: d };
}
let cpuDtype = null;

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

async function load({ forceCpu = false } = {}) {
  if (model) { post('ready', { device }); return; }
  let choice = forceCpu ? { device: 'wasm' } : await pickDevice();
  if (choice.device === 'wasm') purgeGpuFiles();
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      useLocalRuntime(choice.device);
      post('status', { text: 'Getting the AI ready…' });
      processor = processor || await AutoProcessor.from_pretrained(MODEL_ID, { progress_callback: onProgress });
      model = await AutoModelForImageTextToText.from_pretrained(MODEL_ID, {
        device: choice.device,
        dtype: dtypeFor(choice),
        progress_callback: onProgress,
      });
      device = choice.device;
      post('status', { text: 'Testing the AI on your phone…' });
      await warmUp();
      post('ready', { device });
      return;
    } catch (err) {
      console.error(err);
      await dropModel();
      if (choice.device === 'webgpu') {
        post('cpuMode');
        post('status', { text: 'Switching to the safer mode for your phone…' });
        choice = { device: 'wasm' };
        purgeGpuFiles();
        continue;
      }
      post('error', { text: friendly(err) });
      return;
    }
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

async function ask({ id, image, question }) {
  if (!model) { post('error', { id, text: 'The AI is not loaded yet.' }); return; }
  try {
    stopper.reset();
    let img = await RawImage.fromBlob(image);
    // Smaller pictures mean far less work for the phone's processor.
    const max = device === 'webgpu' ? 768 : 384;
    const scale = max / Math.max(img.width, img.height);
    if (scale < 1) img = await img.resize(Math.round(img.width * scale), Math.round(img.height * scale));
    const messages = [
      { role: 'system', content: 'You are a helpful assistant. Answer clearly and briefly, in a few sentences at most.' },
      { role: 'user', content: [{ type: 'image' }, { type: 'text', text: question }] },
    ];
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
      max_new_tokens: 256,
      repetition_penalty: 1.08,
      streamer,
      stopping_criteria: stopper,
    });
    post('done', { id, text: text.trim() });
  } catch (err) {
    console.error(err);
    if (device === 'webgpu') {
      // The graphics chip failed mid-answer: tell the app to restart in CPU mode.
      await dropModel();
      post('gpuFailed', { id });
      return;
    }
    post('error', { id, text: friendly(err) });
  }
}

self.addEventListener('message', (e) => {
  const m = e.data;
  if (m.type === 'load') { cpuDtype = m.cpuDtype || null; load({ forceCpu: !!m.forceCpu }); }
  else if (m.type === 'ask') ask(m);
  else if (m.type === 'stop') stopper.interrupt();
});
