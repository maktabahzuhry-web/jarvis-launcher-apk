package com.maktabahzuhry.jarvislauncher;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Message;
import android.view.Gravity;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import android.app.DownloadManager;
import android.content.Context;
import android.webkit.URLUtil;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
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
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileOutputStream;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.ArrayList;
import java.util.Locale;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebViewClient;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.util.List;

public class MainActivity extends BridgeActivity {
    private static final int REQ_PERMS = 1001;
    private static final String FILES_BY_GOOGLE_PKG = "com.google.android.apps.nbu.files";
    private ValueCallback<Uri[]> filePathCallback;
    private final ActivityResultLauncher<Intent> fileChooserLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                ValueCallback<Uri[]> cb = filePathCallback;
                filePathCallback = null;
                if (cb == null) return;
                Intent data = result.getData();
                Uri[] uris = null;
                if (result.getResultCode() == Activity.RESULT_OK && data != null) {
                    if (data.getClipData() != null && data.getClipData().getItemCount() > 0) {
                        int n = data.getClipData().getItemCount();
                        uris = new Uri[n];
                        for (int i = 0; i < n; i++) {
                            uris[i] = data.getClipData().getItemAt(i).getUri();
                        }
                    } else if (data.getData() != null) {
                        uris = new Uri[] { data.getData() };
                    }
                }
                cb.onReceiveValue(uris);
            });

    private boolean openWebFileChooser(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams fileChooserParams) {
        if (filePathCallback != null) {
            try { filePathCallback.onReceiveValue(null); } catch (Exception ignored) {}
        }
        filePathCallback = callback;
        try {
            Intent intent = (fileChooserParams != null) ? fileChooserParams.createIntent() : null;
            if (intent == null) {
                intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
            }
            if (fileChooserParams != null && fileChooserParams.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            }
            fileChooserLauncher.launch(intent);
            return true;
        } catch (Exception e) {
            if (filePathCallback != null) {
                try { filePathCallback.onReceiveValue(null); } catch (Exception ignored) {}
                filePathCallback = null;
            }
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                fallback.setType("*/*");
                fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                filePathCallback = callback;
                fileChooserLauncher.launch(Intent.createChooser(fallback, "Pilih File"));
                return true;
            } catch (Exception e2) {
                if (filePathCallback != null) {
                    try { filePathCallback.onReceiveValue(null); } catch (Exception ignored) {}
                    filePathCallback = null;
                }
                return false;
            }
        }
    }

    private boolean torchOn = false;
    private FloatingBrowserOverlay floatingBrowser;
    private FrameLayout embeddedAiHost;
    private WebView embeddedAiWebView;
    private static final String AI_PREFS = "jarvis_ai_prefs";
    private String embeddedAiLastUrl = "";
    private String embeddedAiCurrentKey = "";
    private final android.os.Handler aiSyncHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable aiSyncRunnable = this::pushAiLoginStatusNow;
    private int embeddedLastX = -1, embeddedLastY = -1, embeddedLastW = -1, embeddedLastH = -1;
    private SpeechRecognizer jarvisSpeechRec;
    private TextToSpeech jarvisTts;
    private boolean jarvisTtsReady = false;
    private boolean isJarvisListening = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyImmersiveFullscreen();
        prewarmNetworkDns();

        java.util.ArrayList<String> reqPerms = new java.util.ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            reqPerms.add(Manifest.permission.RECORD_AUDIO);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            reqPerms.add(Manifest.permission.CAMERA);
        }
        if (!reqPerms.isEmpty()) {
            ActivityCompat.requestPermissions(this, reqPerms.toArray(new String[0]), REQ_PERMS);
        }

        try {
            // Lapisan tengah khusus WebView chat AI tersemat (di atas Launcher, di bawah Browser Mengambang)
            embeddedAiHost = new FrameLayout(this);
            addContentView(embeddedAiHost, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));

            // Pasang lapisan overlay browser mengambang native 4x7 di atas WebView Capacitor & chat AI
            FrameLayout rootOverlay = new FrameLayout(this);
            addContentView(rootOverlay, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            floatingBrowser = new FloatingBrowserOverlay(this, rootOverlay, this::openInAppBrowser, this::notifyAiLoginStatus);
            floatingBrowser.setFileChooserHost((cb, params) -> openWebFileChooser(cb, params));
            floatingBrowser.setTaskbarListener(json -> runOnUiThread(() -> {
                WebView mainWv = getBridge() != null ? getBridge().getWebView() : null;
                if (mainWv != null) {
                    mainWv.evaluateJavascript(
                            "window.jarvisUpdateNativeTaskbar && window.jarvisUpdateNativeTaskbar(" + json + ");",
                            null
                    );
                }
            }));

            WebView webView = getBridge().getWebView();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            }
            webView.setOverScrollMode(View.OVER_SCROLL_NEVER);

            WebSettings settings = webView.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setDatabaseEnabled(true);
            settings.setCacheMode(WebSettings.LOAD_DEFAULT);
            settings.setLoadsImagesAutomatically(true);
            settings.setMediaPlaybackRequiresUserGesture(false);
            settings.setJavaScriptCanOpenWindowsAutomatically(true);
            settings.setAllowContentAccess(true);
            settings.setAllowFileAccess(true);
            settings.setLoadWithOverviewMode(true);
            settings.setUseWideViewPort(true);
            settings.setBlockNetworkImage(false);
            settings.setBlockNetworkLoads(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                settings.setOffscreenPreRaster(true);
            }

            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

            webView.addJavascriptInterface(new AndroidLauncherBridge(), "AndroidLauncher");

            webView.setDownloadListener((url, ua, cd, mime, len) -> {
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    PkDownloadEngine.enqueue(MainActivity.this, url, null, cd, mime, ua,
                            CookieManager.getInstance().getCookie(url));
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Unduhan dimulai...", Toast.LENGTH_SHORT).show());
                }
            });

            PkDownloadEngine.onStateChanged = () -> runOnUiThread(() -> {
                try {
                    getBridge().getWebView().evaluateJavascript(
                            "if(window.syncPkNativeDownloads) window.syncPkNativeDownloads();", null);
                } catch (Exception ignored) {}
            });

            // Adopsi langsung pola Pusat Kreator MainActivity (ActivityResultLauncher + createIntent())
            // agar Google Photo Picker native, izin content:// URI, dan upload PNG/SVG super ringan & anti-crash!
            webView.setWebChromeClient(new com.getcapacitor.BridgeWebChromeClient(getBridge()) {
                @Override
                public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams fileChooserParams) {
                    if (filePathCallback != null) {
                        filePathCallback.onReceiveValue(null);
                    }
                    filePathCallback = callback;
                    try {
                        Intent intent = (fileChooserParams != null) ? fileChooserParams.createIntent() : null;
                        if (intent == null) {
                            intent = new Intent(Intent.ACTION_GET_CONTENT);
                            intent.addCategory(Intent.CATEGORY_OPENABLE);
                            intent.setType("*/*");
                        }
                        if (fileChooserParams != null && fileChooserParams.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        }
                        fileChooserLauncher.launch(intent);
                        return true;
                    } catch (Exception e) {
                        if (filePathCallback != null) {
                            filePathCallback.onReceiveValue(null);
                            filePathCallback = null;
                        }
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Gagal membuka pemilih file: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                        return false;
                    }
                }

                @Override
                public void onPermissionRequest(final PermissionRequest request) {
                    runOnUiThread(() -> request.grant(request.getResources()));
                }
            });

            webView.postDelayed(this::notifyAiLoginStatus, 1500);
            webView.postDelayed(this::notifyAiLoginStatus, 4000);
        } catch (Exception ignored) {}
    }

    private void prewarmNetworkDns() {
        Thread t = new Thread(() -> {
            String[] hosts = {
                    "brankaz-mz.maktabahzuhry.workers.dev",
                    "github.com",
                    "api.github.com",
                    "huggingface.co",
                    "www.google.com",
                    "cdn.jsdelivr.net"
            };
            for (String h : hosts) {
                try { InetAddress.getAllByName(h); } catch (Exception ignored) {}
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void openInAppBrowser(String url) {
        runOnUiThread(() -> {
            try {
                String safe = (url != null && url.startsWith("http")) ? url : "https://www.google.com";
                CustomTabsIntent cti = new CustomTabsIntent.Builder().setShowTitle(true).build();
                cti.launchUrl(MainActivity.this, Uri.parse(safe));
            } catch (Exception e) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) {}
            }
        });
    }

    private void applyImmersiveFullscreen() {
        try {
            WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
            WindowInsetsControllerCompat controller =
                    new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
            controller.hide(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } catch (Exception ignored) {}
    }

    // Sinkronisasi otomatis cookie login AI ke WebView utama Launcher
    public void notifyAiLoginStatus() {
        aiSyncHandler.removeCallbacks(aiSyncRunnable);
        aiSyncHandler.postDelayed(aiSyncRunnable, 220);
    }

    private void pushAiLoginStatusNow() {
        try {
            WebView webView = getBridge().getWebView();
            if (webView == null) return;
            String json = buildAiLoginStatusJson();
            webView.evaluateJavascript(
                    "if(window.onJarvisAiLoginUpdated) window.onJarvisAiLoginUpdated(" + json + ");",
                    null
            );
        } catch (Exception ignored) {}
    }

    private String buildAiLoginStatusJson() {
        JSONObject result = new JSONObject();
        CookieManager cm = CookieManager.getInstance();
        try {
            String[] googleKeys = new String[] {
                    "SAPISID", "__Secure-1PSID", "__Secure-3PSID", "SID",
                    "__Secure-1PSIDTS", "__Secure-3PSIDTS", "SSID", "HSID", "APISID"
            };
            boolean googleLoggedIn =
                    hasAnyCookie(cm, "https://gemini.google.com", googleKeys) ||
                    hasAnyCookie(cm, "https://gemini.google.com/app", googleKeys) ||
                    hasAnyCookie(cm, "https://accounts.google.com", googleKeys) ||
                    hasAnyCookie(cm, "https://www.google.com", googleKeys);

            result.put("gemini", googleLoggedIn);
            result.put("aistudio", googleLoggedIn || hasAnyCookie(cm, "https://aistudio.google.com", googleKeys));
            result.put("notebooklm", googleLoggedIn || hasAnyCookie(cm, "https://notebooklm.google.com", googleKeys));

            result.put("chatgpt", hasAnyCookie(cm, "https://chatgpt.com",
                    "__Secure-next-auth.session-token", "__Secure-next-auth.session-token.0"));
            result.put("claude", hasAnyCookie(cm, "https://claude.ai",
                    "sessionKey", "lastActiveOrg"));
            result.put("deepseek", hasAnyCookie(cm, "https://chat.deepseek.com",
                    "userToken", "ds_session_id"));
            result.put("perplexity", hasAnyCookie(cm, "https://www.perplexity.ai",
                    "__Secure-next-auth.session-token", "__Secure-next-auth.session-token.0"));
            result.put("dola", hasAnyCookie(cm, "https://www.dola.com",
                    "sessionid", "sid_tt", "sessionid_ss"));
            result.put("qwen", hasAnyCookie(cm, "https://chat.qwen.ai",
                    "token", "login_aliyunid_ticket"));
            result.put("grok", hasAnyCookie(cm, "https://grok.com",
                    "sso", "sso-rw") || hasAnyCookie(cm, "https://x.com", "auth_token", "ct0"));
            result.put("copilot", hasAnyCookie(cm, "https://copilot.microsoft.com",
                    "_U", "KievRPSSecAuth"));
            result.put("meta", hasAnyCookie(cm, "https://www.meta.ai",
                    "c_user", "xs", "ecto_1_sess"));
            result.put("canva", hasAnyCookie(cm, "https://www.canva.com",
                    "CUI", "CSID", "access_token", "canva_session"));
            result.put("leonardo", hasAnyCookie(cm, "https://app.leonardo.ai",
                    "__Secure-next-auth.session-token", "__Secure-next-auth.session-token.0", "leonardo_auth"));
            result.put("ideogram", hasAnyCookie(cm, "https://ideogram.ai",
                    "session_id", "auth_token", "CGID"));
            result.put("bingcreate", hasAnyCookie(cm, "https://www.bing.com",
                    "_U", "KievRPSSecAuth"));
            result.put("gamma", hasAnyCookie(cm, "https://gamma.app",
                    "__session", "__Secure-next-auth.session-token", "gamma_session"));
            result.put("kimi", hasAnyCookie(cm, "https://kimi.ai",
                    "kimi-auth", "access_token", "refresh_token"));
            result.put("mistral", hasAnyCookie(cm, "https://chat.mistral.ai",
                    "ory_session_mistral", "__Secure-next-auth.session-token"));
            result.put("poe", hasAnyCookie(cm, "https://poe.com",
                    "p-b", "p-lat"));
            result.put("you", hasAnyCookie(cm, "https://you.com",
                    "stytch_session", "stytch_session_jwt"));
            result.put("huggingface", hasAnyCookie(cm, "https://huggingface.co",
                    "token", "hf-chat"));
        } catch (Exception ignored) {}
        return result.toString();
    }

    private boolean hasAnyCookie(CookieManager cm, String url, String... keys) {
        String cookieHeader = cm.getCookie(url);
        if (cookieHeader == null || cookieHeader.isEmpty()) return false;
        String[] pairs = cookieHeader.split(";");
        for (String pair : pairs) {
            String trimmed = pair.trim();
            int eq = trimmed.indexOf('=');
            if (eq <= 0) continue;
            String name = trimmed.substring(0, eq).trim();
            String value = trimmed.substring(eq + 1).trim();
            if (value.isEmpty() || value.equalsIgnoreCase("deleted") || value.equals("\"\"")) continue;
            for (String target : keys) {
                if (name.equals(target)) return true;
            }
        }
        return false;
    }

    @Override
    public void onPause() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                CookieManager.getInstance().flush();
            }
        } catch (Exception ignored) {}
        super.onPause();
    }

    @Override
    public void onResume() {
        super.onResume();
        notifyAiLoginStatus();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersiveFullscreen();
            notifyAiLoginStatus();
        }
    }

    @Override
    public void onBackPressed() {
        try {
            if (embeddedAiWebView != null && embeddedAiWebView.getVisibility() == View.VISIBLE
                    && embeddedAiWebView.canGoBack()) {
                embeddedAiWebView.goBack();
                return;
            }
            WebView webView = getBridge().getWebView();
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
            }
        } catch (Exception ignored) {}
    }

    private void ensureEmbeddedAiWebView() {
        if (embeddedAiWebView != null || embeddedAiHost == null) return;
        embeddedAiWebView = new WebView(this);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(embeddedAiWebView, true);

        WebSettings ws = embeddedAiWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setSupportZoom(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        ws.setLoadsImagesAutomatically(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setJavaScriptCanOpenWindowsAutomatically(true);
        ws.setSupportMultipleWindows(true);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        ws.setUserAgentString(cleanMobileUserAgent());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            embeddedAiWebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }
        embeddedAiWebView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        embeddedAiWebView.setLongClickable(true);
        embeddedAiWebView.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void copyText(String text) {
                if (text == null) return;
                runOnUiThread(() -> {
                    try {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("JARVIS AI", text));
                            Toast.makeText(MainActivity.this, "Disalin ke clipboard", Toast.LENGTH_SHORT).show();
                        }
                    } catch (Exception ignored) {}
                });
            }
            @JavascriptInterface
            public void saveBlob(String dataUrl, String filename, String mime) {
                try {
                    new AndroidLauncherBridge().saveMediaToGallery(dataUrl, filename, mime);
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "File tersimpan di Downloads/JARVIS", Toast.LENGTH_SHORT).show());
                } catch (Exception ignored) {}
            }
        }, "JarvisAiHelper");

        embeddedAiWebView.setDownloadListener((url, ua, cd, mime, len) -> {
            try {
                if (url == null || url.isEmpty()) return;
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    PkDownloadEngine.enqueue(MainActivity.this, url, null, cd, mime, ua,
                            CookieManager.getInstance().getCookie(url));
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Unduhan AI dimulai...", Toast.LENGTH_SHORT).show());
                } else if (url.startsWith("data:")) {
                    String guess = URLUtil.guessFileName(url, cd, mime);
                    new AndroidLauncherBridge().saveMediaToGallery(url, guess, mime != null ? mime : "application/octet-stream");
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Tersimpan: " + guess, Toast.LENGTH_SHORT).show());
                } else if (url.startsWith("blob:")) {
                    String guess = URLUtil.guessFileName(url, cd, mime).replace("'", "");
                    String safeMime = (mime != null ? mime : "application/octet-stream").replace("'", "");
                    String js = "(function(){fetch('" + url.replace("'", "") + "').then(function(r){return r.blob();}).then(function(b){var fr=new FileReader();fr.onload=function(){if(window.JarvisAiHelper)window.JarvisAiHelper.saveBlob(fr.result,'" + guess + "','" + safeMime + "');};fr.readAsDataURL(b);}).catch(function(){});})();";
                    runOnUiThread(() -> {
                        try { embeddedAiWebView.evaluateJavascript(js, null); } catch (Exception ignored) {}
                        Toast.makeText(MainActivity.this, "Menyimpan file AI...", Toast.LENGTH_SHORT).show();
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Gagal mengunduh file AI", Toast.LENGTH_SHORT).show());
            }
        });
        embeddedAiWebView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }
            @Override
            public void onPageFinished(WebView view, String url) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        CookieManager.getInstance().flush();
                    }
                    if (url != null && url.startsWith("https://") && !embeddedAiCurrentKey.isEmpty()) {
                        savePreferredAiUrl(embeddedAiCurrentKey, url);
                    }
                } catch (Exception ignored) {}
                try {
                    String clipPoly = "(function(){if(window.__jarvisClipPatched)return;window.__jarvisClipPatched=true;"
                        + "try{var _orig=(navigator.clipboard&&navigator.clipboard.writeText)?navigator.clipboard.writeText.bind(navigator.clipboard):null;"
                        + "if(!navigator.clipboard){navigator.clipboard={};}"
                        + "navigator.clipboard.writeText=function(t){try{if(window.JarvisAiHelper)window.JarvisAiHelper.copyText(String(t||''));}catch(e){}return _orig?_orig(t).catch(function(){}):Promise.resolve();};"
                        + "}catch(e){}"
                        + "try{var _ce=document.execCommand.bind(document);document.execCommand=function(cmd,ui,val){var r=_ce(cmd,ui,val);if(String(cmd).toLowerCase()==='copy'){try{var s=String(window.getSelection?window.getSelection():'');if(s&&window.JarvisAiHelper)window.JarvisAiHelper.copyText(s);}catch(e){}}return r;};}catch(e){}"
                        + "})();";
                    if (view != null) view.evaluateJavascript(clipPoly, null);
                } catch (Exception ignored) {}
                notifyAiLoginStatus();
            }
        });
        embeddedAiWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                // Buka semua popup login/OAuth langsung di dalam kotak ASISTEN AI (tanpa jendela terpisah)
                WebView temp = new WebView(MainActivity.this);
                temp.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                        if (request != null && request.getUrl() != null) {
                            embeddedAiWebView.loadUrl(request.getUrl().toString());
                        }
                        try { v.destroy(); } catch (Exception ignored) {}
                        return true;
                    }
                    @Override
                    public void onPageStarted(WebView v, String url, Bitmap favicon) {
                        if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                            embeddedAiWebView.loadUrl(url);
                            try { v.stopLoading(); v.destroy(); } catch (Exception ignored) {}
                        }
                    }
                });
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(temp);
                resultMsg.sendToTarget();
                return true;
            }
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> request.grant(request.getResources()));
            }
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams fileChooserParams) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                try {
                    Intent intent = (fileChooserParams != null) ? fileChooserParams.createIntent() : null;
                    if (intent == null) {
                        intent = new Intent(Intent.ACTION_GET_CONTENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("*/*");
                    }
                    if (fileChooserParams != null && fileChooserParams.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    }
                    fileChooserLauncher.launch(intent);
                    return true;
                } catch (Exception e) {
                    if (filePathCallback != null) {
                        filePathCallback.onReceiveValue(null);
                        filePathCallback = null;
                    }
                    return false;
                }
            }
        });
        embeddedAiWebView.setVisibility(View.GONE);
        embeddedAiHost.addView(embeddedAiWebView, new FrameLayout.LayoutParams(100, 100));
    }

    private String cleanMobileUserAgent() {
        try {
            String raw = WebSettings.getDefaultUserAgent(this);
            if (raw != null && !raw.isEmpty()) {
                return raw.replace("; wv", "").replaceAll("Version/\\d+\\.\\d+\\s*", "").replaceAll("\\s{2,}", " ").trim();
            }
        } catch (Exception ignored) {}
        return "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36";
    }

    private void savePreferredAiUrl(String aiKey, String url) {
        if (aiKey == null || aiKey.isEmpty() || url == null || !url.startsWith("https://")) return;
        String lower = url.toLowerCase();
        // Jangan simpan halaman perantara login/error sebagai URL utama AI
        if (lower.contains("accounts.google.com") || lower.contains("/signin") || lower.contains("/login")
                || lower.contains("/auth/") || lower.contains("oauth") || lower.contains("error")) {
            return;
        }
        String host = urlHostKey(url);
        if (host.contains("google.com")) {
            if ((aiKey.equals("gemini") && host.equals("gemini.google.com"))
                    || (aiKey.equals("aistudio") && host.equals("aistudio.google.com"))
                    || (aiKey.equals("notebooklm") && host.equals("notebooklm.google.com"))) {
                getSharedPreferences(AI_PREFS, MODE_PRIVATE).edit().putString("url_" + aiKey, url).apply();
            }
        }
    }

    private String getPreferredAiUrl(String aiKey, String fallbackUrl) {
        if (aiKey == null || aiKey.isEmpty()) return fallbackUrl;
        String saved = getSharedPreferences(AI_PREFS, MODE_PRIVATE).getString("url_" + aiKey, "");
        return (saved != null && saved.startsWith("https://")) ? saved : fallbackUrl;
    }

    private void openEmbeddedOAuthPopup(Message resultMsg) {
        try {
            Dialog dialog = new Dialog(this);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setBackgroundColor(Color.parseColor("#041124"));

            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Math.round(8 * getResources().getDisplayMetrics().density);
            bar.setPadding(pad * 2, pad, pad, pad);
            bar.setBackgroundColor(Color.parseColor("#030d1d"));

            TextView titleTv = new TextView(this);
            titleTv.setText("Login Akun Google / AI");
            titleTv.setTextColor(Color.parseColor("#e2f3ff"));
            titleTv.setTextSize(13f);
            bar.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView closeBtn = new TextView(this);
            closeBtn.setText("  ×  ");
            closeBtn.setTextColor(Color.parseColor("#fb7185"));
            closeBtn.setTextSize(18f);
            closeBtn.setOnClickListener(v -> dialog.dismiss());
            bar.addView(closeBtn);

            WebView popup = new WebView(this);
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(popup, true);
            WebSettings pws = popup.getSettings();
            pws.setJavaScriptEnabled(true);
            pws.setDomStorageEnabled(true);
            pws.setDatabaseEnabled(true);
            pws.setJavaScriptCanOpenWindowsAutomatically(true);
            pws.setSupportMultipleWindows(true);
            pws.setUserAgentString(cleanMobileUserAgent());
            popup.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return false;
                }
                @Override
                public void onPageFinished(WebView view, String url) {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            CookieManager.getInstance().flush();
                        }
                    } catch (Exception ignored) {}
                    notifyAiLoginStatus();
                }
            });
            popup.setWebChromeClient(new WebChromeClient() {
                @Override
                public void onCloseWindow(WebView window) {
                    notifyAiLoginStatus();
                    dialog.dismiss();
                }
            });

            dialog.setOnDismissListener(d -> {
                notifyAiLoginStatus();
                try {
                    popup.stopLoading();
                    popup.loadUrl("about:blank");
                    popup.destroy();
                } catch (Exception ignored) {}
            });

            wrap.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            wrap.addView(popup, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            dialog.setContentView(wrap);
            if (dialog.getWindow() != null) {
                int dw = Math.round(getResources().getDisplayMetrics().widthPixels * 0.90f);
                int dh = Math.round(getResources().getDisplayMetrics().heightPixels * 0.85f);
                dialog.getWindow().setLayout(dw, dh);
            }
            dialog.show();

            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(popup);
            resultMsg.sendToTarget();
        } catch (Exception ignored) {}
    }

    private String urlHostKey(String url) {
        try {
            Uri u = Uri.parse(url);
            return u.getHost() == null ? url : u.getHost().toLowerCase().replaceFirst("^www\\.", "");
        } catch (Exception e) {
            return url == null ? "" : url;
        }
    }

    @Override
    public void onDestroy() {
        PkDownloadEngine.onStateChanged = null;
        if (embeddedAiWebView != null) {
            try {
                embeddedAiWebView.stopLoading();
                embeddedAiWebView.loadUrl("about:blank");
                embeddedAiWebView.destroy();
            } catch (Exception ignored) {}
            embeddedAiWebView = null;
        }
        if (jarvisSpeechRec != null) {
            try { jarvisSpeechRec.destroy(); } catch (Exception ignored) {}
            jarvisSpeechRec = null;
        }
        if (jarvisTts != null) {
            try { jarvisTts.stop(); jarvisTts.shutdown(); } catch (Exception ignored) {}
            jarvisTts = null;
            jarvisTtsReady = false;
        }
        aiSyncHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    public class AndroidLauncherBridge {
        @JavascriptInterface public boolean isNativeAndroid() { return true; }

        // ===== DETEKSI LOGIN AI OTOMATIS DARI COOKIE WEBVIEW =====
        @JavascriptInterface
        public String getAiLoginStatus() {
            return buildAiLoginStatusJson();
        }

        // ===== HTTP POST NATIVE (BEBAS BLOKIR CORS WEBVIEW UNTUK BRANKAS-MZ) =====
        @JavascriptInterface
        public void nativePostJson(final String reqId, final String urlStr, final String jsonBody) {
            new Thread(() -> {
                JSONObject res = new JSONObject();
                HttpURLConnection conn = null;
                try {
                    if (urlStr == null || !(urlStr.startsWith("https://") || urlStr.startsWith("http://"))) {
                        throw new Exception("URL tidak valid");
                    }
                    URL url = new URL(urlStr);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(45000);
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                    conn.setRequestProperty("Accept", "application/json, text/plain, */*");
                    conn.setRequestProperty("User-Agent", "JARVIS-Launcher-Android/4.0");
                    byte[] payload = (jsonBody == null ? "{}" : jsonBody).getBytes(StandardCharsets.UTF_8);
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(payload);
                        os.flush();
                    }
                    int code = conn.getResponseCode();
                    InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
                    StringBuilder sb = new StringBuilder();
                    if (is != null) {
                        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = br.readLine()) != null) {
                                sb.append(line).append('\n');
                            }
                        }
                    }
                    res.put("ok", code >= 200 && code < 300);
                    res.put("status", code);
                    res.put("body", sb.toString().trim());
                } catch (Exception e) {
                    try {
                        res.put("ok", false);
                        res.put("status", 0);
                        res.put("error", e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()));
                    } catch (Exception ignored) {}
                } finally {
                    if (conn != null) conn.disconnect();
                }
                final String safeId = JSONObject.quote(reqId == null ? "" : reqId);
                final String safeJson = res.toString();
                runOnUiThread(() -> {
                    try {
                        WebView wv = getBridge().getWebView();
                        if (wv != null) {
                            wv.evaluateJavascript("if(window.__onJarvisNativeHttp) window.__onJarvisNativeHttp(" + safeId + "," + safeJson + ");", null);
                        }
                    } catch (Exception ignored) {}
                });
            }).start();
        }

        @JavascriptInterface
        public void triggerAiLoginSync() {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    CookieManager.getInstance().flush();
                }
            } catch (Exception ignored) {}
            notifyAiLoginStatus();
        }

        // ===== KOTAK CHAT AI LIVE NATIVE (BEBAS BLOKIR IFRAME & SINKRON COOKIE) =====
        @JavascriptInterface
        public void showEmbeddedAi(final String url, final float left, final float top,
                                   final float width, final float height,
                                   final float viewportW, final float viewportH) {
            showEmbeddedAiForKey("", url, left, top, width, height, viewportW, viewportH);
        }

        @JavascriptInterface
        public void showEmbeddedAiForKey(final String aiKey, final String url, final float left, final float top,
                                         final float width, final float height,
                                         final float viewportW, final float viewportH) {
            runOnUiThread(() -> {
                try {
                    if (embeddedAiHost == null || url == null || url.trim().isEmpty()) return;
                    ensureEmbeddedAiWebView();
                    int hostW = embeddedAiHost.getWidth();
                    int hostH = embeddedAiHost.getHeight();
                    if (hostW <= 0 || hostH <= 0 || viewportW <= 0 || viewportH <= 0) return;

                    float scaleX = hostW / viewportW;
                    float scaleY = hostH / viewportH;
                    int x = Math.max(0, Math.round(left * scaleX));
                    int y = Math.max(0, Math.round(top * scaleY));
                    int w = Math.max(10, Math.min(hostW - x, Math.round(width * scaleX)));
                    int h = Math.max(10, Math.min(hostH - y, Math.round(height * scaleY)));

                    if (Math.abs(x - embeddedLastX) > 2 || Math.abs(y - embeddedLastY) > 2
                            || Math.abs(w - embeddedLastW) > 2 || Math.abs(h - embeddedLastH) > 2) {
                        embeddedLastX = x;
                        embeddedLastY = y;
                        embeddedLastW = w;
                        embeddedLastH = h;
                        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
                        lp.leftMargin = x;
                        lp.topMargin = y;
                        embeddedAiWebView.setLayoutParams(lp);
                    }

                    String safeKey = aiKey == null ? "" : aiKey.trim();
                    String resolvedUrl = getPreferredAiUrl(safeKey, url);
                    String nextHost = urlHostKey(resolvedUrl);
                    String prevHost = urlHostKey(embeddedAiLastUrl);
                    boolean keyChanged = !safeKey.isEmpty() && !safeKey.equals(embeddedAiCurrentKey);
                    if (embeddedAiLastUrl.isEmpty() || keyChanged || !nextHost.equals(prevHost)) {
                        embeddedAiCurrentKey = safeKey;
                        embeddedAiLastUrl = resolvedUrl;
                        embeddedAiWebView.loadUrl(resolvedUrl);
                    }

                    if (embeddedAiWebView.getVisibility() != View.VISIBLE) {
                        embeddedAiWebView.setVisibility(View.VISIBLE);
                        embeddedAiWebView.onResume();
                    }
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void hideEmbeddedAi() {
            runOnUiThread(() -> {
                try {
                    if (embeddedAiWebView != null && embeddedAiWebView.getVisibility() != View.GONE) {
                        embeddedAiWebView.setVisibility(View.GONE);
                        embeddedAiWebView.onPause();
                    }
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void reloadEmbeddedAi() {
            runOnUiThread(() -> {
                try {
                    if (embeddedAiWebView != null) {
                        embeddedAiWebView.reload();
                    }
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void embeddedAiGoBack() {
            runOnUiThread(() -> {
                try {
                    if (embeddedAiWebView != null && embeddedAiWebView.canGoBack()) {
                        embeddedAiWebView.goBack();
                    }
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void loadEmbeddedAiUrl(final String aiKey, final String url) {
            runOnUiThread(() -> {
                try {
                    if (url == null || url.trim().isEmpty()) return;
                    ensureEmbeddedAiWebView();
                    embeddedAiCurrentKey = aiKey == null ? "" : aiKey.trim();
                    embeddedAiLastUrl = url.trim();
                    embeddedAiWebView.loadUrl(embeddedAiLastUrl);
                    embeddedAiWebView.setVisibility(View.VISIBLE);
                    embeddedAiWebView.onResume();
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void embeddedAiGoHome(final String url) {
            runOnUiThread(() -> {
                try {
                    if (embeddedAiWebView != null && url != null && !url.trim().isEmpty()) {
                        String resolved = getPreferredAiUrl(embeddedAiCurrentKey, url);
                        embeddedAiLastUrl = resolved;
                        embeddedAiWebView.loadUrl(resolved);
                    }
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void saveAiUrl(final String aiKey, final String url) {
            if (aiKey != null && url != null && url.startsWith("https://")) {
                getSharedPreferences(AI_PREFS, MODE_PRIVATE).edit().putString("url_" + aiKey.trim(), url.trim()).apply();
            }
        }

        @JavascriptInterface
        public String getSavedAiUrl(final String aiKey) {
            return getPreferredAiUrl(aiKey, "");
        }

        @JavascriptInterface
        public void switchGoogleAccount(final String aiKey, final String continueUrl) {
            runOnUiThread(() -> {
                try {
                    ensureEmbeddedAiWebView();
                    embeddedAiCurrentKey = aiKey == null ? "gemini" : aiKey.trim();
                    String cont = (continueUrl != null && !continueUrl.isEmpty()) ? continueUrl : "https://gemini.google.com/app";
                    String chooser = "https://accounts.google.com/AddSession?continue=" + URLEncoder.encode(cont, "UTF-8");
                    embeddedAiLastUrl = chooser;
                    embeddedAiWebView.loadUrl(chooser);
                    embeddedAiWebView.setVisibility(View.VISIBLE);
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void selectGoogleAccountIndex(final String aiKey, final int index) {
            runOnUiThread(() -> {
                try {
                    ensureEmbeddedAiWebView();
                    String key = (aiKey == null || aiKey.trim().isEmpty()) ? "gemini" : aiKey.trim();
                    String target;
                    if (key.equals("aistudio")) {
                        target = "https://aistudio.google.com/u/" + index + "/";
                    } else if (key.equals("notebooklm")) {
                        target = "https://notebooklm.google.com/u/" + index + "/";
                    } else if (key.equals("google_search")) {
                        target = "https://www.google.com/?authuser=" + index;
                    } else {
                        target = "https://gemini.google.com/u/" + index + "/app";
                    }
                    embeddedAiCurrentKey = key;
                    embeddedAiLastUrl = target;
                    getSharedPreferences(AI_PREFS, MODE_PRIVATE).edit().putString("url_" + key, target).apply();
                    embeddedAiWebView.loadUrl(target);
                    embeddedAiWebView.setVisibility(View.VISIBLE);
                    embeddedAiWebView.onResume();
                } catch (Exception ignored) {}
            });
        }

        // ===== BROWSER MENGAMBANG 4×7 & CHROME CUSTOM TABS =====
        @JavascriptInterface
        public void openOwnBrowser(final String url) {
            runOnUiThread(() -> {
                if (floatingBrowser != null) floatingBrowser.openWindow(url);
            });
        }

        @JavascriptInterface
        public void taskbarClick(final int winId) {
            runOnUiThread(() -> {
                if (floatingBrowser != null) floatingBrowser.focusOrToggleWindow(winId);
            });
        }

        @JavascriptInterface
        public void taskbarClose(final int winId) {
            runOnUiThread(() -> {
                if (floatingBrowser != null) floatingBrowser.closeWindowById(winId);
            });
        }

        @JavascriptInterface
        public void openInAppBrowser(final String url) {
            MainActivity.this.openInAppBrowser(url);
        }

        // ===== DOWNLOAD ENGINE & FILE MANAGER ANDROID =====
        @JavascriptInterface
        public String startNativeDownload(String url, String manualName) {
            String cookie = CookieManager.getInstance().getCookie(url);
            return PkDownloadEngine.enqueue(MainActivity.this, url, manualName, null, null, null, cookie).toString();
        }

        @JavascriptInterface public String getNativeDownloads() { return PkDownloadEngine.getAllJson(MainActivity.this); }
        @JavascriptInterface public String listDeviceDownloads() { return PkDownloadEngine.listDeviceDownloads(MainActivity.this); }
        @JavascriptInterface public void pauseNativeDownload(String id) { try { PkDownloadEngine.pause(MainActivity.this, Long.parseLong(id)); } catch (Exception ignored) {} }
        @JavascriptInterface public void resumeNativeDownload(String id) { try { PkDownloadEngine.resume(MainActivity.this, Long.parseLong(id)); } catch (Exception ignored) {} }
        @JavascriptInterface public void deleteNativeDownload(String id) { try { PkDownloadEngine.delete(MainActivity.this, Long.parseLong(id)); } catch (Exception ignored) {} }

        @JavascriptInterface
        public String saveBlobDataUrl(String fileName, String mimeType, String dataUrl) {
            return PkDownloadEngine.saveDataUrl(MainActivity.this, fileName, mimeType, dataUrl).toString();
        }

        @JavascriptInterface
        public boolean expandNotifications() {
            try {
                Object sb = getSystemService("statusbar");
                if (sb != null) {
                    Class<?> cls = Class.forName("android.app.StatusBarManager");
                    cls.getMethod("expandNotificationsPanel").invoke(sb);
                    return true;
                }
            } catch (Exception ignored) {}
            return false;
        }

        @JavascriptInterface
        public boolean expandQuickSettings() {
            try {
                Object sb = getSystemService("statusbar");
                if (sb != null) {
                    Class<?> cls = Class.forName("android.app.StatusBarManager");
                    cls.getMethod("expandSettingsPanel").invoke(sb);
                    return true;
                }
            } catch (Exception ignored) {}
            return expandNotifications();
        }

        @JavascriptInterface
        public boolean uninstallApp(String pkg) {
            try {
                if (pkg == null || pkg.trim().isEmpty()) return false;
                Intent i = new Intent(Intent.ACTION_DELETE);
                i.setData(Uri.parse("package:" + pkg.trim()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception ignored) { return false; }
        }

        @JavascriptInterface
        public boolean openDefaultHomePicker() {
            try {
                Intent i = new Intent(Settings.ACTION_HOME_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception ignored) {
                try {
                    Intent fb = new Intent(Intent.ACTION_MAIN);
                    fb.addCategory(Intent.CATEGORY_HOME);
                    fb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(Intent.createChooser(fb, "Pilih Launcher Utama"));
                    return true;
                } catch (Exception ignored2) { return false; }
            }
        }

        @JavascriptInterface
        public boolean openAppInfo(String pkg) {
            try {
                if (pkg == null || pkg.trim().isEmpty()) return false;
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + pkg.trim()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception ignored) { return false; }
        }

        @JavascriptInterface
        public boolean openFileManager() {
            String[] fmPkgs = new String[] {
                "com.google.android.apps.nbu.files",
                "com.sec.android.app.myfiles",
                "com.mi.android.globalFileexplorer",
                "com.android.fileexplorer",
                "com.coloros.filemanager",
                "com.oneplus.filemanager",
                "com.vivo.filemanager",
                "com.huawei.hidisk",
                "com.asus.filemanager",
                "com.google.android.documentsui",
                "com.android.documentsui"
            };
            for (String pkg : fmPkgs) {
                try {
                    Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(launch);
                        return true;
                    }
                } catch (Exception ignored) {}
            }
            try {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception ignored) {}
            return openDownloadsFolder();
        }

        @JavascriptInterface
        public boolean openDownloadsFolder() {
            try {
                Intent fg = getPackageManager().getLaunchIntentForPackage(FILES_BY_GOOGLE_PKG);
                if (fg != null) {
                    fg.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(fg);
                    return true;
                }
            } catch (Exception ignored) {}
            try {
                Intent i = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception e) {
                try {
                    Intent fb = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    fb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(fb);
                    return true;
                } catch (Exception ignored) { return false; }
            }
        }

        @JavascriptInterface
        public boolean openSafFile(String uriStr, String mimeType) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(Uri.parse(uriStr), (mimeType != null && !mimeType.isEmpty()) ? mimeType : "*/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception e) { return false; }
        }

        // ===== FITUR ASLI JARVIS LAUNCHER (SISTEM, PENGATURAN, AI, FREEFORM) =====
        @JavascriptInterface
        public int getVolume() {
            try {
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am == null) return 50;
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                return max > 0 ? Math.round((cur * 100f) / max) : 50;
            } catch (Exception e) { return 50; }
        }

        @JavascriptInterface
        public void setVolume(final int pct) {
            runOnUiThread(() -> {
                try {
                    AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                    if (am == null) return;
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(max, Math.round((pct / 100f) * max))), 0);
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public int getBrightness() {
            try {
                return Math.round((Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f) * 100f);
            } catch (Exception e) { return 70; }
        }

        @JavascriptInterface
        public boolean setBrightness(final int pct) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(MainActivity.this)) {
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Izinkan Ubah Setelan Sistem.", Toast.LENGTH_LONG).show();
                    startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())));
                });
                return false;
            }
            try {
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS,
                        Math.max(10, Math.min(255, Math.round((pct / 100f) * 255f))));
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public String getDeviceInfo() {
            try {
                JSONObject o = new JSONObject();
                o.put("model", Build.MANUFACTURER + " " + Build.MODEL);
                o.put("osVersion", "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
                o.put("hardware", Build.HARDWARE + " • " + Runtime.getRuntime().availableProcessors() + " Core");
                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                if (am != null) {
                    am.getMemoryInfo(mi);
                    double total = mi.totalMem / (1024.0 * 1024.0 * 1024.0);
                    double avail = mi.availMem / (1024.0 * 1024.0 * 1024.0);
                    o.put("ramTotalGb", Math.round(total * 10.0) / 10.0);
                    o.put("ramAvailGb", Math.round(avail * 10.0) / 10.0);
                    o.put("ramUsedPct", total > 0 ? Math.round(((total - avail) / total) * 100.0) : 0);
                }
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public String getBatteryInfo() {
            try {
                Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                JSONObject o = new JSONObject();
                if (bi != null) {
                    int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                    o.put("level", scale > 0 ? Math.round((lvl * 100f) / scale) : lvl);
                    o.put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL);
                    o.put("tempC", Math.round(bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0));
                }
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public String getStorageInfo() {
            try {
                StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
                double total = stat.getTotalBytes() / (1024.0 * 1024.0 * 1024.0);
                double avail = stat.getAvailableBytes() / (1024.0 * 1024.0 * 1024.0);
                double used = Math.max(0, total - avail);
                return new JSONObject()
                        .put("totalGb", Math.round(total * 10.0) / 10.0)
                        .put("usedGb", Math.round(used * 10.0) / 10.0)
                        .put("availGb", Math.round(avail * 10.0) / 10.0)
                        .put("usedPct", total > 0 ? Math.round((used / total) * 100.0) : 0)
                        .toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public String getNetworkType() {
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm == null) return "OFFLINE";
                NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (nc == null) return "OFFLINE";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "WIFI";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "SELULER";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "ETHERNET";
                return "ONLINE";
            } catch (Exception e) { return "ONLINE"; }
        }

        @JavascriptInterface
        public String getInstalledApps() {
            JSONArray arr = new JSONArray();
            try {
                PackageManager pm = getPackageManager();
                Intent mi = new Intent(Intent.ACTION_MAIN, null);
                mi.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> apps = pm.queryIntentActivities(mi, 0);
                String self = getPackageName();
                for (ResolveInfo ri : apps) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(self)) continue;
                    arr.put(new JSONObject()
                            .put("name", ri.loadLabel(pm).toString())
                            .put("pkg", pkg)
                            .put("isSystem", (ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0));
                }
            } catch (Exception ignored) {}
            return arr.toString();
        }

        @JavascriptInterface
        public String getAppIcon(final String pkg) {
            try {
                Drawable d = getPackageManager().getApplicationIcon(pkg);
                Bitmap bmp;
                if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
                    bmp = ((BitmapDrawable) d).getBitmap();
                } else {
                    bmp = Bitmap.createBitmap(Math.max(1, d.getIntrinsicWidth()), Math.max(1, d.getIntrinsicHeight()), Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(bmp); d.setBounds(0, 0, c.getWidth(), c.getHeight()); d.draw(c);
                }
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, 72, 72, true);
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.PNG, 90, baos);
                return "data:image/png;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public boolean toggleFlashlight() {
            try {
                CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                torchOn = !torchOn;
                cm.setTorchMode(cm.getCameraIdList()[0], torchOn);
                return torchOn;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public void openAndroidSetting(final String key) {
            runOnUiThread(() -> {
                String action = Settings.ACTION_SETTINGS;
                String k = key == null ? "" : key.toLowerCase();
                if (k.contains("wifi") || k.contains("jaringan")) action = Settings.ACTION_WIFI_SETTINGS;
                else if (k.contains("bluetooth")) action = Settings.ACTION_BLUETOOTH_SETTINGS;
                else if (k.contains("pesawat") || k.contains("data")) action = Settings.ACTION_WIRELESS_SETTINGS;
                else if (k.contains("aplikasi") || k.contains("notif")) action = Settings.ACTION_APPLICATION_SETTINGS;
                else if (k.contains("baterai")) action = Settings.ACTION_BATTERY_SAVER_SETTINGS;
                else if (k.contains("layar") || k.contains("tampilan")) action = Settings.ACTION_DISPLAY_SETTINGS;
                else if (k.contains("suara")) action = Settings.ACTION_SOUND_SETTINGS;
                else if (k.contains("penyimpanan")) action = Settings.ACTION_INTERNAL_STORAGE_SETTINGS;
                else if (k.contains("lokasi")) action = Settings.ACTION_LOCATION_SOURCE_SETTINGS;
                else if (k.contains("keamanan")) action = Settings.ACTION_SECURITY_SETTINGS;
                try { startActivity(new Intent(action)); }
                catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {} }
            });
        }

        private void evalVoiceJs(final String js) {
            runOnUiThread(() -> {
                try {
                    if (bridge != null && bridge.getWebView() != null) {
                        bridge.getWebView().evaluateJavascript(js, null);
                    }
                } catch (Exception ignored) {}
            });
        }

        private void pushVoiceState(final String state, final String msg) {
            String s = JSONObject.quote(state == null ? "idle" : state);
            String m = JSONObject.quote(msg == null ? "" : msg);
            evalVoiceJs("window.onJarvisVoiceState && window.onJarvisVoiceState(" + s + "," + m + ");");
        }

        private void ensureJarvisTts(final Runnable afterReady) {
            if (jarvisTts != null && jarvisTtsReady) {
                if (afterReady != null) afterReady.run();
                return;
            }
            if (jarvisTts != null) return;
            try {
                jarvisTts = new TextToSpeech(MainActivity.this, status -> {
                    jarvisTtsReady = (status == TextToSpeech.SUCCESS);
                    if (jarvisTtsReady && jarvisTts != null) {
                        try {
                            int res = jarvisTts.setLanguage(new Locale("id", "ID"));
                            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                                jarvisTts.setLanguage(Locale.getDefault());
                            }
                            jarvisTts.setSpeechRate(1.02f);
                            jarvisTts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                                @Override public void onStart(String utteranceId) {
                                    pushVoiceState("speaking", "Menjawab...");
                                }
                                @Override public void onDone(String utteranceId) {
                                    pushVoiceState("idle", "");
                                }
                                @Override public void onError(String utteranceId) {
                                    pushVoiceState("idle", "");
                                }
                            });
                        } catch (Exception ignored) {}
                        if (afterReady != null) afterReady.run();
                    }
                });
            } catch (Exception ignored) {
                jarvisTtsReady = false;
            }
        }

        @JavascriptInterface
        public void triggerEmbeddedAiLiveVoice() {
            runOnUiThread(() -> {
                if (embeddedAiWebView == null || embeddedAiWebView.getVisibility() != View.VISIBLE) {
                    evalVoiceJs("window.onJarvisLiveVoiceResult && window.onJarvisLiveVoiceResult(false, 'Tab Aplikasi AI belum aktif.');");
                    return;
                }
                if (ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(MainActivity.this,
                            new String[]{Manifest.permission.RECORD_AUDIO}, REQ_PERMS);
                    evalVoiceJs("window.onJarvisLiveVoiceResult && window.onJarvisLiveVoiceResult(false, 'Izinkan akses mikrofon terlebih dahulu.');");
                    return;
                }
                final String js = "(function(){"
                        + "function vis(el){if(!el)return false;var r=el.getBoundingClientRect();return r.width>12&&r.height>12&&getComputedStyle(el).visibility!=='hidden'&&getComputedStyle(el).display!=='none';}"
                        + "function clickEl(el){try{el.focus();el.click();return true;}catch(e){return false;}}"
                        + "var host=(location.hostname||'').toLowerCase();"
                        + "var sels=[];"
                        + "if(host.indexOf('chatgpt')>=0||host.indexOf('openai')>=0){"
                        + "  sels=["
                        + "    'button[data-testid=\"composer-speech-button\"]',"
                        + "    'button[aria-label*=\"Start voice\" i]',"
                        + "    'button[aria-label*=\"Mulai suara\" i]',"
                        + "    'button[aria-label*=\"Mode suara\" i]',"
                        + "    'button[aria-label*=\"voice\" i]',"
                        + "    'button[aria-label*=\"suara\" i]',"
                        + "    'button[aria-label*=\"conversation\" i]',"
                        + "    'button[aria-label*=\"percakapan\" i]'"
                        + "  ];"
                        + "} else if(host.indexOf('gemini')>=0){"
                        + "  sels=["
                        + "    'button[aria-label*=\"Gemini Live\" i]',"
                        + "    'button[aria-label*=\"Live\" i]',"
                        + "    'button[aria-label*=\"Talk\" i]',"
                        + "    'button[aria-label*=\"Bicara\" i]',"
                        + "    'button[aria-label*=\"suara\" i]',"
                        + "    'button[aria-label*=\"mikrofon\" i]',"
                        + "    'button[aria-label*=\"microphone\" i]',"
                        + "    'button[data-mat-icon-name=\"graphic_eq\"]',"
                        + "    'button[data-mat-icon-name=\"mic\"]'"
                        + "  ];"
                        + "} else {"
                        + "  sels=["
                        + "    'button[aria-label*=\"Live\" i]',"
                        + "    'button[aria-label*=\"voice\" i]',"
                        + "    'button[aria-label*=\"suara\" i]',"
                        + "    'button[aria-label*=\"bicara\" i]',"
                        + "    'button[aria-label*=\"audio\" i]',"
                        + "    'button[aria-label*=\"mic\" i]'"
                        + "  ];"
                        + "}"
                        + "for(var i=0;i<sels.length;i++){"
                        + "  var list=document.querySelectorAll(sels[i]);"
                        + "  for(var j=list.length-1;j>=0;j--){"
                        + "    var b=list[j];"
                        + "    if(vis(b)&&!b.disabled){"
                        + "      var lbl=(b.getAttribute('aria-label')||b.getAttribute('title')||'').toLowerCase();"
                        + "      if(lbl.indexOf('dictat')>=0||lbl.indexOf('dikte')>=0) continue;"
                        + "      if(clickEl(b)) return 'OK:'+(b.getAttribute('aria-label')||sels[i]);"
                        + "    }"
                        + "  }"
                        + "}"
                        + "if(host.indexOf('chatgpt')>=0){"
                        + "  var form=document.querySelector('form');"
                        + "  if(form){"
                        + "    var btns=form.querySelectorAll('button');"
                        + "    for(var k=btns.length-1;k>=0;k--){"
                        + "      var fb=btns[k];"
                        + "      if(vis(fb)&&!fb.disabled&&fb.querySelector('svg')){if(clickEl(fb)) return 'OK:composer-btn';}"
                        + "    }"
                        + "  }"
                        + "}"
                        + "if(host.indexOf('gemini')>=0){"
                        + "  var icons=document.querySelectorAll('mat-icon,span');"
                        + "  for(var m=icons.length-1;m>=0;m--){"
                        + "    var t=(icons[m].textContent||'').trim();"
                        + "    if(t==='graphic_eq'||t==='mic'||t==='voice_chat'){"
                        + "      var p=icons[m].closest('button');"
                        + "      if(p&&vis(p)&&!p.disabled){if(clickEl(p)) return 'OK:'+t;}"
                        + "    }"
                        + "  }"
                        + "}"
                        + "return 'NOT_FOUND';"
                        + "})();";
                embeddedAiWebView.evaluateJavascript(js, value -> {
                    String v = value == null ? "" : value.replace("\"", "").trim();
                    if (v.startsWith("OK:")) {
                        evalVoiceJs("window.onJarvisLiveVoiceResult && window.onJarvisLiveVoiceResult(true, 'Live Audio diaktifkan');");
                    } else {
                        evalVoiceJs("window.onJarvisLiveVoiceResult && window.onJarvisLiveVoiceResult(false, 'Tombol Live Audio belum ditemukan di halaman ini.');");
                    }
                });
            });
        }

        @JavascriptInterface
        public void stopEmbeddedAiLiveVoice() {
            runOnUiThread(() -> {
                if (embeddedAiWebView == null || embeddedAiWebView.getVisibility() != View.VISIBLE) return;
                final String js = "(function(){"
                        + "function vis(el){if(!el)return false;var r=el.getBoundingClientRect();return r.width>12&&r.height>12&&getComputedStyle(el).visibility!=='hidden'&&getComputedStyle(el).display!=='none';}"
                        + "var sels=["
                        + "  'button[aria-label*=\"End voice\" i]',"
                        + "  'button[aria-label*=\"Stop voice\" i]',"
                        + "  'button[aria-label*=\"Akhiri suara\" i]',"
                        + "  'button[aria-label*=\"Hentikan\" i]',"
                        + "  'button[aria-label*=\"Close\" i]',"
                        + "  'button[aria-label*=\"Tutup\" i]',"
                        + "  'button[aria-label*=\"Exit\" i]',"
                        + "  'button[aria-label*=\"End\" i]'"
                        + "];"
                        + "for(var i=0;i<sels.length;i++){"
                        + "  var list=document.querySelectorAll(sels[i]);"
                        + "  for(var j=list.length-1;j>=0;j--){"
                        + "    var b=list[j];"
                        + "    var r=b.getBoundingClientRect();"
                        + "    if(vis(b)&&!b.disabled&&r.top>window.innerHeight*0.45){try{b.click();return 'STOPPED';}catch(e){}}"
                        + "  }"
                        + "}"
                        + "var form=document.querySelector('form');"
                        + "if(form){"
                        + "  var btns=form.querySelectorAll('button');"
                        + "  if(btns.length>0){"
                        + "    var last=btns[btns.length-1];"
                        + "    var lbl=(last.getAttribute('aria-label')||'').toLowerCase();"
                        + "    if(vis(last)&&!last.disabled&&(lbl.indexOf('end')>=0||lbl.indexOf('stop')>=0||lbl.indexOf('close')>=0||lbl.indexOf('tutup')>=0||lbl.indexOf('akhiri')>=0)){"
                        + "      try{last.click();return 'STOPPED';}catch(e){}"
                        + "    }"
                        + "  }"
                        + "}"
                        + "return 'NO_BTN';"
                        + "})();";
                try { embeddedAiWebView.evaluateJavascript(js, null); } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public void startJarvisVoice() {
            runOnUiThread(() -> {
                if (ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(MainActivity.this,
                            new String[]{Manifest.permission.RECORD_AUDIO}, REQ_PERMS);
                    pushVoiceState("error", "Izinkan akses mikrofon terlebih dahulu, lalu tekan Talk To Jarvis lagi.");
                    return;
                }
                if (!SpeechRecognizer.isRecognitionAvailable(MainActivity.this)) {
                    pushVoiceState("error", "Layanan pengenalan suara Android tidak tersedia di perangkat ini.");
                    return;
                }
                try {
                    if (jarvisTts != null) jarvisTts.stop();
                } catch (Exception ignored) {}
                try {
                    if (jarvisSpeechRec != null) {
                        jarvisSpeechRec.cancel();
                        jarvisSpeechRec.destroy();
                        jarvisSpeechRec = null;
                    }
                } catch (Exception ignored) {}
                try {
                    jarvisSpeechRec = SpeechRecognizer.createSpeechRecognizer(MainActivity.this);
                    jarvisSpeechRec.setRecognitionListener(new RecognitionListener() {
                        @Override public void onReadyForSpeech(Bundle params) {
                            isJarvisListening = true;
                            pushVoiceState("listening", "Silakan bicara sekarang (Bahasa Indonesia)...");
                        }
                        @Override public void onBeginningOfSpeech() {}
                        @Override public void onRmsChanged(float rmsdB) {}
                        @Override public void onBufferReceived(byte[] buffer) {}
                        @Override public void onEndOfSpeech() {
                            isJarvisListening = false;
                            pushVoiceState("processing", "Memproses suara...");
                        }
                        @Override public void onError(int error) {
                            isJarvisListening = false;
                            String msg;
                            switch (error) {
                                case SpeechRecognizer.ERROR_AUDIO: msg = "Masalah audio mikrofon."; break;
                                case SpeechRecognizer.ERROR_NO_MATCH: msg = "Suara belum terdengar jelas, coba ulangi."; break;
                                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: msg = "Tidak ada suara terdeteksi."; break;
                                case SpeechRecognizer.ERROR_NETWORK:
                                case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: msg = "Koneksi internet dibutuhkan untuk pengenalan suara."; break;
                                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: msg = "Izin mikrofon belum aktif."; break;
                                default: msg = "Pengenalan suara terhenti (kode " + error + ")."; break;
                            }
                            pushVoiceState("error", msg);
                        }
                        @Override public void onResults(Bundle results) {
                            isJarvisListening = false;
                            ArrayList<String> matches = results == null ? null
                                    : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            String best = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";
                            if (best != null && !best.trim().isEmpty()) {
                                String q = JSONObject.quote(best.trim());
                                evalVoiceJs("window.onJarvisVoiceResult && window.onJarvisVoiceResult(" + q + ");");
                            } else {
                                pushVoiceState("error", "Suara belum terdengar jelas.");
                            }
                        }
                        @Override public void onPartialResults(Bundle partialResults) {
                            ArrayList<String> matches = partialResults == null ? null
                                    : partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (matches != null && !matches.isEmpty()) {
                                String p = JSONObject.quote(matches.get(0));
                                evalVoiceJs("window.onJarvisVoicePartial && window.onJarvisVoicePartial(" + p + ");");
                            }
                        }
                        @Override public void onEvent(int eventType, Bundle params) {}
                    });

                    Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID");
                    intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                    intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                    intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Bicara dengan JARVIS...");
                    jarvisSpeechRec.startListening(intent);
                } catch (Exception e) {
                    isJarvisListening = false;
                    pushVoiceState("error", "Gagal memulai mikrofon: " + (e.getMessage() == null ? "error" : e.getMessage()));
                }
            });
        }

        @JavascriptInterface
        public void stopJarvisVoice() {
            runOnUiThread(() -> {
                isJarvisListening = false;
                try {
                    if (jarvisSpeechRec != null) {
                        jarvisSpeechRec.stopListening();
                        jarvisSpeechRec.cancel();
                    }
                } catch (Exception ignored) {}
                try {
                    if (jarvisTts != null) jarvisTts.stop();
                } catch (Exception ignored) {}
                pushVoiceState("idle", "");
            });
        }

        @JavascriptInterface
        public void speakJarvis(final String text) {
            final String clean = text == null ? "" : text.trim();
            if (clean.isEmpty()) return;
            runOnUiThread(() -> {
                final String spoken = clean.length() > 600 ? clean.substring(0, 600) : clean;
                ensureJarvisTts(() -> {
                    try {
                        if (jarvisTts != null && jarvisTtsReady) {
                            Bundle params = new Bundle();
                            jarvisTts.speak(spoken, TextToSpeech.QUEUE_FLUSH, params, "jarvis_tts_" + System.currentTimeMillis());
                        }
                    } catch (Exception ignored) {}
                });
            });
        }

        @JavascriptInterface
        public void stopJarvisSpeak() {
            runOnUiThread(() -> {
                try {
                    if (jarvisTts != null) jarvisTts.stop();
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface
        public String saveMediaToGallery(String base64Data, String fileName, String mimeType) {
            try {
                if (base64Data == null || base64Data.isEmpty()) return "ERROR: Data kosong";
                String cleanB64 = base64Data;
                int comma = cleanB64.indexOf(',');
                if (comma >= 0) cleanB64 = cleanB64.substring(comma + 1);
                byte[] bytes = Base64.decode(cleanB64, Base64.DEFAULT);

                String safeName = (fileName != null && !fileName.trim().isEmpty())
                        ? fileName.trim().replaceAll("[^a-zA-Z0-9._-]", "_")
                        : ("jarvis_" + System.currentTimeMillis());
                String safeMime = (mimeType != null && !mimeType.trim().isEmpty())
                        ? mimeType.split(";")[0].trim().toLowerCase()
                        : "application/octet-stream";
                if (safeMime.isEmpty()) safeMime = "application/octet-stream";
                if ("video/x-matroska".equals(safeMime)) safeMime = "video/webm";

                boolean isImage = safeMime.startsWith("image/");
                boolean isVideo = safeMime.startsWith("video/");

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safeName);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, safeMime);
                    Uri collection;
                    String relPath;
                    if (isImage) {
                        collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                        relPath = Environment.DIRECTORY_DCIM + "/JARVIS";
                    } else if (isVideo) {
                        collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                        relPath = Environment.DIRECTORY_MOVIES + "/JARVIS";
                    } else {
                        collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                        relPath = Environment.DIRECTORY_DOWNLOADS + "/JARVIS";
                    }
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, relPath);
                    cv.put(MediaStore.MediaColumns.IS_PENDING, 1);

                    Uri uri = getContentResolver().insert(collection, cv);
                    if (uri == null) return "ERROR: Gagal membuat file di penyimpanan";
                    try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                        if (os == null) return "ERROR: Gagal membuka stream penyimpanan";
                        os.write(bytes);
                        os.flush();
                    }
                    cv.clear();
                    cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(uri, cv, null, null);
                    return "OK:" + relPath + "/" + safeName;
                } else {
                    String dirType = isImage ? Environment.DIRECTORY_DCIM
                            : (isVideo ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_DOWNLOADS);
                    File dir = new File(Environment.getExternalStoragePublicDirectory(dirType), "JARVIS");
                    if (!dir.exists() && !dir.mkdirs()) return "ERROR: Gagal membuat folder JARVIS";
                    File out = new File(dir, safeName);
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        fos.write(bytes);
                        fos.flush();
                    }
                    MediaScannerConnection.scanFile(
                            MainActivity.this,
                            new String[]{out.getAbsolutePath()},
                            new String[]{safeMime},
                            null
                    );
                    return "OK:" + out.getAbsolutePath();
                }
            } catch (Exception e) {
                return "ERROR:" + (e.getMessage() != null ? e.getMessage() : "Gagal menyimpan");
            }
        }

                @JavascriptInterface
        public String listJarvisMedia() {
            org.json.JSONArray arr = new org.json.JSONArray();
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    queryMediaCollection(arr, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image", "JARVIS");
                    queryMediaCollection(arr, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video", "JARVIS");
                    queryMediaCollection(arr, MediaStore.Downloads.EXTERNAL_CONTENT_URI, "file", "JARVIS");
                } else {
                    scanLegacyDir(arr, new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "JARVIS"), "image");
                    scanLegacyDir(arr, new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "JARVIS"), "video");
                    scanLegacyDir(arr, new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "JARVIS"), "file");
                }
            } catch (Exception ignored) {}
            return arr.toString();
        }

        private void queryMediaCollection(org.json.JSONArray arr, Uri collection, String kind, String folder) {
            String[] proj = new String[]{
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.RELATIVE_PATH
            };
            String sel = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
            String[] args = new String[]{"%" + folder + "%"};
            try (Cursor c = getContentResolver().query(collection, proj, sel, args, MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
                if (c == null) return;
                int count = 0;
                while (c.moveToNext() && count < 60) {
                    long id = c.getLong(0);
                    String name = c.getString(1);
                    String mime = c.getString(2);
                    long size = c.getLong(3);
                    long date = c.getLong(4);
                    Uri itemUri = ContentUris.withAppendedId(collection, id);
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("name", name != null ? name : "file");
                    o.put("mime", mime != null ? mime : "");
                    o.put("kind", kind);
                    o.put("size", size);
                    o.put("date", date * 1000L);
                    o.put("uri", itemUri.toString());
                    if ("image".equals(kind)) {
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                Bitmap bmp = getContentResolver().loadThumbnail(itemUri, new android.util.Size(240, 240), null);
                                if (bmp != null) {
                                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 70, baos);
                                    o.put("thumb", "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP));
                                    bmp.recycle();
                                }
                            }
                        } catch (Exception ignored) {}
                    }
                    arr.put(o);
                    count++;
                }
            } catch (Exception ignored) {}
        }

        private void scanLegacyDir(org.json.JSONArray arr, File dir, String kind) {
            if (dir == null || !dir.exists() || !dir.isDirectory()) return;
            File[] files = dir.listFiles();
            if (files == null) return;
            int count = 0;
            for (File f : files) {
                if (count >= 60 || !f.isFile()) continue;
                try {
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("name", f.getName());
                    o.put("mime", "image".equals(kind) ? "image/png" : ("video".equals(kind) ? "video/webm" : "application/octet-stream"));
                    o.put("kind", kind);
                    o.put("size", f.length());
                    o.put("date", f.lastModified());
                    o.put("uri", Uri.fromFile(f).toString());
                    arr.put(o);
                    count++;
                } catch (Exception ignored) {}
            }
        }

        @JavascriptInterface
        public boolean deleteMediaUri(String uriStr) {
            try {
                if (uriStr == null || uriStr.isEmpty()) return false;
                Uri uri = Uri.parse(uriStr);
                if ("file".equalsIgnoreCase(uri.getScheme())) {
                    File f = new File(uri.getPath());
                    return f.exists() && f.delete();
                }
                int rows = getContentResolver().delete(uri, null, null);
                return rows > 0;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public String copyMediaUri(String uriStr, String newName, String mimeType) {
            try {
                if (uriStr == null || uriStr.isEmpty()) return "ERROR:URI kosong";
                Uri srcUri = Uri.parse(uriStr);
                String safeMime = (mimeType != null && !mimeType.isEmpty())
                        ? mimeType.split(";")[0].trim().toLowerCase()
                        : "application/octet-stream";
                String safeName = (newName != null && !newName.trim().isEmpty())
                        ? newName.trim().replaceAll("[^a-zA-Z0-9._-]", "_")
                        : ("salinan_" + System.currentTimeMillis());

                boolean isImage = safeMime.startsWith("image/");
                boolean isVideo = safeMime.startsWith("video/");

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safeName);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, safeMime);
                    Uri collection = isImage ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                            : (isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Downloads.EXTERNAL_CONTENT_URI);
                    String relPath = (isImage ? Environment.DIRECTORY_DCIM : (isVideo ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_DOWNLOADS)) + "/JARVIS";
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, relPath);
                    cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    Uri dstUri = getContentResolver().insert(collection, cv);
                    if (dstUri == null) return "ERROR:Gagal membuat salinan";
                    try (InputStream is = getContentResolver().openInputStream(srcUri);
                         OutputStream os = getContentResolver().openOutputStream(dstUri)) {
                        if (is == null || os == null) return "ERROR:Stream gagal dibuka";
                        byte[] buf = new byte[8192];
                        int len;
                        while ((len = is.read(buf)) > 0) os.write(buf, 0, len);
                        os.flush();
                    }
                    cv.clear();
                    cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(dstUri, cv, null, null);
                    return "OK:" + relPath + "/" + safeName;
                }
                return "ERROR:Gunakan Android 10+ untuk salin MediaStore";
            } catch (Exception e) {
                return "ERROR:" + (e.getMessage() != null ? e.getMessage() : "Gagal salin");
            }
        }

        @JavascriptInterface
        public String renameOrMoveMediaUri(String uriStr, String newName, String targetFolder) {
            try {
                if (uriStr == null || uriStr.isEmpty()) return "ERROR:URI kosong";
                Uri uri = Uri.parse(uriStr);
                String safeName = (newName != null && !newName.trim().isEmpty())
                        ? newName.trim().replaceAll("[^a-zA-Z0-9._-]", "_")
                        : null;
                String safeFolder = (targetFolder != null && !targetFolder.trim().isEmpty())
                        ? targetFolder.trim().replaceAll("[^a-zA-Z0-9_-]", "_")
                        : null;

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues cv = new ContentValues();
                    if (safeName != null) cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safeName);
                    if (safeFolder != null) {
                        String typeStr = uri.toString().toLowerCase();
                        String baseDir = typeStr.contains("/video/") ? Environment.DIRECTORY_MOVIES
                                : (typeStr.contains("/downloads/") ? Environment.DIRECTORY_DOWNLOADS : Environment.DIRECTORY_DCIM);
                        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, baseDir + "/" + safeFolder);
                    }
                    int rows = getContentResolver().update(uri, cv, null, null);
                    return rows > 0 ? "OK:Diperbarui" : "ERROR:Gagal memperbarui item";
                }
                return "ERROR:Perlu Android 10+";
            } catch (Exception e) {
                return "ERROR:" + (e.getMessage() != null ? e.getMessage() : "Gagal pindah/ubah nama");
            }
        }

        @JavascriptInterface
        public boolean shareMediaUri(String uriStr, String mimeType) {
            try {
                if (uriStr == null || uriStr.isEmpty()) return false;
                String safeMime = (mimeType != null && !mimeType.isEmpty()) ? mimeType.split(";")[0].trim() : "*/*";
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType(safeMime);
                share.putExtra(Intent.EXTRA_STREAM, Uri.parse(uriStr));
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                Intent chooser = Intent.createChooser(share, "Bagikan media");
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(chooser);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

                @JavascriptInterface
        public boolean openMediaUri(String uriStr, String mimeType) {
            try {
                if (uriStr == null || uriStr.isEmpty()) return false;
                Intent intent = new Intent(Intent.ACTION_VIEW);
                String safeMime = (mimeType != null && !mimeType.isEmpty()) ? mimeType.split(";")[0].trim() : "*/*";
                intent.setDataAndType(Uri.parse(uriStr), safeMime);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

                @JavascriptInterface
        public boolean requestCameraPermission() {
            if (ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED) {
                return true;
            }
            runOnUiThread(() -> ActivityCompat.requestPermissions(
                    MainActivity.this,
                    new String[]{Manifest.permission.CAMERA},
                    REQ_PERMS
            ));
            return false;
        }

        @JavascriptInterface
        public void openGeminiLive() {
            runOnUiThread(() -> {
                Intent g = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
                if (g != null) { g.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(g); return; }
                try { startActivity(new Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (Exception ignored) {}
                openInAppBrowser("https://gemini.google.com/app");
            });
        }

        @JavascriptInterface
        public boolean openApp(final String packageName) {
            try {
                Intent intent = getPackageManager().getLaunchIntentForPackage(packageName);
                if (intent != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        try {
                            DisplayMetrics dm = getResources().getDisplayMetrics();
                            Rect bounds = new Rect(Math.round(dm.widthPixels * 0.14f), Math.round(dm.heightPixels * 0.08f),
                                    Math.round(dm.widthPixels * 0.86f), Math.round(dm.heightPixels * 0.88f));
                            ActivityOptions opts = ActivityOptions.makeBasic();
                            opts.setLaunchBounds(bounds);
                            ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(opts, 5);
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

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        try {
            if (level >= TRIM_MEMORY_MODERATE && bridge != null && bridge.getWebView() != null) {
                bridge.getWebView().clearCache(false);
            }
        } catch (Exception ignored) {}
    }
}
