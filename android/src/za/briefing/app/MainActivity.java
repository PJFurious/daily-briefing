package za.briefing.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

public class MainActivity extends Activity {

    private static final String APP_URL = "https://pjfurious.github.io/daily-briefing/";
    private static final String APP_HOST = "pjfurious.github.io";

    private WebView web;
    private ProgressBar bar;
    private boolean showingError = false;
    private boolean pageReady = false;
    private String pendingOpen = null;

    /** Lets the web app tell the home-screen widget about unread counts, tokens and region. */
    public class WidgetBridge {
        @JavascriptInterface
        public void setState(String json) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(json);
                BriefingWidget.prefs(MainActivity.this).edit()
                    .putString("state", json)
                    .putString("region", "coastal".equals(o.optString("region")) ? "coastal" : "inland")
                    .apply();
                BriefingWidget.redraw(MainActivity.this);
            } catch (Exception ignored) { }
        }

        /** The app hands the widget the same data it just loaded, so the widget never has to wait. */
        @JavascriptInterface
        public void setData(String json) {
            if (json != null && json.length() < 2000000 && BriefingWidget.saveData(MainActivity.this, json)) {
                BriefingWidget.redraw(MainActivity.this);
            }
        }
    }

    private void handleOpen(Intent intent) {
        if (intent == null) return;
        String what = intent.getStringExtra("open");
        if (what == null || what.equals("app")) return;
        pendingOpen = what.replaceAll("[^a-z-]", "");
        if (pageReady) runPendingOpen();
    }

    private void runPendingOpen() {
        if (pendingOpen == null || web == null) return;
        web.evaluateJavascript("window.briefingOpen && window.briefingOpen('" + pendingOpen + "')", null);
        pendingOpen = null;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOpen(intent);
    }

    private static final String OFFLINE_PAGE =
        "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
        + "<style>body{margin:0;height:100vh;display:flex;flex-direction:column;align-items:center;justify-content:center;"
        + "background:#0b0f17;color:#f3f4f6;font-family:sans-serif;text-align:center;padding:24px;box-sizing:border-box}"
        + "h2{margin:0 0 8px}p{color:#a1a9b6;margin:0 0 24px}"
        + "button{background:#0f766e;color:#fff;border:0;border-radius:999px;padding:14px 28px;font-size:16px;font-weight:600}</style></head>"
        + "<body><h2>No connection</h2><p>Open the app once while online and your last briefing will be available offline.</p>"
        + "<button onclick='location.href=\"" + APP_URL + "\"'>Try again</button></body></html>";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B0F17);

        web = new WebView(this);
        web.setBackgroundColor(0xFF0B0F17);
        root.addView(web, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        root.addView(bar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int) (4 * getResources().getDisplayMetrics().density)));

        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // keeps tokens, region and the last briefing
        s.setSupportMultipleWindows(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        // Offline: use whatever the WebView cached instead of failing.
        s.setCacheMode(isOnline() ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);

        web.addJavascriptInterface(new WidgetBridge(), "BriefingWidgetBridge");
        handleOpen(getIntent());

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                bar.setProgress(p);
                bar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
            }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
                String host = u.getHost() == null ? "" : u.getHost();
                if (scheme.equals("https") && host.equals(APP_HOST)) return false; // stay in the app
                if (scheme.equals("http") || scheme.equals("https")) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                }
                return true; // block every other scheme
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (url != null && url.startsWith("https://" + APP_HOST)) showingError = false;
                pageReady = false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (showingError) { view.clearHistory(); return; }
                pageReady = true;
                // give the page a moment to load its data before opening a story
                view.postDelayed(new Runnable() { public void run() { runPendingOpen(); } }, 700);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame() && !showingError) {
                    showingError = true;
                    view.loadDataWithBaseURL(APP_URL, OFFLINE_PAGE, "text/html", "utf-8", null);
                }
            }
        });

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        } else {
            web.loadUrl(APP_URL);
        }
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.getSettings().setCacheMode(isOnline() ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    public void onBackPressed() {
        // Let the page close an open story or dialog first.
        web.evaluateJavascript("(window.briefingBack && window.briefingBack()) ? 'closed' : 'no'",
            new android.webkit.ValueCallback<String>() {
                @Override
                public void onReceiveValue(String result) {
                    if (result != null && result.contains("closed")) return;
                    if (!showingError && web.canGoBack()) web.goBack();
                    else finish();
                }
            });
    }
}
