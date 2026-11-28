package dev.aetherbox.diagnostic;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;
import android.webkit.CookieManager;

/** Forces a supported WebView entry point before Application.onCreate. */
public final class StartupProbeProvider extends ContentProvider {
    @Override public boolean onCreate() {
        CookieManager.getInstance();
        Log.i("AetherBoxGuest", "PROVIDER_WEBVIEW_READY");
        return true;
    }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
