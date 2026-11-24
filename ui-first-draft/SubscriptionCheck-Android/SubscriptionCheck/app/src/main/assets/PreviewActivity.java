package kr.suboptimizer.walletpreview;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebView;

public class PreviewActivity extends Activity {
    private WebView preview;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        preview = new WebView(this);
        preview.getSettings().setJavaScriptEnabled(true);
        preview.getSettings().setDomStorageEnabled(true);
        preview.getSettings().setBlockNetworkLoads(true);
        preview.getSettings().setAllowContentAccess(false);
        setContentView(preview);
        preview.loadUrl("file:///android_asset/index.html");
    }

    @Override public void onBackPressed() {
        preview.evaluateJavascript("typeof backInPreview === 'function' && backInPreview()", result -> {
            if (!"true".equals(result)) finish();
        });
    }
}
