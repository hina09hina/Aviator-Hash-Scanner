package com.hashlens.aviator;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

public final class Notifier {
    private static final String CH = "index";

    private Notifier() { }

    public static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CH, "Library index", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    public static void summary(Context c, int found) {
        try {
            channel(c);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm == null) return;
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(c, CH)
                    : new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
                    .setContentTitle("Library index refreshed")
                    .setContentText(found + " result(s) found")
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true);
            nm.notify(1001, b.build());
        } catch (Throwable ignored) { }
    }
}