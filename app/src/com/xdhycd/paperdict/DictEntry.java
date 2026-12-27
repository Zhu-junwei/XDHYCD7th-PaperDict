package com.xdhycd.paperdict;

public final class DictEntry {
    public final int id;
    public final String headword;
    public final String cleanHw;
    public final String homograph;
    public final String traditional;
    public final String pinyin;
    public final String pinyinPlain;
    public final String letter;
    public final String syllable;
    public final int page;
    public final int section; // 0 = main, 1 = western letters
    public final boolean isSingle;
    public final boolean hasDef;
    public final String posSummary;
    public final String body;

    public DictEntry(
            int id, String headword, String cleanHw, String homograph,
            String traditional, String pinyin, String pinyinPlain,
            String letter, String syllable, int page, int section,
            boolean isSingle, boolean hasDef, String posSummary, String body) {
        this.id = id;
        this.headword = headword;
        this.cleanHw = cleanHw;
        this.homograph = homograph;
        this.traditional = traditional;
        this.pinyin = pinyin;
        this.pinyinPlain = pinyinPlain;
        this.letter = letter;
        this.syllable = syllable;
        this.page = page;
        this.section = section;
        this.isSingle = isSingle;
        this.hasDef = hasDef;
        this.posSummary = posSummary;
        this.body = body;
    }

    public String displayPreview() {
        if (!hasDef || body == null || body.isEmpty()) {
            return "第7版新增词条 · 开源社区待补录释义";
        }
        String s = body;
        if (s.length() > 70) {
            s = s.substring(0, 70) + "…";
        }
        return s;
    }

    public String pageLabel() {
        return "P." + page;
    }

    public String plainCopyText() {
        StringBuilder sb = new StringBuilder();
        sb.append("【").append(headword).append("】");
        if (!homograph.isEmpty()) sb.append(homograph);
        if (!traditional.isEmpty()) sb.append("（").append(traditional).append("）");
        if (!pinyin.isEmpty()) sb.append(" ").append(pinyin);
        sb.append("\n");
        if (hasDef && !body.isEmpty()) {
            sb.append(body);
        } else {
            sb.append("（第7版新增词条，开源项目释义待补录）");
        }
        sb.append("\n——《现代汉语词典》第7版 第").append(page).append("页");
        return sb.toString();
    }
}
