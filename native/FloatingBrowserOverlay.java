package com.maktabahzuhry.jarvislauncher;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.Dialog;
import android.os.Message;
import android.view.Window;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public class FloatingBrowserOverlay {
    public interface SafeLoginCallback {
        void onSafeLogin(String url);
    }

    public interface FileChooserHost {
        boolean onShowFileChooser(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams params);
    }
    private FileChooserHost fileChooserHost;
    public void setFileChooserHost(FileChooserHost host) { this.fileChooserHost = host; }

        private final Context context;
    private final FrameLayout rootContainer;
    private final SafeLoginCallback onSafeLogin;
    private final Runnable onCookiesChanged;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final int maxWindows = 6;
    private final int maxTabsPerWindow = 7;

    private final int colorVoid = Color.parseColor("#020814");
    private final int colorTabBar = Color.parseColor("#030d1d");
    private final int colorToolbar = Color.parseColor("#041124");
    private final int colorCyan = Color.parseColor("#00e5ff");
    private final int colorActiveTab = Color.parseColor("#143757");
    private final int colorInactiveTab = Color.parseColor("#08172b");
    private final int colorText = Color.parseColor("#e2f3ff");
    private final int colorMuted = Color.parseColor("#7ea1be");
    private final int colorDanger = Color.parseColor("#fb7185");
    private final int colorEmerald = Color.parseColor("#34d399");
    private final int colorViolet = Color.parseColor("#a78bfa");

    private final String desktopUa =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/145.0.0.0 Safari/537.36";

    private final List<BrowserWin> windows = new ArrayList<>();
    private final LinearLayout minBarLeft;
    private final LinearLayout minBarRight;
    private BrowserWin activeWin;
    private int nextWinId = 1;
    private int nextTabId = 1;

    private static class BrowserTab {
        final int id;
        String title;
        String url;
        Bitmap favicon;
        final WebView webView;
        BrowserTab(int id, String title, String url, WebView webView) {
            this.id = id; this.title = title; this.url = url; this.webView = webView;
        }
    }

    private static class BrowserWin {
        final int id;
        final FrameLayout container;
        final LinearLayout tabRow;
        final EditText urlInput;
        final FrameLayout contentHost;
        final TextView desktopBtn;
        final TextView maxBtn;
        final List<BrowserTab> tabs = new ArrayList<>();
        int activeTabId = -1;
        boolean isMinimized = false;
        boolean isMaximized = false;
        boolean isDesktopMode = false;
        int prevX, prevY, prevW, prevH;

        BrowserWin(int id, FrameLayout container, LinearLayout tabRow, EditText urlInput,
                   FrameLayout contentHost, TextView desktopBtn, TextView maxBtn) {
            this.id = id; this.container = container; this.tabRow = tabRow;
            this.urlInput = urlInput; this.contentHost = contentHost;
            this.desktopBtn = desktopBtn; this.maxBtn = maxBtn;
        }

        BrowserTab activeTab() {
            for (BrowserTab t : tabs) if (t.id == activeTabId) return t;
            return tabs.isEmpty() ? null : tabs.get(0);
        }
    }

    public FloatingBrowserOverlay(Context context, FrameLayout rootContainer, SafeLoginCallback onSafeLogin) {
        this(context, rootContainer, onSafeLogin, null);
    }

    public FloatingBrowserOverlay(Context context, FrameLayout rootContainer, SafeLoginCallback onSafeLogin, Runnable onCookiesChanged) {
        this.context = context;
        this.rootContainer = rootContainer;
        this.onSafeLogin = onSafeLogin;
        this.onCookiesChanged = onCookiesChanged;

        minBarLeft = new LinearLayout(context);
        minBarLeft.setOrientation(LinearLayout.HORIZONTAL);
        minBarLeft.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        minBarLeft.setPadding(dp(5), dp(3), dp(5), dp(3));
        minBarLeft.setBackground(roundedRect(Color.parseColor("#e8030e1f"), Color.parseColor("#6622d3ee"), 1, 14));
        minBarLeft.setVisibility(View.GONE);

        FrameLayout.LayoutParams lpLeft = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(36),
                Gravity.BOTTOM | Gravity.START
        );
        lpLeft.leftMargin = dp(12);
        lpLeft.bottomMargin = dp(6);
        rootContainer.addView(minBarLeft, lpLeft);

        minBarRight = new LinearLayout(context);
        minBarRight.setOrientation(LinearLayout.HORIZONTAL);
        minBarRight.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        minBarRight.setPadding(dp(5), dp(3), dp(5), dp(3));
        minBarRight.setBackground(roundedRect(Color.parseColor("#e8030e1f"), Color.parseColor("#6622d3ee"), 1, 14));
        minBarRight.setVisibility(View.GONE);

        FrameLayout.LayoutParams lpRight = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(36),
                Gravity.BOTTOM | Gravity.END
        );
        lpRight.rightMargin = dp(12);
        lpRight.bottomMargin = dp(6);
        rootContainer.addView(minBarRight, lpRight);
    }

    public void openWindow(String rawUrl) {
        String resolved = resolveUrl(rawUrl);
        if (windows.size() >= maxWindows) {
            BrowserWin target = windows.get(0);
            for (BrowserWin w : windows) if (!w.isMinimized) { target = w; break; }
            restoreWindow(target);
            bringToFront(target);
            if (target.tabs.size() < maxTabsPerWindow) addTab(target, resolved);
            else if (target.activeTab() != null) target.activeTab().webView.loadUrl(resolved);
            Toast.makeText(context, "Maksimal " + maxWindows + " jendela (dibuka di W" + target.id + ")", Toast.LENGTH_SHORT).show();
            return;
        }

        int winId = nextWinId++;
        int parentW = rootContainer.getWidth() > 0 ? rootContainer.getWidth() : context.getResources().getDisplayMetrics().widthPixels;
        int parentH = rootContainer.getHeight() > 0 ? rootContainer.getHeight() : context.getResources().getDisplayMetrics().heightPixels;
        int[] rectM = calcThemeSnapRect(parentW, parentH, "center");
        int offset = (windows.size() % 3) * dp(12);
        int initX = rectM[0] + offset;
        int initY = rectM[1] + offset;
        int initW = rectM[2];
        int initH = rectM[3];

        FrameLayout container = new FrameLayout(context);
        container.setBackground(roundedRect(colorVoid, colorCyan, 2, 14));
        container.setElevation(dp(6));
        container.setClickable(true);
        container.setFocusable(true);

        LinearLayout shell = new LinearLayout(context);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(colorVoid);

        // Baris 1: Handle Drag GPU + Tab Scroll + Kontrol Window
        LinearLayout topHeader = new LinearLayout(context);
        topHeader.setOrientation(LinearLayout.HORIZONTAL);
        topHeader.setGravity(Gravity.CENTER_VERTICAL);
        topHeader.setBackgroundColor(colorTabBar);
        topHeader.setPadding(dp(6), dp(4), dp(4), dp(4));

        TextView dragHandle = new TextView(context);
        dragHandle.setText("⠿");
        dragHandle.setTextColor(colorCyan);
        dragHandle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        dragHandle.setGravity(Gravity.CENTER);
        dragHandle.setBackground(roundedRect(Color.parseColor("#0c243d"), Color.parseColor("#1f5378"), 1, 7));
        dragHandle.setPadding(dp(7), dp(2), dp(7), dp(2));
        LinearLayout.LayoutParams dhLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
        dhLp.rightMargin = dp(4);
        topHeader.addView(dragHandle, dhLp);

        HorizontalScrollView tabScroll = new HorizontalScrollView(context);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabRow = new LinearLayout(context);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        tabScroll.addView(tabRow);
        topHeader.addView(tabScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView topBack = hudChipBtn("‹", colorText, Color.parseColor("#0a1c33"));
        TextView topReload = hudChipBtn("↻", colorText, Color.parseColor("#0a1c33"));
        TextView snapMenuBtn = hudChipBtn("⊞", colorCyan, Color.parseColor("#0c2b48"));
        TextView topDesktop = hudChipBtn("HP", colorCyan, Color.parseColor("#0a243b"));
        TextView topSafe = hudChipBtn("Login", colorEmerald, Color.parseColor("#072a23"));
        TextView btnMin = hudMiniBtn("–", Color.parseColor("#fcd34d"), Color.parseColor("#1e293b"));
        TextView btnMax = hudMiniBtn("□", colorCyan, Color.parseColor("#0b2540"));
        TextView btnClose = hudMiniBtn("×", colorDanger, Color.parseColor("#2d111a"));

        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
        chipLp.leftMargin = dp(4);
        topHeader.addView(topBack, chipLp);
        topHeader.addView(topReload, chipLp);
        topHeader.addView(snapMenuBtn, chipLp);
        topHeader.addView(topDesktop, chipLp);
        topHeader.addView(topSafe, chipLp);

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(30), dp(28));
        cLp.leftMargin = dp(4);
        topHeader.addView(btnMin, cLp);
        topHeader.addView(btnMax, cLp);
        topHeader.addView(btnClose, cLp);

        // Baris 2: Toolbar URL & Tombol Cepat
        LinearLayout toolbar = new LinearLayout(context);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setBackgroundColor(colorToolbar);
        toolbar.setPadding(dp(5), dp(4), dp(5), dp(5));

        TextView btnBack = hudSmallBtn("◀", colorText, Color.parseColor("#0a1c33"));
        TextView btnFwd = hudSmallBtn("▶", colorText, Color.parseColor("#0a1c33"));
        TextView btnReload = hudSmallBtn("↻", colorText, Color.parseColor("#0a1c33"));
        EditText urlInput = new EditText(context);
        urlInput.setTextColor(colorText);
        urlInput.setHintTextColor(colorMuted);
        urlInput.setHint("Ketik URL / cari Google...");
        urlInput.setSingleLine(true);
        urlInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        urlInput.setBackground(roundedRect(Color.parseColor("#020a18"), Color.parseColor("#1e4666"), 1, 8));
        urlInput.setPadding(dp(8), dp(4), dp(8), dp(4));
        urlInput.setImeOptions(EditorInfo.IME_ACTION_GO);

        TextView btnDesktop = hudSmallBtn("HP", colorCyan, Color.parseColor("#0a243b"));
        TextView btnSafe = hudSmallBtn("Login", colorEmerald, Color.parseColor("#072a23"));
        TextView btnTile = hudSmallBtn("2×2", colorViolet, Color.parseColor("#1d1638"));
        TextView btnNewWin = hudSmallBtn("+W", colorCyan, Color.parseColor("#0a243b"));

        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(dp(26), dp(28));
        sLp.rightMargin = dp(3);
        toolbar.addView(btnBack, sLp);
        toolbar.addView(btnFwd, sLp);
        toolbar.addView(btnReload, sLp);
        toolbar.addView(urlInput, new LinearLayout.LayoutParams(0, dp(29), 1f));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
        rLp.leftMargin = dp(3);
        toolbar.addView(btnDesktop, rLp);
        toolbar.addView(btnSafe, rLp);
        toolbar.addView(btnTile, rLp);
        toolbar.addView(btnNewWin, rLp);

        FrameLayout contentHost = new FrameLayout(context);
        contentHost.setBackgroundColor(Color.WHITE);

        shell.addView(topHeader, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        toolbar.setVisibility(View.GONE);
        shell.addView(toolbar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        shell.addView(contentHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        container.addView(shell, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView resizeHandle = new TextView(context);
        resizeHandle.setText("◢");
        resizeHandle.setTextColor(colorCyan);
        resizeHandle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        resizeHandle.setGravity(Gravity.CENTER);
        resizeHandle.setBackgroundColor(Color.parseColor("#66041124"));
        container.addView(resizeHandle, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.BOTTOM | Gravity.END));

        FrameLayout.LayoutParams winLp = new FrameLayout.LayoutParams(initW, initH);
        winLp.leftMargin = initX;
        winLp.topMargin = initY;
        rootContainer.addView(container, winLp);

        BrowserWin win = new BrowserWin(winId, container, tabRow, urlInput, contentHost, topDesktop, btnMax);
        windows.add(win);

        attachDragListener(dragHandle, win);
        attachDragListener(topHeader, win);
        attachResizeListener(resizeHandle, win);

        btnMin.setOnClickListener(v -> {
            win.isMinimized = true;
            win.container.setVisibility(View.GONE);
            for (BrowserTab t : win.tabs) t.webView.onPause();
            renderMinBar();
            notifyCookiesChangedDelayed(100);
        });
        btnMax.setOnClickListener(v -> toggleMaximize(win));
        btnClose.setOnClickListener(v -> closeWindow(win));
        btnBack.setOnClickListener(v -> { BrowserTab t = win.activeTab(); if (t != null && t.webView.canGoBack()) t.webView.goBack(); });
        btnFwd.setOnClickListener(v -> { BrowserTab t = win.activeTab(); if (t != null && t.webView.canGoForward()) t.webView.goForward(); });
        btnReload.setOnClickListener(v -> { BrowserTab t = win.activeTab(); if (t != null) t.webView.reload(); });
        urlInput.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEARCH) {
                BrowserTab t = win.activeTab();
                if (t != null) t.webView.loadUrl(resolveUrl(urlInput.getText().toString()));
                urlInput.clearFocus();
                return true;
            }
            return false;
        });
        btnDesktop.setOnClickListener(v -> {
            win.isDesktopMode = !win.isDesktopMode;
            btnDesktop.setText(win.isDesktopMode ? "PC" : "HP");
            for (BrowserTab t : win.tabs) applyDesktopMode(t.webView, win.isDesktopMode);
            if (win.activeTab() != null) win.activeTab().webView.reload();
        });
        btnSafe.setOnClickListener(v -> {
            String cur = (win.activeTab() != null && win.activeTab().webView.getUrl() != null)
                    ? win.activeTab().webView.getUrl() : resolved;
            if (onSafeLogin != null) onSafeLogin.onSafeLogin(cur);
        });
        btnTile.setOnClickListener(v -> tileVisible2x2());
        topBack.setOnClickListener(v -> { BrowserTab t = win.activeTab(); if (t != null && t.webView.canGoBack()) t.webView.goBack(); });
        topReload.setOnClickListener(v -> { BrowserTab t = win.activeTab(); if (t != null) t.webView.reload(); });
        snapMenuBtn.setOnClickListener(v -> {
            PopupMenu pm = new PopupMenu(context, snapMenuBtn);
            pm.getMenu().add(0, 1, 0, "Kiri (L)");
            pm.getMenu().add(0, 2, 1, "Tengah (M)");
            pm.getMenu().add(0, 3, 2, "Kanan (R)");
            pm.getMenu().add(0, 4, 3, "Atas Kiri (L↑)");
            pm.getMenu().add(0, 5, 4, "Bawah Kiri (L↓)");
            pm.getMenu().add(0, 6, 5, "Atas Kanan (R↑)");
            pm.getMenu().add(0, 7, 6, "Bawah Kanan (R↓)");
            pm.getMenu().add(0, 8, 7, "Layar Penuh (□)");
            pm.getMenu().add(0, 9, 8, "Susun 2×2");
            pm.setOnMenuItemClickListener(item -> {
                switch (item.getItemId()) {
                    case 1: applyThemeSnap(win, "left"); return true;
                    case 2: applyThemeSnap(win, "center"); return true;
                    case 3: applyThemeSnap(win, "right"); return true;
                    case 4: applyThemeSnap(win, "left-top"); return true;
                    case 5: applyThemeSnap(win, "left-bottom"); return true;
                    case 6: applyThemeSnap(win, "right-top"); return true;
                    case 7: applyThemeSnap(win, "right-bottom"); return true;
                    case 8: toggleMaximize(win); return true;
                    case 9: tileVisible2x2(); return true;
                    default: return false;
                }
            });
            pm.show();
        });
        topDesktop.setOnClickListener(v -> {
            win.isDesktopMode = !win.isDesktopMode;
            topDesktop.setText(win.isDesktopMode ? "PC" : "HP");
            btnDesktop.setText(win.isDesktopMode ? "PC" : "HP");
            for (BrowserTab t : win.tabs) applyDesktopMode(t.webView, win.isDesktopMode);
            if (win.activeTab() != null) win.activeTab().webView.reload();
        });
        topSafe.setOnClickListener(v -> {
            String cur = (win.activeTab() != null && win.activeTab().webView.getUrl() != null)
                    ? win.activeTab().webView.getUrl() : resolved;
            if (onSafeLogin != null) onSafeLogin.onSafeLogin(cur);
        });
        btnNewWin.setOnClickListener(v -> openWindow("https://www.google.com"));

        addTab(win, resolved);
        bringToFront(win);
        renderMinBar();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void addTab(BrowserWin win, String startUrl) {
        if (win.tabs.size() >= maxTabsPerWindow) {
            Toast.makeText(context, "Maksimal " + maxTabsPerWindow + " tab per jendela", Toast.LENGTH_SHORT).show();
            return;
        }
        int tabId = nextTabId++;
        WebView wv = new WebView(context);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
        WebSettings ws = wv.getSettings();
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
        ws.setJavaScriptCanOpenWindowsAutomatically(true);
        ws.setSupportMultipleWindows(true);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            ws.setOffscreenPreRaster(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }
        wv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        wv.setLayerType(View.LAYER_TYPE_NONE, null);
        wv.setFocusable(true);
        wv.setFocusableInTouchMode(true);
        wv.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_DOWN || ev.getAction() == MotionEvent.ACTION_UP) {
                if (!v.hasFocus()) v.requestFocus();
            }
            return false;
        });
        if (shouldAutoDesktop(startUrl)) win.isDesktopMode = true;
        applyDesktopMode(wv, win.isDesktopMode);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            ws.setMediaPlaybackRequiresUserGesture(false);
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
            }
        } catch (Exception ignored) {}
        wv.addJavascriptInterface(new FloatBlobBridge(), "PkFloatBridge");

        // DownloadListener penuh (http/https, data:, blob:)
        wv.setDownloadListener((dlUrl, userAgent, contentDisposition, mimeType, len) -> {
            if (dlUrl == null || dlUrl.isEmpty()) return;
            String guessed = URLUtil.guessFileName(dlUrl, contentDisposition, mimeType);
            if (guessed == null || guessed.isEmpty()) guessed = "unduhan_" + System.currentTimeMillis();
            if (dlUrl.startsWith("data:")) {
                JSONObject r = PkDownloadEngine.saveDataUrl(context, guessed, mimeType, dlUrl);
                Toast.makeText(context, r.optBoolean("ok") ? "Tersimpan: " + r.optString("savedPath") : "Gagal menyimpan", Toast.LENGTH_SHORT).show();
            } else if (dlUrl.startsWith("blob:")) {
                String sb = dlUrl.replace("'", "\\'");
                String sn = guessed.replace("'", "\\'");
                String sm = (mimeType != null ? mimeType : "").replace("'", "\\'");
                wv.evaluateJavascript("(function(){fetch('" + sb + "').then(function(r){return r.blob();}).then(function(b){var fr=new FileReader();fr.onloadend=function(){if(window.PkFloatBridge)window.PkFloatBridge.saveBlobDataUrl(fr.result,'" + sn + "',b.type||'" + sm + "');};fr.readAsDataURL(b);});})();", null);
            } else {
                String cookie = CookieManager.getInstance().getCookie(dlUrl);
                PkDownloadEngine.enqueue(context, dlUrl, guessed, contentDisposition, mimeType, userAgent, cookie);
                Toast.makeText(context, "Mengunduh: " + guessed, Toast.LENGTH_SHORT).show();
            }
        });

        // Menu tekan lama ala Google Chrome untuk gambar & tautan
        wv.setOnLongClickListener(v -> {
            WebView.HitTestResult hit = wv.getHitTestResult();
            int type = hit.getType();
            String extra = hit.getExtra();
            if (extra == null) return false;
            if (type == WebView.HitTestResult.IMAGE_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                String[] opts = {"Unduh Gambar", "Buka Gambar di Tab Baru", "Salin URL Gambar", "Salin Tautan Halaman"};
                new AlertDialog.Builder(context)
                        .setTitle("Opsi Gambar")
                        .setItems(opts, (d, which) -> {
                            if (which == 0) {
                                if (extra.startsWith("data:")) {
                                    JSONObject r = PkDownloadEngine.saveDataUrl(context, "gambar_" + System.currentTimeMillis() + ".png", "image/png", extra);
                                    Toast.makeText(context, r.optBoolean("ok") ? "Tersimpan: " + r.optString("savedPath") : "Gagal menyimpan", Toast.LENGTH_SHORT).show();
                                } else if (extra.startsWith("blob:")) {
                                    String sb = extra.replace("'", "\\'");
                                    wv.evaluateJavascript("(function(){fetch('" + sb + "').then(function(r){return r.blob();}).then(function(b){var fr=new FileReader();fr.onloadend=function(){if(window.PkFloatBridge)window.PkFloatBridge.saveBlobDataUrl(fr.result,'gambar_" + System.currentTimeMillis() + ".png',b.type||'image/png');};fr.readAsDataURL(b);});})();", null);
                                } else {
                                    String nm = URLUtil.guessFileName(extra, null, "image/*");
                                    PkDownloadEngine.enqueue(context, extra, nm, null, "image/*", null, CookieManager.getInstance().getCookie(extra));
                                    Toast.makeText(context, "Mengunduh gambar: " + nm, Toast.LENGTH_SHORT).show();
                                }
                            } else if (which == 1) addTab(win, extra);
                            else if (which == 2) copyText("URL Gambar", extra);
                            else if (which == 3) copyText("URL Halaman", wv.getUrl() != null ? wv.getUrl() : extra);
                        }).show();
                return true;
            }
            if (type == WebView.HitTestResult.SRC_ANCHOR_TYPE) {
                String[] opts = {"Buka di Tab Baru", "Salin URL Tautan", "Unduh Tautan"};
                new AlertDialog.Builder(context)
                        .setTitle("Opsi Tautan")
                        .setItems(opts, (d, which) -> {
                            if (which == 0) addTab(win, extra);
                            else if (which == 1) copyText("URL Tautan", extra);
                            else if (which == 2) {
                                String nm = URLUtil.guessFileName(extra, null, null);
                                PkDownloadEngine.enqueue(context, extra, nm, null, null, null, CookieManager.getInstance().getCookie(extra));
                                Toast.makeText(context, "Mengunduh: " + nm, Toast.LENGTH_SHORT).show();
                            }
                        }).show();
                return true;
            }
            return false;
        });

        BrowserTab tab = new BrowserTab(tabId, shortTitle(startUrl), startUrl, wv);
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                String scheme = request.getUrl().getScheme();
                if (scheme == null) return false;
                String s = scheme.toLowerCase();
                if ("http".equals(s) || "https".equals(s) || "about".equals(s) || "data".equals(s) || "blob".equals(s)) {
                    return false;
                }
                // Cegah redirect intent:// / bilibili:// / app:// memicu ERR_UNKNOWN_URL_SCHEME di WebView
                return true;
            }
            @Override
            public void onPageFinished(WebView view, String url) {
                if (url == null) return;
                tab.url = url;
                String t = view != null ? view.getTitle() : "";
                tab.title = (t != null && !t.isEmpty() ? t : shortTitle(url));
                if (tab.title.length() > 18) tab.title = tab.title.substring(0, 18);
                if (win.activeTabId == tab.id) win.urlInput.setText(url);
                renderTabs(win);
                notifyCookiesChangedDelayed(300);
                notifyCookiesChangedDelayed(1800);
            }
        });
        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title != null && !title.isEmpty()) {
                    String next = title.length() > 18 ? title.substring(0, 18) : title;
                    if (!next.equals(tab.title)) {
                        tab.title = next;
                        renderTabs(win);
                    }
                }
            }
            @Override
            public void onReceivedIcon(WebView view, Bitmap icon) {
                if (icon != null) {
                    tab.favicon = icon;
                    renderMinBar();
                }
            }
            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                if (fileChooserHost != null) {
                    return fileChooserHost.onShowFileChooser(filePathCallback, fileChooserParams);
                }
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                return false;
            }
            @Override
            public void onPermissionRequest(final android.webkit.PermissionRequest request) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        request.grant(request.getResources());
                    }
                } catch (Exception ignored) {}
            }
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                openOAuthPopup(view, resultMsg, win.isDesktopMode);
                return true;
            }
        });

        win.contentHost.addView(wv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        win.tabs.add(tab);
        switchTab(win, tab.id);
        wv.loadUrl(startUrl);
    }

    private void switchTab(BrowserWin win, int tabId) {
        win.activeTabId = tabId;
        for (BrowserTab t : win.tabs) {
            boolean active = t.id == tabId;
            t.webView.setVisibility(active ? View.VISIBLE : View.GONE);
            if (active && !win.isMinimized) t.webView.onResume();
            else t.webView.onPause();
        }
        BrowserTab at = win.activeTab();
        if (at != null) win.urlInput.setText(at.url);
        renderTabs(win);
    }

    private void closeTab(BrowserWin win, int tabId) {
        BrowserTab target = null;
        for (BrowserTab t : win.tabs) if (t.id == tabId) { target = t; break; }
        if (target == null) return;
        win.contentHost.removeView(target.webView);
        destroyWebView(target.webView);
        win.tabs.remove(target);
        if (win.tabs.isEmpty()) { closeWindow(win); return; }
        if (win.activeTabId == tabId) switchTab(win, win.tabs.get(win.tabs.size() - 1).id);
        else renderTabs(win);
    }

    private void renderTabs(BrowserWin win) {
        win.tabRow.removeAllViews();
        TextView wLbl = new TextView(context);
        wLbl.setText("W" + win.id);
        wLbl.setTextColor(colorCyan);
        wLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        wLbl.setTypeface(Typeface.DEFAULT_BOLD);
        wLbl.setPadding(dp(4), dp(2), dp(6), dp(2));
        win.tabRow.addView(wLbl);

        for (BrowserTab tab : win.tabs) {
            boolean active = tab.id == win.activeTabId;
            LinearLayout pill = new LinearLayout(context);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setBackground(roundedRect(active ? colorActiveTab : colorInactiveTab, active ? colorCyan : Color.parseColor("#1a3854"), 1, 8));
            pill.setPadding(dp(7), dp(3), dp(5), dp(3));

            TextView titleTv = new TextView(context);
            titleTv.setText(tab.title.isEmpty() ? "Tab" : tab.title);
            titleTv.setTextColor(active ? Color.WHITE : colorMuted);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            titleTv.setMaxWidth(dp(96));
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleTv.setOnClickListener(v -> switchTab(win, tab.id));

            TextView xTv = new TextView(context);
            xTv.setText(" ×");
            xTv.setTextColor(active ? colorDanger : colorMuted);
            xTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            xTv.setOnClickListener(v -> closeTab(win, tab.id));

            pill.addView(titleTv);
            pill.addView(xTv);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = dp(4);
            win.tabRow.addView(pill, pLp);
        }

        if (win.tabs.size() < maxTabsPerWindow) {
            TextView plus = new TextView(context);
            plus.setText("+");
            plus.setTextColor(colorCyan);
            plus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            plus.setTypeface(Typeface.DEFAULT_BOLD);
            plus.setBackground(roundedRect(Color.parseColor("#0a2338"), colorCyan, 1, 8));
            plus.setPadding(dp(8), dp(1), dp(8), dp(2));
            plus.setOnClickListener(v -> addTab(win, "https://www.google.com"));
            win.tabRow.addView(plus);
        }
        renderMinBar();
    }

    private void toggleMaximize(BrowserWin win) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) win.container.getLayoutParams();
        if (!win.isMaximized) {
            win.prevX = lp.leftMargin; win.prevY = lp.topMargin; win.prevW = lp.width; win.prevH = lp.height;
            int pw = rootContainer.getWidth() > 0 ? rootContainer.getWidth() : context.getResources().getDisplayMetrics().widthPixels;
            int ph = rootContainer.getHeight() > 0 ? rootContainer.getHeight() : context.getResources().getDisplayMetrics().heightPixels;
            int topY = Math.max(dp(44), Math.round(ph * 0.072f));
            int botPad = Math.max(dp(42), Math.round(ph * 0.070f));
            lp.leftMargin = dp(6); lp.topMargin = topY;
            lp.width = Math.max(dp(260), pw - dp(12));
            lp.height = Math.max(dp(220), ph - topY - botPad);
            win.isMaximized = true; win.maxBtn.setText("❐");
        } else {
            lp.leftMargin = win.prevX; lp.topMargin = win.prevY; lp.width = win.prevW; lp.height = win.prevH;
            win.isMaximized = false; win.maxBtn.setText("□");
        }
        win.container.setLayoutParams(lp);
        bringToFront(win);
    }

    public void tileVisible2x2() {
        List<BrowserWin> vis = new ArrayList<>();
        for (BrowserWin w : windows) if (!w.isMinimized) vis.add(w);
        if (vis.isEmpty()) return;
        int pw = rootContainer.getWidth() > 0 ? rootContainer.getWidth() : context.getResources().getDisplayMetrics().widthPixels;
        int ph = rootContainer.getHeight() > 0 ? rootContainer.getHeight() : context.getResources().getDisplayMetrics().heightPixels;
        int pad = dp(6);
        int cols = vis.size() == 1 ? 1 : 2;
        int rows = (vis.size() + cols - 1) / cols;
        int cw = Math.max(dp(180), (pw - pad * (cols + 1)) / cols);
        int ch = Math.max(dp(180), (ph - pad * (rows + 1)) / rows);
        for (int i = 0; i < vis.size(); i++) {
            BrowserWin w = vis.get(i);
            w.isMaximized = false; w.maxBtn.setText("□");
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) w.container.getLayoutParams();
            lp.leftMargin = pad + (i % cols) * (cw + pad);
            lp.topMargin = pad + (i / cols) * (ch + pad);
            lp.width = cw; lp.height = ch;
            w.container.setLayoutParams(lp);
        }
    }

    private void restoreWindow(BrowserWin win) {
        win.isMinimized = false;
        win.container.setVisibility(View.VISIBLE);
        if (win.activeTab() != null) win.activeTab().webView.onResume();
        bringToFront(win);
        renderMinBar();
    }

    private void closeWindow(BrowserWin win) {
        for (BrowserTab t : win.tabs) destroyWebView(t.webView);
        win.tabs.clear();
        rootContainer.removeView(win.container);
        windows.remove(win);
        if (activeWin == win) {
            activeWin = null;
            for (int i = windows.size() - 1; i >= 0; i--) {
                if (!windows.get(i).isMinimized) { activeWin = windows.get(i); break; }
            }
        }
        renderMinBar();
        notifyCookiesChangedDelayed(100);
    }

    private String siteEmojiForUrl(String url) {
        if (url == null) return "🌐";
        String u = url.toLowerCase();
        if (u.contains("github.com")) return "🐙";
        if (u.contains("drive.google.com")) return "📁";
        if (u.contains("docs.google.com/spreadsheets") || u.contains("sheets.google.com")) return "📊";
        if (u.contains("docs.google.com")) return "📄";
        if (u.contains("script.google.com")) return "⚡";
        if (u.contains("youtube.com") || u.contains("youtu.be")) return "▶️";
        if (u.contains("mail.google.com")) return "📧";
        if (u.contains("gemini.google.com") || u.contains("aistudio.google.com")) return "✨";
        if (u.contains("chatgpt.com") || u.contains("openai.com")) return "🤖";
        if (u.contains("claude.ai")) return "🧠";
        if (u.contains("huggingface.co")) return "🤗";
        if (u.contains("cloudflare.com")) return "☁️";
        if (u.contains("google.com")) return "🔍";
        if (u.contains("whatsapp.com")) return "💬";
        if (u.contains("telegram.org")) return "✈️";
        if (u.contains("discord.com")) return "🎧";
        if (u.contains("facebook.com") || u.contains("messenger.com")) return "📘";
        if (u.contains("instagram.com")) return "📷";
        if (u.contains("tiktok.com")) return "🎵";
        return "🌐";
    }

    private LinearLayout buildTaskbarChip(BrowserWin w, int chipW, boolean isLast) {
        BrowserTab at = w.activeTab();
        String rawTitle = (at != null && at.title != null && !at.title.isEmpty()) ? at.title : ("W" + w.id);
        boolean isActive = (w == activeWin && !w.isMinimized);

        LinearLayout chip = new LinearLayout(context);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(7), dp(2), dp(5), dp(2));
        int bg = isActive ? Color.parseColor("#0c4a6e") : (w.isMinimized ? Color.parseColor("#111827") : Color.parseColor("#0f172a"));
        int stroke = isActive ? colorCyan : Color.parseColor("#475569");
        chip.setBackground(roundedRect(bg, stroke, isActive ? 2 : 1, 9));

        View.OnClickListener toggleClick = v -> {
            if (w.isMinimized || w != activeWin) {
                restoreWindow(w);
            } else {
                w.isMinimized = true;
                w.container.setVisibility(View.GONE);
                if (w.activeTab() != null) w.activeTab().webView.onPause();
                activeWin = null;
                for (int i = windows.size() - 1; i >= 0; i--) {
                    if (!windows.get(i).isMinimized) { activeWin = windows.get(i); break; }
                }
                renderMinBar();
            }
        };
        chip.setOnClickListener(toggleClick);

        if (at != null && at.favicon != null) {
            ImageView fav = new ImageView(context);
            fav.setImageBitmap(at.favicon);
            fav.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams favLp = new LinearLayout.LayoutParams(dp(15), dp(15));
            favLp.rightMargin = dp(5);
            chip.addView(fav, favLp);
        } else {
            TextView emo = new TextView(context);
            emo.setText(siteEmojiForUrl(at != null ? at.url : null));
            emo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            LinearLayout.LayoutParams emoLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            emoLp.rightMargin = dp(4);
            chip.addView(emo, emoLp);
        }

        TextView lbl = new TextView(context);
        lbl.setText((isActive ? "● " : (w.isMinimized ? "▁ " : "")) + rawTitle);
        lbl.setTextColor(isActive ? Color.WHITE : Color.parseColor("#cbd5e1"));
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        lbl.setTypeface(isActive ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setOnClickListener(toggleClick);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        chip.addView(lbl, lblLp);

        TextView cls = new TextView(context);
        cls.setText("×");
        cls.setTextColor(Color.parseColor("#fda4af"));
        cls.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        cls.setPadding(dp(4), 0, dp(2), 0);
        cls.setOnClickListener(v -> closeWindow(w));
        chip.addView(cls);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(chipW, dp(28));
        if (!isLast) lp.rightMargin = dp(5);
        chip.setLayoutParams(lp);
        return chip;
    }

    private void renderMinBar() {
        minBarLeft.removeAllViews();
        minBarRight.removeAllViews();
        if (windows.isEmpty()) {
            minBarLeft.setVisibility(View.GONE);
            minBarRight.setVisibility(View.GONE);
            return;
        }
        int pw = rootContainer.getWidth() > 0 ? rootContainer.getWidth() : context.getResources().getDisplayMetrics().widthPixels;
        int centerReserve = Math.max(dp(190), Math.round(pw * 0.22f));
        int sideAvail = Math.max(dp(180), (pw - centerReserve) / 2 - dp(24));
        int chipW = Math.min(dp(136), Math.max(dp(72), (sideAvail - dp(12)) / 3));

        int leftCount = Math.min(3, windows.size());
        int rightCount = Math.max(0, Math.min(3, windows.size() - 3));

        for (int i = 0; i < leftCount; i++) {
            minBarLeft.addView(buildTaskbarChip(windows.get(i), chipW, i == leftCount - 1));
        }
        for (int i = 0; i < rightCount; i++) {
            minBarRight.addView(buildTaskbarChip(windows.get(3 + i), chipW, i == rightCount - 1));
        }

        minBarLeft.setVisibility(leftCount > 0 ? View.VISIBLE : View.GONE);
        minBarRight.setVisibility(rightCount > 0 ? View.VISIBLE : View.GONE);
        if (leftCount > 0) minBarLeft.bringToFront();
        if (rightCount > 0) minBarRight.bringToFront();
    }

    private void bringToFront(BrowserWin win) {
        activeWin = win;
        win.container.bringToFront();
        renderMinBar();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void attachDragListener(View handle, BrowserWin win) {
        final float[] down = new float[2];
        final int[] orig = new int[2];
        final boolean[] dragging = new boolean[1];
        handle.setOnTouchListener((v, ev) -> {
            if (win.isMaximized) return false;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) win.container.getLayoutParams();
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    bringToFront(win);
                    down[0] = ev.getRawX(); down[1] = ev.getRawY();
                    orig[0] = lp.leftMargin; orig[1] = lp.topMargin;
                    dragging[0] = true;
                    win.container.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging[0]) return false;
                    int pw = rootContainer.getWidth(); int ph = rootContainer.getHeight();
                    int tl = Math.max(0, Math.min(pw - dp(90), orig[0] + (int) (ev.getRawX() - down[0])));
                    int tt = Math.max(0, Math.min(ph - dp(54), orig[1] + (int) (ev.getRawY() - down[1])));
                    win.container.setTranslationX(tl - orig[0]);
                    win.container.setTranslationY(tt - orig[1]);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging[0]) {
                        dragging[0] = false;
                        int fl = orig[0] + (int) win.container.getTranslationX();
                        int ft = orig[1] + (int) win.container.getTranslationY();
                        win.container.setTranslationX(0f);
                        win.container.setTranslationY(0f);
                        win.container.setLayerType(View.LAYER_TYPE_NONE, null);
                        lp.leftMargin = fl; lp.topMargin = ft;
                        win.container.setLayoutParams(lp);
                    }
                    return true;
                default: return false;
            }
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    private void attachResizeListener(View handle, BrowserWin win) {
        final float[] down = new float[2];
        final int[] orig = new int[2];
        final int[] last = new int[2];
        final int step = dp(6);
        handle.setOnTouchListener((v, ev) -> {
            if (win.isMaximized) return false;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) win.container.getLayoutParams();
            int pw = rootContainer.getWidth(); int ph = rootContainer.getHeight();
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    bringToFront(win);
                    down[0] = ev.getRawX(); down[1] = ev.getRawY();
                    orig[0] = lp.width; orig[1] = lp.height;
                    last[0] = lp.width; last[1] = lp.height;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int nw = Math.max(dp(250), Math.min(pw - lp.leftMargin - dp(4), orig[0] + (int) (ev.getRawX() - down[0])));
                    int nh = Math.max(dp(220), Math.min(ph - lp.topMargin - dp(4), orig[1] + (int) (ev.getRawY() - down[1])));
                    if (Math.abs(nw - last[0]) >= step || Math.abs(nh - last[1]) >= step) {
                        last[0] = nw; last[1] = nh;
                        lp.width = nw; lp.height = nh;
                        win.container.requestLayout();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    lp.width = Math.max(dp(250), Math.min(pw - lp.leftMargin - dp(4), orig[0] + (int) (ev.getRawX() - down[0])));
                    lp.height = Math.max(dp(220), Math.min(ph - lp.topMargin - dp(4), orig[1] + (int) (ev.getRawY() - down[1])));
                    win.container.setLayoutParams(lp);
                    return true;
                default: return true;
            }
        });
    }

    private void destroyWebView(WebView wv) {
        try {
            wv.stopLoading(); wv.onPause(); wv.loadUrl("about:blank");
            wv.clearHistory(); wv.removeAllViews(); wv.destroy();
        } catch (Exception ignored) {}
    }

    private String cleanMobileUserAgent(WebSettings ws) {
        try {
            String raw = WebSettings.getDefaultUserAgent(context);
            if (raw != null && !raw.isEmpty()) {
                return raw.replace("; wv", "").replaceAll("Version/\\d+\\.\\d+\\s*", "").replaceAll("\\s{2,}", " ").trim();
            }
        } catch (Exception ignored) {}
        return "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36";
    }

    private boolean shouldAutoDesktop(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.contains("discord.com")
                || u.contains("messenger.com")
                || u.contains("web.whatsapp.com")
                || u.contains("web.telegram.org")
                || u.contains("tiktok.com")
                || u.contains("threads.com")
                || u.contains("threads.net")
                || u.contains("drive.google.com")
                || u.contains("meet.google.com")
                || u.contains("docs.google.com")
                || u.contains("sheets.google.com")
                || u.contains("slides.google.com")
                || u.contains("elevenlabs.io")
                || u.contains("dash.cloudflare.com");
    }

    private void applyDesktopMode(WebView wv, boolean desktop) {
        WebSettings ws = wv.getSettings();
        ws.setUserAgentString(desktop ? desktopUa : cleanMobileUserAgent(ws));
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void openOAuthPopup(WebView parentWebView, Message resultMsg, boolean isDesktop) {
        try {
            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            LinearLayout wrap = new LinearLayout(context);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setBackgroundColor(Color.parseColor("#041124"));

            LinearLayout bar = new LinearLayout(context);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(dp(10), dp(6), dp(8), dp(6));
            bar.setBackgroundColor(Color.parseColor("#030d1d"));

            TextView titleTv = new TextView(context);
            titleTv.setText("Jendela Web");
            titleTv.setTextColor(colorText);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            bar.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView closeBtn = hudMiniBtn("×", colorDanger, Color.parseColor("#2d111a"));
            closeBtn.setOnClickListener(v -> dialog.dismiss());
            bar.addView(closeBtn, new LinearLayout.LayoutParams(dp(28), dp(26)));

            WebView popup = new WebView(context);
            popup.setFocusable(true);
            popup.setFocusableInTouchMode(true);
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(popup, true);
            WebSettings pws = popup.getSettings();
            pws.setJavaScriptEnabled(true);
            pws.setDomStorageEnabled(true);
            pws.setDatabaseEnabled(true);
            pws.setJavaScriptCanOpenWindowsAutomatically(true);
            pws.setSupportMultipleWindows(true);
            pws.setUserAgentString(isDesktop ? desktopUa : cleanMobileUserAgent(pws));
            popup.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return false;
                }
                @Override
                public void onPageFinished(WebView view, String url) {
                    notifyCookiesChangedDelayed(250);
                }
            });
            popup.setWebChromeClient(new WebChromeClient() {
                @Override
                public void onReceivedTitle(WebView view, String title) {
                    if (title != null && !title.isEmpty()) {
                        titleTv.setText(title.length() > 36 ? title.substring(0, 36) + "…" : title);
                    }
                }
                @Override
                public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> cb, FileChooserParams params) {
                    if (fileChooserHost != null) return fileChooserHost.onShowFileChooser(cb, params);
                    if (cb != null) cb.onReceiveValue(null);
                    return false;
                }
                @Override
                public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resMsg) {
                    openOAuthPopup(view, resMsg, true);
                    return true;
                }
                @Override
                public void onCloseWindow(WebView window) {
                    notifyCookiesChangedDelayed(200);
                    dialog.dismiss();
                }
            });

            dialog.setOnDismissListener(d -> {
                notifyCookiesChangedDelayed(200);
                destroyWebView(popup);
            });

            wrap.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            wrap.addView(popup, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            dialog.setContentView(wrap);
            if (dialog.getWindow() != null) {
                int dw = Math.round(context.getResources().getDisplayMetrics().widthPixels * 0.90f);
                int dh = Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.84f);
                dialog.getWindow().setLayout(dw, dh);
            }
            dialog.show();

            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(popup);
            resultMsg.sendToTarget();
        } catch (Exception ignored) {}
    }

    private String resolveUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "https://www.google.com";
        if (s.startsWith("http://") || s.startsWith("https://")) return s;
        if (s.contains(".") && !s.contains(" ")) return "https://" + s;
        try { return "https://www.google.com/search?q=" + URLEncoder.encode(s, "UTF-8"); }
        catch (Exception e) { return "https://www.google.com"; }
    }

    private String shortTitle(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h != null ? h.replaceFirst("^www\\.", "") : "Tab";
        } catch (Exception e) { return "Tab"; }
    }

    private void copyText(String label, String text) {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
        Toast.makeText(context, label + " disalin", Toast.LENGTH_SHORT).show();
    }

    private int[] calcThemeSnapRect(int parentW, int parentH, String zone) {
        int pad = dp(8);
        int gap = dp(8);
        boolean isNarrow = parentW < dp(640);
        int topY = Math.max(dp(44), Math.round(parentH * 0.072f));
        int botPad = Math.max(dp(42), Math.round(parentH * 0.070f));
        int usableH = Math.max(dp(220), parentH - topY - botPad);
        if (isNarrow) {
            return new int[] { pad, topY, Math.max(dp(240), parentW - pad * 2), usableH };
        }
        int sideW = Math.max(dp(210), Math.round(parentW * 0.242f));
        int centerX = pad + sideW + gap;
        int centerW = Math.max(dp(300), parentW - (pad + sideW + gap) * 2);
        int rightX = parentW - pad - sideW;
        if ("left".equals(zone)) {
            return new int[] { pad, topY, sideW, usableH };
        }
        int halfH = Math.max(dp(140), (usableH - gap) / 2);
        int botY = topY + halfH + gap;
        if ("left-top".equals(zone)) {
            return new int[] { pad, topY, sideW, halfH };
        }
        if ("left-bottom".equals(zone)) {
            return new int[] { pad, botY, sideW, usableH - halfH - gap };
        }
        if ("right-top".equals(zone)) {
            return new int[] { rightX, topY, sideW, halfH };
        }
        if ("right-bottom".equals(zone)) {
            return new int[] { rightX, botY, sideW, usableH - halfH - gap };
        }
        if ("right".equals(zone)) {
            return new int[] { rightX, topY, sideW, usableH };
        }
        return new int[] { centerX, topY, centerW, usableH };
    }

    private void applyThemeSnap(BrowserWin win, String zone) {
        int pw = rootContainer.getWidth() > 0 ? rootContainer.getWidth() : context.getResources().getDisplayMetrics().widthPixels;
        int ph = rootContainer.getHeight() > 0 ? rootContainer.getHeight() : context.getResources().getDisplayMetrics().heightPixels;
        int[] r = calcThemeSnapRect(pw, ph, zone);
        win.isMaximized = false;
        win.maxBtn.setText("□");
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) win.container.getLayoutParams();
        lp.leftMargin = r[0];
        lp.topMargin = r[1];
        lp.width = r[2];
        lp.height = r[3];
        win.container.setLayoutParams(lp);
        bringToFront(win);
    }

    private TextView hudChipBtn(String label, int fg, int bg) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(fg);
        boolean isSymbol = label.length() <= 1;
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, isSymbol ? 12.5f : 10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(dp(30));
        tv.setPadding(dp(isSymbol ? 6 : 8), dp(2), dp(isSymbol ? 6 : 8), dp(2));
        tv.setBackground(roundedRect(bg, Color.parseColor("#244b6d"), 1, 7));
        return tv;
    }

    private TextView hudMiniBtn(String label, int fg, int bg) {
        TextView tv = new TextView(context);
        tv.setText(label); tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundedRect(bg, fg, 1, 7));
        return tv;
    }

    private TextView hudSmallBtn(String label, int fg, int bg) {
        TextView tv = new TextView(context);
        tv.setText(label); tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(7), dp(2), dp(7), dp(2));
        tv.setBackground(roundedRect(bg, Color.parseColor("#244b6d"), 1, 7));
        return tv;
    }

    private GradientDrawable roundedRect(int fill, int stroke, int strokeDp, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        gd.setStroke(dp(strokeDp), stroke);
        return gd;
    }

    private void notifyCookiesChangedDelayed(long delayMs) {
        if (onCookiesChanged == null) return;
        mainHandler.removeCallbacks(onCookiesChanged);
        mainHandler.postDelayed(() -> {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    CookieManager.getInstance().flush();
                }
            } catch (Exception ignored) {}
            onCookiesChanged.run();
        }, delayMs);
    }

    private int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    private class FloatBlobBridge {
        @JavascriptInterface
        public void saveBlobDataUrl(String dataUrl, String fileName, String mimeType) {
            if (dataUrl == null || dataUrl.isEmpty()) return;
            new Handler(Looper.getMainLooper()).post(() -> {
                JSONObject r = PkDownloadEngine.saveDataUrl(
                        context,
                        (fileName != null && !fileName.isEmpty()) ? fileName : "file_" + System.currentTimeMillis(),
                        (mimeType != null && !mimeType.isEmpty()) ? mimeType : "application/octet-stream",
                        dataUrl
                );
                Toast.makeText(context, r.optBoolean("ok") ? "Tersimpan: " + r.optString("savedPath") : "Gagal menyimpan", Toast.LENGTH_SHORT).show();
            });
        }
    }
}
