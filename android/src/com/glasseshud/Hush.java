package com.glasseshud;

/** Silences the recognizer's tones. What it silenced is saved, so the sound comes back even after a crash. */
final class Hush {
    interface Sound {
        boolean playing();
        boolean silent(int stream);
        void set(int stream, boolean mute);
        int ringer();
        void ringer(int mode);
        int load(String name, int other);
        void save(String name, int value);
    }
    // AudioManager's numbers for the streams that recognizers use: system, media, notification.
    static final int SYSTEM = 1, MEDIA = 3, NOTICE = 5;
    private static final int[] STREAMS = { MEDIA, SYSTEM, NOTICE };
    private static final int NORMAL = 2;

    private final Sound sound;
    private int busy = 0;
    private boolean yield;

    Hush(Sound sound) { this.sound = sound; }

    void on() {
        boolean playing = sound.playing();
        for (int s : STREAMS) if (!held(s) && !(s == MEDIA && (playing || yield)) && (s == MEDIA || sound.ringer() == NORMAL || sound.load("ringer", -1) == NORMAL)) take(s);
    }

    /** Once a second while listening. A tone is short, so sound that lasts is something the person is playing. */
    void tick() {
        busy = sound.playing() ? busy + 1 : 0;
        if (busy >= 3) { yield = true; if (held(MEDIA)) give(MEDIA); }
        else if (busy == 0 && yield) { yield = false; }
    }

    void off() {
        busy = 0;
        yield = false;
        for (int s : STREAMS) if (held(s)) give(s);
        int before = sound.load("ringer", -1);
        if (before >= 0) {
            try { if (sound.ringer() != before) sound.ringer(before); } catch (RuntimeException ignored) { }
            sound.save("ringer", -1);
        }
    }

    private boolean held(int s) { return sound.load("s" + s, 0) == 1; }

    private void take(int s) {
        try {
            if (sound.silent(s)) return;
            if (s != MEDIA && sound.load("ringer", -1) < 0) sound.save("ringer", sound.ringer());
            sound.save("s" + s, 1);
            sound.set(s, true);
        } catch (RuntimeException notAllowed) { sound.save("s" + s, 0); }
    }

    private void give(int s) {
        try { sound.set(s, false); } catch (RuntimeException ignored) { }
        sound.save("s" + s, 0);
    }
}
