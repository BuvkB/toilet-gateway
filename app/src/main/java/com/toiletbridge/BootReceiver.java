package com.toiletbridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        try {
            if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) || "android.intent.action.QUICKBOOT_POWERON".equals(intent.getAction())) {
                AppConfig cfg = AppConfig.load(ctx);
                if (!cfg.autoBoot) return;
            }
            Intent i = new Intent(ctx, GatewayService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception e) {
            try { ctx.startService(new Intent(ctx, GatewayService.class)); } catch (Exception ignore) {}
        }
    }
}
