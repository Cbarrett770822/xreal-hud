# Glasses HUD

A see-through heads-up display for XREAL glasses. Black areas look transparent in the glasses: text sits on the left and the right side stays clear. Tap, press Space, or turn on Auto read in the menu to read printed English text in front of the camera.

The clock, image clean-up, blur check and text tidying are written in [Blood](https://github.com/anomalyco/blood) 0.0.26 and compiled to WebAssembly. Text recognition uses Tesseract.js (Apache 2.0), bundled in `site/ocr`. Camera images are processed on the device. One is uploaded only when you ask Claude a question in the Android app.

## Build

Needs Blood 0.0.26, Clang 16+, `wasm-ld` and Python 3.

    sh build.sh

This runs the tests and writes `site/index.html`, the folder to publish.

## Android app for the XREAL Eye

On the Beam Pro, Chrome opens the rear camera slot but gets no picture while the XREAL Eye is using it. The app in `android/` shows the same display and opens the camera directly. Build it with `android/build.sh`; the installer is published as `site/glasses-hud.apk`.

In My Glasses, Default Air Casting and Capture with Glasses (Beta) must be on.

Voice commands can be turned on in the app's menu. The phrases are matched in `hud.blood`.

Say "Ask" and a question to send one picture to Claude (the Anthropic API). Each person enters their own API key in the app's menu. It is stored encrypted with Android's key store and is never part of this repository or the installer.

## Limits

- Voice commands use Android's speech recognizer, on the device where available. Otherwise audio may go to the speech service.
- Reads printed English only.
