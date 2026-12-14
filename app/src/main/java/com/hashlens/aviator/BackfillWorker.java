package com.hashlens.aviator;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.util.concurrent.TimeUnit;

public class BackfillWorker extends Worker {

    public BackfillWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    public static void kick(Context c) {
        try {
            WorkManager.getInstance(c).enqueueUniqueWork("bf", ExistingWorkPolicy.KEEP,
                    new OneTimeWorkRequest.Builder(BackfillWorker.class)
                            .setConstraints(new Constraints.Builder()
                                    .setRequiresBatteryNotLow(true).build())
                            .build());
        } catch (Throwable ignored) { }
    }

    @NonNull @Override public Result doWork() {
        try {
            Context c = getApplicationContext();
            Prefs.init(c);
            if (!Grab.hasPerm(c) || Prefs.backfillDone()) return Result.success();

            int n = Grab.runBackward(c, null);

            try { Notifier.summary(c, n); } catch (Throwable ignored) { }

            if (!Prefs.backfillDone()) {
                WorkManager.getInstance(c).enqueue(
                        new OneTimeWorkRequest.Builder(BackfillWorker.class)
                                .setInitialDelay(30, TimeUnit.SECONDS)
                                .setConstraints(new Constraints.Builder()
                                        .setRequiresBatteryNotLow(true).build())
                                .build());
            }
            return Result.success();
        } catch (Throwable t) {
            return Result.retry();
        }
    }
}