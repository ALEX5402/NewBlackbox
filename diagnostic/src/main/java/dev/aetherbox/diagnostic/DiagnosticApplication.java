package dev.aetherbox.diagnostic;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.util.Log;

public final class DiagnosticApplication extends Application {
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        if (BuildConfig.FAIL_STARTUP) {
            throw new IllegalStateException("Intentional AetherBox diagnostic attach failure");
        }
    }
    @Override public void onCreate() {
        super.onCreate();
        SharedPreferences prefs = getSharedPreferences("startup", MODE_PRIVATE);
        if (prefs.getBoolean("fail_once", false)) {
            if (!prefs.edit().remove("fail_once").commit()) {
                throw new IllegalStateException("Unable to clear diagnostic failure marker");
            }
            throw new IllegalStateException("Intentional AetherBox diagnostic onCreate failure");
        }
        Log.i("AetherBoxGuest", "APPLICATION_READY pid=" + Process.myPid()
                + " process=" + Application.getProcessName() + " package=" + getPackageName());
    }
}
