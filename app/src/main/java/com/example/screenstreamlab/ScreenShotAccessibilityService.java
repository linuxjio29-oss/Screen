package com.example.screenstreamlab;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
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

public class ScreenShotAccessibilityService extends AccessibilityService {
    private static final String CHANNEL="accessibility_stream_status";
    private static volatile ScreenShotAccessibilityService instance;
    private static volatile boolean streaming=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService uploader=Executors.newSingleThreadExecutor();
    private long lastFrame=0;
    private final Runnable captureLoop=new Runnable(){ public void run(){ if(!streaming||instance!=ScreenShotAccessibilityService.this)return; if(Build.VERSION.SDK_INT>=30){ long now=System.currentTimeMillis(); if(now-lastFrame>=200){ lastFrame=now; takeScreenshot(Display.DEFAULT_DISPLAY,getMainExecutor(),new TakeScreenshotCallback(){ @Override public void onSuccess(ScreenshotResult result){ Bitmap bitmap=null; HardwareBuffer buffer=null; try { buffer=result.getHardwareBuffer(); if(buffer!=null) bitmap=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace()); if(bitmap!=null){ Bitmap copy=bitmap.copy(Bitmap.Config.ARGB_8888,false); uploader.execute(()->{ try { Bitmap scaled=scale(copy); if(scaled!=copy)copy.recycle(); try{StreamConfig.upload(scaled);}finally{scaled.recycle();} }); } } } catch(Exception e){ android.util.Log.w("SCREEN_STREAM","Accessibility screenshot processing failed",e); } finally { if(bitmap!=null) bitmap.recycle(); if(buffer!=null) buffer.close(); } } @Override public void onFailure(int errorCode){ android.util.Log.w("SCREEN_STREAM","Accessibility screenshot failed: "+errorCode); } }); } handler.postDelayed(this,200); } };
    @Override protected void onServiceConnected(){ super.onServiceConnected(); instance=this; AccessibilityServiceInfo info=getServiceInfo(); if(info!=null){ info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS; setServiceInfo(info); } }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){}
    @Override public void onInterrupt(){ stopStreaming(); }
    static boolean startStreaming(){ if(instance==null)return false; streaming=true; instance.showStatus(); instance.handler.removeCallbacks(instance.captureLoop); instance.handler.post(instance.captureLoop); return true; }
    static void stopStreaming(){ streaming=false; if(instance!=null){ instance.handler.removeCallbacks(instance.captureLoop); instance.hideStatus(); } }
    private void showStatus(){ if(Build.VERSION.SDK_INT>=26){ NotificationManager nm=getSystemService(NotificationManager.class); nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Accessibility screen sharing",NotificationManager.IMPORTANCE_LOW)); Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.presence_video_online).setContentTitle("Accessibility screen streaming is active").setContentText("Screen frames are being sent to your configured lab receiver.").setOngoing(true).build(); nm.notify(42,n); } }
    private void hideStatus(){ ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(42); }
    private Bitmap scale(Bitmap src){ int edge=Math.max(src.getWidth(),src.getHeight()); if(edge<=1280)return src; float f=1280f/edge; return Bitmap.createScaledBitmap(src,Math.max(1,Math.round(src.getWidth()*f)),Math.max(1,Math.round(src.getHeight()*f)),true); }
    static boolean isEnabled(Context c){ String id=c.getPackageName()+"/"+ScreenShotAccessibilityService.class.getName(); String enabled=android.provider.Settings.Secure.getString(c.getContentResolver(),android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES); return enabled!=null && enabled.toLowerCase().contains(id.toLowerCase()); }
    @Override public void onDestroy(){ stopStreaming(); if(instance==this)instance=null; uploader.shutdownNow(); super.onDestroy(); }
}
