package com.xdhycd.paperdict;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Custom minimalist paper-book UI building blocks:
 * - Editorial double-rule dividers (书眉双线)
 * - Vermilion book-spine accent lines
 * - Interactive A-Z printed dictionary thumb-index strip (书口音序索引条)
 */
public final class PaperViews {

    public static View hairline(Context ctx, PaperTheme theme) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, PaperTheme.dpInt(ctx, 0.7f))));
        v.setBackgroundColor(theme.rule);
        return v;
    }

    /**
     * Classic Chinese book running-header double rule (上粗下细双书眉线).
     */
    public static LinearLayout editorialDoubleRule(Context ctx, PaperTheme theme) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        View top = new View(ctx);
        top.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(2, PaperTheme.dpInt(ctx, 1.4f))));
        top.setBackgroundColor(theme.ruleStrong);
        box.addView(top);

        View gap = new View(ctx);
        gap.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                PaperTheme.dpInt(ctx, 2.0f)));
        box.addView(gap);

        View bottom = new View(ctx);
        bottom.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, PaperTheme.dpInt(ctx, 0.6f))));
        bottom.setBackgroundColor(theme.rule);
        box.addView(bottom);

        return box;
    }

    /**
     * Small vermilion seal-style label badge (e.g. 每日一词 / 第7版).
     */
    public static TextView sealBadge(Context ctx, String text, PaperTheme theme) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(11f);
        tv.setTextColor(theme.accent);
        tv.setTypeface(theme.uiTypeface(), Typeface.BOLD);
        tv.setLetterSpacing(0.08f);
        int ph = PaperTheme.dpInt(ctx, 7);
        int pv = PaperTheme.dpInt(ctx, 2.5f);
        tv.setPadding(ph, pv, ph, pv);

        GradientDrawable gd = new GradientDrawable();
        gd.setColor(theme.accentSoft);
        gd.setCornerRadius(PaperTheme.dp(ctx, 3f));
        gd.setStroke(Math.max(1, PaperTheme.dpInt(ctx, 0.8f)), theme.accent);
        tv.setBackground(gd);
        return tv;
    }

    public static TextView sectionHeader(Context ctx, String title, String rightMeta, PaperTheme theme) {
        TextView tv = new TextView(ctx);
        tv.setText(rightMeta == null || rightMeta.isEmpty() ? title : title + "  ·  " + rightMeta);
        tv.setTextSize(12.5f);
        tv.setTextColor(theme.inkMuted);
        tv.setTypeface(theme.uiTypeface(), Typeface.BOLD);
        tv.setLetterSpacing(0.06f);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        return tv;
    }

    /**
     * Right-edge printed dictionary thumb-index strip (A..Z excluding I, U, V for Mandarin Pinyin).
     */
    public static final class AlphabetThumbBar extends View {
        public static final String[] PINYIN_LETTERS = {
                "A", "B", "C", "D", "E", "F", "G", "H", "J", "K", "L",
                "M", "N", "O", "P", "Q", "R", "S", "T", "W", "X", "Y", "Z"
        };

        public interface OnLetterSelectedListener {
            void onLetterSelected(String letter);
        }

        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private PaperTheme theme;
        private int selectedIndex = 0;
        private OnLetterSelectedListener listener;

        public AlphabetThumbBar(Context ctx, PaperTheme theme) {
            super(ctx);
            this.theme = theme;
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.SANS_SERIF);
            textPaint.setTextSize(PaperTheme.dp(ctx, 11f));
        }

        public void setTheme(PaperTheme theme) {
            this.theme = theme;
            invalidate();
        }

        public void setOnLetterSelectedListener(OnLetterSelectedListener l) {
            this.listener = l;
        }

        public void setSelectedLetter(String letter) {
            for (int i = 0; i < PINYIN_LETTERS.length; i++) {
                if (PINYIN_LETTERS[i].equalsIgnoreCase(letter)) {
                    selectedIndex = i;
                    invalidate();
                    return;
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float padV = PaperTheme.dp(getContext(), 6f);
            float usableH = h - padV * 2;
            float step = usableH / PINYIN_LETTERS.length;
            float cx = w * 0.5f;
            float r = Math.min(w * 0.40f, step * 0.44f);
            Paint.FontMetrics fm = textPaint.getFontMetrics();

            for (int i = 0; i < PINYIN_LETTERS.length; i++) {
                float cy = padV + step * (i + 0.5f);
                if (i == selectedIndex) {
                    activeBgPaint.setColor(theme.accent);
                    canvas.drawCircle(cx, cy, r, activeBgPaint);
                    textPaint.setColor(0xFFFDFBF7);
                    textPaint.setFakeBoldText(true);
                } else {
                    textPaint.setColor(theme.inkSecondary);
                    textPaint.setFakeBoldText(false);
                }
                float ty = cy - (fm.ascent + fm.descent) * 0.5f;
                canvas.drawText(PINYIN_LETTERS[i], cx, ty, textPaint);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getAction();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                float padV = PaperTheme.dp(getContext(), 6f);
                float usableH = Math.max(1f, getHeight() - padV * 2);
                int idx = (int) ((event.getY() - padV) / usableH * PINYIN_LETTERS.length);
                idx = Math.max(0, Math.min(PINYIN_LETTERS.length - 1, idx));
                if (idx != selectedIndex) {
                    selectedIndex = idx;
                    invalidate();
                    if (listener != null) {
                        listener.onLetterSelected(PINYIN_LETTERS[idx]);
                    }
                } else if (action == MotionEvent.ACTION_DOWN && listener != null) {
                    listener.onLetterSelected(PINYIN_LETTERS[idx]);
                }
                return true;
            }
            return super.onTouchEvent(event);
        }
    }
}
