package com.hashlens.aviator;

import android.content.*;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try {
            Prefs.init(c);
            App.schedule(c);
        } catch (Throwable t) {
            try { BackfillWorker.kick(c); } catch (Throwable ignored) { }
        }
    }
}