package com.example.screenstreamlab;

import android.graphics.Bitmap;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class StreamConfig {
    static volatile String baseUrl = "http://192.168.1.10:5000";
    static volatile String authToken = "change-this-test-token";
    static void configure(String url, String token) { baseUrl = url.replaceAll("/+$", ""); authToken = token; }
    static void upload(Bitmap bitmap) {
        HttpURLConnection conn = null;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 65, out);
            byte[] bytes = out.toByteArray();
            conn = (HttpURLConnection)new URL(baseUrl + "/frame").openConnection();
            conn.setRequestMethod("POST"); conn.setDoOutput(true);
            conn.setConnectTimeout(3000); conn.setReadTimeout(3000);
            conn.setRequestProperty("Content-Type", "image/jpeg");
            conn.setRequestProperty("X-Lab-Token", authToken);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) { os.write(bytes); }
            conn.getResponseCode();
        } catch (Exception e) { android.util.Log.w("SCREEN_STREAM", "Frame upload failed", e); }
        finally { if (conn != null) conn.disconnect(); }
    }
    private StreamConfig() {}
}
