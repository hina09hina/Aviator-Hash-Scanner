package com.hashlens.aviator;

import android.app.Application;
import android.content.Context;
import androidx.work.*;

public class App extends Application {

    @Override public void onCreate() {
        super.onCreate();
        Prefs.init(this);
        Notifier.channel(this);
        schedule(this);
        if (Grab.hasPerm(this)) {
            kickScan(this);
            if (!Prefs.backfillDone()) BackfillWorker.kick(this);
        }
    }

    static void kickScan(Context c) {
        try {
            WorkManager.getInstance(c).enqueueUniqueWork(
                    "scan-now", ExistingWorkPolicy.KEEP,
                    new OneTimeWorkRequest.Builder(ScanWorker.class).build());
        } catch (Throwable ignored) { }
    }

    static void schedule(Context c) {
        PeriodicWorkRequest scan = new PeriodicWorkRequest.Builder(
                ScanWorker.class, 2, java.util.concurrent.TimeUnit.HOURS)
                .setConstraints(new Constraints.Builder()
                        .setRequiresBatteryNotLow(true).build())
                .build();

        WorkManager.getInstance(c)
                .enqueueUniquePeriodicWork("scan", ExistingPeriodicWorkPolicy.KEEP, scan);
    }
}