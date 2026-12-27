package com.xdhycd.paperdict;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Paper-book reader for 《现代汉语词典》第7版 frontmatter:
 * 第7版说明, 凡例, 历版前言与说明, 编纂与审订名录, 开源项目说明.
 */
public final class FrontmatterActivity extends Activity {
    public static final String EXTRA_CHAPTER = "chapter_idx";

    private static final class Chapter {
        final String title;
        final String subtitle;
        final String content;

        Chapter(String title, String subtitle, String content) {
            this.title = title;
            this.subtitle = subtitle;
            this.content = content;
        }
    }

    private PaperTheme theme;
    private final List<Chapter> chapters = new ArrayList<>();
    private int currentIdx = 0;

    private LinearLayout chipRow;
    private TextView titleTv;
    private TextView subtitleTv;
    private TextView contentTv;
    private ScrollView scrollView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        theme = PaperTheme.load(this);
        theme.applySystemBars(this);

        currentIdx = getIntent().getIntExtra(EXTRA_CHAPTER, 0);
        loadChapters();
        if (currentIdx < 0 || currentIdx >= chapters.size()) currentIdx = 0;

        buildUi();
        renderChapter(currentIdx);
    }

    private void loadChapters() {
        try (InputStream is = getAssets().open("frontmatter.json");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            JSONArray arr = new JSONArray(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                chapters.add(new Chapter(
                        o.optString("title"),
                        o.optString("subtitle"),
                        o.optString("content")));
            }
        } catch (Exception e) {
            chapters.add(new Chapter("辞书说明", "现代汉语词典第7版", "加载卷首文档失败：" + e.getMessage()));
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bg);

        // Top running header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int hPad = PaperTheme.dpInt(this, 16);
        header.setPadding(PaperTheme.dpInt(this, 8), PaperTheme.dpInt(this, 10), hPad, PaperTheme.dpInt(this, 10));

        ImageView backBtn = new ImageView(this);
        backBtn.setImageResource(R.drawable.ic_back);
        backBtn.setColorFilter(theme.ink);
        int btnSz = PaperTheme.dpInt(this, 40);
        int btnPad = PaperTheme.dpInt(this, 9);
        backBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(btnSz, btnSz));
        backBtn.setBackground(theme.listItemRipple());
        backBtn.setOnClickListener(v -> finish());
        header.addView(backBtn);

        TextView headerTitle = new TextView(this);
        headerTitle.setText("《现代汉语词典》第7版 · 卷首");
        headerTitle.setTextSize(15f);
        headerTitle.setTextColor(theme.ink);
        headerTitle.setTypeface(theme.headTypeface(), Typeface.BOLD);
        LinearLayout.LayoutParams htLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        htLp.leftMargin = PaperTheme.dpInt(this, 6);
        headerTitle.setLayoutParams(htLp);
        header.addView(headerTitle);

        root.addView(header);

        // Editorial double rule
        LinearLayout ruleWrap = new LinearLayout(this);
        ruleWrap.setPadding(hPad, 0, hPad, 0);
        ruleWrap.addView(PaperViews.editorialDoubleRule(this, theme));
        root.addView(ruleWrap);

        // Horizontal chapter chips
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(hPad, PaperTheme.dpInt(this, 12), hPad, PaperTheme.dpInt(this, 10));
        hsv.addView(chipRow);
        root.addView(hsv);

        root.addView(PaperViews.hairline(this, theme));

        // Scrollable reading pane
        scrollView = new ScrollView(this);
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        scrollView.setFillViewport(true);

        LinearLayout pageBody = new LinearLayout(this);
        pageBody.setOrientation(LinearLayout.VERTICAL);
        pageBody.setPadding(
                PaperTheme.dpInt(this, 22),
                PaperTheme.dpInt(this, 22),
                PaperTheme.dpInt(this, 22),
                PaperTheme.dpInt(this, 44));

        titleTv = new TextView(this);
        titleTv.setTextSize(24f);
        titleTv.setTextColor(theme.ink);
        titleTv.setTypeface(theme.headTypeface(), Typeface.BOLD);
        pageBody.addView(titleTv);

        subtitleTv = new TextView(this);
        subtitleTv.setTextSize(13f);
        subtitleTv.setTextColor(theme.accent);
        subtitleTv.setTypeface(theme.uiTypeface());
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = PaperTheme.dpInt(this, 6);
        subLp.bottomMargin = PaperTheme.dpInt(this, 18);
        subtitleTv.setLayoutParams(subLp);
        pageBody.addView(subtitleTv);

        pageBody.addView(PaperViews.hairline(this, theme));

        contentTv = new TextView(this);
        contentTv.setTextSize(theme.bodyTextSp);
        contentTv.setTextColor(theme.ink);
        contentTv.setTypeface(theme.bodyTypeface());
        contentTv.setLineSpacing(0f, 1.56f);
        contentTv.setTextIsSelectable(true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = PaperTheme.dpInt(this, 18);
        contentTv.setLayoutParams(cLp);
        pageBody.addView(contentTv);

        scrollView.addView(pageBody);
        root.addView(scrollView);

        setContentView(root);
    }

    private void renderChapter(int idx) {
        currentIdx = idx;
        chipRow.removeAllViews();
        for (int i = 0; i < chapters.size(); i++) {
            final int pos = i;
            boolean active = (i == idx);
            TextView chip = new TextView(this);
            chip.setText(chapters.get(i).title);
            chip.setTextSize(13f);
            chip.setTextColor(active ? 0xFFFDFBF7 : theme.inkSecondary);
            chip.setTypeface(theme.uiTypeface(), active ? Typeface.BOLD : Typeface.NORMAL);
            chip.setBackground(theme.subtlePill(this, active));
            chip.setPadding(
                    PaperTheme.dpInt(this, 14), PaperTheme.dpInt(this, 6),
                    PaperTheme.dpInt(this, 14), PaperTheme.dpInt(this, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = PaperTheme.dpInt(this, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> renderChapter(pos));
            chipRow.addView(chip);
        }

        Chapter ch = chapters.get(idx);
        titleTv.setText(ch.title);
        subtitleTv.setText(ch.subtitle);
        contentTv.setText(ch.content);
        scrollView.scrollTo(0, 0);
    }
}
