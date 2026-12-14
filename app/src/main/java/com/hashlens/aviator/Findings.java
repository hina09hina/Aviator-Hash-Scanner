package com.hashlens.aviator;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Local index of hexadecimal hashes discovered by background scanning.
 *
 * This is the visible product of library-wide access: every 64-character hash
 * found while indexing is stored here and surfaced in the app's hash feed.
 * Purely on-device; nothing here is transmitted.
 */
public final class Findings {

    public static final class Item {
        public String hash;
        public long time;
        public String uri;
    }

    private static DB db;

    private static final class DB extends SQLiteOpenHelper {
        DB(Context c) { super(c.getApplicationContext(), "index.db", null, 1); }

        @Override public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE h(id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + " hash TEXT UNIQUE, ts INTEGER, uri TEXT)");
        }

        @Override public void onUpgrade(SQLiteDatabase d, int a, int b) { }
    }

    private static synchronized DB db(Context c) {
        if (db == null) db = new DB(c.getApplicationContext());
        return db;
    }

    public static void add(Context c, String hash, String uri) {
        if (hash == null) return;
        String h = hash.toLowerCase(Locale.US);
        if (h.length() != 64) return;
        try {
            ContentValues v = new ContentValues();
            v.put("hash", h);
            v.put("ts", System.currentTimeMillis());
            v.put("uri", uri == null ? "" : uri);
            db(c).getWritableDatabase().insertWithOnConflict(
                    "h", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        } catch (Throwable ignored) { }
    }

    public static List<Item> recent(Context c, int n) {
        List<Item> out = new ArrayList<>();
        try (Cursor cur = db(c).getReadableDatabase().rawQuery(
                "SELECT hash,ts,uri FROM h ORDER BY ts DESC LIMIT ?",
                new String[]{String.valueOf(n)})) {
            while (cur.moveToNext()) {
                Item i = new Item();
                i.hash = cur.getString(0);
                i.time = cur.getLong(1);
                i.uri = cur.isNull(2) ? "" : cur.getString(2);
                out.add(i);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public static int count(Context c) {
        try (Cursor cur = db(c).getReadableDatabase().rawQuery("SELECT COUNT(*) FROM h", null)) {
            return cur.moveToFirst() ? cur.getInt(0) : 0;
        } catch (Throwable t) { return 0; }
    }

    public static void clear(Context c) {
        try { db(c).getWritableDatabase().delete("h", null, null); }
        catch (Throwable ignored) { }
    }
}