package com.chenxiray.xfsearch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Searcher {
    public static final class Result {
        public final Question q;
        public final double score;
        public final double confidence;

        public Result(Question q, double score, double confidence) {
            this.q = q;
            this.score = score;
            this.confidence = confidence;
        }
    }

    private static final class Pair {
        final double stemScore;
        public final Question q;

        Pair(double stemScore, Question q) {
            this.stemScore = stemScore;
            this.q = q;
        }
    }

    private static Map<String, List<Question>> exactMap = Collections.emptyMap();

    private Searcher() {}

    public static synchronized void prepare(List<Question> bank) {
        Map<String, List<Question>> map = new HashMap<>();
        for (Question q : bank) {
            if (q.stemNorm == null || q.stemNorm.isEmpty()) continue;
            List<Question> list = map.get(q.stemNorm);
            if (list == null) {
                list = new ArrayList<>();
                map.put(q.stemNorm, list);
            }
            list.add(q);
        }
        exactMap = map;
    }

    public static List<Result> search(List<Question> bank, String stem, List<String> options, int limit) {
        String qn = TextUtil.key(TextUtil.stripPh(stem));
        List<String> qopts = new ArrayList<>();
        for (String o : options) {
            String k = TextUtil.key(TextUtil.stripPh(o));
            if (!k.isEmpty()) qopts.add(k);
        }
        if (qn.isEmpty() && qopts.isEmpty()) return Collections.emptyList();

        List<Question> exact = qn.isEmpty() ? null : exactMap.get(qn);
        if (exact != null && !exact.isEmpty()) {
            List<Result> fast = new ArrayList<>(exact.size());
            for (Question q : exact) {
                double total = 115;
                if (!qopts.isEmpty()) total += optionScore(qopts, q);
                double max = qopts.isEmpty() ? 100.0 : 150.0;
                fast.add(new Result(q, total, Math.min(100.0, 100.0 * total / max)));
            }
            Collections.sort(fast, (a, b) -> Double.compare(b.score, a.score));
            if (fast.size() > limit) return new ArrayList<>(fast.subList(0, limit));
            return fast;
        }

        int[] qtri = TextUtil.triHashes(qn);
        Set<Integer> qset = TextUtil.toSet(qtri);

        List<Pair> first = new ArrayList<>(bank.size());
        for (Question q : bank) {
            double ss;
            String cs = q.stemNorm == null ? "" : q.stemNorm;
            if (!qn.isEmpty() && qn.equals(cs)) {
                ss = 100;
            } else if (!qn.isEmpty() && (cs.contains(qn) || qn.contains(cs))) {
                int min = Math.min(qn.length(), cs.length());
                int max = Math.max(1, Math.max(qn.length(), cs.length()));
                ss = 65 + 20.0 * min / max;
            } else {
                ss = 55 * TextUtil.containment(q.stemTri, qset) + 10 * TextUtil.jaccard(q.stemTri, qset);
            }
            first.add(new Pair(ss, q));
        }
        Collections.sort(first, (a, b) -> Double.compare(b.stemScore, a.stemScore));

        int take;
        if (qopts.isEmpty()) take = Math.min(400, first.size());
        else if (qn.isEmpty()) take = first.size();
        else take = Math.min(2000, first.size());

        List<Result> scored = new ArrayList<>();
        for (int i = 0; i < take; i++) {
            Pair p = first.get(i);
            double total = p.stemScore;
            if (!qopts.isEmpty()) total += optionScore(qopts, p.q);
            if (!qn.isEmpty()) total += 15 * TextUtil.dice(qn, p.q.stemNorm);
            double max = qopts.isEmpty() ? 100.0 : 150.0;
            double conf = Math.min(100.0, 100.0 * total / max);
            scored.add(new Result(p.q, total, conf));
        }
        Collections.sort(scored, (a, b) -> Double.compare(b.score, a.score));
        if (scored.size() > limit) return new ArrayList<>(scored.subList(0, limit));
        return scored;
    }

    private static double optionScore(List<String> qopts, Question q) {
        List<String> copts = q.optionsNorm;
        if (copts == null || copts.isEmpty()) return 0;
        double sum = 0;
        for (String qo : qopts) {
            double best = 0;
            for (String co : copts) {
                double s = TextUtil.optSim(qo, co);
                if (s > best) best = s;
                if (best >= 1) break;
            }
            sum += best;
        }
        double score = 35.0 * sum / qopts.size();
        Set<String> a = new HashSet<>(qopts);
        Set<String> b = new HashSet<>(copts);
        if (a.equals(b)) score += 15;
        return score;
    }
}
