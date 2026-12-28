package com.example.screenstreamlab;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int REQUEST_CAPTURE = 1001;
    private EditText url, token;
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 32, 28, 24);

        TextView title = new TextView(this);
        title.setText("Screen Stream Lab");
        title.setTextSize(26);
        root.addView(title);

        TextView info = new TextView(this);
        info.setText("Visible, user-started screen sharing. Android will ask for screen-capture consent. Stream: 720p maximum long edge, 5 FPS.");
        info.setPadding(0, 16, 0, 16);
        root.addView(info);

        url = new EditText(this);
        url.setSingleLine(true);
        url.setHint("Receiver URL");
        url.setText("http://192.168.1.10:5000");
        root.addView(url, new LinearLayout.LayoutParams(-1, -2));

        token = new EditText(this);
        token.setSingleLine(true);
        token.setHint("Matching lab token");
        token.setText("change-this-test-token");
        root.addView(token);

        Button start = new Button(this);
        start.setText("START STREAMING");
        root.addView(start);
        Button stop = new Button(this);
        stop.setText("STOP STREAMING");
        root.addView(stop);

        status = new TextView(this);
        status.setText("Status: stopped");
        status.setTextSize(16);
        status.setPadding(0, 20, 0, 0);
        root.addView(status);
        setContentView(root);

        start.setOnClickListener(v -> {
            String endpoint = url.getText().toString().trim();
            String secret = token.getText().toString().trim();
            if (!(endpoint.startsWith("http://") || endpoint.startsWith("https://")) || secret.isEmpty()) {
                Toast.makeText(this, "Enter receiver URL and token", Toast.LENGTH_LONG).show();
                return;
            }
            ScreenCaptureService.configure(endpoint, secret);
            MediaProjectionManager manager = (MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            status.setText("Status: waiting for Android consent…");
            startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CAPTURE);
        });

        stop.setOnClickListener(v -> {
            Intent i = new Intent(this, ScreenCaptureService.class);
            i.setAction(ScreenCaptureService.ACTION_STOP);
            startService(i);
            status.setText("Status: stop requested");
        });
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CAPTURE) return;
        if (resultCode == RESULT_OK && data != null) {
            Intent i = new Intent(this, ScreenCaptureService.class);
            i.setAction(ScreenCaptureService.ACTION_START);
            i.putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode);
            i.putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data);
            try {
                startForegroundService(i);
                status.setText("Status: streaming — ongoing notification is active");
            } catch (Exception e) {
                status.setText("Could not start: " + e.getMessage());
            }
        } else status.setText("Status: consent declined");
    }
}
