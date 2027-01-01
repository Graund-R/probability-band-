package ru.graund.probabilityband;

import android.app.Activity;
import android.content.Intent;
import org.json.JSONObject;
import java.util.ArrayList;
import android.os.Bundle;
import android.webkit.*;
import android.widget.FrameLayout;

public final class GameActivity extends Activity {
    private WebView game;
    private BackupStore backups;
    private boolean pageReady;
    private final ArrayList<String> pendingEvents=new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        backups=new BackupStore(this);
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
            @Override public void onPageFinished(WebView view,String url) {
                pageReady=true;for(String event:pendingEvents)dispatch(event);pendingEvents.clear();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }
        });
        game.addJavascriptInterface(new Object() {
            @JavascriptInterface public String readBundle(){return backups.readBundle();}
            @JavascriptInterface public boolean writeBundle(String json){return backups.writeBundle(json);}
            @JavascriptInterface public String backupStatus(){return backups.status();}
            @JavascriptInterface public void exportBackup(){backups.exportFile();}
            @JavascriptInterface public void importBackup(){backups.importFile();}
            @JavascriptInterface public void chooseBackupFolder(){backups.chooseFolder();}
            @JavascriptInterface public void copyBackupNow(){backups.copyNow();}
            @JavascriptInterface public void setAutoBackup(boolean enabled){backups.setAuto(enabled);}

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
    void backupEvent(String type,String message,String contents,String status){
        try{
            JSONObject event=new JSONObject();event.put("type",type);event.put("message",message);event.put("contents",contents==null?JSONObject.NULL:contents);event.put("status",new JSONObject(status));
            final String payload=event.toString();runOnUiThread(()->{if(game==null)return;if(pageReady)dispatch(payload);else pendingEvents.add(payload);});
        }catch(Exception ignored){}
    }
    private void dispatch(String payload){if(game!=null)game.evaluateJavascript("if(window.onPolosaBackupEvent) window.onPolosaBackupEvent("+payload+");",null);}
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);backups.result(requestCode,resultCode,data);
    }
    @Override protected void onStop(){backups.flushAuto();super.onStop();}
    @Override protected void onDestroy() {
        backups.shutdown();game.destroy();game=null;
        super.onDestroy();
    }
}
