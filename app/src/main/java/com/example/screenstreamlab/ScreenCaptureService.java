package com.example.screenstreamlab;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class ScreenCaptureService extends Service {
    static final String ACTION_START = "lab.START", ACTION_STOP = "lab.STOP";
    static final String EXTRA_RESULT_CODE = "result_code", EXTRA_RESULT_DATA = "result_data";
    private static final String CHANNEL = "screen_stream";
    private static final int NOTIFICATION_ID = 41;
    private static final long FRAME_INTERVAL = 200;
    private static final int MAX_LONG_EDGE = 1280;
    private static volatile String baseUrl = "http://192.168.1.10:5000";
    private static volatile String authToken = "change-this-test-token";

    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread thread;
    private Handler handler;
    private long lastFrame;
    private final AtomicBoolean uploadBusy = new AtomicBoolean(false);
    private final ExecutorService uploader = Executors.newSingleThreadExecutor();

    static void configure(String url, String token) {
        baseUrl = url.replaceAll("/+$", "");
        authToken = token;
    }

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(CHANNEL, "Screen sharing status", NotificationManager.IMPORTANCE_LOW);
            c.setDescription("Visible notification while screen sharing is active");
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopCapture();
            return START_NOT_STICKY;
        }
        if (intent == null || !ACTION_START.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }

        startVisibleForeground();
        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        Intent resultData;
        if (Build.VERSION.SDK_INT >= 33) resultData = intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent.class);
        else { //noinspection deprecation
            resultData = intent.getParcelableExtra(EXTRA_RESULT_DATA);
        }
        if (resultData == null) { stopCapture(); return START_NOT_STICKY; }

        try {
            MediaProjectionManager m = (MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            projection = m.getMediaProjection(resultCode, resultData);
            if (projection == null) { stopCapture(); return START_NOT_STICKY; }

            thread = new HandlerThread("VisibleCaptureThread");
            thread.start();
            handler = new Handler(thread.getLooper());

            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { stopCapture(); }
            }, handler);

            startCaptureDisplay();
        } catch (Exception e) {
            android.util.Log.e("SCREEN_STREAM", "Capture start failed", e);
            stopCapture();
        }
        return START_NOT_STICKY;
    }

    private void startCaptureDisplay() {
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        int dpi = getResources().getDisplayMetrics().densityDpi;
        reader = ImageReader.newInstance(w, h, android.graphics.PixelFormat.RGBA_8888, 3);
        reader.setOnImageAvailableListener(r -> {
            Image image = null;
            try {
                image = r.acquireLatestImage();
                if (image == null) return;
                long now = SystemClock.elapsedRealtime();
                if (now - lastFrame < FRAME_INTERVAL) return;
                lastFrame = now;
                if (!uploadBusy.compareAndSet(false, true)) return;

                Bitmap raw = imageToBitmap(image);
                Bitmap frame = scaleTo720p(raw);
                if (frame != raw) raw.recycle();

                uploader.execute(() -> {
                    try { uploadFrame(frame); }
                    finally { frame.recycle(); uploadBusy.set(false); }
                });
            } catch (Exception e) {
                uploadBusy.set(false);
                android.util.Log.w("SCREEN_STREAM", "Frame processing failed", e);
            } finally {
                if (image != null) image.close();
            }
        }, handler);

        display = projection.createVirtualDisplay("VisibleScreenStreamLab", w, h, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, handler);
    }

    private Bitmap imageToBitmap(Image image) {
        Image.Plane p = image.getPlanes()[0];
        ByteBuffer buffer = p.getBuffer();
        int width = image.getWidth(), height = image.getHeight();
        int paddedWidth = width + (p.getRowStride() - p.getPixelStride() * width) / p.getPixelStride();
        Bitmap padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888);
        buffer.rewind();
        padded.copyPixelsFromBuffer(buffer);
        Bitmap result = Bitmap.createBitmap(padded, 0, 0, width, height);
        padded.recycle();
        return result;
    }

    private Bitmap scaleTo720p(Bitmap src) {
        int longEdge = Math.max(src.getWidth(), src.getHeight());
        if (longEdge <= MAX_LONG_EDGE) return src;
        float scale = (float)MAX_LONG_EDGE / longEdge;
        return Bitmap.createScaledBitmap(src,
                Math.max(1, Math.round(src.getWidth() * scale)),
                Math.max(1, Math.round(src.getHeight() * scale)), true);
    }

    private void uploadFrame(Bitmap bitmap) {
        HttpURLConnection conn = null;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 65, out);
            byte[] bytes = out.toByteArray();
            conn = (HttpURLConnection)new URL(StreamConfig.baseUrl + "/frame").openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            conn.setRequestProperty("Content-Type", "image/jpeg");
            conn.setRequestProperty("X-Lab-Token", StreamConfig.authToken);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) { os.write(bytes); }
            android.util.Log.i("SCREEN_STREAM", "Receiver HTTP " + conn.getResponseCode());
        } catch (Exception e) {
            android.util.Log.w("SCREEN_STREAM", "Upload failed: " + e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void startVisibleForeground() {
        Intent stop = new Intent(this, ScreenCaptureService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent pi = PendingIntent.getService(this, 2, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification n = b.setContentTitle("Screen streaming is active")
                .setContentText("Your screen is being shared to your local test receiver.")
                .setSmallIcon(android.R.drawable.presence_video_online)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_media_pause, "Stop", pi).build();
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(NOTIFICATION_ID, n);
    }

    private void stopCapture() {
        try {
            if (display != null) { display.release(); display = null; }
            if (reader != null) { reader.setOnImageAvailableListener(null, null); reader.close(); reader = null; }
            if (projection != null) { projection.stop(); projection = null; }
            if (thread != null) { thread.quitSafely(); thread = null; }
        } catch (Exception ignored) {}
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(NOTIFICATION_ID);
        stopForeground(true);
        stopSelf();
    }

    @Override public void onDestroy() {
        stopCapture();
        uploader.shutdownNow();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
