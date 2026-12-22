package com.maktabahzuhry.jarvislauncher;

import android.Manifest;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;

public class MainActivity extends BridgeActivity {
    private static final int REQ_PERMS = 1001;
    private boolean torchOn = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyImmersiveFullscreen();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.RECORD_AUDIO},
                REQ_PERMS
            );
        }

        try {
            WebView webView = getBridge().getWebView();
            WebSettings settings = webView.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setMediaPlaybackRequiresUserGesture(false);

            webView.addJavascriptInterface(new AndroidLauncherBridge(), "AndroidLauncher");

            webView.setWebChromeClient(new WebChromeClient() {
                @Override
                public void onPermissionRequest(final PermissionRequest request) {
                    runOnUiThread(() -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            request.grant(request.getResources());
                        }
                    });
                }
            });
        } catch (Exception ignored) {
        }
    }

    private void applyImmersiveFullscreen() {
        try {
            WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
            WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
            controller.hide(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
            controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            );
        } catch (Exception ignored) {}
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersiveFullscreen();
        }
    }

    @Override
    public void onBackPressed() {
        try {
            WebView webView = getBridge().getWebView();
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
                return;
            }
        } catch (Exception ignored) {}
    }

    public class AndroidLauncherBridge {
        @JavascriptInterface
        public boolean isNativeAndroid() {
            return true;
        }

        @JavascriptInterface
        public int getVolume() {
            try {
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am == null) return 50;
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                return max > 0 ? Math.round((cur * 100f) / max) : 50;
            } catch (Exception e) {
                return 50;
            }
        }

        @JavascriptInterface
        public void setVolume(final int pct) {
            runOnUiThread(() -> {
                try {
                    AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                    if (am == null) return;
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int target = Math.max(0, Math.min(max, Math.round((pct / 100f) * max)));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public int getBrightness() {
            try {
                int val = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
                return Math.round((val / 255f) * 100f);
            } catch (Exception e) {
                return 70;
            }
        }

        @JavascriptInterface
        public boolean setBrightness(final int pct) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(MainActivity.this)) {
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Izinkan Ubah Setelan Sistem untuk mengatur kecerahan.", Toast.LENGTH_LONG).show();
                    Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                });
                return false;
            }
            try {
                int clamped = Math.max(10, Math.min(255, Math.round((pct / 100f) * 255f)));
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, clamped);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public String getDeviceInfo() {
            try {
                JSONObject o = new JSONObject();
                o.put("model", Build.MANUFACTURER + " " + Build.MODEL);
                o.put("osVersion", "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
                o.put("hardware", Build.HARDWARE + " • " + Runtime.getRuntime().availableProcessors() + " Core");
                o.put("cores", Runtime.getRuntime().availableProcessors());
                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                if (am != null) {
                    am.getMemoryInfo(mi);
                    double totalRamGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0);
                    double availRamGb = mi.availMem / (1024.0 * 1024.0 * 1024.0);
                    double usedPct = totalRamGb > 0 ? ((totalRamGb - availRamGb) / totalRamGb) * 100.0 : 0;
                    o.put("ramTotalGb", Math.round(totalRamGb * 10.0) / 10.0);
                    o.put("ramAvailGb", Math.round(availRamGb * 10.0) / 10.0);
                    o.put("ramUsedPct", Math.round(usedPct));
                }
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public String getBatteryInfo() {
            try {
                Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                JSONObject o = new JSONObject();
                if (bi != null) {
                    int level = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                    int temp = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                    boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                            || status == BatteryManager.BATTERY_STATUS_FULL;
                    o.put("level", scale > 0 ? Math.round((level * 100f) / scale) : level);
                    o.put("charging", charging);
                    o.put("tempC", Math.round((temp / 10.0) * 10.0) / 10.0);
                }
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public String getStorageInfo() {
            try {
                StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
                double totalGb = stat.getTotalBytes() / (1024.0 * 1024.0 * 1024.0);
                double availGb = stat.getAvailableBytes() / (1024.0 * 1024.0 * 1024.0);
                double usedGb = Math.max(0, totalGb - availGb);
                JSONObject o = new JSONObject();
                o.put("totalGb", Math.round(totalGb * 10.0) / 10.0);
                o.put("usedGb", Math.round(usedGb * 10.0) / 10.0);
                o.put("availGb", Math.round(availGb * 10.0) / 10.0);
                o.put("usedPct", totalGb > 0 ? Math.round((usedGb / totalGb) * 100.0) : 0);
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public String getNetworkType() {
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm == null) return "OFFLINE";
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                    if (nc == null) return "OFFLINE";
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "WIFI";
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "SELULER";
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "ETHERNET";
                }
                return "ONLINE";
            } catch (Exception e) {
                return "ONLINE";
            }
        }

        @JavascriptInterface
        public String getInstalledApps() {
            JSONArray arr = new JSONArray();
            try {
                PackageManager pm = getPackageManager();
                Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);
                String selfPkg = getPackageName();
                for (ResolveInfo ri : apps) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(selfPkg)) continue;
                    String label = ri.loadLabel(pm).toString();
                    boolean isSystem = (ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                    JSONObject item = new JSONObject();
                    item.put("name", label);
                    item.put("pkg", pkg);
                    item.put("isSystem", isSystem);
                    arr.put(item);
                }
            } catch (Exception ignored) {}
            return arr.toString();
        }

        @JavascriptInterface
        public boolean toggleFlashlight() {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                    String camId = cm.getCameraIdList()[0];
                    torchOn = !torchOn;
                    cm.setTorchMode(camId, torchOn);
                    return torchOn;
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Flash tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show());
            }
            return false;
        }

        @JavascriptInterface
        public void openAndroidSetting(final String key) {
            runOnUiThread(() -> {
                String action = Settings.ACTION_SETTINGS;
                final String k = (key == null ? "" : key).toLowerCase();
                if (k.contains("wifi") || k.contains("wi-fi") || k.contains("jaringan")) action = Settings.ACTION_WIFI_SETTINGS;
                else if (k.contains("bluetooth") || k.contains("perangkat")) action = Settings.ACTION_BLUETOOTH_SETTINGS;
                else if (k.contains("pesawat") || k.contains("seluler") || k.contains("data")) action = Settings.ACTION_WIRELESS_SETTINGS;
                else if (k.contains("aplikasi") || k.contains("notifikasi")) action = Settings.ACTION_APPLICATION_SETTINGS;
                else if (k.contains("baterai")) action = Settings.ACTION_BATTERY_SAVER_SETTINGS;
                else if (k.contains("tampilan") || k.contains("layar") || k.contains("rotasi")) action = Settings.ACTION_DISPLAY_SETTINGS;
                else if (k.contains("suara") || k.contains("jangan ganggu") || k.contains("dnd")) action = Settings.ACTION_SOUND_SETTINGS;
                else if (k.contains("penyimpanan")) action = Settings.ACTION_INTERNAL_STORAGE_SETTINGS;
                else if (k.contains("lokasi") || k.contains("gps")) action = Settings.ACTION_LOCATION_SOURCE_SETTINGS;
                else if (k.contains("keamanan") || k.contains("privasi")) action = Settings.ACTION_SECURITY_SETTINGS;
                else if (k.contains("aksesib")) action = Settings.ACTION_ACCESSIBILITY_SETTINGS;
                else if (k.contains("tentang") || k.contains("sistem") || k.contains("update")) action = Settings.ACTION_DEVICE_INFO_SETTINGS;
                try {
                    // Open inside the SAME task stack so pressing Back returns seamlessly to JARVIS
                    Intent i = new Intent(action);
                    startActivity(i);
                } catch (Exception e) {
                    try {
                        startActivity(new Intent(Settings.ACTION_SETTINGS));
                    } catch (Exception ignored) {}
                }
            });
        }

        @JavascriptInterface
        public void openGeminiLive() {
            runOnUiThread(() -> {
                PackageManager pm = getPackageManager();
                Intent geminiIntent = pm.getLaunchIntentForPackage("com.google.android.apps.bard");
                if (geminiIntent != null) {
                    geminiIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(geminiIntent);
                    return;
                }
                try {
                    Intent voiceIntent = new Intent(Intent.ACTION_VOICE_COMMAND);
                    voiceIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(voiceIntent);
                    return;
                } catch (Exception ignored) {}
                try {
                    Intent webIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/app"));
                    webIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(webIntent);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Aplikasi Gemini belum terpasang.", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public boolean openApp(final String packageName) {
            try {
                Intent intent = getPackageManager().getLaunchIntentForPackage(packageName);
                if (intent != null) {
                    // Request Windows-style Freeform floating window centered over JARVIS (Android 9+)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        try {
                            DisplayMetrics dm = getResources().getDisplayMetrics();
                            int w = dm.widthPixels;
                            int h = dm.heightPixels;
                            Rect bounds = new Rect(
                                Math.round(w * 0.14f),
                                Math.round(h * 0.08f),
                                Math.round(w * 0.86f),
                                Math.round(h * 0.88f)
                            );
                            ActivityOptions opts = ActivityOptions.makeBasic();
                            opts.setLaunchBounds(bounds);
                            try {
                                java.lang.reflect.Method m = ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class);
                                m.invoke(opts, 5); // WINDOWING_MODE_FREEFORM
                            } catch (Exception ignored) {}
                            startActivity(intent, opts.toBundle());
                            return true;
                        } catch (Exception ignored) {}
                    }
                    startActivity(intent);
                    return true;
                }
            } catch (Exception ignored) {}
            return false;
        }
    }
}
