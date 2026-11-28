package top.niunaijun.blackbox.proxy.record;

import android.content.Intent;
import android.content.ComponentName;
import android.net.Uri;
import android.os.Build;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.proxy.ProxyPendingActivity;
import top.niunaijun.blackbox.utils.PendingIntentIdentity;


public class ProxyPendingRecord {
    public int mUserId;
    public Intent mTarget;

    public ProxyPendingRecord(Intent target, int userId) {
        mUserId = userId;
        mTarget = target;
    }

    public static Intent createShadow(Intent target, int userId, String creatorPackage) {
        if (target == null) throw new IllegalArgumentException("Missing pending activity target");
        String key = PendingIntentIdentity.key(userId, creatorPackage, target.getCategories(),
                target.getAction(), target.getDataString(), target.getType(), target.getPackage(),
                target.getComponent() == null ? null : target.getComponent().flattenToString(),
                Build.VERSION.SDK_INT >= 29 ? target.getIdentifier() : null);
        Intent shadow = new Intent();
        // A stable main-process relay survives guest death and process-slot reuse.
        shadow.setComponent(new ComponentName(BlackBoxCore.getHostPkg(), ProxyPendingActivity.class.getName()));
        shadow.setData(Uri.parse("aetherbox-pending://activity/" + key));
        shadow.setFlags(target.getFlags());
        saveStub(shadow, new Intent(target), userId);
        return shadow;
    }

    public static void saveStub(Intent shadow, Intent target, int userId) {
        shadow.putExtra("_B_|_P_user_id_", userId);
        shadow.putExtra("_B_|_P_target_", target);
    }

    public static ProxyPendingRecord create(Intent intent) {
        int userId = intent.getIntExtra("_B_|_P_user_id_", -1);
        Intent target = intent.getParcelableExtra("_B_|_P_target_");
        return new ProxyPendingRecord(target, userId);
    }

    @Override
    public String toString() {
        return "ProxyPendingActivityRecord{" +
                "mUserId=" + mUserId +
                ", targetPresent=" + (mTarget != null) +
                '}';
    }
}
