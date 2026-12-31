package com.glasseshud;

import android.content.Context;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.Locale;

/** Reads answers aloud with Android's own voice. Listening is held meanwhile, so the app never hears itself. Main thread only. */
final class Speaker {
    interface Page { void speaking(boolean on); void trouble(String why); }

    private final Context context;
    private final Handler main;
    private final Voice voice;
    private final Page page;
    private final AudioManager audio;
    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() { public void onAudioFocusChange(int change) { } };
    private TextToSpeech tts;
    private boolean ready, speaking, focused;
    private int turn = 0;
    // If the voice never reports that it has finished, listening must still come back.
    private Runnable limit;

    Speaker(Context context, Handler main, Voice voice, Page page) {
        this.context = context; this.main = main; this.voice = voice; this.page = page;
        audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }

    void say(final String text) {
        stop();
        if (text == null || text.trim().length() == 0) return;
        final int me = turn;
        speaking = true;
        page.speaking(true);
        guard(me, 12000 + text.length() * 130);
        voice.hold(new Runnable() { public void run() { if (me == turn) speak(me, text); } });
    }

    void stop() {
        turn++;
        if (tts != null) { try { tts.stop(); } catch (Exception ignored) { } }
        end();
    }

    void shutdown() { stop(); forget(); }

    private void guard(final int me, int ms) {
        if (limit != null) main.removeCallbacks(limit);
        limit = new Runnable() { public void run() { if (me == turn) { forget(); stop(); } } };
        main.postDelayed(limit, ms);
    }

    private void forget() { ready = false; if (tts != null) { try { tts.shutdown(); } catch (Exception ignored) { } tts = null; } }

    private void speak(final int me, final String text) {
        if (ready) { now(me, text); return; }
        forget();
        final TextToSpeech[] mine = new TextToSpeech[1];
        mine[0] = tts = new TextToSpeech(context, new TextToSpeech.OnInitListener() { public void onInit(final int status) {
            main.post(new Runnable() { public void run() {
                if (tts != mine[0] || tts == null) return;
                if (status != TextToSpeech.SUCCESS) { forget(); if (me == turn) fail("This device has no voice for speaking. Install Speech Services by Google."); return; }
                tts.setLanguage(Locale.US);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { finished(id); }
                    @Override public void onError(String id) { finished(id); }
                });
                ready = true;
                if (me == turn) now(me, text);
            } });
        } });
    }

    private void now(int me, String text) {
        focused = true;
        audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, (Bundle) null, "" + me) != TextToSpeech.SUCCESS) { forget(); fail("The answer could not be spoken."); }
    }

    private void fail(String why) { stop(); page.trouble(why); }

    private void finished(final String id) { main.post(new Runnable() { public void run() { if (id != null && id.equals("" + turn)) end(); } }); }

    private void end() {
        if (limit != null) { main.removeCallbacks(limit); limit = null; }
        if (!speaking) return;
        speaking = false;
        if (focused) { focused = false; audio.abandonAudioFocus(focus); }
        voice.release();
        page.speaking(false);
    }
}
