package com.glasseshud;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.concurrent.*;
import org.json.*;

/**
 * Opens a camera on a TextureView, the way ordinary camera apps do, and hands out JPEG pictures.
 * open(), close() and the callbacks belong to the main thread. The camera itself is only touched on a worker
 * thread, because Android's camera calls can block for seconds when the glasses are unplugged.
 */
final class Eye {
    interface Opened { void done(String error); }

    private static final int OPEN_LIMIT_MS = 7000, STUCK_MS = 5000;

    private final CameraManager manager;
    private final TextureView view;
    private final Handler main;
    private final Runnable lost;
    private Worker worker;
    private volatile Shot current;
    private volatile SurfaceTexture texture;
    private volatile long frames = 0;
    private long served = 0;
    private Bitmap bitmap;

    Eye(CameraManager manager, TextureView view, Handler main, Runnable lost) {
        this.manager = manager; this.view = view; this.main = main; this.lost = lost;
    }

    void ready(SurfaceTexture t) { texture = t; }
    void newFrame() { frames++; }

    /** Takes over the texture, so that it is released only after the camera has let go of it. */
    void gone(final SurfaceTexture t) {
        texture = null;
        close();
        worker().post(new Runnable() { public void run() { t.release(); } });
    }

    private final java.util.Set<String> taken = java.util.Collections.synchronizedSet(new java.util.TreeSet<String>());

    /** Android says when a camera is opened or freed by anyone, this app included. */
    void taken(String id, boolean yes) { if (yes) taken.add(id); else taken.remove(id); }

    // The words after the bar are shown to the person, so that a failure can be told apart from another app's use.
    private static String state(int code) {
        return "NotReadableError|" + (code == CameraDevice.StateCallback.ERROR_CAMERA_IN_USE ? "in use by another app" : code == CameraDevice.StateCallback.ERROR_MAX_CAMERAS_IN_USE ? "too many cameras in use"
            : code == CameraDevice.StateCallback.ERROR_CAMERA_DISABLED ? "blocked by Android" : code == CameraDevice.StateCallback.ERROR_CAMERA_DEVICE ? "camera fault" : code == CameraDevice.StateCallback.ERROR_CAMERA_SERVICE ? "camera service fault" : "error " + code);
    }

    private static String reason(Exception e) {
        if (!(e instanceof CameraAccessException)) return "NotReadableError|" + e.getClass().getSimpleName();
        int r = ((CameraAccessException) e).getReason();
        return "NotReadableError|" + (r == CameraAccessException.CAMERA_IN_USE ? "in use by another app" : r == CameraAccessException.MAX_CAMERAS_IN_USE ? "too many cameras in use"
            : r == CameraAccessException.CAMERA_DISABLED ? "blocked by Android" : r == CameraAccessException.CAMERA_DISCONNECTED ? "camera disconnected" : "camera fault");
    }

    String list(CameraManager m) {
        JSONArray all = new JSONArray();
        Shot mine = current;
        try {
            for (String id : m.getCameraIdList()) {
                Integer f = m.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                String face = f == null ? "other" : f == CameraCharacteristics.LENS_FACING_BACK ? "environment" : f == CameraCharacteristics.LENS_FACING_FRONT ? "user" : "external";
                String name = face.equals("environment") ? "rear, or Xreal Eye" : face.equals("user") ? "front" : face;
                all.put(new JSONObject().put("id", id).put("facing", face).put("label", "Camera " + id + " (" + name + ")").put("busy", taken.contains(id) && !(mine != null && mine.id.equals(id))));
            }
        } catch (Exception ignored) { }
        return all.toString();
    }

    void open(String id, int w, int h, int fps, int turn, Opened then) {
        close();
        final Shot s = new Shot(worker(), id, w, h, fps, turn, then);
        current = s;
        s.on.post(new Runnable() { public void run() { s.open(); } });
        main.postDelayed(new Runnable() { public void run() { s.tooLate(); } }, OPEN_LIMIT_MS);
    }

    void close() {
        final Shot s = current;
        current = null;
        if (s != null) s.drop();
    }

    // A camera call that never comes back must not block the next attempt, so a stuck worker is replaced.
    // The old one is left running: when its call does return, it still has to let go of the camera.
    private Worker worker() {
        if (worker == null || worker.stuck()) worker = new Worker();
        return worker;
    }

    private static final class Worker {
        final HandlerThread thread = new HandlerThread("camera");
        final Handler handler;
        private volatile long since = 0;
        Worker() { thread.start(); handler = new Handler(thread.getLooper()); }
        boolean stuck() { long s = since; return s != 0 && SystemClock.elapsedRealtime() - s > STUCK_MS; }
        void post(final Runnable job) { handler.post(new Runnable() { public void run() { timed(job); } }); }
        void timed(Runnable job) { since = SystemClock.elapsedRealtime(); try { job.run(); } finally { since = 0; } }
    }

    /** One attempt at one camera. Everything but tell(), drop() and tooLate() runs on the worker. */
    private final class Shot {
        final Worker on;
        private final String id;
        private final int wantW, wantH, fps;
        final int turn;
        private final Opened then;
        private boolean told;
        volatile boolean running, dropped, mirror;
        volatile Size size = new Size(1280, 720);
        private CameraDevice device;
        private CameraCaptureSession session;
        private Surface surface;

        Shot(Worker on, String id, int w, int h, int fps, int turn, Opened then) { this.on = on; this.id = id; wantW = w; wantH = h; this.fps = fps; this.turn = turn; this.then = then; }

        void tell(final String error) { main.post(new Runnable() { public void run() { if (!told) { told = true; then.done(error); } } }); }

        void drop() {
            dropped = true;
            running = false;
            tell("AbortError");
            on.post(new Runnable() { public void run() { shut(); } });
        }

        void tooLate() { if (!told) { if (current == this) current = null; told = true; then.done("NotReadableError|no answer from the camera"); drop(); } }

        private void fail(String error) { running = false; shut(); tell(error); }

        private void shut() {
            running = false;
            if (session != null) { try { session.close(); } catch (Exception ignored) { } session = null; }
            if (device != null) { try { device.close(); } catch (Exception ignored) { } device = null; }
            if (surface != null) { surface.release(); surface = null; }
        }

        void open() {
            try {
                // After the app returns to the front, the texture can take a moment to come back.
                for (int i = 0; i < 40 && texture == null && !dropped; i++) SystemClock.sleep(50);
                SurfaceTexture t = texture;
                if (dropped) return;
                if (t == null) { fail("NotReadableError|the screen was not ready"); return; }
                final CameraCharacteristics info = manager.getCameraCharacteristics(id);
                StreamConfigurationMap map = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                Size[] sizes = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
                if (sizes == null || sizes.length == 0) { fail("NotReadableError|no picture sizes"); return; }
                Size best = null; long gap = Long.MAX_VALUE;
                for (Size s : sizes) {
                    long g = wantW > 0 ? Math.abs(s.getWidth() - wantW) + Math.abs(s.getHeight() - wantH) : s.getWidth() > 1920 ? Long.MAX_VALUE - 1 : 1920 - s.getWidth();
                    if (g < gap) { gap = g; best = s; }
                }
                size = best;
                Integer f = info.get(CameraCharacteristics.LENS_FACING);
                mirror = f != null && f == CameraCharacteristics.LENS_FACING_FRONT;
                t.setDefaultBufferSize(size.getWidth(), size.getHeight());
                surface = new Surface(t);
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(final CameraDevice d) {
                        on.timed(new Runnable() { public void run() {
                            if (dropped) { d.close(); return; }
                            device = d;
                            start(info);
                        } });
                    }
                    @Override public void onDisconnected(CameraDevice d) { ended(d, "NotReadableError|taken over or unplugged"); }
                    @Override public void onError(CameraDevice d, int code) { ended(d, state(code)); }
                }, on.handler);
            } catch (SecurityException e) { fail("NotAllowedError");
            } catch (Exception e) { fail(reason(e)); }
        }

        private void ended(final CameraDevice d, String why) {
            final boolean was = running && !dropped;
            on.timed(new Runnable() { public void run() { shut(); d.close(); } });
            tell(why);
            if (was) main.post(new Runnable() { public void run() { if (current == Shot.this) { current = null; lost.run(); } } });
        }

        private void start(CameraCharacteristics info) {
            try {
                final CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                b.addTarget(surface);
                int[] focus = info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
                if (focus != null) for (int m : focus) if (m == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) b.set(CaptureRequest.CONTROL_AF_MODE, m);
                if (fps > 0) {
                    Range<Integer>[] ranges = info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
                    if (ranges != null) for (Range<Integer> r : ranges) if (r.getUpper() == fps) { b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, r); break; }
                }
                device.createCaptureSession(Arrays.asList(surface), new CameraCaptureSession.StateCallback() {
                    @Override public void onConfigured(final CameraCaptureSession s) {
                        on.timed(new Runnable() { public void run() {
                            if (dropped || device == null) return;
                            session = s;
                            try { s.setRepeatingRequest(b.build(), null, on.handler); running = true; tell(null); }
                            catch (Exception e) { fail(reason(e)); }
                        } });
                    }
                    @Override public void onConfigureFailed(CameraCaptureSession s) { if (!dropped) fail("NotReadableError|picture size refused"); }
                }, on.handler);
            } catch (Exception e) { fail(reason(e)); }
        }
    }

    /** Waits up to half a second for a new picture. Called from the page server's threads. */
    synchronized PageServer.Picture picture() throws Exception {
        for (int i = 0; i < 25 && frames == served; i++) Thread.sleep(20);
        final PageServer.Picture p = new PageServer.Picture();
        FutureTask<Bitmap> grab = new FutureTask<Bitmap>(new Callable<Bitmap>() { public Bitmap call() {
            Shot s = current;
            if (s == null || !s.running || frames == served || !view.isAvailable()) return null;
            served = frames;
            // The texture's own transform says whether the camera's picture lies on its side.
            float[] m = new float[16];
            view.getSurfaceTexture().getTransformMatrix(m);
            boolean side = Math.abs(m[0]) < Math.abs(m[1]);
            int w = side ? s.size.getHeight() : s.size.getWidth(), h = side ? s.size.getWidth() : s.size.getHeight();
            if (bitmap == null || bitmap.getWidth() != w || bitmap.getHeight() != h) bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            p.turn = s.turn; p.mirror = s.mirror;
            return view.getBitmap(bitmap);
        } });
        main.post(grab);
        Bitmap b;
        try { b = grab.get(3, TimeUnit.SECONDS); }
        catch (TimeoutException e) { main.removeCallbacks(grab); return null; }
        if (b == null) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(400000);
        b.compress(Bitmap.CompressFormat.JPEG, 93, out);
        p.jpeg = out.toByteArray();
        p.length = p.jpeg.length;
        return p;
    }
}
