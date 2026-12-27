package com.xdhycd.paperdict;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.view.View;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Formats 《现代汉语词典》第7版 definition strings into rich paper-book typography:
 * - Boxed POS tags (名/动/形/副...) matching the printed 7th edition's 凡例 5.3
 * - Soft tinted register tags (书/方/口/古/注意)
 * - Structured multi-sense paragraphs (❶ ❷ ❸...)
 * - Subtle pine-soot styling for example sentences (after ：) and hairlines for ｜
 * - Etymology footnotes ([英...], [梵...])
 * - Clickable cross-references (另见339页ē, 见860页【罗汉】, 同“啊”)
 */
public final class EntryFormatter {

    public interface OnCrossRefListener {
        void onCrossRef(String targetHw, int pageHint, String pinyinHint);
    }

    private static final Set<String> POS_TAGS = new HashSet<>(Arrays.asList(
            "名", "动", "形", "数", "量", "代", "副", "介", "连", "助", "叹", "拟声"
    ));

    // Sense markers ❶..⓴
    private static final Pattern SENSE_SPLIT_RE = Pattern.compile("(?=[❶❷❸❹❺❻❼❽❾❿⓫⓬⓭⓮⓯⓰⓱⓲⓳⓴])");
    // Tags 〈...〉
    private static final Pattern TAG_RE = Pattern.compile("〈([^〉]+)〉");
    // Etymology [...]
    private static final Pattern ETYM_RE = Pattern.compile("\\[[^\\]]+\\]");
    // Cross-references:
    // 1) 见860页【罗汉】 or 见【嘉宾】
    // 2) 另见339页ē (or ; 523页hē)
    // 3) 同“啊”
    private static final Pattern REF_BRACKET_RE = Pattern.compile("(?:另?见)?(\\d{1,4})页【([^】]+)】|见【([^】]+)】");
    private static final Pattern REF_PAGE_PY_RE = Pattern.compile("(\\d{1,4})页([•·a-zA-ZāáǎàōóǒòēéěèīíǐìūúǔùüǖǘǚǜêếềĀÁǍÀŌÓǑÒĒÉĚÈĪÍǏÌŪÚǓÙÜǕǗǙǛÊɡɑ\\u0300-\\u036f’'/-]+)");
    private static final Pattern REF_SAME_RE = Pattern.compile("同“([^”]+)”");

    /**
     * Authentic Commercial Press boxed part-of-speech stamp (方框词类标记) or soft style pill.
     */
    private static final class EditorialTagSpan extends ReplacementSpan {
        private final String label;
        private final boolean isBoxedPos;
        private final int textColor;
        private final int borderColor;
        private final int bgColor;
        private final float padH;
        private final float padV;
        private final float marginR;
        private final float strokeW;
        private final float radius;

        EditorialTagSpan(Context ctx, String label, boolean isBoxedPos, PaperTheme theme) {
            this.label = label;
            this.isBoxedPos = isBoxedPos;
            this.padH = PaperTheme.dp(ctx, isBoxedPos ? 4.0f : 5.0f);
            this.padV = PaperTheme.dp(ctx, 1.5f);
            this.marginR = PaperTheme.dp(ctx, 4.5f);
            this.strokeW = PaperTheme.dp(ctx, 0.9f);
            this.radius = PaperTheme.dp(ctx, isBoxedPos ? 2.0f : 3.5f);

            if (isBoxedPos) {
                this.textColor = theme.accent;
                this.borderColor = theme.accent;
                this.bgColor = theme.accentSoft;
            } else {
                this.textColor = theme.styleTagInk;
                this.borderColor = theme.ruleStrong;
                this.bgColor = theme.styleTagBg;
            }
        }

        private float measureLabel(Paint paint) {
            Paint p = new Paint(paint);
            p.setTextSize(paint.getTextSize() * 0.76f);
            p.setTypeface(Typeface.SANS_SERIF);
            return p.measureText(label);
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return Math.round(measureLabel(paint) + padH * 2 + marginR);
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, Paint paint) {
            Paint tagPaint = new Paint(paint);
            tagPaint.setAntiAlias(true);
            tagPaint.setTextSize(paint.getTextSize() * 0.76f);
            tagPaint.setTypeface(Typeface.SANS_SERIF);

            float tw = tagPaint.measureText(label);
            Paint.FontMetrics fm = paint.getFontMetrics();
            Paint.FontMetrics tfm = tagPaint.getFontMetrics();

            float centerY = y + (fm.ascent + fm.descent) * 0.5f;
            float boxH = (tfm.descent - tfm.ascent) + padV * 2;
            float boxTop = centerY - boxH * 0.5f;
            float boxBottom = centerY + boxH * 0.5f;
            RectF rect = new RectF(x, boxTop, x + tw + padH * 2, boxBottom);

            Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bgPaint.setStyle(Paint.Style.FILL);
            bgPaint.setColor(bgColor);
            canvas.drawRoundRect(rect, radius, radius, bgPaint);

            if (isBoxedPos) {
                Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setStrokeWidth(strokeW);
                strokePaint.setColor(borderColor);
                canvas.drawRoundRect(rect, radius, radius, strokePaint);
            }

            tagPaint.setColor(textColor);
            float textY = centerY - (tfm.ascent + tfm.descent) * 0.5f;
            canvas.drawText(label, x + padH, textY, tagPaint);
        }
    }

    public static CharSequence formatDefinition(
            Context ctx,
            DictEntry entry,
            PaperTheme theme,
            OnCrossRefListener refListener) {

        SpannableStringBuilder out = new SpannableStringBuilder();
        if (!entry.hasDef || entry.body == null || entry.body.isEmpty()) {
            int s = out.length();
            out.append("该词条为《现代汉语词典》第7版新增收录词头，开源项目 CNMan/XDHYCD7th 释义尚在社区校订补录中。");
            out.setSpan(new ForegroundColorSpan(theme.inkMuted), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return out;
        }

        // Split multi-sense paragraphs cleanly while keeping any lead-in tags before ❶ on the first line
        String body = entry.body.trim();
        String[] parts = SENSE_SPLIT_RE.split(body);

        for (int i = 0; i < parts.length; i++) {
            String part = parts[i].trim();
            if (part.isEmpty()) continue;

            // If part[0] is just global tags like "〈方〉〈名〉" before ❶, render them as header line
            if (out.length() > 0) {
                boolean prevWasOnlyTags = (i == 1 && parts[0].trim().matches("^(〈[^〉]+〉|\\([^)]*\\)|（[^）]*）|\\s)+$"));
                out.append(prevWasOnlyTags ? "\n" : "\n\n");
            }
            appendStyledParagraph(ctx, out, part, entry.cleanHw, theme, refListener);
        }

        return out;
    }

    private static void appendStyledParagraph(
            Context ctx,
            SpannableStringBuilder sb,
            String para,
            String selfHw,
            PaperTheme theme,
            OnCrossRefListener refListener) {

        int baseStart = sb.length();

        // Separate trailing "另见..." note cleanly if present at the end of a long paragraph
        int lingJianIdx = para.indexOf("另见");
        String mainText = para;
        String trailingRef = null;
        if (lingJianIdx > 12) {
            mainText = para.substring(0, lingJianIdx).trim();
            trailingRef = para.substring(lingJianIdx).trim();
        }

        // Split by "‖" (special dictionary note divider)
        int noteIdx = mainText.indexOf("‖");
        String core = noteIdx > 0 ? mainText.substring(0, noteIdx).trim() : mainText;
        String specialNote = noteIdx > 0 ? mainText.substring(noteIdx + 1).trim() : null;

        appendSegmentWithTagsAndExamples(ctx, sb, core, selfHw, theme, refListener);

        if (specialNote != null && !specialNote.isEmpty()) {
            sb.append("\n");
            int ns = sb.length();
            sb.append("注  ");
            sb.setSpan(new ForegroundColorSpan(theme.accent), ns, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), ns, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int bs = sb.length();
            appendSegmentWithTagsAndExamples(ctx, sb, specialNote, selfHw, theme, refListener);
            sb.setSpan(new ForegroundColorSpan(theme.inkSecondary), bs, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new RelativeSizeSpan(0.93f), bs, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        if (trailingRef != null && !trailingRef.isEmpty()) {
            sb.append("\n");
            int rs = sb.length();
            appendSegmentWithTagsAndExamples(ctx, sb, trailingRef, selfHw, theme, refListener);
            sb.setSpan(new ForegroundColorSpan(theme.inkSecondary), rs, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new RelativeSizeSpan(0.92f), rs, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        // Make leading sense number ❶..⓴ vermilion bold
        if (sb.length() > baseStart) {
            char first = sb.charAt(baseStart);
            if (first >= '❶' && first <= '⓴') {
                sb.setSpan(new ForegroundColorSpan(theme.accent), baseStart, baseStart + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(1.06f), baseStart, baseStart + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                // Add slight breathing space after sense circle
                if (sb.length() > baseStart + 1 && sb.charAt(baseStart + 1) != ' ') {
                    sb.insert(baseStart + 1, " ");
                }
            }
        }
    }

    private static void appendSegmentWithTagsAndExamples(
            Context ctx,
            SpannableStringBuilder sb,
            String text,
            String selfHw,
            PaperTheme theme,
            OnCrossRefListener refListener) {

        int startOffset = sb.length();
        sb.append(text);

        // 1. Style example clause after Chinese colon "：" (up to next period or [etymology])
        int colonIdx = text.indexOf('：');
        if (colonIdx >= 0 && colonIdx + 1 < text.length()) {
            int exEnd = text.length();
            int brk = text.indexOf('[', colonIdx);
            if (brk > colonIdx) exEnd = brk;
            int exStartAbs = startOffset + colonIdx + 1;
            int exEndAbs = startOffset + exEnd;
            sb.setSpan(new ForegroundColorSpan(theme.exampleInk), exStartAbs, exEndAbs, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            // Softly style "｜" separators and "～" placeholders inside examples
            for (int i = colonIdx + 1; i < exEnd; i++) {
                char c = text.charAt(i);
                if (c == '｜' || c == '|') {
                    sb.setSpan(new ForegroundColorSpan(theme.ruleStrong),
                            startOffset + i, startOffset + i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if (c == '～' || c == '~') {
                    sb.setSpan(new ForegroundColorSpan(theme.accent),
                            startOffset + i, startOffset + i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }

        // 2. Style sub-sense numbers ①②③...
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '①' && c <= '⑳') {
                sb.setSpan(new ForegroundColorSpan(theme.accent),
                        startOffset + i, startOffset + i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        // 3. Etymology brackets [英...] [梵...]
        Matcher em = ETYM_RE.matcher(text);
        while (em.find()) {
            int s = startOffset + em.start();
            int e = startOffset + em.end();
            sb.setSpan(new ForegroundColorSpan(theme.inkMuted), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new RelativeSizeSpan(0.88f), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        // 4. Replace 〈名〉〈动〉〈书〉... with authentic boxed POS stamps / style pills
        Matcher tm = TAG_RE.matcher(text);
        while (tm.find()) {
            String tag = tm.group(1);
            boolean isPos = POS_TAGS.contains(tag);
            sb.setSpan(
                    new EditorialTagSpan(ctx, tag, isPos, theme),
                    startOffset + tm.start(),
                    startOffset + tm.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        // 5. Clickable Cross-References
        if (refListener != null) {
            // a) 见860页【罗汉】 / 见【嘉宾】
            Matcher rm1 = REF_BRACKET_RE.matcher(text);
            while (rm1.find()) {
                final int pg = rm1.group(1) != null ? Integer.parseInt(rm1.group(1)) : -1;
                final String target = rm1.group(2) != null ? rm1.group(2) : rm1.group(3);
                attachRefSpan(sb, startOffset + rm1.start(), startOffset + rm1.end(), theme,
                        () -> refListener.onCrossRef(target, pg, null));
            }

            // b) 339页ē (in 另见339页ē)
            Matcher rm2 = REF_PAGE_PY_RE.matcher(text);
            while (rm2.find()) {
                final int pg = Integer.parseInt(rm2.group(1));
                final String py = rm2.group(2);
                attachRefSpan(sb, startOffset + rm2.start(), startOffset + rm2.end(), theme,
                        () -> refListener.onCrossRef(selfHw, pg, py));
            }

            // c) 同“啊”
            Matcher rm3 = REF_SAME_RE.matcher(text);
            while (rm3.find()) {
                final String target = rm3.group(1);
                attachRefSpan(sb, startOffset + rm3.start(), startOffset + rm3.end(), theme,
                        () -> refListener.onCrossRef(target, -1, null));
            }
        }
    }

    private static void attachRefSpan(
            SpannableStringBuilder sb, int start, int end, PaperTheme theme, Runnable action) {
        sb.setSpan(new ClickableSpan() {
            @Override
            public void onClick(View widget) {
                action.run();
            }

            @Override
            public void updateDrawState(TextPaint ds) {
                ds.setColor(theme.accent);
                ds.setUnderlineText(true);
            }
        }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
