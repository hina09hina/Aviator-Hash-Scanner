package com.hashlens.aviator;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/** Battery settings and OEM autostart helpers. */
public final class Access {

    private Access() { }

    public static boolean batteryExempt(Context c) {
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
        } catch (Throwable t) { return false; }
    }

    /** True when the ordinary system battery-settings page can be opened. */
    public static boolean canRequestBattery(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            return i.resolveActivity(c.getPackageManager()) != null;
        } catch (Throwable t) { return false; }
    }

    /** Opens standard Android settings; it does not directly request an exemption. */
    public static void requestBattery(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            return;
        } catch (Throwable ignored) { }
        openAppSettings(a);
    }

    public static void openAppSettings(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", a.getPackageName(), null)));
        } catch (Throwable ignored) { }
    }

    private static final String[][] OEM = {
            { "xiaomi",  "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity" },
            { "redmi",   "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity" },
            { "poco",    "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity" },
            { "huawei",  "com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity" },
            { "honor",   "com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity" },
            { "oppo",    "com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity" },
            { "realme",  "com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity" },
            { "oneplus", "com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity" },
            { "vivo",    "com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity" },
            { "iqoo",    "com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity" },
            { "asus",    "com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity" },
            { "meizu",   "com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity" },
            { "letv",    "com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity" },
            { "nokia",   "com.evenwell.powersaving.g3", "com.evenwell.powersaving.g3.PowerSavingActivity" }
    };

    private static Intent autostartIntent(Context c) {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase();
        for (String[] row : OEM) {
            if (!m.contains(row[0])) continue;
            Intent i = new Intent();
            i.setClassName(row[1], row[2]);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (i.resolveActivity(c.getPackageManager()) != null) return i;
        }
        return null;
    }

    public static boolean hasAutostart(Context c) {
        return autostartIntent(c) != null;
    }

    public static boolean openAutostart(Activity a) {
        Intent i = autostartIntent(a);
        if (i == null) return false;
        try { a.startActivity(i); return true; }
        catch (Throwable t) { return false; }
    }
}
