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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;

public final class Db {
    static final int DB_VERSION = 3;

    private static final String[] REQUIRED_COLUMNS = {
            "id", "bankId", "bankName", "type", "stem", "options", "answer", "recommended",
            "reviewStatus", "images", "repoAnswers", "sources", "reviewNotes", "stemNorm",
            "optionsNorm"
    };

    // 已发布的内置题库哈希。用于 3.4.4 首次启动区分“旧内置库”和“用户导入库”。
    private static final Set<String> KNOWN_BUILTIN_SHAS = new HashSet<>(Arrays.asList(
            "aba93faddc83a66b5587de2dc29c71dc5356427811c7507bb515a7b9ab50d193" // v3.4.3
    ));

    private Db() {}

    public static List<Question> load(Context ctx) {
        ensureLatestAsset(ctx);
        File file = new File(ctx.getFilesDir(), "search.db");
        List<Question> list = readAll(file);
        if (!list.isEmpty()) return list;
        if (!"imported".equals(bankSource(ctx)) && restoreAsset(ctx)) {
            return readAll(file);
        }
        return list;
    }

    private static List<Question> readAll(File file) {
        List<Question> out = new ArrayList<>();
        try {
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

    static long parseBankVersion(String line) {
        if (line == null) return 0;
        String[] p = line.trim().split("\\s+");
        if (p.length < 2) return 0;
        try {
            return Long.parseLong(p[0]);
        } catch (Exception e) {
            return 0;
        }
    }

    static boolean needsAssetCopy(boolean fileExists, long fileLength,
                                  long installedVersion, long assetVersion, String source) {
        if (!fileExists) return true;
        if ("imported".equals(source)) return false;
        if (fileLength < 1_000_000) return true;
        return assetVersion > installedVersion;
    }

    static boolean isKnownBuiltinSha(String sha) {
        return sha != null && KNOWN_BUILTIN_SHAS.contains(sha);
    }

    static boolean canInstallRemote(String source) {
        return !"imported".equals(source);
    }

    private static String[] assetMeta(Context ctx) {
        try (InputStream in = ctx.getAssets().open("bank_version.txt")) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[256];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            String line = new String(out.toByteArray(),
                    java.nio.charset.StandardCharsets.UTF_8).trim();
            String[] p = line.split("\\s+");
            if (p.length >= 3) return new String[]{p[0], p[1], p[2]};
            if (p.length == 2) return new String[]{"0", p[0], p[1]};
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    static long assetBankVersion(Context ctx) {
        String[] meta = assetMeta(ctx);
        return meta == null ? 0 : parseBankVersion(meta[0]);
    }

    static long installedBankVersion(Context ctx) {
        return ctx.getSharedPreferences("xf", Context.MODE_PRIVATE)
                .getLong("bank_version", 0);
    }

    static String bankSource(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences("xf", Context.MODE_PRIVATE);
        String source = sp.getString("bank_source", "");
        if (source.isEmpty() && "imported".equals(sp.getString("bank_asset_id", ""))) {
            return "imported";
        }
        return source;
    }

    static String bankSha(Context ctx) {
        return ctx.getSharedPreferences("xf", Context.MODE_PRIVATE)
                .getString("bank_sha", "");
    }

    private static synchronized void ensureLatestAsset(Context ctx) {
        File file = new File(ctx.getFilesDir(), "search.db");
        SharedPreferences sp = ctx.getSharedPreferences("xf", Context.MODE_PRIVATE);
        String source = sp.getString("bank_source", "");
        if (source.isEmpty() && "imported".equals(sp.getString("bank_asset_id", ""))) {
            source = "imported";
            sp.edit().putString("bank_source", source).apply();
        }
        String[] meta = assetMeta(ctx);
        long installed = sp.getLong("bank_version", 0);

        // 3.4.3 及更早版本不写来源标记。若本地已有库且不是已知的内置库哈希，
        // 保守地视为用户自定义题库，避免升级时静默覆盖。
        if (meta != null && source.isEmpty() && installed == 0
                && file.exists() && file.length() >= 1_000_000) {
            String localSha = BankUpdater.sha256(file);
            if (!isKnownBuiltinSha(localSha)) {
                source = "imported";
                sp.edit().putString("bank_source", source).apply();
            }
        }

        boolean need;
        if (meta == null) {
            if ("imported".equals(source) && file.exists()) {
                need = false;
            } else {
                need = !file.exists() || file.length() < 1_000_000
                        || sp.getInt("db_version", 0) != DB_VERSION;
            }
        } else {
            need = needsAssetCopy(file.exists(), file.length(), installed,
                    parseBankVersion(meta[0]), source);
        }
        if (!need) return;
        try {
            copy(ctx, file);
        } catch (Exception e) {
            e.printStackTrace();
            return;
        }
        SharedPreferences.Editor ed = sp.edit()
                .putString("bank_source", "asset")
                .putInt("db_version", DB_VERSION);
        if (meta != null) {
            ed.putLong("bank_version", parseBankVersion(meta[0]))
                    .putString("bank_sha", meta[1]);
        }
        ed.apply();
    }

    private static void copy(Context ctx, File dst) throws Exception {
        File tmp = new File(dst.getPath() + ".tmp");
        InputStream in;
        try {
            in = new GZIPInputStream(ctx.getAssets().open("search.db.gz"));
        } catch (Exception e) {
            // AGP 会把 assets/*.gz 解压并在 APK 中去掉 .gz 后缀，这里是生产主路径。
            in = ctx.getAssets().open("search.db");
        }
        try (InputStream src = in; FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = src.read(buf)) > 0) out.write(buf, 0, n);
        }
        try {
            backupIfPresent(dst);
        } catch (Exception ignored) {
        }
        new File(dst.getPath() + "-wal").delete();
        new File(dst.getPath() + "-shm").delete();
        if (dst.exists() && !dst.delete()) throw new Exception("cannot replace db");
        if (!tmp.renameTo(dst)) throw new Exception("cannot move db");
    }

    static void backupIfPresent(File dst) throws IOException {
        if (!dst.exists() || dst.length() == 0) return;
        copyFile(dst, new File(dst.getPath() + ".bak"));
    }

    static boolean hasRequiredColumns(Set<String> cols) {
        for (String c : REQUIRED_COLUMNS) {
            if (!cols.contains(c)) return false;
        }
        return true;
    }

    public static boolean validateDatabase(File file) {
        return validateDatabase(file, -1);
    }

    public static boolean validateDatabase(File file, int expectedCount) {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(
                file.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
            Set<String> cols = new HashSet<>();
            Cursor p = db.rawQuery("PRAGMA table_info(q)", null);
            while (p.moveToNext()) cols.add(p.getString(1));
            p.close();
            if (!hasRequiredColumns(cols)) return false;
            Cursor c = db.rawQuery("SELECT count(*) FROM q", null);
            boolean ok = c.moveToFirst()
                    && (expectedCount <= 0 || c.getInt(0) == expectedCount);
            c.close();
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    public static synchronized boolean replaceDatabase(Context ctx, File source) {
        return installDatabase(ctx, source, "imported", 0);
    }

    public static synchronized boolean installRemoteDatabase(Context ctx, File source,
                                                              long version, String sha) {
        if (!canInstallRemote(bankSource(ctx))) return false;
        return installDatabase(ctx, source, "remote", version);
    }

    public static synchronized boolean restoreAsset(Context ctx) {
        File dst = new File(ctx.getFilesDir(), "search.db");
        try {
            copy(ctx, dst);
        } catch (Exception e) {
            return false;
        }
        String[] meta = assetMeta(ctx);
        SharedPreferences.Editor ed = ctx.getSharedPreferences("xf", Context.MODE_PRIVATE)
                .edit()
                .putString("bank_source", "asset")
                .putInt("db_version", DB_VERSION);
        if (meta != null) {
            ed.putLong("bank_version", parseBankVersion(meta[0]))
                    .putString("bank_sha", meta[1]);
        }
        ed.apply();
        return true;
    }

    private static boolean installDatabase(Context ctx, File source, String sourceTag,
                                           long version) {
        File tmp = null;
        try {
            File dst = new File(ctx.getFilesDir(), "search.db");
            tmp = File.createTempFile("search.db.install-", ".tmp", ctx.getFilesDir());
            copyFile(source, tmp);
            if (!validateDatabase(tmp, -1)) return false;
            try {
                backupIfPresent(dst);
            } catch (Exception ignored) {
            }
            new File(dst.getPath() + "-wal").delete();
            new File(dst.getPath() + "-shm").delete();
            if (dst.exists() && !dst.delete()) return false;
            if (!tmp.renameTo(dst)) return false;
            String installedSha = BankUpdater.sha256(dst);
            ctx.getSharedPreferences("xf", Context.MODE_PRIVATE).edit()
                    .putString("bank_source", sourceTag)
                    .putLong("bank_version", version)
                    .putString("bank_sha", installedSha)
                    .putInt("db_version", DB_VERSION)
                    .apply();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (tmp != null && tmp.exists()) tmp.delete();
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
