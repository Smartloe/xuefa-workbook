package com.chenxiray.xfsearch;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.zip.GZIPInputStream;

public final class BankUpdater {
    public static final class BankInfo {
        public final long version;
        public final int count;
        public final String dbUrl;
        public final String mirrorUrl;
        public final String sha256;
        public final String notes;

        BankInfo(long version, int count, String dbUrl, String mirrorUrl,
                 String sha256, String notes) {
            this.version = version;
            this.count = count;
            this.dbUrl = dbUrl;
            this.mirrorUrl = mirrorUrl;
            this.sha256 = sha256;
            this.notes = notes;
        }
    }

    public interface DbVerifier {
        boolean verify(File db, int expectedCount);
    }

    private BankUpdater() {}

    public static BankInfo parseBankJson(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        long version = o.optLong("bankVersion", 0);
        String dbUrl = o.optString("dbUrl", "").trim();
        String sha = o.optString("sha256", "").trim();
        if (version <= 0 || dbUrl.isEmpty() || sha.isEmpty()) {
            throw new IllegalArgumentException("invalid bank.json");
        }
        return new BankInfo(version, o.optInt("count", 0), dbUrl,
                o.optString("mirrorUrl", "").trim(), sha, o.optString("notes", ""));
    }

    public static String fetch(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "xf-workbook");
        conn.setRequestProperty("Cache-Control", "no-cache");
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code > 299) throw new IOException("HTTP " + code);
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16 * 1024];
                int n;
                int total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > 256 * 1024) throw new IOException("bank.json too large");
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }

    public static BankInfo fetchBankInfo(String... urls) {
        for (String url : urls) {
            if (url == null || url.isEmpty()) continue;
            try {
                return parseBankJson(fetch(url));
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    public static boolean isNewer(BankInfo info, long installedVersion,
                                  long assetVersion, String source) {
        if (info == null) return false;
        if ("imported".equals(source)) return false;
        return info.version > Math.max(installedVersion, assetVersion);
    }

    public static boolean isHttpsUrl(String url) {
        return url != null && url.regionMatches(true, 0, "https://", 0, 8);
    }

    public static String sha256(File file) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(file)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            char[] hex = new char[digest.length * 2];
            final char[] digits = "0123456789abcdef".toCharArray();
            for (int i = 0; i < digest.length; i++) {
                int v = digest[i] & 0xff;
                hex[i * 2] = digits[v >>> 4];
                hex[i * 2 + 1] = digits[v & 0x0f];
            }
            return new String(hex);
        } catch (Exception e) {
            return "";
        }
    }

    public static File download(String url, File dst, long maxBytes) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null) parent.mkdirs();
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "xf-workbook");
        conn.setRequestProperty("Cache-Control", "no-cache");
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code > 299) throw new IOException("HTTP " + code);
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                long total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) throw new IOException("download too large");
                    out.write(buf, 0, n);
                }
            }
            return dst;
        } catch (IOException e) {
            dst.delete();
            throw e;
        } finally {
            conn.disconnect();
        }
    }

    public static File prepareDatabase(File gz, String expectedSha, int expectedCount,
                                       DbVerifier verifier) throws IOException {
        return prepareDatabase(gz, expectedSha, expectedCount, verifier,
                100L * 1024 * 1024);
    }

    public static File prepareDatabase(File gz, String expectedSha, int expectedCount,
                                       DbVerifier verifier, long maxBytes) throws IOException {
        if (expectedSha != null && !expectedSha.isEmpty()
                && !expectedSha.equalsIgnoreCase(sha256(gz))) {
            throw new IOException("sha256 mismatch");
        }
        File db = new File(gz.getPath() + ".db");
        try (InputStream in = new GZIPInputStream(new FileInputStream(gz));
             FileOutputStream out = new FileOutputStream(db)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxBytes) throw new IOException("database too large");
                out.write(buf, 0, n);
            }
        } catch (IOException e) {
            db.delete();
            throw e;
        }
        if (verifier != null && !verifier.verify(db, expectedCount)) {
            db.delete();
            throw new IOException("database validation failed");
        }
        return db;
    }
}
