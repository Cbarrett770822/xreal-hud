package com.glasseshud;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Handler;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.concurrent.*;
import org.json.*;

/** Opens a camera on a TextureView, the way ordinary camera apps do, and hands out JPEG pictures. Runs on the main thread except picture(). */
final class Eye {
    interface Opened { void done(String error); }

    private final CameraManager manager;
    private final TextureView view;
    private final Handler main;
    private final Runnable lost;
    private CameraDevice device;
    private CameraCaptureSession session;
    private Surface surface;
    private int turn = 0;
    private boolean mirror;
    private int opening = 0;
    private Size size = new Size(1280, 720);
    private volatile long frames = 0;
    private long served = 0;
    private Bitmap bitmap;

    Eye(CameraManager manager, TextureView view, Handler main, Runnable lost) {
        this.manager = manager; this.view = view; this.main = main; this.lost = lost;
    }

    void newFrame() { frames++; }

    static String list(CameraManager m) {
        JSONArray all = new JSONArray();
        try {
            for (String id : m.getCameraIdList()) {
                Integer f = m.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                String face = f == null ? "other" : f == CameraCharacteristics.LENS_FACING_BACK ? "environment" : f == CameraCharacteristics.LENS_FACING_FRONT ? "user" : "external";
                String name = face.equals("environment") ? "rear, or Xreal Eye" : face.equals("user") ? "front" : face;
                all.put(new JSONObject().put("id", id).put("facing", face).put("label", "Camera " + id + " (" + name + ")"));
            }
        } catch (Exception ignored) { }
        return all.toString();
    }

    void open(String id, int w, int h, final int fps, final int screenTurn, final Opened then) {
        close();
        final int me = ++opening;
        final CameraCharacteristics info;
        try {
            info = manager.getCameraCharacteristics(id);
            StreamConfigurationMap map = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
            if (sizes == null || sizes.length == 0) { then.done("NotReadableError"); return; }
            Size best = null; long gap = Long.MAX_VALUE;
            for (Size s : sizes) {
                long g = w > 0 ? Math.abs(s.getWidth() - w) + Math.abs(s.getHeight() - h) : s.getWidth() > 1920 ? Long.MAX_VALUE - 1 : 1920 - s.getWidth();
                if (g < gap) { gap = g; best = s; }
            }
            size = best;
            Integer f = info.get(CameraCharacteristics.LENS_FACING);
            mirror = f != null && f == CameraCharacteristics.LENS_FACING_FRONT;
            turn = screenTurn;
            SurfaceTexture texture = view.getSurfaceTexture();
            if (texture == null) { then.done("NotReadableError"); return; }
            texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            surface = new Surface(texture);
            served = frames;
            manager.openCamera(id, new CameraDevice.StateCallback() {
                boolean told;
                @Override public void onOpened(CameraDevice d) {
                    if (me != opening) { d.close(); return; }
                    device = d;
                    start(me, info, fps, new Opened() { public void done(String e) { if (!told) { told = true; then.done(e); } } });
                }
                @Override public void onDisconnected(CameraDevice d) { gone(d, "NotReadableError"); }
                @Override public void onError(CameraDevice d, int code) { gone(d, "NotReadableError"); }
                private void gone(CameraDevice d, String error) {
                    d.close();
                    if (me != opening) return;
                    close();
                    if (!told) { told = true; then.done(error); } else lost.run();
                }
            }, main);
        } catch (SecurityException e) { then.done("NotAllowedError");
        } catch (Exception e) { close(); then.done("NotReadableError"); }
    }

    private void start(final int me, final CameraCharacteristics info, final int fps, final Opened then) {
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
                @Override public void onConfigured(CameraCaptureSession s) {
                    if (me != opening) return;
                    session = s;
                    try { s.setRepeatingRequest(b.build(), null, main); then.done(null); }
                    catch (Exception e) { close(); then.done("NotReadableError"); }
                }
                @Override public void onConfigureFailed(CameraCaptureSession s) { if (me == opening) { close(); then.done("NotReadableError"); } }
            }, main);
        } catch (Exception e) { close(); then.done("NotReadableError"); }
    }

    void close() {
        opening++;
        if (session != null) { try { session.close(); } catch (Exception ignored) { } session = null; }
        if (device != null) { try { device.close(); } catch (Exception ignored) { } device = null; }
        if (surface != null) { surface.release(); surface = null; }
    }

    synchronized PageServer.Picture picture() throws Exception {
        for (int i = 0; i < 25 && frames == served; i++) Thread.sleep(20);
        final PageServer.Picture p = new PageServer.Picture();
        FutureTask<Bitmap> grab = new FutureTask<Bitmap>(new Callable<Bitmap>() { public Bitmap call() {
            if (session == null || frames == served || !view.isAvailable()) return null;
            served = frames;
            // The texture's own transform says whether the camera's picture lies on its side.
            float[] m = new float[16];
            view.getSurfaceTexture().getTransformMatrix(m);
            boolean side = Math.abs(m[0]) < Math.abs(m[1]);
            int w = side ? size.getHeight() : size.getWidth(), h = side ? size.getWidth() : size.getHeight();
            if (bitmap == null || bitmap.getWidth() != w || bitmap.getHeight() != h) bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            p.turn = turn; p.mirror = mirror;
            return view.getBitmap(bitmap);
        } });
        main.post(grab);
        Bitmap b = grab.get(3, TimeUnit.SECONDS);
        if (b == null) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(400000);
        b.compress(Bitmap.CompressFormat.JPEG, 93, out);
        p.jpeg = out.toByteArray();
        p.length = p.jpeg.length;
        return p;
    }
}
