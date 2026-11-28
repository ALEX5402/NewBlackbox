package dev.aetherbox.authfixture;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.ActivityOptions;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Install only in Android, never inside AetherBox: this models an external auth provider. */
public final class AuthActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        PendingIntent callback = getIntent().getParcelableExtra("callback");
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 24, 24, 24);
        TextView text = new TextView(this);
        text.setText("External callback fixture. No credentials or network requests.\n"
                + "You may kill the initiating guest process before returning.\n"
                + "Sender: " + (callback == null ? "missing" : callback.getCreatorPackage()));
        layout.addView(text);
        Button button = new Button(this);
        button.setText("Return to initiating virtual instance");
        button.setEnabled(callback != null);
        button.setOnClickListener(view -> {
            try {
                ActivityOptions options = ActivityOptions.makeBasic();
                if (Build.VERSION.SDK_INT >= 34) {
                    options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                }
                callback.send(this, 0, null, null, null, null, options.toBundle());
                finish();
            } catch (PendingIntent.CanceledException failure) {
                text.setText("Callback was canceled; start a new flow from the guest.");
            }
        });
        layout.addView(button);
        setContentView(layout);
    }
}
