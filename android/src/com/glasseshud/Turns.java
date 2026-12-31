package com.glasseshud;

import android.app.Notification;
import android.app.PendingIntent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.service.notification.*;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import org.json.*;

/**
 * Reads the turns that Google Maps puts in its notification while it navigates. Android offers this service every
 * notification, but it looks at nothing except those from Google Maps, and stores and sends none of them.
 */
public final class Turns extends NotificationListenerService {
    static final String MAPS = "com.google.android.apps.maps";
    interface Page { void turn(String json); void ended(boolean lost); }

    static volatile Page page;
    static volatile String latest;
    /** What Maps last sent, in plain text, for the Navigation page in the menu. */
    static volatile String seen = "";
    static volatile Turns live;
    private volatile String key;

    @Override public void onListenerConnected() {
        live = this;
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification n : all) onNotificationPosted(n);
        } catch (RuntimeException ignored) { }
    }

    // Called from Android 7 on. The build library is older, so there is no @Override.
    public void onListenerDisconnected() { live = null; end(true); }
    @Override public void onDestroy() { live = null; end(true); super.onDestroy(); }

    @Override public void onNotificationPosted(StatusBarNotification n) {
        if (n == null || !MAPS.equals(n.getPackageName())) return;
        Notification note = n.getNotification();
        if (note == null || (note.flags & Notification.FLAG_ONGOING_EVENT) == 0) return;
        try {
            Bundle x = note.extras;
            StringBuilder many = new StringBuilder();
            CharSequence[] rows = x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if (rows != null) for (CharSequence r : rows) many.append(r).append('\n');
            CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE), text = x.getCharSequence(Notification.EXTRA_TEXT), sub = x.getCharSequence(Notification.EXTRA_SUB_TEXT);
            JSONObject t = Turn.read(note.category, Turn.lines(title, text, x.getCharSequence(Notification.EXTRA_BIG_TEXT), many, x.getCharSequence("android.shortCriticalText"),
                x.getCharSequence(Notification.EXTRA_INFO_TEXT), x.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)), sub == null ? null : sub.toString());
            StringBuilder all = new StringBuilder("category: " + note.category);
            for (String k : x.keySet()) { Object v = x.get(k); if (v instanceof CharSequence && k.startsWith("android.")) all.append('\n').append(k.substring(8)).append(": ").append(v); }
            if (rows != null) all.append("\nlines: ").append(many);
            if (note.actions != null) for (Notification.Action a : note.actions) all.append("\nbutton: ").append(a.title);
            all.append("\npicture: ").append(note.getLargeIcon() != null).append(", own layout: ").append(note.contentView != null || note.bigContentView != null);
            seen = all.toString();
            if (t == null) return;
            icon(note, t);
            key = n.getKey();
            latest = t.toString();
            Page p = page;
            if (p != null) p.turn(latest);
        } catch (Exception e) { seen = "Could not be read: " + e; }
    }

    @Override public void onNotificationRemoved(StatusBarNotification n) {
        if (n != null && MAPS.equals(n.getPackageName()) && n.getKey().equals(key)) end(false);
    }

    private void end(boolean lost) {
        boolean was = latest != null;
        latest = null;
        key = null;
        Page p = page;
        if (was && p != null) p.ended(lost);
    }

    /** The arrow Maps draws. "mask" says that it has a clear background, so the page can recolor it. */
    private void icon(Notification note, JSONObject t) throws JSONException {
        if (note.getLargeIcon() == null) return;
        Drawable d = note.getLargeIcon().loadDrawable(this);
        if (d == null) return;
        int size = 160;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight());
        float k = Math.min(size / (float) w, size / (float) h);
        int dw = Math.round(w * k), dh = Math.round(h * k);
        d.setBounds((size - dw) / 2, (size - dh) / 2, (size + dw) / 2, (size + dh) / 2);
        d.draw(new Canvas(b));
        int[] p = new int[size * size];
        b.getPixels(p, 0, size, 0, 0, size, size);
        int clear = 0, solid = 0;
        for (int c : p) { int a = c >>> 24; if (a < 40) clear++; else if (a > 200) solid++; }
        if (solid < 60) return;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        t.put("icon", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)).put("mask", clear > p.length / 5);
    }

    /** Presses the notification's own button that ends navigation. */
    static boolean stop() {
        Turns me = live;
        if (me == null) return false;
        try {
            for (StatusBarNotification n : me.getActiveNotifications()) {
                if (!MAPS.equals(n.getPackageName()) || n.getNotification().actions == null) continue;
                for (Notification.Action a : n.getNotification().actions)
                    if (a.title != null && a.actionIntent != null && a.title.toString().matches("(?i).*\\b(exit|stop|end|close|keluar|tamat|henti)\\b.*")) { a.actionIntent.send(); return true; }
            }
        } catch (PendingIntent.CanceledException | RuntimeException ignored) { }
        return false;
    }
}
