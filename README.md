# Glasses HUD

A see-through heads-up display for XREAL glasses. Black areas look transparent in the glasses: text sits on the left and the right side stays clear. Press Space or tap to read printed English text in front of the camera.

The clock, image clean-up, blur check and text tidying are written in [Blood](https://github.com/anomalyco/blood) 0.0.26 and compiled to WebAssembly. Text recognition uses Tesseract.js, loaded from jsDelivr. Camera images are processed on the device and are not uploaded.

## Build

Needs Blood 0.0.26, Clang 16+, `wasm-ld` and Python 3.

    sh build.sh

This runs the tests and writes `site/index.html`, the folder to publish.

## Limits

- Tested with a simulated camera only, not yet on the glasses.
- Uses a webcam or phone camera. The XREAL Eye is not supported yet.
