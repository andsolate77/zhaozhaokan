package com.zhaoju.player;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Deletes the downloaded installer as soon as this app has been replaced by a newer version. */
public class UpdateCleanupReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null) return;
        String a = i.getAction();
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                || Intent.ACTION_PACKAGE_REPLACED.equals(a)) {
            Log.i("ZJUpdate", "package replaced, cleaning installer");
            UpdateDownloader.cleanupAfterInstall(c);
        }
    }
}
