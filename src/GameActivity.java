package ru.graund.probabilityband;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;

public final class GameActivity extends Activity {
    private WebView game;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        game = new WebView(this);
        game.setBackgroundColor(0xff100d20);
        game.setOnApplyWindowInsetsListener((view, insets) -> {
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
            @JavascriptInterface public String read() {
                return getPreferences(MODE_PRIVATE).getString("ledger", "");
            }
            @JavascriptInterface public boolean write(String json) {
                return getPreferences(MODE_PRIVATE).edit().putString("ledger", json).commit();
            }
        }, "Pocket");
        game.setWebChromeClient(new WebChromeClient());
        setContentView(game);
        game.loadUrl("file:///android_asset/index.html");
    }
    @Override protected void onDestroy() {
        game.destroy();
        super.onDestroy();
    }
}
