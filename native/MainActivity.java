package com.maktabahzuhry.jarvislauncher;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    private static final int REQ_MIC_PERMISSION = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Request microphone permission cleanly on Android 6+
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.RECORD_AUDIO},
                REQ_MIC_PERMISSION
            );
        }

        try {
            WebView webView = getBridge().getWebView();
            WebSettings settings = webView.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setMediaPlaybackRequiresUserGesture(false);

            // Expose native bridge for Gemini Live & Android app launches
            webView.addJavascriptInterface(new AndroidLauncherBridge(), "AndroidLauncher");

            // Allow WebView microphone / audio capture without permission errors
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

    @Override
    public void onBackPressed() {
        // Keep Home Launcher anchored instead of closing to blank screen
        try {
            WebView webView = getBridge().getWebView();
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
                return;
            }
        } catch (Exception ignored) {}
        // Do nothing on root screen so Home Launcher stays steady
    }

    public class AndroidLauncherBridge {
        @JavascriptInterface
        public boolean isNativeAndroid() {
            return true;
        }

        @JavascriptInterface
        public void openGeminiLive() {
            runOnUiThread(() -> {
                PackageManager pm = getPackageManager();
                // 1. Try launching official Google Gemini app (supports Gemini Live)
                Intent geminiIntent = pm.getLaunchIntentForPackage("com.google.android.apps.bard");
                if (geminiIntent != null) {
                    geminiIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(geminiIntent);
                    return;
                }
                // 2. Fallback: trigger default Android Voice Assistant (Gemini / Google Assistant)
                try {
                    Intent voiceIntent = new Intent(Intent.ACTION_VOICE_COMMAND);
                    voiceIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(voiceIntent);
                    return;
                } catch (Exception ignored) {}
                // 3. Final fallback: open Gemini Web in browser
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
        public boolean openApp(String packageName) {
            try {
                Intent intent = getPackageManager().getLaunchIntentForPackage(packageName);
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    return true;
                }
            } catch (Exception ignored) {}
            return false;
        }
    }
}
