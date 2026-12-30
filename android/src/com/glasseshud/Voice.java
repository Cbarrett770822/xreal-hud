package com.glasseshud;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.speech.*;
import java.util.ArrayList;
import org.json.JSONArray;

/** Listens phrase after phrase with Android's speech recognizer, on the device itself where Android offers that. Main thread only. */
final class Voice {
    interface Page { void heard(String list); void listening(boolean on, boolean local); void stopped(String why); }

    private final Context context;
    private final Handler main;
    private final Page page;
    private SpeechRecognizer ears;
    private boolean on, paused;
    private final Hush hush;
    private boolean onDevice = true, preferOffline = true;
    private int faults = 0;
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

    private final Runnable tick = new Runnable() { public void run() { hush.tick(); main.postDelayed(this, 1000); } };

    void start() { if (on) return; on = true; faults = 0; onDevice = true; preferOffline = true; begin(); }
    void stop() { on = false; quiet(); }
    void pause() { paused = true; quiet(); }
    void resume() { if (!paused) return; paused = false; if (on) begin(); }

    private void quiet() {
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
        if (!on || paused) return;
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
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
            if (preferOffline) i.putExtra("android.speech.extra.PREFER_OFFLINE", true);
            mute();
            main.removeCallbacks(tick);
            main.postDelayed(tick, 1000);
            ears.startListening(i);
        } catch (Exception e) { give("Voice could not start: " + e.getMessage()); }
    }

    private void give(String why) { on = false; quiet(); page.stopped(why); }

    private void later(int ms) { main.removeCallbacks(again); main.postDelayed(again, ms); }

    // Android plays a tone whenever recognition starts or stops. Hush keeps those tones silent for the whole
    // listening time, but steps aside for music, and always puts the sound back.
    private void mute() { main.removeCallbacks(unmute); hush.on(); }
    private void unmute() { main.removeCallbacks(unmute); hush.off(); }

    private final class Listener implements RecognitionListener {
        private final SpeechRecognizer mine;
        Listener(SpeechRecognizer mine) { this.mine = mine; }
        public void onReadyForSpeech(Bundle b) { if (mine == ears) page.listening(true, onDevice); }
        public void onBeginningOfSpeech() { }
        public void onRmsChanged(float v) { }
        public void onBufferReceived(byte[] b) { }
        public void onEndOfSpeech() { }
        public void onPartialResults(Bundle b) { }
        public void onEvent(int type, Bundle b) { }
        public void onResults(Bundle b) {
            if (mine != ears) return;
            faults = 0;
            ArrayList<String> all = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (all != null && !all.isEmpty()) page.heard(new JSONArray(all).toString().replace("\u2028", " ").replace("\u2029", " "));
            later(150);
        }
        public void onError(int code) {
            if (mine != ears) return;
            // 6 and 7 only mean that nobody spoke or that nothing was understood.
            if (code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || code == SpeechRecognizer.ERROR_NO_MATCH) { faults = 0; later(150); return; }
            if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { give("Android refused the microphone. Allow it in Android settings."); return; }
            drop();
            page.listening(false, false);
            // 12 and 13 mean that the language is not on the device, so fall back one step at a time.
            if (code == 12 || code == 13) { if (onDevice) { onDevice = false; later(200); return; } if (preferOffline) { preferOffline = false; later(200); return; } }
            if (++faults == 2) { onDevice = false; preferOffline = false; }
            if (faults >= 6) { give("Voice stopped working (code " + code + "). Turn it on again in the menu."); return; }
            later(code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 800 : 1000 * faults);
        }
    }
}
