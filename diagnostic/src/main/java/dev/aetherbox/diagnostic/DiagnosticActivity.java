package dev.aetherbox.diagnostic;

import android.app.Activity;
import android.app.Application;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.UUID;

public class DiagnosticActivity extends Activity {
    private SharedPreferences prefs;
    private TextView status;
    private WebView web;
    private String instance;
    private int resumes;
    private int creates;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String process = Application.getProcessName();
        prefs = getSharedPreferences("screen_" + process, MODE_PRIVATE);
        instance = prefs.getString("instance", null);
        if (instance == null) {
            instance = UUID.randomUUID().toString();
            prefs.edit().putString("instance", instance).commit();
        }
        creates = prefs.getInt("creates", 0) + 1;
        prefs.edit().putInt("creates", creates).apply();
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(20, 20, 20, 20);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        setContentView(scroll);
        TextView identity = new TextView(this);
        PackageInfo provider = WebView.getCurrentWebViewPackage();
        identity.setText("AetherBox Diagnostic\nPackage: " + getPackageName()
                + "\nProcess: " + process + " / PID " + Process.myPid() + " / UID " + Process.myUid()
                + "\nInstance: " + instance + "\nActivity creates: " + creates
                + "\nAndroid API: " + Build.VERSION.SDK_INT + " / ABI: " + Build.SUPPORTED_ABIS[0]
                + "\nWebView: " + (provider == null ? "unavailable" : provider.packageName + " " + provider.versionName));
        column.addView(identity);
        status = new TextView(this);
        status.setText("Compare instance and storage IDs across relaunches and virtual users.");
        column.addView(status);
        addButton(column, "Load local HTTP redirect + persistent storage", () -> web.loadUrl("http://127.0.0.1:8765/start"));
        addButton(column, "Open second guest process", () -> startActivity(new Intent(this, SecondaryActivity.class)));
        addButton(column, "External auth-style callback", this::startCallback);
        addButton(column, "Open external HTTPS browser", () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))));
        addButton(column, "Verify missing virtual activity stays virtual", () -> {
            try {
                startActivity(new Intent().setComponent(new ComponentName(getPackageName(), getPackageName() + ".MissingActivity")));
                status.setText("Unexpected success: inspect activity routing logs.");
            } catch (ActivityNotFoundException expected) {
                status.setText("PASS: unresolved self activity rejected.");
                Log.i("AetherBoxGuest", "MISSING_ACTIVITY_REJECTED");
            }
        });
        addButton(column, "Fail next Application.onCreate and stop process", () -> {
            if (!getSharedPreferences("startup", MODE_PRIVATE).edit().putBoolean("fail_once", true).commit()) {
                status.setText("Could not save failure marker");
                return;
            }
            CookieManager.getInstance().flush();
            Process.killProcess(Process.myPid());
        });
        addButton(column, "Flush storage and stop guest process", () -> {
            CookieManager.getInstance().flush();
            Process.killProcess(Process.myPid());
        });
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true);
        web = new WebView(this);
        // These are this guest's settings, not overrides imposed on other guest applications.
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onReceivedTitle(WebView view, String title) {
                if (title != null && title.startsWith("AetherBox fixture")) status.setText(title);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Log.i("AetherBoxGuest", "WEB_REQUEST method=" + request.getMethod() + " mainFrame=" + request.isForMainFrame());
                return null;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Log.i("AetherBoxGuest", "WEB_REDIRECT redirect=" + request.isRedirect() + " method=" + request.getMethod());
                return false;
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                Log.i("AetherBoxGuest", "WEB_NAVIGATION_STARTED");
            }
            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                Log.i("AetherBoxGuest", "WEB_NAVIGATION_FINISHED");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                status.setText("WebView error code=" + error.getErrorCode() + " mainFrame=" + request.isForMainFrame());
                Log.w("AetherBoxGuest", "WEB_ERROR code=" + error.getErrorCode() + " mainFrame=" + request.isForMainFrame());
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                Log.w("AetherBoxGuest", "WEB_HTTP_ERROR status=" + response.getStatusCode());
            }
        });
        column.addView(web, new LinearLayout.LayoutParams(-1, (int) (440 * getResources().getDisplayMetrics().density)));
        acceptCallback(getIntent());
        writeMarker("ready");
        Log.i("AetherBoxGuest", "ACTIVITY_READY process=" + process + " pid=" + Process.myPid());
    }

    private void addButton(LinearLayout column, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(view -> {
            try { action.run(); }
            catch (ActivityNotFoundException failure) { status.setText("Required external app is not installed."); }
        });
        column.addView(button);
    }

    private void startCallback() {
        String nonce = UUID.randomUUID().toString();
        prefs.edit().putString("pending_callback", nonce).commit();
        Intent target = new Intent(this, getClass());
        target.setAction(Intent.ACTION_VIEW);
        target.setData(Uri.parse("aetherbox-diagnostic://callback/" + nonce));
        target.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent callback = PendingIntent.getActivity(this, 73, target,
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
        Intent external = new Intent().setComponent(new ComponentName("dev.aetherbox.authfixture", "dev.aetherbox.authfixture.AuthActivity"));
        external.putExtra("callback", callback);
        startActivity(external);
    }

    private void acceptCallback(Intent intent) {
        Uri uri = intent.getData();
        if (uri == null || !"aetherbox-diagnostic".equals(uri.getScheme()) || !"callback".equals(uri.getHost())) return;
        String expected = prefs.getString("pending_callback", null);
        boolean valid = expected != null && expected.equals(uri.getLastPathSegment());
        if (valid) prefs.edit().remove("pending_callback")
                .putInt("callbackMatches", prefs.getInt("callbackMatches", 0) + 1).commit();
        writeMarker(valid ? "callback_match" : "callback_rejected");
        status.setText(valid ? "PASS: callback returned to instance " + instance : "FAIL: callback state mismatch or replay");
        Log.i("AetherBoxGuest", valid ? "CALLBACK_MATCH" : "CALLBACK_REJECTED");
    }

    private void writeMarker(String stage) {
        java.util.Properties marker = new java.util.Properties();
        marker.setProperty("stage", stage);
        marker.setProperty("instance", instance);
        marker.setProperty("creates", Integer.toString(creates));
        marker.setProperty("resumes", Integer.toString(prefs.getInt("resumes", 0)));
        marker.setProperty("callbackMatches", Integer.toString(prefs.getInt("callbackMatches", 0)));
        marker.setProperty("pid", Integer.toString(Process.myPid()));
        marker.setProperty("uptime", Long.toString(android.os.SystemClock.elapsedRealtime()));
        String role = getClass() == SecondaryActivity.class ? "probe" : "main";
        android.util.AtomicFile file = new android.util.AtomicFile(new java.io.File(getFilesDir(), "aetherbox-diagnostic-" + role + ".properties"));
        java.io.FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            marker.store(stream, "AetherBox synthetic diagnostic evidence; no auth tokens");
            file.finishWrite(stream);
        } catch (java.io.IOException error) {
            if (stream != null) file.failWrite(stream);
            Log.e("AetherBoxGuest", "MARKER_WRITE_FAILED type=" + error.getClass().getName());
        }
    }

    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); acceptCallback(intent); }
    @Override protected void onResume() {
        super.onResume();
        resumes = prefs.getInt("resumes", 0) + 1;
        prefs.edit().putInt("resumes", resumes).apply();
        writeMarker("resumed");
        Log.i("AetherBoxGuest", "RESUMED count=" + resumes + " pid=" + Process.myPid());
    }
    @Override protected void onPause() { super.onPause(); Log.i("AetherBoxGuest", "PAUSED pid=" + Process.myPid()); }
    @Override protected void onDestroy() { if (web != null) web.destroy(); super.onDestroy(); }
}
