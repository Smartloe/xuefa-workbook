package com.chenxiray.xfsearch;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

public final class RepoIndex {
    private static final int VERSION = 1;
    private final SQLiteDatabase db;

    public static final class Source {
        public final String label;
        public final String url;

        Source(String label, String url) {
            this.label = label;
            this.url = url;
        }
    }

    public static final class Hit {
        public final String matchType;
        public final List<String> answers;
        public final List<Source> sources;
        public final boolean needsImage;
        public final String reviewNote;

        Hit(String matchType, List<String> answers, List<Source> sources,
            boolean needsImage, String reviewNote) {
            this.matchType = matchType;
            this.answers = answers;
            this.sources = sources;
            this.needsImage = needsImage;
            this.reviewNote = reviewNote;
        }
    }

    private RepoIndex(SQLiteDatabase db) {
        this.db = db;
    }

    public static RepoIndex open(Context ctx) {
        try {
            File file = new File(ctx.getFilesDir(), "repo_index.db");
            SharedPreferences sp = ctx.getSharedPreferences("xf", Context.MODE_PRIVATE);
            if (!file.exists() || file.length() < 100_000
                    || sp.getInt("repo_version", 0) != VERSION) {
                copy(ctx, file);
                sp.edit().putInt("repo_version", VERSION).apply();
            }
            return new RepoIndex(SQLiteDatabase.openDatabase(
                    file.getPath(), null, SQLiteDatabase.OPEN_READONLY));
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public List<Hit> lookup(String stem, List<String> options) {
        if (db == null) return Collections.emptyList();
        String stemNorm = TextUtil.key(TextUtil.stripPh(stem));
        if (stemNorm.isEmpty()) return Collections.emptyList();
        String stemHash = TextUtil.sha256Hex(stemNorm);

        Map<String, String> qopts = new LinkedHashMap<>();
        for (int i = 0; i < options.size(); i++) {
            String o = TextUtil.optionKey(TextUtil.stripPh(options.get(i)));
            if (!o.isEmpty()) {
                qopts.put(String.valueOf((char) ('A' + i)), TextUtil.sha256Hex(o));
            }
        }

        Cursor c = db.rawQuery(
                "SELECT option_sha256,answers,needs_image,sources,review FROM repo WHERE stem_sha256=?",
                new String[]{stemHash});
        List<Hit> hits = new ArrayList<>();
        while (c.moveToNext()) {
            Map<String, String> ropts = parseMap(c.getString(0));
            String type;
            if (qopts.isEmpty()) {
                type = "stem";
            } else if (ropts.equals(qopts)) {
                type = "exact";
            } else if (sameValues(ropts, qopts)) {
                type = "option-set";
            } else {
                type = "stem";
            }
            List<String> answers = parseAnswers(c.getString(1));
            if (!"stem".equals(type)) answers = mapAnswers(answers, ropts, qopts);
            hits.add(new Hit(
                    type, answers, parseSources(c.getString(3)),
                    c.getInt(2) != 0, parseReview(c.getString(4))));
        }
        c.close();
        hits.sort((a, b) -> rank(a.matchType) - rank(b.matchType));
        return hits;
    }

    public void close() {
        try {
            db.close();
        } catch (Exception ignored) {
        }
    }

    private static int rank(String type) {
        if ("exact".equals(type)) return 0;
        if ("option-set".equals(type)) return 1;
        return 2;
    }

    private static List<String> mapAnswers(List<String> answers, Map<String, String> ropts,
                                           Map<String, String> qopts) {
        Map<String, String> hashToQuery = new HashMap<>();
        for (Map.Entry<String, String> e : qopts.entrySet()) {
            hashToQuery.put(e.getValue(), e.getKey());
        }
        Set<String> out = new LinkedHashSet<>();
        for (String ans : answers) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < ans.length(); i++) {
                String letter = String.valueOf(ans.charAt(i)).toUpperCase();
                String hash = ropts.get(letter);
                String mapped = hash == null ? null : hashToQuery.get(hash);
                sb.append(mapped == null ? letter : mapped);
            }
            out.add(sb.toString());
        }
        return new ArrayList<>(out);
    }

    private static boolean sameValues(Map<String, String> a, Map<String, String> b) {
        if (a.size() != b.size()) return false;
        List<String> av = new ArrayList<>(a.values());
        List<String> bv = new ArrayList<>(b.values());
        Collections.sort(av);
        Collections.sort(bv);
        return av.equals(bv);
    }

    private static Map<String, String> parseMap(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(json);
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                out.put(k, o.optString(k, ""));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static List<String> parseAnswers(String json) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                Object v = a.opt(i);
                if (v instanceof JSONArray) {
                    JSONArray inner = (JSONArray) v;
                    StringBuilder sb = new StringBuilder();
                    for (int j = 0; j < inner.length(); j++) {
                        if (sb.length() > 0) sb.append('/');
                        sb.append(inner.optString(j, ""));
                    }
                    if (sb.length() > 0) out.add(sb.toString());
                } else if (v != null) {
                    String s = String.valueOf(v);
                    if (!s.isEmpty()) out.add(s);
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static List<Source> parseSources(String json) {
        List<Source> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                out.add(new Source(o.optString("label", ""), o.optString("url", "")));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static String parseReview(String json) {
        if (json == null || json.isEmpty()) return "";
        try {
            return new JSONObject(json).optString("note", "");
        } catch (Exception e) {
            return "";
        }
    }

    private static void copy(Context ctx, File dst) throws Exception {
        File tmp = new File(dst.getPath() + ".tmp");
        InputStream in;
        try {
            in = new GZIPInputStream(ctx.getAssets().open("repo_index.db.gz"));
        } catch (Exception e) {
            in = ctx.getAssets().open("repo_index.db");
        }
        try (InputStream src = in; FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = src.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (dst.exists() && !dst.delete()) throw new Exception("cannot replace repo index");
        if (!tmp.renameTo(dst)) throw new Exception("cannot move repo index");
    }
}
