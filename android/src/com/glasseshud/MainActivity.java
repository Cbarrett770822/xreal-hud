package com.glasseshud;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.io.*;
import java.math.BigInteger;
import java.security.SecureRandom;

public final class MainActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView web;
    private TextureView view;
    private Eye eye;
    private PageServer server;
    private CameraManager cameras;
    private CameraManager.AvailabilityCallback watch;
    private Runnable waiting;
    private Voice voice;
    private Speaker speaker;
    private Memories memories;
    private SafeFile todo, calendar;
    private ImageView opening;
    private long comeBack;
    private final Turns.Page turns = new Turns.Page() {
        public void turn(final String json) { main.post(new Runnable() { public void run() {
            js("window.hudTurn&&hudTurn(" + json.replace("\u2028", " ").replace("\u2029", " ") + ")");
            // Google Maps has the route. A moment later this display comes back in front, and Maps keeps guiding behind it.
            if (paused && comeBack > SystemClock.elapsedRealtime()) { comeBack = 0; main.postDelayed(front, 1500); }
        } }); }
        public void ended(final boolean lost) { main.post(new Runnable() { public void run() { js("window.hudTurnEnd&&hudTurnEnd(" + lost + ")"); } }); }
    };
    private final Runnable front = new Runnable() { public void run() {
        try { startActivity(new Intent(MainActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP)); } catch (RuntimeException ignored) { }
    } };
    private KeyBox keys;
    private boolean paused, watching;
    private android.hardware.display.DisplayManager screens;
    private final android.hardware.display.DisplayManager.DisplayListener screenWatch = new android.hardware.display.DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { glasses(true); }
        @Override public void onDisplayRemoved(int id) { glasses(true); }
        @Override public void onDisplayChanged(int id) { }
    };
    private final android.content.BroadcastReceiver usbWatch = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, android.content.Intent i) { glasses(false); }
    };

    // The glasses carry a microphone too, so listening has to start again with whichever one is there now.
    private final Runnable newMicrophone = new Runnable() { public void run() { if (voice != null) voice.restart(100); } };

    private void glasses(boolean screen) {
        main.removeCallbacks(newMicrophone);
        main.postDelayed(newMicrophone, 3000);
        js("window.hudGlassesChanged&&hudGlassesChanged(" + screen + ")");
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        cameras = (CameraManager) getSystemService(CAMERA_SERVICE);
        // The camera draws here. The page covers it, so it is never seen directly.
        view = new TextureView(this);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        eye = new Eye(cameras, view, main, new Runnable() { public void run() { js("window.hudCameraLost&&hudCameraLost()"); } });
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { eye.ready(t); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { eye.gone(t); return false; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture t) { eye.newFrame(); }
        });
        Turns.page = turns;
        keys = new KeyBox(this);
        memories = new Memories(new File(getFilesDir(), "memories"));
        calendar = Alarms.file(this);
        todo = new SafeFile(new File(getFilesDir(), "todo.json"));
        voice = new Voice(this, main, new Voice.Page() {
            public void heard(String list) { js("hudHeard(" + list + ")"); }
            public void hearing(String words) { js("window.hudHearing&&hudHearing(" + quote(words) + ")"); }
            public void listening(boolean on, boolean local) { js("hudListening(" + on + "," + local + ")"); }
            public void status(String text) { js("hudVoiceStatus(" + org.json.JSONObject.quote(text) + ")"); }
            public void stopped(String why) { js("hudVoiceStopped(" + org.json.JSONObject.quote(why) + ")"); }
        });
        speaker = new Speaker(this, main, voice, new Speaker.Page() {
            public void speaking(boolean on) { js("hudSpeaking(" + on + ")"); }
            public void trouble(String why) { js("hudSpeakTrouble(" + org.json.JSONObject.quote(why) + ")"); }
        });
        try {
            server = new PageServer(new PageServer.Source() {
                public InputStream file(String name) throws IOException {
                    if (name.startsWith("memory/")) return memories.open(name.substring(7));
                    return getAssets().open("web/" + name);
                }
                public PageServer.Picture picture() throws Exception { return eye.picture(); }
            }, 38417, new BigInteger(130, new SecureRandom()).toString(32));
            web = new WebView(this);
        } catch (Exception e) {
            TextView t = new TextView(this);
            t.setTextColor(Color.WHITE); t.setTextSize(20); t.setPadding(40, 40, 40, 40);
            t.setText("Could not start: " + e.getMessage());
            root.addView(t);
            return;
        }
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);
        final String home = server.url();
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                if (opening == null) return;
                final View old = opening;
                opening = null;
                old.animate().alpha(0).setStartDelay(150).setDuration(250).withEndAction(new Runnable() { public void run() { root.removeView(old); } });
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return !url.startsWith(home); }
            // Android can end the page's process when memory is short. Start over instead of crashing or staying frozen.
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                web = null;
                v.destroy();
                main.post(new Runnable() { public void run() { recreate(); } });
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "HUDNative");
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        // The logo stays up until the page has drawn itself, so that opening never shows an empty screen.
        opening = new ImageView(this);
        opening.setBackgroundColor(Color.BLACK);
        opening.setScaleType(ImageView.ScaleType.CENTER);
        opening.setImageResource(getResources().getIdentifier("logo", "drawable", getPackageName()));
        root.addView(opening, new FrameLayout.LayoutParams(-1, -1));
        web.loadUrl(home);
        watch = new CameraManager.AvailabilityCallback() {
            @Override public void onCameraAvailable(String id) { eye.taken(id, false); js("window.hudCamerasChanged&&hudCamerasChanged()"); }
            @Override public void onCameraUnavailable(String id) { eye.taken(id, true); }
        };
        cameras.registerAvailabilityCallback(watch, main);
        // The glasses are a USB device and a screen. Either one coming or going means the Eye may have too.
        screens = (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
        screens.registerDisplayListener(screenWatch, main);
        android.content.IntentFilter usb = new android.content.IntentFilter("android.hardware.usb.action.USB_DEVICE_ATTACHED");
        usb.addAction("android.hardware.usb.action.USB_DEVICE_DETACHED");
        registerReceiver(usbWatch, usb);
        watching = true;
    }

    final class Bridge {
        @JavascriptInterface public String cameras() { return eye.list(cameras); }
        // onDestroy then lets go of the camera and the microphone.
        @JavascriptInterface public void quit() { main.post(new Runnable() { public void run() { speaker.stop(); voice.stop(); eye.close(); finishAndRemoveTask(); } }); }
        /** Speaks the text, or stops speaking if it is empty. */
        @JavascriptInterface public void say(final String text) { main.post(new Runnable() { public void run() { speaker.say(text); } }); }
        @JavascriptInterface public String navReady() {
            String on = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return "{\"maps\":" + (getPackageManager().getLaunchIntentForPackage(Turns.MAPS) != null) + ",\"turns\":" + (on != null && on.contains(getPackageName() + "/")) + ",\"back\":" + Settings.canDrawOverlays(MainActivity.this) + "}";
        }
        @JavascriptInterface public void navAllow(final String what) {
            main.post(new Runnable() { public void run() {
                Uri me = Uri.parse("package:" + getPackageName());
                Intent i = what.equals("turns") ? new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                    : what.equals("back") ? new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, me) : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me);
                try { startActivity(i); } catch (RuntimeException e) { js("hudNavTrouble('Android did not open that setting. Look for it in the Settings app.')"); }
            } });
        }
        @JavascriptInterface public void navGo(final String place) {
            main.post(new Runnable() { public void run() {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place) + "&mode=w")).setPackage(Turns.MAPS));
                    comeBack = SystemClock.elapsedRealtime() + 120000;
                } catch (RuntimeException e) { js("hudNavTrouble('Google Maps did not open.')"); }
            } });
        }
        @JavascriptInterface public boolean navStop() { return Turns.stop(); }
        @JavascriptInterface public String navSeen() { return Turns.seen; }
        @JavascriptInterface public void chime(String kind) { Chime.play(kind); }
        @JavascriptInterface public int memoryAdd(String note, String jpeg) {
            byte[] picture = null;
            try { if (jpeg != null && jpeg.length() > 0) picture = android.util.Base64.decode(jpeg, android.util.Base64.DEFAULT); } catch (IllegalArgumentException e) { return 0; }
            return memories.add(System.currentTimeMillis(), note, picture);
        }
        @JavascriptInterface public String memoryList() { return memories.list(); }
        @JavascriptInterface public boolean memoryDescribe(int id, String about) { return memories.describe(id, about); }
        @JavascriptInterface public boolean memoryRemove(int id) { return memories.remove(id); }
        @JavascriptInterface public String calRead() { return calendar.read(); }
        @JavascriptInterface public boolean calWrite(String entries) {
            if (!calendar.write(entries)) return false;
            try { Alarms.channel(MainActivity.this); } catch (ReflectiveOperationException | RuntimeException ignored) { }
            Alarms.schedule(MainActivity.this);
            return true;
        }
        @JavascriptInterface public boolean calAlerts() { return Alarms.allowed(MainActivity.this); }
        @JavascriptInterface public void calAllow() {
            main.post(new Runnable() { public void run() {
                try { startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", getPackageName())); } catch (RuntimeException ignored) { }
            } });
        }
        @JavascriptInterface public String todoRead() { return todo.read(); }
        @JavascriptInterface public boolean todoWrite(String list) { return todo.write(list); }
        @JavascriptInterface public void memoryClear() { memories.clear(); }
        @JavascriptInterface public boolean hasKey() { return keys.has(); }
        @JavascriptInterface public void enterKey() { main.post(new Runnable() { public void run() { keyDialog(); } }); }
        @JavascriptInterface public void ask(final int request, final String model, final String question, final String earlier, final String jpeg) {
            new Thread(new Runnable() { public void run() {
                String answer = null, trouble = null;
                try {
                    String key = null;
                    try { key = keys.read(); } catch (Exception e) { keys.clear(); }
                    if (key == null) throw new Claude.Trouble("Add your Claude API key in the menu first.");
                    answer = Claude.ask(Claude.API, key, Claude.body(model, question, earlier, jpeg));
                } catch (Claude.Trouble e) { trouble = e.getMessage();
                } catch (Exception e) { trouble = "The question could not be sent."; }
                final String code = "hudAnswer(" + request + "," + quote(answer) + "," + quote(trouble) + ")";
                main.post(new Runnable() { public void run() { js(code); } });
            } }, "ask").start();
        }
        @JavascriptInterface public void listen(final boolean on) {
            main.post(new Runnable() { public void run() {
                if (!on) { voice.stop(); return; }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) voice.start();
                else requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 2);
            } });
        }
        @JavascriptInterface public void close() { main.post(new Runnable() { public void run() { eye.close(); } }); }
        @JavascriptInterface public void open(final int request, final String id, final int w, final int h, final int fps) {
            main.post(new Runnable() { public void run() {
                final Runnable go = new Runnable() { public void run() {
                    if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { answer(request, "NotAllowedError"); return; }
                    int r = getWindowManager().getDefaultDisplay().getRotation();
                    int turn = r == Surface.ROTATION_90 ? 270 : r == Surface.ROTATION_270 ? 90 : r == Surface.ROTATION_180 ? 180 : 0;
                    eye.open(id, w, h, fps, turn, new Eye.Opened() { public void done(String error) { answer(request, error); } });
                } };
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) go.run();
                else { waiting = go; requestPermissions(new String[] { Manifest.permission.CAMERA }, 1); }
            } });
        }
    }

    private void answer(int request, String error) { js("hudCameraOpened(" + request + "," + (error == null ? "null" : "'" + error + "'") + ")"); }

    private static String quote(String s) { return s == null ? "null" : org.json.JSONObject.quote(s).replace("\u2028", " ").replace("\u2029", " "); }

    // The key is typed into an Android box, so the page never sees it.
    private void keyDialog() {
        final android.widget.EditText box = new android.widget.EditText(this);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.setHint("sk-ant-...");
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        b.setTitle("Claude API key").setMessage("Paste your key. It is stored encrypted on this device and sent only to Anthropic.").setView(box);
        b.setPositiveButton("Save", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
            String key = box.getText().toString().trim(), said;
            if (!key.matches("sk-ant-[A-Za-z0-9_-]{20,}")) said = "That does not look like a Claude API key. It starts with sk-ant-";
            else try { keys.save(key); said = "Key saved."; } catch (Exception e) { said = "The key could not be saved."; }
            js("hudKey(" + quote(said) + ")");
        } });
        b.setNegativeButton("Cancel", null);
        if (keys.has()) b.setNeutralButton("Remove key", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) { keys.clear(); js("hudKey('Key removed.')"); } });
        b.show();
    }

    private void js(String code) { if (web != null) web.evaluateJavascript(code, null); }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == 2) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) voice.start();
            else js("hudVoiceStopped('Microphone permission was refused. Allow it in Android settings to use voice.')");
            return;
        }
        Runnable go = waiting;
        waiting = null;
        if (go != null) go.run();
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override public void onBackPressed() { js("window.hudBack&&hudBack()"); }

    // onStop, not onPause: the permission question pauses the app but must not close the camera.
    @Override protected void onStop() { super.onStop(); Alarms.visible = false;
        Alarms.handled(this, System.currentTimeMillis());
        Alarms.schedule(this);
        paused = true; speaker.stop(); voice.pause(); eye.close(); if (web != null) web.onPause(); }

    @Override protected void onStart() {
        super.onStart();
        if (paused && web != null) { web.onResume(); js("window.hudCameraLost&&hudCameraLost();window.hudCamerasChanged&&hudCamerasChanged()"); }
        Alarms.visible = true;
        Alarms.clear(this);
        voice.resume();
        paused = false;
        String t = Turns.latest;
        if (t != null) turns.turn(t); else js("window.hudNavBack&&hudNavBack()");
    }

    @Override protected void onDestroy() {
        if (Turns.page == turns) Turns.page = null;
        main.removeCallbacks(front);
        if (watch != null) cameras.unregisterAvailabilityCallback(watch);
        if (watching) { screens.unregisterDisplayListener(screenWatch); unregisterReceiver(usbWatch); }
        speaker.shutdown();
        voice.stop();
        eye.close();
        if (server != null) server.stop();
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }
}
