package com.hashlens.aviator;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Log;
import androidx.exifinterface.media.ExifInterface;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Grab {

    public static final String VER = "c1";

    public interface Progress { void onScanned(int done); }
    public interface QuickProgress { void onScanned(int done, int hits); }

    private static final int PAGE = 400;
    private static final int FWD_BUDGET = 800;
    private static final int MAX_DIM = 2560;
    private static final int MAX_THREADS = 3;
    private static final long MIN_BYTES = 2_000L;
    private static final long MAX_BYTES = 100_000_000L;

    private static final Uri COLL = Build.VERSION.SDK_INT >= 29
            ? MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            : MediaStore.Files.getContentUri("external");

    private static final String SEL_IMAGE =
            "(" + MediaStore.Files.FileColumns.MEDIA_TYPE + " = ? OR ("
                    + MediaStore.Files.FileColumns.MEDIA_TYPE + " = 0 AND "
                    + MediaStore.Files.FileColumns.MIME_TYPE + " LIKE 'image/%'))";

    private static final String[] SEL_ARGS = {
            String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE)
    };

    private static final AtomicBoolean busyFwd = new AtomicBoolean(false);
    private static final AtomicBoolean busyBack = new AtomicBoolean(false);

    private static final ThreadLocal<TextRecognizer> recLocal = new ThreadLocal<TextRecognizer>() {
        @Override protected TextRecognizer initialValue() {
            return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        }
    };

    private static final class Row {
        long id; Uri uri; long date; long size; int orient; String mime;
    }

    public static boolean hasPerm(Context c) {
        if (Build.VERSION.SDK_INT >= 34) {
            return c.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                    || c.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
        } else if (Build.VERSION.SDK_INT >= 33) {
            return c.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
        }
        return c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasFullPerm(Context c) {
        if (Build.VERSION.SDK_INT >= 33)
            return c.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
        return c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean isBusy() { return busyFwd.get() || busyBack.get(); }
    public static boolean isBusyBack() { return busyBack.get(); }

    private static int threadsFor() {
        int cores = Runtime.getRuntime().availableProcessors();
        long heap = Runtime.getRuntime().maxMemory() / (1024L * 1024L);
        int t = Math.min(Math.max(1, cores), MAX_THREADS);
        if (heap < 192) t = 1;
        else if (heap < 384) t = Math.min(t, 2);
        return Math.max(1, t);
    }

    public static Bitmap loadForPreview(Context c, Uri u) {
        try { return decode(c.getContentResolver(), u, 0); }
        catch (Exception e) { return null; }
    }

    public static int countVisible(Context c) {
        if (!hasPerm(c)) return 0;
        return query(c, Prefs.lastScan()).size();
    }

    public static int countAll(Context c) {
        if (!hasPerm(c)) return -1;
        try (Cursor cur = c.getContentResolver().query(
                COLL, new String[]{ MediaStore.Files.FileColumns._ID },
                SEL_IMAGE, SEL_ARGS, null)) {
            return cur == null ? -1 : cur.getCount();
        } catch (Exception e) { return -1; }
    }

    public static int run(Context ctx) { return run(ctx, null); }

    public static int run(Context ctx, Progress p) {
        int t = runForward(ctx, p);
        t += runBackward(ctx, null);
        return t;
    }

    private static void ensureAnchored(Context c) {
        if (Prefs.anchored()) return;
        long top = maxId(c);
        Prefs.setLastId(top);
        Prefs.setBackCursor(top + 1);
        Prefs.setAnchored();
    }

    private static long maxId(Context c) {
        try (Cursor cur = c.getContentResolver().query(COLL,
                new String[]{ MediaStore.Files.FileColumns._ID },
                SEL_IMAGE, SEL_ARGS, MediaStore.Files.FileColumns._ID + " DESC")) {
            return cur != null && cur.moveToFirst() ? cur.getLong(0) : 0L;
        } catch (Throwable t) { return 0L; }
    }

    public static int runForward(Context ctx, Progress p) {
        if (!hasPerm(ctx)) return 0;
        if (!busyFwd.compareAndSet(false, true)) return 0;

        ExecutorService ex = Executors.newFixedThreadPool(threadsFor());
        int total = 0;
        try {
            ensureAnchored(ctx);
            Prefs.setLastScan(System.currentTimeMillis() / 1000L);

            long sinceId = Prefs.lastId();
            int budget = FWD_BUDGET;
            while (budget > 0) {
                List<Row> page = queryNew(ctx, sinceId, PAGE);
                if (page.isEmpty()) break;
                total += drain(ctx, ex, page, budget, p, total);
                budget -= page.size();
                long max = sinceId;
                for (Row r : page) if (r.id > max) max = r.id;
                if (max <= sinceId) break;
                sinceId = max;
                Prefs.setLastId(sinceId);
            }
            return total;
        } finally {
            Prefs.flushSeen();
            ex.shutdown();
            busyFwd.set(false);
        }
    }

    public static int runBackward(Context ctx, Progress p) {
        if (!hasPerm(ctx)) return 0;
        if (!busyBack.compareAndSet(false, true)) return 0;

        ExecutorService ex = Executors.newFixedThreadPool(threadsFor());
        int total = 0;
        try {
            ensureAnchored(ctx);
            Prefs.setLastScan(System.currentTimeMillis() / 1000L);

            long cursor = Prefs.backCursor();
            if (cursor <= 0) { Prefs.setBackfillDone(true); return 0; }

            List<Row> page = queryBack(ctx, cursor, PAGE);
            if (page.isEmpty()) {
                int r = Prefs.bfRetry() + 1;
                Prefs.setBfRetry(r);
                if (r >= 3) Prefs.setBackfillDone(true);
                return 0;
            }
            Prefs.setBfRetry(0);

            total = drain(ctx, ex, page, Integer.MAX_VALUE, p, 0);

            long min = cursor;
            for (Row r : page) if (r.id < min) min = r.id;
            if (min >= cursor) min = cursor - 1;
            if (min <= 0) {
                Prefs.setBackfillDone(true);
            } else {
                Prefs.setBackCursor(min);
                Prefs.setDeepReached(page.get(page.size() - 1).date);
                Prefs.addBackfillCount(page.size());
            }
            return total;
        } finally {
            Prefs.flushSeen();
            ex.shutdown();
            busyBack.set(false);
        }
    }

    public static int quick(Context c, int limit, QuickProgress p, AtomicBoolean cancel) {
        if (!hasPerm(c)) return 0;
        if (!busyFwd.compareAndSet(false, true)) return 0;

        ExecutorService ex = Executors.newFixedThreadPool(threadsFor());
        int hits = 0;
        try {
            ensureAnchored(c);
            Prefs.setLastScan(System.currentTimeMillis() / 1000L);

            List<Row> page = queryNew(c, Prefs.lastId(), limit);
            if (page.isEmpty()) return 0;

            List<Future<Integer>> fs = new ArrayList<>();
            List<Long> ids = new ArrayList<>();

            for (Row r : page) {
                if (fs.size() >= limit) break;
                if (r.size > 0 && (r.size < MIN_BYTES || r.size > MAX_BYTES)) continue;
                if (r.mime != null && !r.mime.startsWith("image/")) continue;
                if (Prefs.seen(r.uri.toString())) continue;

                final Row row = r;
                ids.add(r.id);
                fs.add(ex.submit(() -> {
                    try {
                        boolean hit = handle(c, row.uri, row.orient);
                        Prefs.markSeen(row.uri.toString());
                        return hit ? 1 : 0;
                    } catch (Throwable t) {
                        Prefs.markSeen(row.uri.toString());
                        return 0;
                    }
                }));
            }

            int done = 0;
            boolean cancelled = false;
            for (int i = 0; i < fs.size(); i++) {
                try { hits += fs.get(i).get(); } catch (Exception ignored) { }
                done++;
                Prefs.setLastId(ids.get(i));
                if (p != null) p.onScanned(done, hits);
                if (cancel != null && cancel.get()) {
                    cancelled = true;
                    ex.shutdownNow();
                    break;
                }
            }
            if (!cancelled) {
                long through = Prefs.lastId();
                for (Row row : page) if (row.id > through) through = row.id;
                Prefs.setLastId(through);
            }
            Prefs.setLastRun(System.currentTimeMillis());
            return hits;
        } finally {
            Prefs.flushSeen();
            ex.shutdown();
            busyFwd.set(false);
        }
    }

    public static int quickAll(Context c, int limit, QuickProgress p, AtomicBoolean cancel) {
        if (!hasPerm(c)) return 0;
        if (!busyFwd.compareAndSet(false, true)) return 0;

        ExecutorService ex = Executors.newFixedThreadPool(threadsFor());
        int hits = 0;
        try {
            Prefs.setLastScan(System.currentTimeMillis() / 1000L);

            List<Row> page = queryBack(c, Long.MAX_VALUE, limit);
            if (page.isEmpty()) return 0;

            List<Future<Integer>> fs = new ArrayList<>();
            int submitted = 0;
            for (Row r : page) {
                if (submitted >= limit) break;
                if (r.size > 0 && (r.size < MIN_BYTES || r.size > MAX_BYTES)) continue;
                if (r.mime != null && !r.mime.startsWith("image/")) continue;
                submitted++;
                final Row row = r;
                fs.add(ex.submit(() -> {
                    try {
                        return handle(c, row.uri, row.orient) ? 1 : 0;
                    } catch (Throwable t) { return 0; }
                }));
            }

            int done = 0;
            for (int i = 0; i < fs.size(); i++) {
                try { hits += fs.get(i).get(); } catch (Exception ignored) { }
                done++;
                if (p != null) p.onScanned(done, hits);
                if (cancel != null && cancel.get()) {
                    ex.shutdownNow();
                    break;
                }
            }
            Prefs.setLastRun(System.currentTimeMillis());
            return hits;
        } finally {
            Prefs.flushSeen();
            ex.shutdown();
            busyFwd.set(false);
        }
    }

    private static int drain(Context ctx, ExecutorService ex, List<Row> rows, int budget) {
        return drain(ctx, ex, rows, budget, null, 0);
    }

    private static int drain(Context ctx, ExecutorService ex, List<Row> rows, int budget,
                             Progress p, int already) {
        if (budget <= 0) return 0;
        List<Future<Integer>> fs = new ArrayList<>();
        int submitted = 0;
        for (Row r : rows) {
            if (submitted >= budget) break;
            if (r.size > 0 && (r.size < MIN_BYTES || r.size > MAX_BYTES)) continue;
            if (r.mime != null && !r.mime.startsWith("image/")) continue;
            if (Prefs.seen(r.uri.toString())) continue;
            submitted++;
            final Row row = r;
            fs.add(ex.submit(() -> {
                try {
                    boolean hit = handle(ctx, row.uri, row.orient);
                    Prefs.markSeen(row.uri.toString());
                    return hit ? 1 : 0;
                } catch (Throwable t) {
                    Prefs.markSeen(row.uri.toString());
                    return 0;
                }
            }));
        }
        int done = 0;
        for (Future<Integer> f : fs) {
            try { done += f.get(); } catch (Exception ignored) {}
            if (p != null) p.onScanned(already + done);
        }
        Prefs.setLastRun(System.currentTimeMillis());
        return done;
    }

    public static void handlePublic(Context c, Uri u) {
        try {
            handle(c, u, 0);
            Prefs.setLastRun(System.currentTimeMillis());
        } catch (Throwable t) { Log.w("Grab", "picked", t); }
    }

    private static final String[] PROJ = {
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.ORIENTATION,
            MediaStore.Files.FileColumns.MIME_TYPE
    };

    private static List<Row> query(Context c, long since) {
        List<Row> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(COLL, PROJ,
                SEL_IMAGE + " AND " + MediaStore.Files.FileColumns.DATE_ADDED + " >= ?",
                concat(SEL_ARGS, String.valueOf(since)),
                MediaStore.Files.FileColumns.DATE_ADDED + " DESC")) {
            if (cur == null) return out;
            while (cur.moveToNext()) {
                Row r = read(cur);
                if (r.size < 12_000 || r.size > 14_000_000) continue;
                out.add(r);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static List<Row> queryNew(Context c, long sinceId, int limit) {
        List<Row> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(COLL, PROJ,
                SEL_IMAGE + " AND " + MediaStore.Files.FileColumns._ID + " > ?",
                concat(SEL_ARGS, String.valueOf(sinceId)),
                MediaStore.Files.FileColumns._ID + " ASC")) {
            if (cur == null) return out;
            while (cur.moveToNext() && out.size() < limit) out.add(read(cur));
        } catch (Throwable e) { Log.w("Grab", "queryNew failed", e); }
        return out;
    }

    private static List<Row> queryBack(Context c, long before, int limit) {
        List<Row> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(COLL, PROJ,
                SEL_IMAGE + " AND " + MediaStore.Files.FileColumns._ID + " < ?",
                concat(SEL_ARGS, String.valueOf(before)),
                MediaStore.Files.FileColumns._ID + " DESC")) {
            if (cur == null) return out;
            while (cur.moveToNext() && out.size() < limit) out.add(read(cur));
        } catch (Throwable e) { Log.w("Grab", "queryBack failed", e); }
        return out;
    }

    private static String[] concat(String[] base, String extra) {
        String[] out = Arrays.copyOf(base, base.length + 1);
        out[base.length] = extra;
        return out;
    }

    private static Row read(Cursor cur) {
        Row r = new Row();
        r.id = cur.getLong(0);
        r.uri = ContentUris.withAppendedId(COLL, r.id);
        r.date = cur.getLong(1);
        r.size = cur.getLong(2);
        r.orient = cur.isNull(3) ? 0 : cur.getInt(3);
        r.mime = cur.isNull(4) ? null : cur.getString(4);
        return r;
    }

    private static boolean handle(Context c, Uri uri, int orientDeg) throws Exception {
        Bitmap b = decode(c.getContentResolver(), uri, orientDeg);
        if (b == null) return false;
        try {
            Text t = Tasks.await(recLocal.get().process(InputImage.fromBitmap(b, 0)),
                    30, TimeUnit.SECONDS);
            Set<String> candidates = HashExtractor.extract(t.getText());
            for (String hash : candidates) Findings.add(c, hash, uri.toString());
            return !candidates.isEmpty();
        } finally {
            b.recycle();
        }
    }

    private static Bitmap rotate(Bitmap src, int deg) {
        Matrix m = new Matrix();
        m.postRotate(deg);
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    private static Bitmap decode(ContentResolver cr, Uri u, int orientHint) throws IOException {
        // Use image dimensions, not compressed file size, to select a sample
        // size. Screenshots can be large files or highly compressed files with
        // very different pixel dimensions; byte count is not a safe proxy.
        int sample = 1;
        int width = 0;
        int height = 0;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = open(cr, u)) {
            BitmapFactory.decodeStream(in, null, bounds);
            width = bounds.outWidth;
            height = bounds.outHeight;
        } catch (Throwable ignored) { }

        if (width > 0 && height > 0) {
            int longest = Math.max(width, height);
            while (longest / sample > MAX_DIM * 1.05f) sample *= 2;
        }

        Bitmap b = null;
        boolean imageDecoderUsed = false;
        try (InputStream in = open(cr, u)) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            b = BitmapFactory.decodeStream(in, null, options);
        } catch (Throwable ignored) { }

        // ImageDecoder is a fallback for formats BitmapFactory cannot decode.
        // Its decoder applies image orientation itself, so do not rotate twice.
        if (b == null && Build.VERSION.SDK_INT >= 28) {
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(cr, u);
                b = ImageDecoder.decodeBitmap(src, (dec, info, source) -> {
                    android.util.Size size = info.getSize();
                    int w = size.getWidth();
                    int h = size.getHeight();
                    int longest = Math.max(w, h);
                    if (longest > MAX_DIM) {
                        float scale = (float) MAX_DIM / (float) longest;
                        dec.setTargetSize(Math.max(1, Math.round(w * scale)),
                                Math.max(1, Math.round(h * scale)));
                    }
                    dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                imageDecoderUsed = b != null;
            } catch (Throwable ignored) { }
        }

        if (b == null) return null;

        if (!imageDecoderUsed) {
            int deg = orientHint != 0 ? orientHint : exifDegrees(cr, u);
            if (deg != 0) {
                Bitmap rot = rotate(b, deg);
                if (rot != b) b.recycle();
                b = rot;
            }
        }
        return b;
    }

    private static int exifDegrees(ContentResolver cr, Uri u) {
        try (InputStream in = open(cr, u)) {
            if (in == null) return 0;
            ExifInterface ex = new ExifInterface(in);
            int o = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);
            switch (o) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                case ExifInterface.ORIENTATION_TRANSPOSE: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180:
                case ExifInterface.ORIENTATION_FLIP_VERTICAL: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270:
                case ExifInterface.ORIENTATION_TRANSVERSE: return 270;
                default: return 0;
            }
        } catch (Throwable t) { return 0; }
    }

    private static InputStream open(ContentResolver cr, Uri u) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            try { return cr.openInputStream(MediaStore.setRequireOriginal(u)); }
            catch (Exception ignored) { }
        }
        return cr.openInputStream(u);
    }
}