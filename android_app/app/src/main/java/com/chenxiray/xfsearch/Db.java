package com.chenxiray.xfsearch;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.zip.GZIPInputStream;
import java.util.List;

public final class Db {
    private static final int DB_VERSION = 2;

    private Db() {}

    public static List<Question> load(Context ctx) {
        List<Question> out = new ArrayList<>();
        try {
            File file = new File(ctx.getFilesDir(), "search.db");
            SharedPreferences sp = ctx.getSharedPreferences("xf", Context.MODE_PRIVATE);
            if (!file.exists() || file.length() < 1_000_000 || sp.getInt("db_version", 0) != DB_VERSION) {
                copy(ctx, file);
                sp.edit().putInt("db_version", DB_VERSION).apply();
            }
            SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null,
                    SQLiteDatabase.OPEN_READONLY);
            Cursor c = db.rawQuery("SELECT id,bankId,bankName,type,stem,options,answer,recommended," +
                    "reviewStatus,images,repoAnswers,sources,reviewNotes,stemNorm,optionsNorm FROM q", null);
            while (c.moveToNext()) {
                out.add(new Question(
                        c.getInt(0), c.getInt(1), c.getString(2), c.getString(3), c.getString(4),
                        arr(c.getString(5)), c.getString(6), c.getString(7), c.getString(8),
                        arr(c.getString(9)), arr(c.getString(10)), arr(c.getString(11)),
                        arr(c.getString(12)), c.getString(13), arr(c.getString(14))));
            }
            c.close();
            db.close();
        } catch (Exception e) {
            e.printStackTrace();
        }
        return out;
    }

    private static void copy(Context ctx, File dst) throws Exception {
        File tmp = new File(dst.getPath() + ".tmp");
        InputStream in;
        try {
            in = new GZIPInputStream(ctx.getAssets().open("search.db.gz"));
        } catch (Exception e) {
            in = ctx.getAssets().open("search.db");
        }
        try (InputStream src = in; FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = src.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (dst.exists() && !dst.delete()) throw new Exception("cannot replace db");
        if (!tmp.renameTo(dst)) throw new Exception("cannot move db");
    }

    public static boolean validateDatabase(File file) {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(
                file.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
            Cursor c = db.rawQuery("SELECT count(*) FROM q", null);
            boolean ok = c.moveToFirst() && c.getInt(0) >= 0;
            c.close();
            if (ok) {
                Cursor p = db.rawQuery("PRAGMA table_info(q)", null);
                ok = p.getCount() >= 15;
                p.close();
            }
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean replaceDatabase(Context ctx, File source) {
        try {
            File dst = new File(ctx.getFilesDir(), "search.db");
            File tmp = new File(dst.getPath() + ".import");
            copyFile(source, tmp);
            if (dst.exists() && !dst.delete()) return false;
            new File(dst.getPath() + "-wal").delete();
            new File(dst.getPath() + "-shm").delete();
            if (!tmp.renameTo(dst)) return false;
            ctx.getSharedPreferences("xf", Context.MODE_PRIVATE)
                    .edit().putInt("db_version", DB_VERSION).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private static List<String> arr(String json) {
        List<String> list = new ArrayList<>();
        if (json == null || json.isEmpty()) return list;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) list.add(a.optString(i, ""));
        } catch (Exception ignored) {
        }
        return list;
    }
}
