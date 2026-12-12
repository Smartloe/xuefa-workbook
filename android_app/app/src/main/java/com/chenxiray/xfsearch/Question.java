package com.chenxiray.xfsearch;

import java.util.ArrayList;
import java.util.List;

public final class Question {
    public final int id;
    public final int bankId;
    public final String bankName;
    public final String type;
    public final String stem;
    public final List<String> options;
    public final String answer;
    public final String recommended;
    public final String reviewStatus;
    public final List<String> images;
    public final List<String> repoAnswers;
    public final List<String> sources;
    public final List<String> reviewNotes;
    public final String stemNorm;
    public final List<String> optionsNorm;
    public final int[] stemTri;
    public final List<int[]> optTri;

    public Question(int id, int bankId, String bankName, String type, String stem,
             List<String> options, String answer, String recommended, String reviewStatus,
             List<String> images, List<String> repoAnswers, List<String> sources,
             List<String> reviewNotes, String stemNorm, List<String> optionsNorm) {
        this.id = id;
        this.bankId = bankId;
        this.bankName = bankName;
        this.type = type;
        this.stem = stem;
        this.options = options;
        this.answer = answer;
        this.recommended = recommended;
        this.reviewStatus = reviewStatus;
        this.images = images;
        this.repoAnswers = repoAnswers;
        this.sources = sources;
        this.reviewNotes = reviewNotes;
        this.stemNorm = stemNorm;
        this.optionsNorm = optionsNorm;
        this.stemTri = TextUtil.triHashes(stemNorm);
        List<int[]> tris = new ArrayList<>(optionsNorm.size());
        for (String o : optionsNorm) tris.add(TextUtil.triHashes(o));
        this.optTri = tris;
    }
}
