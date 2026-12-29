# Glasses HUD

A see-through heads-up display for XREAL glasses. Black areas look transparent in the glasses: text sits on the left and the right side stays clear. Tap, press Space, or turn on Auto read in the menu to read printed English text in front of the camera.

The clock, image clean-up, blur check and text tidying are written in [Blood](https://github.com/anomalyco/blood) 0.0.26 and compiled to WebAssembly. Text recognition uses Tesseract.js (Apache 2.0), bundled in `site/ocr`. Camera images are processed on the device and are not uploaded.

## Build

Needs Blood 0.0.26, Clang 16+, `wasm-ld` and Python 3.

    sh build.sh

This runs the tests and writes `site/index.html`, the folder to publish.

## Using the XREAL Eye on a Beam Pro

Web pages see the Beam Pro's rear camera unless the Eye is set as the main camera. In the My Glasses app, turn on Default Air Casting, plug in the glasses, then turn on Capture with Glasses (Beta). If the picture is sideways, set Picture angle in the app's menu.

## Limits

- Tested in Chromium with simulated cameras. The XREAL Eye has not been confirmed in a browser yet.
- Reads printed English only.
