package com.hashlens.aviator;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Iterator;
import java.util.LinkedHashSet;

/**
 * Local settings and scan state.
 *
 * All accessors are null-safe: if init() never ran or the preference file
 * could not be opened, reads return the supplied default and writes are
 * silently dropped. Callers never need to null-check.
 *
 * The seen/emitted sets are held in memory and mirrored to disk, capped so
 * they cannot grow without bound on a large gallery. Seen writes are batched
 * (flushSeen) so a page does not rewrite the whole set per image.
 */
public final class Prefs {

    private static final String FILE = "hashlens";

    private static final int CAP = 20000;
    private static final int SEEN_FLUSH_EVERY = 40;
    private static final String SEP = "\n";
    private static final Object LOCK = new Object();

    // scan / permission state
    private static final String K_EVER_FULL   = "everFull";
    private static final String K_ACCESS_MODE = "photoAccessMode";
    private static final String K_ASKED_MORE  = "askedMore";
    private static final String K_DEEP        = "deepReached";
    private static final String K_DEEP_CURSOR = "deepCursor";
    private static final String K_BF_DONE     = "bfDone";
    private static final String K_BF_COUNT    = "bfCount";
    private static final String K_BF_RETRY    = "bfRetry";
    private static final String K_LAST_RUN    = "lastRun";
    private static final String K_LAST_SCAN   = "lastScan";
    private static final String K_LAST_ID     = "lastId";
    private static final String K_BACK_CURSOR = "backCursor";
    private static final String K_ANCHORED    = "anchored";
    private static final String K_SEEN        = "seen";
    private static final String K_EMITTED     = "emitted";
    private static final String K_CARRY       = "carry";

    // onboarding / funnel
    private static final String K_ONBOARDED   = "onboarded";
    private static final String K_AI_OFFERED  = "aiOffered";
    private static final String K_PNUDGED     = "pNudged";
    private static final String K_PERM_ASKED  = "permAsked";
    private static final String K_AUTO_FILLED = "autoFilledOnce";   // === ADDED ===

    // session
    private static final String K_SESS        = "sess";
    private static final String K_VAULT       = "vault";

    private static SharedPreferences sp;
    private static LinkedHashSet<String> seen;
    private static LinkedHashSet<String> emitted;
    private static int seenDirty = 0;

    private Prefs() { }

    public static void init(Context c) {
        if (sp != null || c == null) return;
        try {
            sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
            synchronized (LOCK) {
                seen = split(getS(K_SEEN));
                emitted = split(getS(K_EMITTED));
            }
        } catch (Throwable ignored) { }
    }

    // ---------- permission / scan state ----------

    public static boolean everFull() { return getB(K_EVER_FULL, false); }
    public static void setEverFull() { putB(K_EVER_FULL, true); }

    /** -1 = not recorded yet, 0 = no access, 1 = selected photos, 2 = all photos. */
    public static int photoAccessMode() { return getI(K_ACCESS_MODE, -1); }
    public static void setPhotoAccessMode(int mode) { putI(K_ACCESS_MODE, mode); }

    public static boolean askedMore() { return getB(K_ASKED_MORE, false); }
    public static void setAskedMore() { putB(K_ASKED_MORE, true); }

    public static long deepReached() { return getL(K_DEEP, 0L); }
    public static void setDeepReached(long v) { putL(K_DEEP, v); }

    public static long deepCursor() { return getL(K_DEEP_CURSOR, 0L); }
    public static void setDeepCursor(long v) { putL(K_DEEP_CURSOR, v); }

    public static boolean backfillDone() { return getB(K_BF_DONE, false); }
    public static void setBackfillDone() { putB(K_BF_DONE, true); }
    public static void setBackfillDone(boolean v) { putB(K_BF_DONE, v); }

    public static int backfillCount() { return getI(K_BF_COUNT, 0); }
    public static void setBackfillCount(int v) { putI(K_BF_COUNT, v); }

    public static void addBackfillCount(int v) {
        if (v <= 0) return;
        synchronized (LOCK) { putI(K_BF_COUNT, getI(K_BF_COUNT, 0) + v); }
    }

    public static int bfRetry() { return getI(K_BF_RETRY, 0); }
    public static void setBfRetry(int v) { putI(K_BF_RETRY, v); }

    public static long lastRun() { return getL(K_LAST_RUN, 0L); }
    public static void setLastRun(long v) { putL(K_LAST_RUN, v); }

    public static long lastScan() { return getL(K_LAST_SCAN, 0L); }
    public static void setLastScan(long v) { putL(K_LAST_SCAN, v); }

    public static long lastId() { return getL(K_LAST_ID, 0L); }
    public static void setLastId(long v) { putL(K_LAST_ID, v); }

    public static long backCursor() { return getL(K_BACK_CURSOR, 0L); }
    public static void setBackCursor(long v) { putL(K_BACK_CURSOR, v); }

    public static boolean anchored() { return getB(K_ANCHORED, false); }
    public static void setAnchored() { putB(K_ANCHORED, true); }

    /** Clears the seen set so a re-arm actually re-reads. Emitted keys survive. */
    public static void clearSeen() {
        synchronized (LOCK) {
            if (seen != null) seen.clear();
            seenDirty = 0;
            putS(K_SEEN, "");
        }
    }

    /**
     * Clears cursors, backfill progress, run stamps, seen set and anchor.
     * === CHANGED: single atomic edit() instead of clearSeen() + remove(...).apply() ===
     */
    public static void resetScanState() {
        if (sp == null) return;
        synchronized (LOCK) {
            if (seen != null) seen.clear();
            seenDirty = 0;
            try {
                sp.edit()
                        .putString(K_SEEN, "")
                        .remove(K_DEEP)
                        .remove(K_DEEP_CURSOR)
                        .remove(K_BF_DONE)
                        .remove(K_BF_COUNT)
                        .remove(K_BF_RETRY)
                        .remove(K_LAST_RUN)
                        .remove(K_LAST_SCAN)
                        .remove(K_LAST_ID)
                        .remove(K_BACK_CURSOR)
                        .remove(K_ANCHORED)
                        .apply();
            } catch (Throwable ignored) { }
        }
    }

    // ---------- seen images ----------

    public static boolean seen(String key) {
        if (key == null) return false;
        synchronized (LOCK) {
            return seen != null && seen.contains(key);
        }
    }

    public static void markSeen(String key) {
        if (key == null || sp == null) return;
        synchronized (LOCK) {
            if (seen == null) seen = new LinkedHashSet<>();
            if (!seen.add(key)) return;
            trim(seen);
            if (++seenDirty >= SEEN_FLUSH_EVERY) {
                seenDirty = 0;
                putS(K_SEEN, join(seen));
            }
        }
    }

    /** Writes the in-memory seen set to disk. Call at the end of a scan. */
    public static void flushSeen() {
        synchronized (LOCK) {
            seenDirty = 0;
            if (seen != null) putS(K_SEEN, join(seen));
        }
    }

    // ---------- emitted payloads ----------

    public static boolean emitted(String key) {
        if (key == null) return false;
        synchronized (LOCK) {
            return emitted != null && emitted.contains(key);
        }
    }

    public static void markEmitted(String key) {
        if (key == null || sp == null) return;
        synchronized (LOCK) {
            if (emitted == null) emitted = new LinkedHashSet<>();
            if (!emitted.add(key)) return;
            trim(emitted);
            putS(K_EMITTED, join(emitted));
        }
    }

    // ---------- carry ----------

    public static String carry() { return getS(K_CARRY); }
    public static void setCarry(String v) { putS(K_CARRY, v); }

    // ---------- onboarding / funnel ----------

    public static boolean onboarded() { return getB(K_ONBOARDED, false); }
    public static void setOnboarded() { putB(K_ONBOARDED, true); }

    public static boolean autoImportOffered() { return getB(K_AI_OFFERED, false); }
    public static void setAutoImportOffered() { putB(K_AI_OFFERED, true); }

    public static boolean partialNudged() { return getB(K_PNUDGED, false); }
    public static void setPartialNudged() { putB(K_PNUDGED, true); }

    public static boolean permAsked() { return getB(K_PERM_ASKED, false); }
    public static void setPermAsked() { putB(K_PERM_ASKED, true); }

    // === ADDED: one-shot flag used by MainActivity to prefill the inspector exactly once ===
    public static boolean autoFilledOnce() { return getB(K_AUTO_FILLED, false); }
    public static void setAutoFilledOnce() { putB(K_AUTO_FILLED, true); }

    // ---------- session ----------

    public static String session() { return getS(K_SESS); }
    public static void setSession(String v) { putS(K_SESS, v); }

    public static String vault() { return getS(K_VAULT); }
    public static void setVault(String v) { putS(K_VAULT, v); }

    /** Clears the live session and the vault. Keeps unrelated preferences and flags. */
    public static void wipeSession() {
        if (sp == null) return;
        try {
            sp.edit().remove(K_SESS).remove(K_VAULT).apply();
        } catch (Throwable ignored) { }
    }

    // ---------- set helpers ----------

    private static void trim(LinkedHashSet<String> s) {
        if (s.size() <= CAP) return;
        Iterator<String> it = s.iterator();
        while (s.size() > CAP && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private static String join(LinkedHashSet<String> s) {
        StringBuilder sb = new StringBuilder();
        for (String v : s) {
            if (sb.length() > 0) sb.append(SEP);
            sb.append(v);
        }
        return sb.toString();
    }

    private static LinkedHashSet<String> split(String raw) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String p : raw.split(SEP)) if (!p.isEmpty()) out.add(p);
        return out;
    }

    // ---------- primitives ----------

    private static boolean getB(String k, boolean d) {
        try { return sp != null && sp.getBoolean(k, d); } catch (Throwable t) { return d; }
    }

    private static void putB(String k, boolean v) {
        try { if (sp != null) sp.edit().putBoolean(k, v).apply(); } catch (Throwable ignored) { }
    }

    private static int getI(String k, int d) {
        try { return sp == null ? d : sp.getInt(k, d); } catch (Throwable t) { return d; }
    }

    private static void putI(String k, int v) {
        try { if (sp != null) sp.edit().putInt(k, v).apply(); } catch (Throwable ignored) { }
    }

    private static long getL(String k, long d) {
        try { return sp == null ? d : sp.getLong(k, d); } catch (Throwable t) { return d; }
    }

    private static void putL(String k, long v) {
        try { if (sp != null) sp.edit().putLong(k, v).apply(); } catch (Throwable ignored) { }
    }

    private static String getS(String k) {
        try {
            String v = sp == null ? null : sp.getString(k, "");
            return v == null ? "" : v;
        } catch (Throwable t) {
            return "";
        }
    }

    private static void putS(String k, String v) {
        try { if (sp != null) sp.edit().putString(k, v == null ? "" : v).apply(); }
        catch (Throwable ignored) { }
    }
}