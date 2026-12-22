package tn.family.healthpapers;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The SQLite database and the photo folder. Everything lives in the app's private storage. */
final class Store extends SQLiteOpenHelper {
    static final String DB = "records.db";
    static final int VERSION = 1;
    private static final String PHOTO = "[A-Za-z0-9_-]{1,60}\\.jpg";
    private final Context ctx;

    Store(Context c) {
        super(c, DB, null, VERSION);
        ctx = c;
        setWriteAheadLoggingEnabled(false);
    }

    @Override public void onConfigure(SQLiteDatabase db) { db.setForeignKeyConstraintsEnabled(true); }

    @Override public void onCreate(SQLiteDatabase db) {
        try (InputStream in = ctx.getAssets().open("schema.sql")) {
            for (String s : new String(readAll(in), StandardCharsets.UTF_8).split(";"))
                if (!s.trim().isEmpty()) db.execSQL(s);
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copy(in, out);
        return out.toByteArray();
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }

    synchronized String query(String sql, String args) throws JSONException {
        JSONArray a = new JSONArray(args), rows = new JSONArray();
        String[] v = new String[a.length()];
        for (int i = 0; i < v.length; i++) v[i] = a.getString(i);
        try (Cursor c = getReadableDatabase().rawQuery(sql, v)) {
            while (c.moveToNext()) {
                JSONObject o = new JSONObject();
                for (int i = 0; i < c.getColumnCount(); i++) {
                    Object x;
                    switch (c.getType(i)) {
                        case Cursor.FIELD_TYPE_NULL: x = JSONObject.NULL; break;
                        case Cursor.FIELD_TYPE_INTEGER: x = c.getLong(i); break;
                        case Cursor.FIELD_TYPE_FLOAT: x = c.getDouble(i); break;
                        default: x = c.getString(i);
                    }
                    o.put(c.getColumnName(i), x);
                }
                rows.put(o);
            }
        }
        return rows.toString();
    }

    /** Runs [[sql,[args]],...] as one all-or-nothing change. "$id" in args is the id of the last inserted "parent" row. */
    synchronized void batch(String json) throws JSONException {
        JSONArray all = new JSONArray(json);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long parent = 0;
            for (int i = 0; i < all.length(); i++) {
                JSONArray one = all.getJSONArray(i), a = one.getJSONArray(1);
                Object[] v = new Object[a.length()];
                for (int k = 0; k < v.length; k++) {
                    Object x = a.isNull(k) ? null : a.get(k);
                    v[k] = "$id".equals(x) ? (Object) parent : x;
                }
                db.execSQL(one.getString(0), v);
                if (one.optBoolean(2)) {
                    try (Cursor c = db.rawQuery("SELECT last_insert_rowid()", null)) { c.moveToFirst(); parent = c.getLong(0); }
                }
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    /** True when nothing was entered yet. */
    synchronized boolean empty() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT (SELECT count(*) FROM patient) + (SELECT count(*) FROM papers)", null)) {
            return c.moveToFirst() && c.getLong(0) == 0;
        }
    }

    File photos() {
        File d = new File(ctx.getFilesDir(), "photos");
        d.mkdirs();
        return d;
    }

    File photo(String name) {
        if (name == null || !name.matches(PHOTO)) throw new IllegalArgumentException("photo name");
        return new File(photos(), name);
    }

    synchronized void export(OutputStream to) throws IOException {
        close();
        try (ZipOutputStream z = new ZipOutputStream(to)) {
            add(z, "records.db", ctx.getDatabasePath(DB));
            File[] fs = photos().listFiles();
            if (fs != null) for (File f : fs) if (f.getName().matches(PHOTO)) add(z, "photos/" + f.getName(), f);
        }
    }

    private static void add(ZipOutputStream z, String name, File f) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        try (InputStream in = new FileInputStream(f)) { copy(in, z); }
        z.closeEntry();
    }

    /** Replaces everything with a saved copy. The old records stay in place until the new ones are complete and checked. */
    synchronized void restore(InputStream from) throws IOException {
        File tmp = new File(ctx.getCacheDir(), "restore"), pics = new File(tmp, "photos"), db = new File(tmp, DB);
        wipe(tmp);
        pics.mkdirs();
        try (ZipInputStream z = new ZipInputStream(from)) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                File out = n.equals("records.db") ? db
                        : n.startsWith("photos/") && n.substring(7).matches(PHOTO) ? new File(pics, n.substring(7)) : null;
                if (out != null) try (OutputStream o = new FileOutputStream(out)) { copy(z, o); }
            }
        }
        if (!db.exists()) throw new IOException("not a records file");
        try (SQLiteDatabase t = SQLiteDatabase.openDatabase(db.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
            if (t.getVersion() != VERSION || !t.isDatabaseIntegrityOk()) throw new IOException("records file is damaged or too new");
            try (Cursor c = t.rawQuery("SELECT count(*) FROM results", null)) { c.moveToFirst(); }
        } catch (RuntimeException e) { throw new IOException("not a records file", e); }
        close();
        File live = ctx.getDatabasePath(DB), old = new File(live.getPath() + ".old"), oldPics = new File(ctx.getFilesDir(), "photos.old");
        live.getParentFile().mkdirs();
        old.delete();
        wipe(oldPics);
        if (live.exists() && !live.renameTo(old)) throw new IOException("could not keep the old records");
        photos().renameTo(oldPics);
        File now = new File(ctx.getFilesDir(), "photos");
        try {
            try (InputStream in = new FileInputStream(db); OutputStream o = new FileOutputStream(live)) { copy(in, o); }
            new File(live.getPath() + "-journal").delete();
            if (!pics.renameTo(now)) throw new IOException("could not move the photos");
        } catch (IOException e) {
            live.delete();
            old.renameTo(live);
            wipe(now);
            oldPics.renameTo(now);
            throw e;
        }
        old.delete();
        wipe(oldPics);
        wipe(tmp);
    }

    static void wipe(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) wipe(x);
        f.delete();
    }
}
