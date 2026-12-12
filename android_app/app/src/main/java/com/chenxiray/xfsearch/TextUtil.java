package com.chenxiray.xfsearch;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class TextUtil {
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern SPACE_RULE = Pattern.compile("(?<![a-zA-Z0-9]) | (?![a-zA-Z0-9])");
    private static final Pattern PH = Pattern.compile("\\$\\{[^}]+\\}");
    private static final String TRIM = "。.?!！？";

    private TextUtil() {}

    public static String key(String text) {
        if (text == null) return "";
        String s = Normalizer.normalize(text, Normalizer.Form.NFKC).trim().replace("、", ",");
        s = SPACES.matcher(s).replaceAll(" ");
        s = SPACE_RULE.matcher(s).replaceAll("");
        int end = s.length();
        while (end > 0 && TRIM.indexOf(s.charAt(end - 1)) >= 0) end--;
        return s.substring(0, end);
    }

    public static String optionKey(String text) {
        String s = key(text);
        switch (s) {
            case "对":
            case "√":
            case "✓":
                return "正确";
            case "错":
            case "×":
            case "✗":
                return "错误";
            default:
                return s;
        }
    }

    public static String sha256Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(text.getBytes(StandardCharsets.UTF_8));
            char[] hex = "0123456789abcdef".toCharArray();
            char[] out = new char[d.length * 2];
            for (int i = 0; i < d.length; i++) {
                int v = d[i] & 0xff;
                out[i * 2] = hex[v >>> 4];
                out[i * 2 + 1] = hex[v & 0x0f];
            }
            return new String(out);
        } catch (Exception e) {
            return "";
        }
    }

    public static String stripPh(String text) {
        if (text == null) return "";
        return SPACES.matcher(PH.matcher(text).replaceAll("")).replaceAll(" ").trim();
    }

    public static int[] triHashes(String s) {
        if (s == null || s.isEmpty()) return new int[0];
        if (s.length() < 3) return new int[]{s.hashCode()};
        int[] out = new int[s.length() - 2];
        for (int i = 0; i < out.length; i++) out[i] = s.substring(i, i + 3).hashCode();
        return out;
    }

    public static Set<Integer> toSet(int[] a) {
        Set<Integer> s = new HashSet<>(Math.max(4, a.length * 2));
        for (int x : a) s.add(x);
        return s;
    }

    /** 查询 trigram 在候选中的覆盖率。 */
    public static double containment(int[] candidate, Set<Integer> query) {
        if (query.isEmpty() || candidate.length == 0) return 0;
        int hit = 0;
        for (int x : candidate) if (query.contains(x)) hit++;
        return (double) hit / query.size();
    }

    public static double jaccard(int[] candidate, Set<Integer> query) {
        if (query.isEmpty() && candidate.length == 0) return 0;
        int hit = 0;
        for (int x : candidate) if (query.contains(x)) hit++;
        int union = query.size() + candidate.length - hit;
        return union <= 0 ? 0 : (double) hit / union;
    }

    public static double dice(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 1;
        Set<String> sa = grams(a), sb = grams(b);
        int hit = 0;
        for (String x : sa) if (sb.contains(x)) hit++;
        return 2.0 * hit / (sa.size() + sb.size());
    }

    private static Set<String> grams(String s) {
        Set<String> set = new HashSet<>();
        if (s.length() <= 2) {
            set.add(s);
            return set;
        }
        for (int i = 0; i < s.length() - 1; i++) set.add(s.substring(i, i + 2));
        return set;
    }

    public static double optSim(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 1;
        if (a.contains(b) || b.contains(a)) return 1;
        Set<Character> ca = chars(a), cb = chars(b);
        int hit = 0;
        for (Character c : ca) if (cb.contains(c)) hit++;
        double charContain = (double) hit / Math.max(1, Math.min(ca.size(), cb.size()));
        int[] ta = triHashes(a), tb = triHashes(b);
        Set<Integer> sb = toSet(tb);
        int triHit = 0;
        for (int x : ta) if (sb.contains(x)) triHit++;
        double triContain = ta.length == 0 ? 0 : (double) triHit / ta.length;
        return Math.max(triContain, 0.9 * charContain);
    }

    private static Set<Character> chars(String s) {
        Set<Character> set = new HashSet<>();
        for (int i = 0; i < s.length(); i++) set.add(s.charAt(i));
        return set;
    }

    public static final class Mapped {
        public final String letter;
        public final String text;

        public Mapped(String letter, String text) {
            this.letter = letter;
            this.text = text;
        }
    }

    public static List<Mapped> mapAnswer(String ans, List<String> srcOpts, List<String> dstOpts) {
        List<Mapped> out = new ArrayList<>();
        String up = ans == null ? "" : ans.toUpperCase(Locale.ROOT).replace(" ", "");
        for (int i = 0; i < up.length(); i++) {
            char c = up.charAt(i);
            if (c < 'A' || c > 'F') continue;
            int idx = c - 'A';
            String txt = idx < srcOpts.size() ? srcOpts.get(idx) : "";
            if (dstOpts != null && !dstOpts.isEmpty() && !txt.isEmpty()) {
                int best = 0;
                double bestScore = -1;
                String nt = key(stripPh(txt));
                for (int j = 0; j < dstOpts.size(); j++) {
                    double s = optSim(nt, key(stripPh(dstOpts.get(j))));
                    if (s > bestScore) {
                        bestScore = s;
                        best = j;
                    }
                }
                out.add(new Mapped(String.valueOf((char) ('A' + best)), dstOpts.get(best)));
            } else {
                out.add(new Mapped(String.valueOf(c), txt));
            }
        }
        if (out.isEmpty() && ("正确".equals(ans) || "错误".equals(ans))) {
            int idx = "正确".equals(ans) ? 0 : 1;
            String txt = idx < srcOpts.size() ? srcOpts.get(idx) : ans;
            out.add(new Mapped(idx == 0 ? "A" : "B", txt));
        }
        Collections.sort(out, (x, y) -> x.letter.compareTo(y.letter));
        return out;
    }

    public static String fmtAnswer(List<Mapped> mapped) {
        StringBuilder sb = new StringBuilder();
        for (Mapped m : mapped) {
            if (sb.length() > 0) sb.append("；");
            sb.append(m.letter);
            if (m.text != null && !m.text.isEmpty()) sb.append("、").append(m.text);
        }
        return sb.toString();
    }
}
