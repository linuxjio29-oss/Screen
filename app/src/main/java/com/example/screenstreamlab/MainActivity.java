package com.example.screenstreamlab;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int REQUEST_CAPTURE = 1001;
    private EditText url, token;
    private TextView status;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(28, 28, 28, 24);
        TextView title = new TextView(this); title.setText("Screen Stream Lab"); title.setTextSize(26); root.addView(title);
        TextView info = new TextView(this); info.setText("Choose one user-authorized capture mode. Both modes stream to your configured receiver at up to 720p / 5 FPS. A visible status notification is shown while streaming."); info.setPadding(0,12,0,16); root.addView(info);
        url = new EditText(this); url.setSingleLine(true); url.setHint("Receiver URL"); url.setText("http://192.168.1.10:5000"); root.addView(url, new LinearLayout.LayoutParams(-1,-2));
        token = new EditText(this); token.setSingleLine(true); token.setHint("Matching lab token"); token.setText("change-this-test-token"); root.addView(token);
        Button media = new Button(this); media.setText("START — MEDIAPROJECTION"); root.addView(media);
        Button enable = new Button(this); enable.setText("ENABLE ACCESSIBILITY SERVICE"); root.addView(enable);
        Button accessStart = new Button(this); accessStart.setText("START — ACCESSIBILITY SCREENSHOT"); root.addView(accessStart);
        Button stop = new Button(this); stop.setText("STOP ALL STREAMING"); root.addView(stop);
        status = new TextView(this); status.setText("Status: stopped"); status.setTextSize(16); status.setPadding(0,18,0,0); root.addView(status); setContentView(root);
        media.setOnClickListener(v -> { if (!configure()) return; MediaProjectionManager m=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE); status.setText("Status: waiting for Android screen-capture consent…"); startActivityForResult(m.createScreenCaptureIntent(), REQUEST_CAPTURE); });
        enable.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        accessStart.setOnClickListener(v -> { if (!configure()) return; if (!ScreenShotAccessibilityService.isEnabled(this)) { status.setText("Enable Screen Stream Lab in Android Accessibility settings first."); startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return; } if (ScreenShotAccessibilityService.startStreaming()) status.setText("Status: Accessibility screenshot streaming — visible notification active"); else status.setText("Accessibility service is not connected. Reopen the app and try again."); });
        stop.setOnClickListener(v -> { ScreenShotAccessibilityService.stopStreaming(); Intent i=new Intent(this,ScreenCaptureService.class); i.setAction(ScreenCaptureService.ACTION_STOP); startService(i); status.setText("Status: stop requested"); });
    }
    private boolean configure() { String endpoint=url.getText().toString().trim(), secret=token.getText().toString().trim(); if (!(endpoint.startsWith("http://")||endpoint.startsWith("https://"))||secret.isEmpty()) { Toast.makeText(this,"Enter receiver URL and token",Toast.LENGTH_LONG).show(); return false; } StreamConfig.configure(endpoint,secret); ScreenCaptureService.configure(endpoint,secret); return true; }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) { super.onActivityResult(requestCode,resultCode,data); if(requestCode!=REQUEST_CAPTURE)return; if(resultCode==RESULT_OK&&data!=null) { Intent i=new Intent(this,ScreenCaptureService.class); i.setAction(ScreenCaptureService.ACTION_START); i.putExtra(ScreenCaptureService.EXTRA_RESULT_CODE,resultCode); i.putExtra(ScreenCaptureService.EXTRA_RESULT_DATA,data); try { startForegroundService(i); status.setText("Status: MediaProjection streaming — ongoing notification active"); } catch(Exception e) { status.setText("Could not start: "+e.getMessage()); } } else status.setText("Status: consent declined"); }
}
