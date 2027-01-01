package com.glasseshud;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.speech.*;
import java.util.ArrayList;
import java.util.Arrays;
import org.json.JSONArray;

/** Listens phrase after phrase with Android's speech recognizer, on the device itself where Android offers that. Main thread only. */
final class Voice {
    interface Page { void heard(String list); void hearing(String words); void listening(boolean on, boolean local); void stopped(String why); void status(String text); }

    private static final int SILENT_MS = 10000, LONGEST_MS = 45000;

    private final Context context;
    private final Handler main;
    private final Page page;
    private SpeechRecognizer ears;
    private boolean on, paused, held;
    private final Hush hush;
    private boolean onDevice = true, preferOffline = true;
    private int faults = 0, hangs = 0;
    private long began, sign;
    private float loudest = -100;
    private boolean open;
    private String told = "";
    private final Runnable again = new Runnable() { public void run() { begin(); } };
    private final Runnable unmute = new Runnable() { public void run() { unmute(); } };

    Voice(Context context, Handler main, Page page) {
        this.context = context; this.main = main; this.page = page;
        hush = new Hush(new Hush.Sound() {
            final AudioManager audio = (AudioManager) Voice.this.context.getSystemService(Context.AUDIO_SERVICE);
            final android.content.SharedPreferences store = Voice.this.context.getSharedPreferences("hush", Context.MODE_PRIVATE);
            public boolean playing() { return audio.isMusicActive(); }
            public boolean silent(int stream) { return audio.isStreamMute(stream); }
            public void set(int stream, boolean mute) { audio.adjustStreamVolume(stream, mute ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, 0); }
            public int ringer() { return audio.getRingerMode(); }
            public void ringer(int mode) { audio.setRingerMode(mode); }
            public int load(String name, int other) { return store.getInt(name, other); }
            public void save(String name, int value) { store.edit().putInt(name, value).commit(); }
        });
        hush.off();
    }

    private final Runnable tick = new Runnable() { public void run() {
        hush.tick();
        main.postDelayed(this, 1000);
        long now = SystemClock.elapsedRealtime();
        if (!open) return;
        // The recognizer reports the sound level all the time while it listens. If even that stops, it has hung,
        // for example because unplugging the glasses took its microphone away.
        if (now - sign > SILENT_MS) {
            if (++hangs % 2 == 0) { onDevice = false; preferOffline = false; }
            say("The speech service stopped responding. Restarting it.");
            restart(300);
        } else if (now - began > LONGEST_MS) restart(300);
    } };

    /** Starts afresh, for example after the microphone changed. */
    void restart(int ms) {
        if (!on || paused || held) return;
        open = false;
        drop();
        later(ms);
    }

    private void say(String text) { if (!text.equals(told)) { told = text; page.status(text); } }

    void start() { if (on) return; on = true; faults = 0; hangs = 0; onDevice = true; preferOffline = true; begin(); }
    void stop() { on = false; quiet(); }
    void pause() { paused = true; quiet(); }
    void resume() { if (!paused) return; paused = false; if (on) begin(); }

    /** Stops listening so that the app can speak, then runs the next step once the sound is back on. */
    void hold(Runnable then) {
        held = true;
        if (!on || paused) { unmute(); main.post(then); return; }
        quiet();
        main.removeCallbacks(unmute);
        main.postDelayed(unmute, 450);
        main.postDelayed(then, 500);
    }

    void release() { if (!held) return; held = false; if (on && !paused) later(300); }

    private void quiet() {
        open = false;
        main.removeCallbacks(again);
        drop();
        main.removeCallbacks(tick);
        // The recognizer may still play its closing tone.
        main.postDelayed(unmute, 700);
        page.listening(false, false);
    }

    private void drop() { if (ears != null) { try { ears.destroy(); } catch (Exception ignored) { } ears = null; } }

    private SpeechRecognizer make() {
        if (onDevice && Build.VERSION.SDK_INT >= 31) {
            try {
                Object ok = SpeechRecognizer.class.getMethod("isOnDeviceRecognitionAvailable", Context.class).invoke(null, context);
                if (Boolean.TRUE.equals(ok)) return (SpeechRecognizer) SpeechRecognizer.class.getMethod("createOnDeviceSpeechRecognizer", Context.class).invoke(null, context);
            } catch (Exception ignored) { }
        }
        onDevice = false;
        return SpeechRecognizer.isRecognitionAvailable(context) ? SpeechRecognizer.createSpeechRecognizer(context) : null;
    }

    private void begin() {
        main.removeCallbacks(again);
        if (!on || paused || held) return;
        try {
            if (ears == null) {
                ears = make();
                if (ears == null) { give("This device has no speech recognition. Install Speech Services by Google from the Play Store."); return; }
                ears.setRecognitionListener(new Listener(ears));
            }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            // From Android 13 on, this helps the recognizer to write "Glass" and not "class".
            i.putStringArrayListExtra("android.speech.extra.BIASING_STRINGS", new ArrayList<String>(Arrays.asList("Glass", "Glass, what is this", "Glass, read this", "Glass, show my list", "Glass, remind me to")));
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
            if (preferOffline) i.putExtra("android.speech.extra.PREFER_OFFLINE", true);
            mute();
            main.removeCallbacks(tick);
            main.postDelayed(tick, 1000);
            began = sign = SystemClock.elapsedRealtime();
            loudest = -100;
            open = true;
            ears.startListening(i);
        } catch (Exception e) { give("Voice could not start: " + e.getMessage()); }
    }

    private void give(String why) { on = false; quiet(); page.stopped(why); }

    private void later(int ms) { main.removeCallbacks(again); main.postDelayed(again, ms); }

    // Android plays a tone whenever recognition starts or stops. Hush keeps those tones silent for the whole
    // listening time, but steps aside for music, and always puts the sound back.
    private void mute() { main.removeCallbacks(unmute); hush.on(); }
    private void unmute() { main.removeCallbacks(unmute); hush.off(); }

    private static String name(int code) {
        switch (code) {
            case 1: return "the network was too slow";
            case 2: return "no network for the speech service";
            case 3: return "the microphone could not be used";
            case 4: return "the speech service had an error";
            case 5: return "the speech service lost its connection";
            case 8: return "the speech service is busy";
            case 10: return "too many requests to the speech service";
            case 11: return "the speech service disconnected";
            case 12: case 13: return "English is not installed for speech";
            default: return "speech error " + code;
        }
    }

    private final class Listener implements RecognitionListener {
        private final SpeechRecognizer mine;
        Listener(SpeechRecognizer mine) { this.mine = mine; }
        public void onReadyForSpeech(Bundle b) { if (mine == ears) { sign(); page.listening(true, onDevice); } }
        private void sign() { sign = SystemClock.elapsedRealtime(); }
        public void onBeginningOfSpeech() { if (mine == ears) sign(); }
        public void onRmsChanged(float v) { if (mine == ears) { sign(); if (v > loudest) loudest = v; } }
        public void onBufferReceived(byte[] b) { }
        public void onEndOfSpeech() { if (mine == ears) sign(); }
        public void onPartialResults(Bundle b) {
            if (mine != ears || !open) return;
            sign();
            ArrayList<String> all = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (all != null && !all.isEmpty() && all.get(0) != null && all.get(0).trim().length() > 0) page.hearing(all.get(0));
        }
        public void onEvent(int type, Bundle b) { }
        public void onResults(Bundle b) {
            if (mine != ears) return;
            open = false;
            faults = 0;
            hangs = 0;
            say("Working. Speech was understood.");
            ArrayList<String> all = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (all != null && !all.isEmpty()) page.heard(new JSONArray(all).toString().replace("\u2028", " ").replace("\u2029", " "));
            later(150);
        }
        public void onError(int code) {
            if (mine != ears) return;
            open = false;
            // 6 and 7 only mean that nobody spoke or that nothing was understood.
            if (code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || code == SpeechRecognizer.ERROR_NO_MATCH) {
                faults = 0;
                say(code == SpeechRecognizer.ERROR_NO_MATCH ? "Heard sound but no clear words." : loudest < 1 ? "Listening, but the microphone hears almost nothing." : "Listening. No speech yet.");
                later(150);
                return;
            }
            if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { give("Android refused the microphone. Allow it in Android settings."); return; }
            drop();
            page.listening(false, false);
            // 12 and 13 mean that the language is not on the device, so fall back one step at a time.
            if (code == 12 || code == 13) { if (onDevice) { onDevice = false; later(200); return; } if (preferOffline) { preferOffline = false; later(200); return; } }
            if (++faults == 2) { onDevice = false; preferOffline = false; }
            say("Trying again: " + name(code) + ".");
            later(code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 800 : Math.min(10000, 1000 * faults));
        }
    }
}
