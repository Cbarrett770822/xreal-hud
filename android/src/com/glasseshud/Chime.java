package com.glasseshud;

import android.media.*;

/** Short, soft tones. Listening silences the media channel to stop Android's beeps, so these use the voice channel, which also follows the glasses. */
final class Chime {
    static final int RATE = 24000;

    /** One rounded note for "heard you", two rising for "saved", two falling for a problem. */
    static short[] make(String kind) {
        double[] notes = kind.equals("saved") ? new double[] { 659, 988 } : kind.equals("alert") ? new double[] { 784, 988, 1175, 988 } : kind.equals("trouble") ? new double[] { 523, 392 } : new double[] { 784 };
        int step = RATE / 11, length = RATE / 4, all = step * (notes.length - 1) + length;
        double[] mix = new double[all];
        for (int n = 0; n < notes.length; n++) for (int i = 0; i < length; i++) {
            double t = i / (double) RATE, in = Math.min(1, t / 0.012), out = Math.min(1, (length - 1 - i) / (0.02 * RATE));
            mix[n * step + i] += Math.sin(2 * Math.PI * notes[n] * t) * in * out * Math.exp(-t * 16);
        }
        short[] s = new short[all];
        for (int i = 0; i < all; i++) s[i] = (short) Math.round(Math.max(-1, Math.min(1, mix[i] * 0.22)) * 32767);
        return s;
    }

    static void play(final String kind) {
        new Thread(new Runnable() { public void run() {
            AudioTrack track = null;
            try {
                short[] s = make(kind);
                track = new AudioTrack(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    s.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
                track.write(s, 0, s.length);
                track.play();
                Thread.sleep(s.length * 1000L / RATE + 150);
            } catch (Exception ignored) {
            } finally { if (track != null) track.release(); }
        } }, "chime").start();
    }
}
