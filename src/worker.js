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
  return { vision_encoder: 'quantized', embed_tokens: 'quantized', decoder_model_merged: 'q4' };
}

function useLocalRuntime(dev) {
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

async function load() {
  if (model) { post('ready', { device }); return; }
  let choice = await pickDevice();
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
      post('status', { text: 'Warming up…' });
      post('ready', { device });
      return;
    } catch (err) {
      console.error(err);
      if (choice.device === 'webgpu') { choice = { device: 'wasm' }; continue; }
      post('error', { text: friendly(err) });
      return;
    }
  }
}

function friendly(err) {
  const msg = String(err && err.message || err);
  if (/fetch|network|Failed to load/i.test(msg)) {
    return 'Could not download the AI. Connect to Wi-Fi for the first setup, then try again.';
  }
  if (/memory|allocation|OOM/i.test(msg)) {
    return 'Your phone ran out of memory. Close other apps and try again.';
  }
  return 'Something went wrong: ' + msg;
}

async function ask({ id, image, question }) {
  if (!model) { post('error', { id, text: 'The AI is not loaded yet.' }); return; }
  try {
    stopper.reset();
    const img = await RawImage.fromBlob(image);
    const messages = [{
      role: 'user',
      content: [{ type: 'image' }, { type: 'text', text: question }],
    }];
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
      max_new_tokens: 384,
      repetition_penalty: 1.08,
      streamer,
      stopping_criteria: stopper,
    });
    post('done', { id, text: text.trim() });
  } catch (err) {
    console.error(err);
    post('error', { id, text: friendly(err) });
  }
}

self.addEventListener('message', (e) => {
  const m = e.data;
  if (m.type === 'load') load();
  else if (m.type === 'ask') ask(m);
  else if (m.type === 'stop') stopper.interrupt();
});
