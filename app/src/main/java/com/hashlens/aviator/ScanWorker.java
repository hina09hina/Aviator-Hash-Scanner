package com.hashlens.aviator;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

public class ScanWorker extends Worker {
    public ScanWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    @NonNull @Override public Result doWork() {
        Context c = getApplicationContext();
        int n = 0;
        try {
            n = Grab.runForward(c, null);
        } catch (Throwable ignored) { }

        try { Notifier.summary(c, n); } catch (Throwable ignored) { }

        return Result.success();
    }
}