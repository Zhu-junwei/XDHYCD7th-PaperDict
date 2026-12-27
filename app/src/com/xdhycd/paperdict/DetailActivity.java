package com.xdhycd.paperdict;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimalist paper-book dictionary entry reader:
 * - Running book header (书眉) with exact printed page folio & editorial double rule
 * - Serif headword with vermilion spine bar, traditional/variant forms, pinyin + TTS audio
 * - Boxed POS stamps, structured multi-sense paragraphs, pine-soot examples, clickable cross-refs
 * - Homograph switcher, constituent character tiles, related compounds, and Prev/Next entry flip
 */
public final class DetailActivity extends Activity {
    public static final String EXTRA_ENTRY_ID = "entry_id";

    private PaperTheme theme;
    private DictRepository repo;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Deque<Integer> navStack = new ArrayDeque<>();

    private DictEntry currentEntry;
    private boolean isBookmarked = false;

    private VoicePlayer voicePlayer;
    private TextView ttsLabelTv;
    private ImageView ttsIconIv;

    // Views
    private TextView folioHeaderTv;
    private ImageView bookmarkBtn;
    private ScrollView scrollView;
    private LinearLayout contentContainer;
    private TextView prevBtn;
    private TextView footerPageTv;
    private TextView nextBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        theme = PaperTheme.load(this);
        theme.applySystemBars(this);
        repo = DictRepository.get(this);

        voicePlayer = new VoicePlayer(this);
        voicePlayer.setOnStateListener(speaking -> {
            if (ttsLabelTv != null) {
                ttsLabelTv.setText(speaking ? "朗读中…" : "朗读");
                ttsLabelTv.setTextColor(speaking ? theme.accent : theme.inkSecondary);
            }
            if (ttsIconIv != null) {
                ttsIconIv.setColorFilter(speaking ? theme.accent : theme.inkSecondary);
            }
        });
        buildUi();

        int entryId = getIntent().getIntExtra(EXTRA_ENTRY_ID, -1);
        if (entryId > 0) {
            loadEntry(entryId, false);
        } else {
            finish();
        }
    }

    private void speakCurrent() {
        if (currentEntry == null || voicePlayer == null) return;
        voicePlayer.speak(currentEntry.cleanHw);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        bg.shutdownNow();
        if (voicePlayer != null) {
            voicePlayer.release();
        }
    }

    @Override
    public void onBackPressed() {
        if (!navStack.isEmpty()) {
            int prevId = navStack.pop();
            loadEntry(prevId, false);
            return;
        }
        super.onBackPressed();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bg);

        // 1. Running Header (书眉)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        int hPad = PaperTheme.dpInt(this, 18);
        topBar.setPadding(PaperTheme.dpInt(this, 8), PaperTheme.dpInt(this, 10), PaperTheme.dpInt(this, 10), PaperTheme.dpInt(this, 10));

        ImageView backBtn = makeIconBtn(R.drawable.ic_back, theme.ink, v -> onBackPressed());
        topBar.addView(backBtn);

        folioHeaderTv = new TextView(this);
        folioHeaderTv.setText("《现代汉语词典》第7版");
        folioHeaderTv.setTextSize(13f);
        folioHeaderTv.setTextColor(theme.inkSecondary);
        folioHeaderTv.setTypeface(theme.headTypeface());
        folioHeaderTv.setGravity(Gravity.CENTER);
        folioHeaderTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(folioHeaderTv);

        ImageView copyBtn = makeIconBtn(R.drawable.ic_copy, theme.inkSecondary, v -> copyCurrent());
        topBar.addView(copyBtn);

        bookmarkBtn = makeIconBtn(R.drawable.ic_bookmark, theme.inkSecondary, v -> toggleBookmark());
        topBar.addView(bookmarkBtn);

        root.addView(topBar);

        // Editorial double rule under header
        LinearLayout ruleWrap = new LinearLayout(this);
        ruleWrap.setPadding(hPad, 0, hPad, 0);
        ruleWrap.addView(PaperViews.editorialDoubleRule(this, theme));
        root.addView(ruleWrap);

        // 2. Scrollable paper content
        scrollView = new ScrollView(this);
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        scrollView.setFillViewport(true);

        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setPadding(
                PaperTheme.dpInt(this, 22),
                PaperTheme.dpInt(this, 20),
                PaperTheme.dpInt(this, 22),
                PaperTheme.dpInt(this, 36));
        scrollView.addView(contentContainer);
        root.addView(scrollView);

        // 3. Bottom Paper-Flip Footer Bar (上一条 | 第 X 页 | 下一条)
        root.addView(PaperViews.hairline(this, theme));

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setBackgroundColor(theme.navBg);
        footer.setPadding(PaperTheme.dpInt(this, 14), PaperTheme.dpInt(this, 10),
                PaperTheme.dpInt(this, 14), PaperTheme.dpInt(this, 12));

        prevBtn = makeFooterFlipBtn("← 上一条", v -> flipAdjacent(false));
        footer.addView(prevBtn);

        footerPageTv = new TextView(this);
        footerPageTv.setTextSize(12f);
        footerPageTv.setTextColor(theme.inkMuted);
        footerPageTv.setTypeface(Typeface.MONOSPACE);
        footerPageTv.setGravity(Gravity.CENTER);
        footerPageTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(footerPageTv);

        nextBtn = makeFooterFlipBtn("下一条 →", v -> flipAdjacent(true));
        footer.addView(nextBtn);

        root.addView(footer);
        setContentView(root);
    }

    private ImageView makeIconBtn(int resId, int tint, View.OnClickListener listener) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setColorFilter(tint);
        int sz = PaperTheme.dpInt(this, 40);
        int pad = PaperTheme.dpInt(this, 9);
        iv.setPadding(pad, pad, pad, pad);
        iv.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        iv.setBackground(theme.listItemRipple());
        iv.setOnClickListener(listener);
        return iv;
    }

    private TextView makeFooterFlipBtn(String text, View.OnClickListener listener) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13.5f);
        tv.setTextColor(theme.inkSecondary);
        tv.setTypeface(theme.uiTypeface());
        tv.setPadding(PaperTheme.dpInt(this, 12), PaperTheme.dpInt(this, 7),
                PaperTheme.dpInt(this, 12), PaperTheme.dpInt(this, 7));
        tv.setBackground(theme.outlineChip(this, false));
        tv.setOnClickListener(listener);
        return tv;
    }

    private void loadEntry(int entryId, boolean pushCurrent) {
        if (pushCurrent && currentEntry != null && currentEntry.id != entryId) {
            navStack.push(currentEntry.id);
        }
        bg.execute(() -> {
            try {
                repo.ensureReady();
                DictEntry entry = repo.getById(entryId);
                if (entry == null) return;
                repo.recordHistory(entry);
                boolean bm = repo.isBookmarked(entry.id);
                List<DictEntry> homographs = repo.getHomographs(entry.cleanHw, entry.id);
                List<DictEntry> constituents = entry.isSingle ? null : repo.getConstituentChars(entry.cleanHw);
                List<DictEntry> compounds = entry.isSingle
                        ? repo.getCompoundsForChar(entry.cleanHw, entry.id, theme.hideStubs, 18)
                        : null;

                mainHandler.post(() -> {
                    currentEntry = entry;
                    isBookmarked = bm;
                    renderEntry(entry, homographs, constituents, compounds);
                });
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(this, "读取词条失败", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void flipAdjacent(boolean next) {
        if (currentEntry == null) return;
        int curId = currentEntry.id;
        bg.execute(() -> {
            DictEntry adj = repo.getAdjacentEntry(curId, next, theme.hideStubs);
            if (adj != null) {
                mainHandler.post(() -> loadEntry(adj.id, false));
            } else {
                mainHandler.post(() -> Toast.makeText(this, next ? "已至卷末" : "已至卷首", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void toggleBookmark() {
        if (currentEntry == null) return;
        final DictEntry target = currentEntry;
        bg.execute(() -> {
            boolean nowBm = repo.toggleBookmark(target);
            mainHandler.post(() -> {
                isBookmarked = nowBm;
                updateBookmarkIcon();
                Toast.makeText(this, nowBm ? "已夹入书签" : "已移出书签", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void updateBookmarkIcon() {
        if (isBookmarked) {
            bookmarkBtn.setImageResource(R.drawable.ic_bookmark_filled);
            bookmarkBtn.setColorFilter(theme.accent);
        } else {
            bookmarkBtn.setImageResource(R.drawable.ic_bookmark);
            bookmarkBtn.setColorFilter(theme.inkSecondary);
        }
    }

    private void copyCurrent() {
        if (currentEntry == null) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(currentEntry.headword, currentEntry.plainCopyText()));
            Toast.makeText(this, "已复制词条释义", Toast.LENGTH_SHORT).show();
        }
    }

    private void renderEntry(
            DictEntry e,
            List<DictEntry> homographs,
            List<DictEntry> constituents,
            List<DictEntry> compounds) {

        String secLabel = e.section == 1 ? "西文字母词" : ("音序 " + e.letter);
        folioHeaderTv.setText(secLabel + "  ·  《现代汉语词典》第7版  ·  第 " + e.page + " 页");
        footerPageTv.setText("P." + e.page + " / 1766");
        updateBookmarkIcon();

        contentContainer.removeAllViews();

        // ---- 1. Headword Hero Block with vermilion left spine bar ----
        LinearLayout heroWrap = new LinearLayout(this);
        heroWrap.setOrientation(LinearLayout.HORIZONTAL);
        heroWrap.setBaselineAligned(false);
        heroWrap.setGravity(Gravity.CENTER_VERTICAL);

        View spineBar = new View(this);
        spineBar.setMinimumHeight(PaperTheme.dpInt(this, 56));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                PaperTheme.dpInt(this, 3.2f), LinearLayout.LayoutParams.MATCH_PARENT);
        sbLp.rightMargin = PaperTheme.dpInt(this, 14);
        sbLp.topMargin = PaperTheme.dpInt(this, 4);
        sbLp.bottomMargin = PaperTheme.dpInt(this, 4);
        spineBar.setLayoutParams(sbLp);
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(theme.accent);
        sbBg.setCornerRadius(PaperTheme.dp(this, 2f));
        spineBar.setBackground(sbBg);
        heroWrap.addView(spineBar);

        LinearLayout heroCol = new LinearLayout(this);
        heroCol.setOrientation(LinearLayout.VERTICAL);
        heroCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Headword + superscript
        TextView hwTv = new TextView(this);
        String hwDisplay = e.headword + (e.homograph.isEmpty() ? "" : e.homograph);
        hwTv.setText(hwDisplay);
        float hwSize = e.headword.length() <= 2 ? 36f : (e.headword.length() <= 4 ? 30f : 25f);
        hwTv.setTextSize(hwSize);
        hwTv.setTextColor(theme.ink);
        hwTv.setTypeface(theme.headTypeface(), Typeface.BOLD);
        hwTv.setTextIsSelectable(true);
        heroCol.addView(hwTv);

        // Traditional / variant forms if any
        if (!e.traditional.isEmpty()) {
            TextView tradTv = new TextView(this);
            tradTv.setText("繁 / 异   " + e.traditional);
            tradTv.setTextSize(14f);
            tradTv.setTextColor(theme.inkSecondary);
            tradTv.setTypeface(theme.headTypeface());
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = PaperTheme.dpInt(this, 4);
            tradTv.setLayoutParams(tLp);
            heroCol.addView(tradTv);
        }

        // Pinyin + TTS speaker pill row
        LinearLayout pyRow = new LinearLayout(this);
        pyRow.setOrientation(LinearLayout.HORIZONTAL);
        pyRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams pyRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pyRowLp.topMargin = PaperTheme.dpInt(this, 8);
        pyRow.setLayoutParams(pyRowLp);

        if (!e.pinyin.isEmpty()) {
            TextView pyTv = new TextView(this);
            pyTv.setText(e.pinyin);
            pyTv.setTextSize(18f);
            pyTv.setTextColor(theme.accent);
            pyTv.setTypeface(theme.uiTypeface());
            pyTv.setTextIsSelectable(true);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = PaperTheme.dpInt(this, 12);
            pyTv.setLayoutParams(pLp);
            pyRow.addView(pyTv);
        }

        // Minimalist TTS Audio button
        LinearLayout ttsBtn = new LinearLayout(this);
        ttsBtn.setOrientation(LinearLayout.HORIZONTAL);
        ttsBtn.setGravity(Gravity.CENTER_VERTICAL);
        ttsBtn.setBackground(theme.outlineChip(this, false));
        ttsBtn.setPadding(PaperTheme.dpInt(this, 10), PaperTheme.dpInt(this, 5),
                PaperTheme.dpInt(this, 11), PaperTheme.dpInt(this, 5));
        ttsIconIv = new ImageView(this);
        ttsIconIv.setImageResource(R.drawable.ic_speaker);
        ttsIconIv.setColorFilter(theme.inkSecondary);
        int spkSz = PaperTheme.dpInt(this, 16);
        ttsIconIv.setLayoutParams(new LinearLayout.LayoutParams(spkSz, spkSz));
        ttsBtn.addView(ttsIconIv);

        ttsLabelTv = new TextView(this);
        ttsLabelTv.setText("朗读");
        ttsLabelTv.setTextSize(12.5f);
        ttsLabelTv.setTextColor(theme.inkSecondary);
        ttsLabelTv.setPadding(PaperTheme.dpInt(this, 4), 0, 0, 0);
        ttsBtn.addView(ttsLabelTv);
        ttsBtn.setOnClickListener(v -> speakCurrent());
        pyRow.addView(ttsBtn);

        heroCol.addView(pyRow);
        heroWrap.addView(heroCol);
        contentContainer.addView(heroWrap);

        // Subtle divider below hero
        View heroDiv = PaperViews.hairline(this, theme);
        LinearLayout.LayoutParams hdLp = (LinearLayout.LayoutParams) heroDiv.getLayoutParams();
        hdLp.topMargin = PaperTheme.dpInt(this, 18);
        hdLp.bottomMargin = PaperTheme.dpInt(this, 18);
        heroDiv.setLayoutParams(hdLp);
        contentContainer.addView(heroDiv);

        // ---- 2. Main Rich Definition Body (BOTH native text selection AND clickable cross-refs!) ----
        TextView defTv = new TextView(this);
        defTv.setTextSize(theme.bodyTextSp);
        defTv.setTextColor(theme.ink);
        defTv.setTypeface(theme.bodyTypeface());
        defTv.setLineSpacing(0f, 1.54f);
        defTv.setTextIsSelectable(true);
        defTv.setHighlightColor(theme.accentSoft);
        defTv.setOnTouchListener(new SelectableLinkTouchListener(defTv));
        defTv.setText(EntryFormatter.formatDefinition(this, e, theme, (targetHw, pageHint, pyHint) -> {
            bg.execute(() -> {
                DictEntry target = repo.findCrossRef(targetHw, pageHint, pyHint);
                mainHandler.post(() -> {
                    if (target != null) {
                        loadEntry(target.id, true);
                    } else {
                        Toast.makeText(this, "未找到词条：" + targetHw, Toast.LENGTH_SHORT).show();
                    }
                });
            });
        }));
        contentContainer.addView(defTv);

        // ---- 3. Other Readings / Homographs (多音字 / 同形词) ----
        if (homographs != null && !homographs.isEmpty()) {
            addSectionSpacer("同形别条 · 其他读音");
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (DictEntry h : homographs) {
                TextView chip = new TextView(this);
                String lbl = h.headword + h.homograph + (h.pinyin.isEmpty() ? "" : ("  " + h.pinyin));
                chip.setText(lbl);
                chip.setTextSize(13.5f);
                chip.setTextColor(theme.ink);
                chip.setTypeface(theme.headTypeface());
                chip.setBackground(theme.outlineChip(this, false));
                chip.setPadding(PaperTheme.dpInt(this, 12), PaperTheme.dpInt(this, 7),
                        PaperTheme.dpInt(this, 12), PaperTheme.dpInt(this, 7));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = PaperTheme.dpInt(this, 8);
                chip.setLayoutParams(lp);
                chip.setOnClickListener(v -> loadEntry(h.id, true));
                row.addView(chip);
            }
            hsv.addView(row);
            contentContainer.addView(hsv);
        }

        // ---- 4. Constituent Characters (字头释义) for multi-char words ----
        if (constituents != null && !constituents.isEmpty()) {
            addSectionSpacer("字头释义 · 点击查单字");
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);

            for (DictEntry ch : constituents) {
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setBackground(theme.paperCard(this, 8f));
                int w = PaperTheme.dpInt(this, 68);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = PaperTheme.dpInt(this, 10);
                tile.setLayoutParams(lp);
                tile.setPadding(PaperTheme.dpInt(this, 6), PaperTheme.dpInt(this, 10),
                        PaperTheme.dpInt(this, 6), PaperTheme.dpInt(this, 10));

                TextView cTv = new TextView(this);
                cTv.setText(ch.headword);
                cTv.setTextSize(22f);
                cTv.setTextColor(theme.ink);
                cTv.setTypeface(theme.headTypeface(), Typeface.BOLD);
                tile.addView(cTv);

                TextView pTv = new TextView(this);
                pTv.setText(ch.pinyin);
                pTv.setTextSize(11.5f);
                pTv.setTextColor(theme.accent);
                pTv.setMaxLines(1);
                pTv.setEllipsize(TextUtils.TruncateAt.END);
                tile.addView(pTv);

                tile.setOnClickListener(v -> loadEntry(ch.id, true));
                row.addView(tile);
            }
            hsv.addView(row);
            contentContainer.addView(hsv);
        }

        // ---- 5. Compound Words (以此字开头的词) for single-char entries ----
        if (compounds != null && !compounds.isEmpty()) {
            addSectionSpacer("相关词条 · 以「" + e.cleanHw + "」领头");
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(theme.paperCardStatic(this, 10f));

            for (int i = 0; i < compounds.size(); i++) {
                DictEntry c = compounds.get(i);
                LinearLayout item = new LinearLayout(this);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setBackground(theme.listItemRipple());
                item.setPadding(PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 11),
                        PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 11));

                LinearLayout rowTop = new LinearLayout(this);
                rowTop.setOrientation(LinearLayout.HORIZONTAL);
                rowTop.setGravity(Gravity.CENTER_VERTICAL);

                TextView hw = new TextView(this);
                hw.setText(c.headword);
                hw.setTextSize(16f);
                hw.setTextColor(theme.ink);
                hw.setTypeface(theme.headTypeface(), Typeface.BOLD);
                rowTop.addView(hw);

                TextView py = new TextView(this);
                py.setText(c.pinyin);
                py.setTextSize(12.5f);
                py.setTextColor(theme.accent);
                py.setPadding(PaperTheme.dpInt(this, 10), 0, 0, 0);
                rowTop.addView(py);
                item.addView(rowTop);

                TextView prev = new TextView(this);
                prev.setText(c.displayPreview());
                prev.setTextSize(13f);
                prev.setTextColor(theme.inkSecondary);
                prev.setMaxLines(1);
                prev.setEllipsize(TextUtils.TruncateAt.END);
                prev.setPadding(0, PaperTheme.dpInt(this, 3), 0, 0);
                item.addView(prev);

                item.setOnClickListener(v -> loadEntry(c.id, true));
                card.addView(item);

                if (i < compounds.size() - 1) {
                    card.addView(PaperViews.hairline(this, theme));
                }
            }
            contentContainer.addView(card);
        }

        scrollView.scrollTo(0, 0);
    }

    private void addSectionSpacer(String title) {
        TextView hdr = PaperViews.sectionHeader(this, title, null, theme);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = PaperTheme.dpInt(this, 26);
        lp.bottomMargin = PaperTheme.dpInt(this, 10);
        hdr.setLayoutParams(lp);
        contentContainer.addView(hdr);
    }
}
