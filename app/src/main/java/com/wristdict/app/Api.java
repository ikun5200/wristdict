package com.wristdict.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

public class Api {

    public interface Progress {
        void onProgress(int percent, long done, long total);
    }

    private static HttpURLConnection open(Context c, String path, String method) throws IOException {
        String base = App.get(c).server();
        HttpURLConnection conn = (HttpURLConnection) new URL(base + path).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "WristDict/" + BuildConfig.VERSION_NAME + " (Android)");
        String token = App.get(c).token();
        if (!token.isEmpty()) conn.setRequestProperty("Authorization", "Bearer " + token);
        return conn;
    }

    private static String read(HttpURLConnection conn) throws IOException {
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        if (code >= 400) throw new IOException("HTTP " + code + " " + sb);
        return sb.toString();
    }

    public static String get(Context c, String path) throws IOException {
        HttpURLConnection conn = open(c, path, "GET");
        try {
            return read(conn);
        } finally {
            conn.disconnect();
        }
    }

    public static String post(Context c, String path, String json) throws IOException {
        HttpURLConnection conn = open(c, path, "POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try (OutputStream out = conn.getOutputStream()) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
        try {
            return read(conn);
        } finally {
            conn.disconnect();
        }
    }

    public static String login(Context c, String user, String pin) throws IOException {
        return post(c, "/api/v1/login",
                "{\"username\":\"" + esc(user) + "\",\"pin\":\"" + esc(pin) + "\"}");
    }

    public static String lookup(Context c, String word) throws IOException {
        return get(c, "/api/v1/lookup?w=" + URLEncoder.encode(word, "UTF-8"));
    }

    public static String assist(Context c, String text) throws IOException {
        return post(c, "/api/v1/assist",
                "{\"text\":\"" + esc(text) + "\",\"context\":\"手表查词\"}");
    }

    public static String translate(Context c, String text, String target) throws IOException {
        return post(c, "/api/v1/translate",
                "{\"text\":\"" + esc(text) + "\",\"target\":\"" + target + "\"}");
    }

    public static String ai(Context c, String mode, String text, String target, JSONArray history) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("mode", mode);
            body.put("text", text);
            body.put("target", target);
            body.put("history", history == null ? new JSONArray() : history);
        } catch (Exception ignored) {
        }
        return post(c, "/api/v1/ai", body.toString());
    }

    public static String ai(Context c, String mode, String text, String target) throws IOException {
        return ai(c, mode, text, target, null);
    }

    public static String health(Context c) throws IOException {
        return get(c, "/health");
    }

    public static String manifest(Context c) throws IOException {
        return get(c, "/api/v1/packs/manifest.json");
    }

    public static String syncPush(Context c, String json, int version) throws IOException {
        return post(c, "/api/v1/sync/push",
                "{\"data\":" + (json == null || json.isEmpty() ? "{}" : json)
                        + ",\"version\":" + version + "}");
    }

    public static String syncPull(Context c) throws IOException {
        return get(c, "/api/v1/sync/pull");
    }

    public static String ttsUrl(Context c, String text) {
        try {
            return App.get(c).server() + "/api/v1/tts?text="
                    + URLEncoder.encode(text, "UTF-8")
                    + "&token=" + URLEncoder.encode(App.get(c).token(), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    public static String stt(Context c, File audio) throws IOException {
        String boundary = "----zidian" + System.currentTimeMillis();
        HttpURLConnection conn = open(c, "/api/v1/stt", "POST");
        conn.setDoOutput(true);
        conn.setReadTimeout(90000);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"audio\"; filename=\"voice.wav\"\r\n"
                    + "Content-Type: audio/wav\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            try (InputStream in = new java.io.FileInputStream(audio)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }
        try {
            return read(conn);
        } finally {
            conn.disconnect();
        }
    }

    public static void download(Context c, String url, File target, Progress p) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(60000);
        int code = conn.getResponseCode();
        if (code >= 400) throw new IOException("HTTP " + code);
        long total = conn.getContentLengthLong();
        long done = 0;
        try (InputStream in = conn.getInputStream();
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (p != null) p.onProgress(total > 0 ? (int) (done * 100 / total) : -1, done, total);
            }
        } finally {
            conn.disconnect();
        }
    }

    public interface StreamCb {
        void onReasoning(String reasoning);
        void onDelta(String delta);
        void onDone(String error);
    }

    public static class StreamHandle {
        private volatile HttpURLConnection conn;
        private volatile boolean cancelled;

        public void cancel() {
            cancelled = true;
            HttpURLConnection c = conn;
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Exception ignored) {
                }
            }
        }

        boolean isCancelled() {
            return cancelled;
        }

        void attach(HttpURLConnection c) {
            conn = c;
        }
    }

    public static StreamHandle aiStream(Context c, String mode, String text, String target,
                                        JSONArray history, StreamCb cb) {
        final StreamHandle handle = new StreamHandle();
        final JSONObject body = new JSONObject();
        try {
            body.put("mode", mode);
            body.put("text", text);
            body.put("target", target);
            body.put("history", history == null ? new JSONArray() : history);
        } catch (Exception ignored) {
        }
        Thread t = new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = open(c, "/api/v1/ai/stream", "POST");
                handle.attach(conn);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setRequestProperty("Accept", "text/event-stream");
                conn.setReadTimeout(150000);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = conn.getResponseCode();
                if (code >= 400) {
                    cb.onDone("服务暂时不可用（HTTP " + code + "）");
                    return;
                }
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (handle.isCancelled()) break;
                        line = line.trim();
                        if (!line.startsWith("data:")) continue;
                        String d = line.substring(5).trim();
                        if (d.equals("[DONE]")) break;
                        try {
                            JSONObject o = new JSONObject(d);
                            if (o.has("error")) {
                                if (!handle.isCancelled()) cb.onDone(o.optString("error"));
                                return;
                            }
                            String reasoning = o.optString("reasoning", "");
                            if (!reasoning.isEmpty()) cb.onReasoning(reasoning);
                            String delta = o.optString("delta", "");
                            if (!delta.isEmpty()) cb.onDelta(delta);
                        } catch (Exception ignored) {
                        }
                    }
                }
                if (!handle.isCancelled()) cb.onDone(null);
            } catch (Exception e) {
                if (!handle.isCancelled()) cb.onDone(friendly(e));
            } finally {
                if (conn != null) try { conn.disconnect(); } catch (Exception ignored) {}
            }
        }, "ai-stream");
        t.start();
        return handle;
    }

    public static String aiImage(Context c, File img, String text, String mode) throws IOException {
        String boundary = "----zidian" + System.currentTimeMillis();
        HttpURLConnection conn = open(c, "/api/v1/ai/image", "POST");
        conn.setDoOutput(true);
        conn.setReadTimeout(140000);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try (OutputStream out = conn.getOutputStream()) {
            writeField(out, boundary, "text", text == null ? "" : text);
            writeField(out, boundary, "mode", mode == null ? "explain" : mode);
            out.write(("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"image\"; filename=\"photo.jpg\"\r\n"
                    + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            try (InputStream in = new java.io.FileInputStream(img)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }
        try {
            return read(conn);
        } finally {
            conn.disconnect();
        }
    }

    private static void writeField(OutputStream out, String boundary, String name, String val)
            throws IOException {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name
                + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(val.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    public static String friendly(Exception e) {
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (m.contains("401")) return "登录已失效，请到设置重新登录。";
        if (m.contains("timeout") || m.contains("Timeout")) return "网络超时，检查网络后重试。";
        if (m.contains("UnknownHost") || m.contains("Failed to connect") || m.contains("Network"))
            return "网络不可用，稍后再试。";
        if (m.startsWith("HTTP 5")) return "服务暂时不可用，稍后再试。";
        return "请求失败，稍后再试。";
    }

    public static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n");
    }
}
