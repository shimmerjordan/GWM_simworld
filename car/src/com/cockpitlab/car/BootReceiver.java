package com.cockpitlab.car;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.cockpitlab.core.guard.Prefs;

import java.io.File;

/** 开机后只有打开了“开机自动投”才启动，其余情况什么都不做。 */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent i) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        Prefs p = new Prefs(new File(ctx.getFilesDir(), "cockpit/settings.json"));
        if (p.bool("auto", false)) App.of(ctx).wake(CockpitService.AUTO);
    }
}
