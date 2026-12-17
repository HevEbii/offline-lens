# Offline Lens

Ask questions about your photos with an AI that runs on your phone, with no internet after setup.
Works on Android (Chrome) and iPhone (Safari) as an installable web app.

- Take a photo or pick one from your gallery, then ask anything about it.
- The AI model ([LFM2-VL-450M](https://huggingface.co/onnx-community/LFM2-VL-450M-ONNX)) downloads once and is stored on the phone.
- Runs with [Transformers.js](https://github.com/huggingface/transformers.js) on WebGPU, falling back to the CPU on phones without WebGPU.

Build: `npm ci && ./build.sh` (output in `dist/`). Every push to `main` publishes to GitHub Pages.

## Android app

A native Android version lives in [`android/`](android/). It runs Google's Gemma 4 (E2B) on the phone with
[LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), using the graphics chip when it can and the processor otherwise.
The AI (about 2.6 GB) downloads once inside the app, then everything works offline.

GitHub Actions builds the APK on every push to `main` that touches `android/` and publishes it on the
[Releases page](https://github.com/HevEbii/offline-lens/releases/latest). The app checks there for new versions.
Publishing needs the repository secret `ANDROID_SIGNING_KEY` (a base64 PKCS12 keystore, alias `offlinelens`).
