# Offline Lens

Ask questions about your photos with an AI that runs on your phone, with no internet after setup.
Works on Android (Chrome) and iPhone (Safari) as an installable web app.

- Take a photo or pick one from your gallery, then ask anything about it.
- The AI model ([LFM2-VL-450M](https://huggingface.co/onnx-community/LFM2-VL-450M-ONNX)) downloads once and is stored on the phone.
- Runs with [Transformers.js](https://github.com/huggingface/transformers.js) on WebGPU, falling back to the CPU on phones without WebGPU.

Build: `npm ci && ./build.sh` (output in `dist/`). Every push to `main` publishes to GitHub Pages.
