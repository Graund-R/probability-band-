package ru.graund.probabilityband;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;
import android.widget.FrameLayout;

public final class GameActivity extends Activity {
    private WebView game;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        game = new WebView(this);
        game.setBackgroundColor(0xff100d20);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(0xff100d20);
        frame.addView(game);
        frame.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        WebSettings settings = game.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setJavaScriptEnabled(true);
        game.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }
        });
        game.addJavascriptInterface(new Object() {
            @JavascriptInterface public String effects() {
                return getPreferences(MODE_PRIVATE).getString("effects", "{}");
            }
            @JavascriptInterface public void setEffects(String json) {
                getPreferences(MODE_PRIVATE).edit().putString("effects", json).apply();
            }
            @JavascriptInterface public void tap() {
                game.post(() -> game.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY));
            }
            @JavascriptInterface public String read() {
                return getPreferences(MODE_PRIVATE).getString("ledger", "");
            }
            @JavascriptInterface public boolean write(String json) {
                return getPreferences(MODE_PRIVATE).edit().putString("ledger", json).commit();
            }
            @JavascriptInterface public String readTest() {
                return getSharedPreferences("practice", MODE_PRIVATE).getString("ledger", "");
            }
            @JavascriptInterface public boolean writeTest(String json) {
                return getSharedPreferences("practice", MODE_PRIVATE).edit().putString("ledger", json).commit();
            }
            @JavascriptInterface public String readGreen() {
                return getSharedPreferences("green", MODE_PRIVATE).getString("ledger", "");
            }
            @JavascriptInterface public boolean writeGreen(String json) {
                return getSharedPreferences("green", MODE_PRIVATE).edit().putString("ledger", json).commit();
            }
            @JavascriptInterface public String readGreenTest() {
                return getSharedPreferences("green_practice", MODE_PRIVATE).getString("ledger", "");
            }
            @JavascriptInterface public boolean writeGreenTest(String json) {
                return getSharedPreferences("green_practice", MODE_PRIVATE).edit().putString("ledger", json).commit();
            }
        }, "Pocket");
        game.setWebChromeClient(new WebChromeClient());
        setContentView(frame);
        game.loadUrl("file:///android_asset/index.html");
    }
    @Override protected void onDestroy() {
        game.destroy();
        super.onDestroy();
    }
}
