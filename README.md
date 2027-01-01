# Glasses HUD

A see-through heads-up display for XREAL glasses. Black areas look transparent in the glasses: text sits on the left and the right side stays clear. In the Android app, tap or say "Read" and Claude reads the text in front of you.

The clock and the matching of spoken commands are written in [Blood](https://github.com/anomalyco/blood) 0.0.26 and compiled to WebAssembly.

## Build

Needs Blood 0.0.26, Clang 16+, `wasm-ld` and Python 3.

    sh build.sh

This runs the tests and writes `site/index.html`, the folder to publish.

## Android app for the XREAL Eye

On the Beam Pro, Chrome opens the rear camera slot but gets no picture while the XREAL Eye is using it. The app in `android/` shows the same display and opens the camera directly. Build it with `android/build.sh`; the installer is published as `site/glasses-hud.apk`.

In My Glasses, Default Air Casting and Capture with Glasses (Beta) must be on.

Voice commands can be turned on in the app's menu. The phrases are matched in `hud.blood`.

Every spoken command starts with "Glass". What follows is a command, or otherwise a question for Claude. Without "Glass", speech is ignored, except an answer to a question on the display and, for 20 seconds after an answer, a reply to Claude.

A tap, "Glass, read" or a spoken question sends one picture to Claude (the Anthropic API). Nothing is sent otherwise. Each person enters their own API key in the app's menu. It is stored encrypted with Android's key store and is never part of this repository or the installer.

Say "Remember this", or "Remember" and a note, to save a picture. Memories stay in the app's private folder on the device. Claude sees each new picture once to describe it, and gets the saved texts only with a question that sounds like it is about one, such as "Where did I park?".

The display rests as a dot and a clock. The dot breathes while listening, spins while Claude thinks, pulses while speaking, shows a shrinking ring while you can reply, and turns amber for a problem. Tap it for the menu. Answers fade once there has been time to read them, unless Keep answers on screen is on. The camera picture shows briefly when one is taken, or always, or never. The logo source is `art/logo.svg`.

Say "Show me how to get to" and a place. The Google Maps app on the device works out the walk and guides, and Glasses HUD shows the next turn from its notification. This needs Notification access, which the app uses only for Google Maps, and optionally Display over other apps, so that the display comes back by itself. Nothing from the notification is stored or sent. For walking, not for driving.

Say "Add milk to my list", "Show my list", "Done number 2" or "Undo" for the to-do list, or use the To-do page in the menu. It stays on the device and is not sent to Claude.

Say "Remind me to call Mum at 5" or "Add dentist on Tuesday at 3" for the calendar, which works on the device without an account. `web/when.js` finds the date in the words, and the display asks before it saves. Alerts show on the display, or as Android notifications when it is closed.

Answers are read aloud with Android's own voice. Say "Sound off" or "Sound on" to change that.

## Limits

- Voice commands use Android's speech recognizer, on the device where available. Otherwise audio may go to the speech service.
- Reading and questions need the Android app, an API key and internet.

## The website

`site/index.html` is the product page, written by `python3 web/home.py` from `web/home.html`. Run it after each release so that it shows the right version and size. The browser version of the display is `site/app.html`, written by `build.sh`. The fonts in `site/fonts` (Gabarito and Atkinson Hyperlegible Next) are under the SIL Open Font License.
