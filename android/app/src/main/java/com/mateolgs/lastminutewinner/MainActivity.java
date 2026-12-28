package com.mateolgs.lastminutewinner;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.window.OnBackInvokedDispatcher;

import androidx.webkit.WebViewAssetLoader;

import java.io.OutputStream;
import java.util.Locale;

/** One full-screen page: the game, read from the app's own files. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String START = "https://" + HOST + "/index.html";
    private WebView web;
    private float top, bottom;
    private Shop shop;
    private Ads ads;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams a = w.getAttributes();
            a.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(a);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        shop = new Shop(this, this::tell);
        ads = new Ads(this);
        open();
    }

    /** Says something to the page, from any thread. */
    private void tell(String js) {
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    @SuppressLint("SetJavaScriptEnabled") // only the app's own page runs here
    private void open() {
        WebViewAssetLoader files = new WebViewAssetLoader.Builder()
                .addPathHandler("/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        // The test version can be looked into from a computer. The store version cannot.
        WebView.setWebContentsDebuggingEnabled(getPackageName().endsWith(".tryout"));
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#17484A"));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        web.addJavascriptInterface(new Bridge(), "LMWApp");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return files.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (HOST.equals(r.getUrl().getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                } catch (ActivityNotFoundException ignored) {
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                margins();
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                ((ViewGroup) v.getParent()).removeView(v);
                v.destroy();
                open();
                return true;
            }
        });
        // Keep the page's buttons clear of the camera hole.
        web.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets c = in.getInsets(WindowInsets.Type.displayCutout());
                Insets k = in.getInsets(WindowInsets.Type.ime());
                top = c.top;
                bottom = c.bottom;
                ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
                if (p != null && (p.leftMargin != c.left || p.rightMargin != c.right || p.bottomMargin != k.bottom)) {
                    p.setMargins(c.left, 0, c.right, k.bottom);
                    v.setLayoutParams(p);
                }
                margins();
                return WindowInsets.CONSUMED;
            }
            return v.onApplyWindowInsets(in);
        });
        setContentView(web);
        fullScreen();
        web.loadUrl(START);
    }

    private void margins() {
        if (Build.VERSION.SDK_INT < 30) return;
        float d = getResources().getDisplayMetrics().density;
        web.evaluateJavascript(String.format(Locale.ROOT,
                "(d=>{if(!d)return;d.style.setProperty('--top','%.1fpx');d.style.setProperty('--bot','%.1fpx')})(document.documentElement)",
                top / d, bottom / d), null);
    }

    private void fullScreen() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    /** The game goes one page back; on its first page, the app steps aside. */
    private void back() {
        web.evaluateJavascript("window.appBack?appBack():0", r -> {
            if (!"1".equals(r)) moveTaskToBack(true);
        });
    }

    // Android 12 and older. Newer versions call back() through the dispatcher above.
    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        back();
    }

    @Override
    public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        if (on) fullScreen();
    }

    // The page falls silent by itself when it is out of sight. It is not paused, so that an online game
    // survives the moment you spend in another app sending the invite.

    @Override
    protected void onResume() {
        super.onResume();
        shop.owned();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }

    /** What the page may ask of the phone: the share sheet, a picture in the gallery, the shop and an ad. */
    private class Bridge {
        @JavascriptInterface
        public void shop() {
            runOnUiThread(() -> {
                shop.start();
                ads.start();
            });
        }

        @JavascriptInterface
        public void buy(String id) {
            runOnUiThread(() -> shop.buy(id));
        }

        @JavascriptInterface
        public void done(String token) {
            runOnUiThread(() -> shop.done(token));
        }

        @JavascriptInterface
        public boolean adReady() {
            return ads.ready();
        }

        @JavascriptInterface
        public void ad() {
            runOnUiThread(() -> ads.show(ok -> tell("appAd(" + ok + ")")));
        }

        @JavascriptInterface
        public boolean adChoices() {
            return ads.choices();
        }

        @JavascriptInterface
        public void showAdChoices() {
            runOnUiThread(ads::showChoices);
        }

        @JavascriptInterface
        public void share(String text) {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(i, null));
        }

        @JavascriptInterface
        public boolean save(String name, String base64) {
            if (Build.VERSION.SDK_INT < 29) return false;
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Last Minute Winner");
            Uri to = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (to == null) return false;
            try (OutputStream o = getContentResolver().openOutputStream(to)) {
                if (o == null) return false;
                o.write(Base64.decode(base64, Base64.DEFAULT));
                return true;
            } catch (Exception e) {
                getContentResolver().delete(to, null, null);
                return false;
            }
        }
    }
}
