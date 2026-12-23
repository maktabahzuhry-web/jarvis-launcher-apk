package com.maktabahzuhry.jarvislauncher;

import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.URLUtil;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PkDownloadEngine {
    private static final String PREF_NAME = "pk_native_downloads";
    private static final String KEY_ITEMS = "items_json";
    private static final ExecutorService executor = Executors.newCachedThreadPool();
    private static final ConcurrentHashMap<Long, AtomicBoolean> cancelFlags = new ConcurrentHashMap<>();
    private static final Object lock = new Object();
    public static volatile Runnable onStateChanged = null;

    private PkDownloadEngine() {}

    public static String detectFolder(String nameOrUrl) {
        if (nameOrUrl == null) return "Lainnya";
        String clean = nameOrUrl.split("\\?")[0];
        int dot = clean.lastIndexOf('.');
        String ext = dot >= 0 ? clean.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        switch (ext) {
            case "mp4": case "mkv": case "webm": case "mov": case "avi": case "m4v":
                return "Video";
            case "png": case "jpg": case "jpeg": case "webp": case "gif": case "svg": case "bmp": case "ico": case "avif":
                return "Gambar";
            case "mp3": case "wav": case "ogg": case "m4a": case "flac": case "aac":
                return "Audio";
            case "js": case "mjs": case "ts": case "jsx": case "tsx": case "css": case "html": case "htm":
            case "json": case "xml": case "yaml": case "yml": case "sql": case "py": case "kt":
            case "java": case "php": case "go": case "rs": case "c": case "cpp": case "cs": case "sh": case "gs":
                return "Koding";
            case "zip": case "rar": case "7z": case "tar": case "gz": case "bz2": case "xz":
                return "Arsip";
            case "pdf": case "doc": case "docx": case "xls": case "xlsx": case "ppt": case "pptx":
            case "txt": case "md": case "csv": case "tsv": case "rtf": case "srt": case "vtt":
                return "Dokumen";
            case "apk": case "exe": case "msi": case "aab": case "jar":
                return "Aplikasi";
            default:
                return "Lainnya";
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static JSONArray loadAll(Context ctx) {
        synchronized (lock) {
            try {
                String raw = prefs(ctx).getString(KEY_ITEMS, "[]");
                return new JSONArray(raw != null ? raw : "[]");
            } catch (Exception e) {
                return new JSONArray();
            }
        }
    }

    private static void saveAll(Context ctx, JSONArray arr) {
        synchronized (lock) {
            JSONArray trimmed = new JSONArray();
            int max = Math.min(arr.length(), 60);
            for (int i = 0; i < max; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) trimmed.put(o);
            }
            prefs(ctx).edit().putString(KEY_ITEMS, trimmed.toString()).apply();
        }
    }

    public static String getAllJson(Context ctx) {
        return loadAll(ctx).toString();
    }

    private static File partFile(Context ctx, long id) {
        return new File(ctx.getApplicationContext().getCacheDir(), "pk_dl_" + id + ".part");
    }

    private static void notifyChanged() {
        if (onStateChanged != null) {
            new Handler(Looper.getMainLooper()).post(onStateChanged);
        }
    }

    public static JSONObject enqueue(Context ctx, String url, String manualName, String contentDisposition,
                                     String mimeType, String userAgent, String cookie) {
        Context appCtx = ctx.getApplicationContext();
        String guessed = (manualName != null && !manualName.trim().isEmpty())
                ? manualName.trim()
                : URLUtil.guessFileName(url, contentDisposition, mimeType);
        if (guessed == null || guessed.trim().isEmpty()) {
            guessed = "unduhan_" + System.currentTimeMillis();
        }
        String folder = detectFolder(guessed);
        long id = System.currentTimeMillis() + (long) (Math.random() * 999);
        JSONObject item = new JSONObject();
        try {
            item.put("id", id);
            item.put("url", url);
            item.put("name", guessed);
            item.put("folder", folder);
            item.put("mime", mimeType != null && !mimeType.isEmpty() ? mimeType : "application/octet-stream");
            item.put("ua", userAgent != null && !userAgent.isEmpty() ? userAgent : "Mozilla/5.0 (Android) JarvisLauncher/4.0");
            item.put("cookie", cookie != null ? cookie : "");
            item.put("status", "running");
            item.put("loaded", 0L);
            item.put("total", 0L);
            item.put("speed", 0L);
            item.put("error", "");
            item.put("native", true);
            item.put("savedPath", "Downloads/PusatKreator/" + folder + "/" + guessed);
        } catch (Exception ignored) {}

        synchronized (lock) {
            JSONArray old = loadAll(appCtx);
            JSONArray next = new JSONArray();
            next.put(item);
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.optJSONObject(i);
                if (o != null) next.put(o);
            }
            saveAll(appCtx, next);
        }
        notifyChanged();
        startWorker(appCtx, id, true);
        return item;
    }

    public static void pause(Context ctx, long id) {
        AtomicBoolean flag = cancelFlags.get(id);
        if (flag != null) flag.set(true);
        synchronized (lock) {
            JSONArray arr = loadAll(ctx);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && o.optLong("id") == id) {
                    try { o.put("status", "paused"); o.put("speed", 0L); } catch (Exception ignored) {}
                    break;
                }
            }
            saveAll(ctx, arr);
        }
        notifyChanged();
    }

    public static void resume(Context ctx, long id) {
        synchronized (lock) {
            JSONArray arr = loadAll(ctx);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && o.optLong("id") == id) {
                    try { o.put("status", "running"); o.put("error", ""); o.put("speed", 0L); } catch (Exception ignored) {}
                    break;
                }
            }
            saveAll(ctx, arr);
        }
        notifyChanged();
        startWorker(ctx.getApplicationContext(), id, false);
    }

    public static void delete(Context ctx, long id) {
        AtomicBoolean flag = cancelFlags.remove(id);
        if (flag != null) flag.set(true);
        try { partFile(ctx, id).delete(); } catch (Exception ignored) {}
        synchronized (lock) {
            JSONArray arr = loadAll(ctx);
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && o.optLong("id") != id) next.put(o);
            }
            saveAll(ctx, next);
        }
        notifyChanged();
    }

    private static void startWorker(Context ctx, long id, boolean restartFresh) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicBoolean prev = cancelFlags.put(id, cancelled);
        if (prev != null) prev.set(true);

        executor.execute(() -> {
            JSONObject target = null;
            synchronized (lock) {
                JSONArray arr = loadAll(ctx);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null && o.optLong("id") == id) { target = o; break; }
                }
            }
            if (target == null) return;
            String dlUrl = target.optString("url");
            String fileName = target.optString("name");
            String folder = target.optString("folder", "Lainnya");
            String mime = target.optString("mime", "application/octet-stream");
            String ua = target.optString("ua");
            String cookie = target.optString("cookie");
            File pf = partFile(ctx, id);
            if (restartFresh && pf.exists()) pf.delete();
            long existing = (!restartFresh && pf.exists()) ? pf.length() : 0L;

            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(dlUrl).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                if (!ua.isEmpty()) conn.setRequestProperty("User-Agent", ua);
                if (!cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
                if (existing > 0) conn.setRequestProperty("Range", "bytes=" + existing + "-");
                conn.connect();

                int code = conn.getResponseCode();
                boolean append = (code == HttpURLConnection.HTTP_PARTIAL && existing > 0);
                if (!append) existing = 0L;
                long cl = conn.getContentLengthLong();
                long total = append ? (existing + Math.max(0L, cl)) : Math.max(0L, cl);

                long loaded = existing;
                long lastTick = System.currentTimeMillis();
                long bytesTick = 0L;
                byte[] buf = new byte[32 * 1024];

                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(pf, append)) {
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (cancelled.get()) return;
                        out.write(buf, 0, n);
                        loaded += n;
                        bytesTick += n;
                        long now = System.currentTimeMillis();
                        if (now - lastTick >= 450) {
                            long speed = (bytesTick * 1000L) / Math.max(1L, now - lastTick);
                            lastTick = now;
                            bytesTick = 0L;
                            updateStatus(ctx, id, "running", loaded, total, speed, "", null);
                        }
                    }
                }
                if (cancelled.get()) return;
                String savedPath = writeBytesToDownloads(ctx, pf, folder, fileName, mime);
                try { pf.delete(); } catch (Exception ignored) {}
                updateStatus(ctx, id, "done", loaded, total > 0 ? total : loaded, 0L, "", savedPath);
            } catch (Exception e) {
                if (!cancelled.get()) {
                    updateStatus(ctx, id, "error", existing, 0L, 0L, e.getMessage() != null ? e.getMessage() : "Gagal unduh", null);
                }
            } finally {
                if (conn != null) conn.disconnect();
                cancelFlags.remove(id, cancelled);
            }
        });
    }

    private static void updateStatus(Context ctx, long id, String status, long loaded, long total,
                                     long speed, String error, String savedPath) {
        synchronized (lock) {
            JSONArray arr = loadAll(ctx);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && o.optLong("id") == id) {
                    try {
                        o.put("status", status);
                        o.put("loaded", loaded);
                        if (total > 0) o.put("total", total);
                        o.put("speed", speed);
                        o.put("error", error);
                        if (savedPath != null) o.put("savedPath", savedPath);
                    } catch (Exception ignored) {}
                    break;
                }
            }
            saveAll(ctx, arr);
        }
        notifyChanged();
    }

    private static String writeBytesToDownloads(Context ctx, File src, String folder, String fileName, String mime) throws Exception {
        String cleanName = fileName.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, cleanName);
            cv.put(MediaStore.Downloads.MIME_TYPE, mime);
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PusatKreator/" + folder);
            cv.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new IllegalStateException("Gagal membuat file di Downloads");
            try (OutputStream out = ctx.getContentResolver().openOutputStream(uri);
                 FileInputStream in = new FileInputStream(src)) {
                byte[] b = new byte[64 * 1024];
                int n;
                while ((n = in.read(b)) != -1) out.write(b, 0, n);
            }
            cv.clear();
            cv.put(MediaStore.Downloads.IS_PENDING, 0);
            ctx.getContentResolver().update(uri, cv, null, null);
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "PusatKreator/" + folder);
            if (!dir.exists()) dir.mkdirs();
            File dst = new File(dir, cleanName);
            try (FileInputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(dst)) {
                byte[] b = new byte[64 * 1024];
                int n;
                while ((n = in.read(b)) != -1) out.write(b, 0, n);
            }
        }
        return "Downloads/PusatKreator/" + folder + "/" + cleanName;
    }

    public static JSONObject saveDataUrl(Context ctx, String fileName, String mimeType, String dataUrl) {
        JSONObject res = new JSONObject();
        try {
            int comma = dataUrl.indexOf(',');
            if (comma <= 0) return res.put("ok", false).put("error", "Format data URL tidak valid");
            String meta = dataUrl.substring(0, comma);
            String body = dataUrl.substring(comma + 1);
            byte[] bytes = meta.contains(";base64")
                    ? Base64.decode(body, Base64.DEFAULT)
                    : Uri.decode(body).getBytes(StandardCharsets.UTF_8);
            String folder = detectFolder(fileName);
            String cleanName = fileName.replaceAll("[\\\\/:*?\"<>|]", "_");
            String safeMime = (mimeType != null && !mimeType.isEmpty()) ? mimeType : "application/octet-stream";

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, cleanName);
                cv.put(MediaStore.Downloads.MIME_TYPE, safeMime);
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PusatKreator/" + folder);
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return res.put("ok", false).put("error", "Gagal insert MediaStore");
                try (OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                    out.write(bytes);
                }
                cv.clear();
                cv.put(MediaStore.Downloads.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, cv, null, null);
                res.put("ok", true).put("name", cleanName).put("folder", folder)
                        .put("savedPath", "Downloads/PusatKreator/" + folder + "/" + cleanName)
                        .put("uri", uri.toString());
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "PusatKreator/" + folder);
                if (!dir.exists()) dir.mkdirs();
                File dst = new File(dir, cleanName);
                try (FileOutputStream out = new FileOutputStream(dst)) { out.write(bytes); }
                res.put("ok", true).put("name", cleanName).put("folder", folder)
                        .put("savedPath", dst.getAbsolutePath()).put("uri", Uri.fromFile(dst).toString());
            }
        } catch (Exception e) {
            try { res.put("ok", false).put("error", e.getMessage()); } catch (Exception ignored) {}
        }
        return res;
    }

    public static String listDeviceDownloads(Context ctx) {
        JSONArray arr = new JSONArray();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                String[] projection = {
                        MediaStore.Downloads._ID,
                        MediaStore.Downloads.DISPLAY_NAME,
                        MediaStore.Downloads.SIZE,
                        MediaStore.Downloads.MIME_TYPE,
                        MediaStore.Downloads.RELATIVE_PATH,
                        MediaStore.Downloads.DATE_MODIFIED
                };
                try (Cursor cursor = ctx.getContentResolver().query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        projection,
                        MediaStore.Downloads.RELATIVE_PATH + " LIKE ?",
                        new String[]{"%PusatKreator%"},
                        MediaStore.Downloads.DATE_MODIFIED + " DESC"
                )) {
                    if (cursor != null) {
                        int count = 0;
                        int idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID);
                        int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME);
                        int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE);
                        int mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE);
                        int pathCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.RELATIVE_PATH);
                        while (cursor.moveToNext() && count < 100) {
                            long rowId = cursor.getLong(idCol);
                            String name = cursor.getString(nameCol);
                            if (name == null) continue;
                            String rel = cursor.getString(pathCol);
                            String folder = detectFolder(name);
                            if (rel != null && rel.contains("PusatKreator/")) {
                                String after = rel.substring(rel.indexOf("PusatKreator/") + "PusatKreator/".length());
                                after = after.replace("/", "").trim();
                                if (!after.isEmpty()) folder = after;
                            }
                            Uri uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, rowId);
                            JSONObject o = new JSONObject();
                            o.put("id", "dev_" + rowId);
                            o.put("name", name);
                            o.put("folder", folder);
                            o.put("size", cursor.getLong(sizeCol));
                            o.put("mime", cursor.getString(mimeCol));
                            o.put("uri", uri.toString());
                            o.put("savedPath", "Downloads/PusatKreator/" + folder + "/" + name);
                            arr.put(o);
                            count++;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return arr.toString();
    }
}
