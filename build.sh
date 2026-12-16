#!/bin/sh
set -e
cd "$(dirname "$0")"
rm -rf dist && mkdir -p dist/ort
cp -r public/. dist/
npx esbuild src/worker.js --bundle --format=esm --minify --outfile=dist/worker.js --log-level=warning
for f in ort-wasm-simd-threaded.mjs ort-wasm-simd-threaded.wasm ort-wasm-simd-threaded.asyncify.mjs ort-wasm-simd-threaded.asyncify.wasm; do
  cp node_modules/onnxruntime-web/dist/$f dist/ort/
done
sed -i "s/__BUILD__/$(date +%Y%m%d%H%M%S)/" dist/sw.js
touch dist/.nojekyll
du -sh dist; ls -la dist dist/ort
