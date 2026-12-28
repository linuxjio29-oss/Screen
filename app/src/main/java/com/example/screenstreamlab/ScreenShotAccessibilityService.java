package com.example.screenstreamlab;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** User-enabled Accessibility screenshot mode for the screen-streaming lab. */
public class ScreenShotAccessibilityService extends AccessibilityService {
    private static final String CHANNEL = "accessibility_stream_status";
    private static final int NOTIFICATION_ID = 42;
    private static volatile ScreenShotAccessibilityService instance;
    private static volatile boolean streaming = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService uploader = Executors.newSingleThreadExecutor();
    private long lastFrame = 0L;

    private final Runnable captureLoop = new Runnable() {
        @Override public void run() {
            if (!streaming || instance != ScreenShotAccessibilityService.this) return;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                long now = System.currentTimeMillis();
                if (now - lastFrame >= 200L) {
                    lastFrame = now;
                    takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(),
                            new TakeScreenshotCallback() {
                                @Override public void onSuccess(ScreenshotResult result) {
                                    HardwareBuffer buffer = null;
                                    Bitmap hardwareBitmap = null;
                                    try {
                                        buffer = result.getHardwareBuffer();
                                        if (buffer != null) {
                                            hardwareBitmap = Bitmap.wrapHardwareBuffer(
                                                    buffer, result.getColorSpace());
                                        }
                                        if (hardwareBitmap != null) {
                                            final Bitmap copy = hardwareBitmap.copy(
                                                    Bitmap.Config.ARGB_8888, false);
                                            if (copy != null) {
                                                uploader.execute(() -> {
                                                    Bitmap scaled = null;
                                                    try {
                                                        scaled = scale(copy);
                                                        StreamConfig.upload(scaled);
                                                    } catch (RuntimeException e) {
                                                        android.util.Log.w("SCREEN_STREAM",
                                                                "Screenshot upload processing failed", e);
                                                    } finally {
                                                        if (scaled != null && scaled != copy) {
                                                            scaled.recycle();
                                                        }
                                                        copy.recycle();
                                                    }
                                                });
                                            }
                                        }
                                    } catch (RuntimeException e) {
                                        android.util.Log.w("SCREEN_STREAM",
                                                "Accessibility screenshot processing failed", e);
                                    } finally {
                                        if (hardwareBitmap != null) hardwareBitmap.recycle();
                                        if (buffer != null) buffer.close();
                                    }
                                }

                                @Override public void onFailure(int errorCode) {
                                    android.util.Log.w("SCREEN_STREAM",
                                            "Accessibility screenshot failed: " + errorCode);
                                }
                            });
                }
            }

            if (streaming && instance == ScreenShotAccessibilityService.this) {
                handler.postDelayed(this, 200L);
            }
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { stopStreaming(); }

    static boolean startStreaming() {
        ScreenShotAccessibilityService service = instance;
        if (service == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        streaming = true;
        service.showStatus();
        service.handler.removeCallbacks(service.captureLoop);
        service.handler.post(service.captureLoop);
        return true;
    }

    static void stopStreaming() {
        streaming = false;
        ScreenShotAccessibilityService service = instance;
        if (service != null) {
            service.handler.removeCallbacks(service.captureLoop);
            service.hideStatus();
        }
    }

    private void showStatus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "Accessibility screen sharing", NotificationManager.IMPORTANCE_LOW));
            Notification notification = new Notification.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.presence_video_online)
                    .setContentTitle("Accessibility screen streaming is active")
                    .setContentText("Screen frames are being sent to your configured lab receiver.")
                    .setOngoing(true)
                    .build();
            nm.notify(NOTIFICATION_ID, notification);
        }
    }

    private void hideStatus() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIFICATION_ID);
    }

    private static Bitmap scale(Bitmap source) {
        int edge = Math.max(source.getWidth(), source.getHeight());
        if (edge <= 1280) return source;
        float factor = 1280f / edge;
        return Bitmap.createScaledBitmap(source,
                Math.max(1, Math.round(source.getWidth() * factor)),
                Math.max(1, Math.round(source.getHeight() * factor)), true);
    }

    static boolean isEnabled(Context context) {
        String component = context.getPackageName() + "/" +
                ScreenShotAccessibilityService.class.getName();
        String enabled = android.provider.Settings.Secure.getString(
                context.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && enabled.toLowerCase().contains(component.toLowerCase());
    }

    @Override public void onDestroy() {
        stopStreaming();
        if (instance == this) instance = null;
        uploader.shutdownNow();
        super.onDestroy();
    }
}
