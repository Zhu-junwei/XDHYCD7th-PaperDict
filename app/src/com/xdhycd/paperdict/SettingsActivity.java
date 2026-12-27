package com.xdhycd.paperdict;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Clean secondary Settings & Frontmatter page (accessible from the top-right gear icon on 藏书).
 * Houses:
 * - Paper Reading Settings (Theme swatches, Font size, Serif/Sans typeface)
 * - Pronunciation Voice Settings (Auto offline+online fallback vs Online standard Mandarin + System TTS)
 * - Book Frontmatter & Usage Guide (第7版说明, 凡例, 检索技巧说明, 历版前言, 编纂名录, 开源致谢)
 */
public final class SettingsActivity extends Activity {

    private PaperTheme theme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        renderUi();
    }

    private void renderUi() {
        theme = PaperTheme.load(this);
        theme.applySystemBars(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bg);

        // Top running bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        int hPad = PaperTheme.dpInt(this, 20);
        topBar.setPadding(PaperTheme.dpInt(this, 8), PaperTheme.dpInt(this, 10), hPad, PaperTheme.dpInt(this, 10));

        ImageView backBtn = new ImageView(this);
        backBtn.setImageResource(R.drawable.ic_back);
        backBtn.setColorFilter(theme.ink);
        int btnSz = PaperTheme.dpInt(this, 40);
        int btnPad = PaperTheme.dpInt(this, 9);
        backBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(btnSz, btnSz));
        backBtn.setBackground(theme.listItemRipple());
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn);

        TextView barTitle = new TextView(this);
        barTitle.setText("设置与卷首说明");
        barTitle.setTextSize(17f);
        barTitle.setTextColor(theme.ink);
        barTitle.setTypeface(theme.headTypeface(), Typeface.BOLD);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btLp.leftMargin = PaperTheme.dpInt(this, 6);
        barTitle.setLayoutParams(btLp);
        topBar.addView(barTitle);

        root.addView(topBar);

        LinearLayout ruleWrap = new LinearLayout(this);
        ruleWrap.setPadding(hPad, 0, hPad, 0);
        ruleWrap.addView(PaperViews.editorialDoubleRule(this, theme));
        root.addView(ruleWrap);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.setFillViewport(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(hPad, PaperTheme.dpInt(this, 8), hPad, PaperTheme.dpInt(this, 36));

        // ---- 1. 纸书阅读设置 ----
        addSectionTitle(box, "纸书阅读设置", null);

        LinearLayout setCard = new LinearLayout(this);
        setCard.setOrientation(LinearLayout.VERTICAL);
        setCard.setBackground(theme.paperCardStatic(this, 10f));
        setCard.setPadding(PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 14),
                PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 16));

        setCard.addView(makeSettingLabel("纸张色调"));
        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trLp.topMargin = PaperTheme.dpInt(this, 8);
        trLp.bottomMargin = PaperTheme.dpInt(this, 16);
        themeRow.setLayoutParams(trLp);

        themeRow.addView(makeThemeSwatch("宣纸素笺", 0xFFF8F5EE, 0xFF1F1D1A, PaperTheme.THEME_PAPER, true));
        themeRow.addView(makeThemeSwatch("古籍笺黄", 0xFFEFE6D5, 0xFF2B2118, PaperTheme.THEME_SEPIA, true));
        themeRow.addView(makeThemeSwatch("夜读墨砚", 0xFF1A1917, 0xFFE8E2D6, PaperTheme.THEME_NIGHT, false));
        setCard.addView(themeRow);

        setCard.addView(makeSettingLabel("正文字号"));
        LinearLayout fontRow = new LinearLayout(this);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        frLp.topMargin = PaperTheme.dpInt(this, 8);
        frLp.bottomMargin = PaperTheme.dpInt(this, 16);
        fontRow.setLayoutParams(frLp);

        String[] fLabels = {"小", "标准", "大", "特大"};
        for (int i = 0; i < 4; i++) {
            final int lvl = i;
            boolean active = (theme.fontLevel == i);
            TextView btn = new TextView(this);
            btn.setText(fLabels[i]);
            btn.setTextSize(13.5f);
            btn.setGravity(Gravity.CENTER);
            btn.setTextColor(active ? theme.accent : theme.inkSecondary);
            btn.setTypeface(theme.uiTypeface(), active ? Typeface.BOLD : Typeface.NORMAL);
            btn.setBackground(theme.outlineChip(this, active));
            btn.setPadding(0, PaperTheme.dpInt(this, 8), 0, PaperTheme.dpInt(this, 8));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 3) bLp.rightMargin = PaperTheme.dpInt(this, 8);
            btn.setLayoutParams(bLp);
            btn.setOnClickListener(v -> {
                PaperTheme.saveFontLevel(this, lvl);
                renderUi();
            });
            fontRow.addView(btn);
        }
        setCard.addView(fontRow);

        setCard.addView(makeSettingLabel("字体风格"));
        LinearLayout faceRow = new LinearLayout(this);
        faceRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams faLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        faLp.topMargin = PaperTheme.dpInt(this, 8);
        faceRow.setLayoutParams(faLp);

        faceRow.addView(makeChoiceBtn("宋体 · 纸书衬线", Typeface.SERIF, theme.useSerif, true, v -> {
            PaperTheme.saveUseSerif(this, true);
            renderUi();
        }));
        faceRow.addView(makeChoiceBtn("黑体 · 现代无衬线", Typeface.SANS_SERIF, !theme.useSerif, false, v -> {
            PaperTheme.saveUseSerif(this, false);
            renderUi();
        }));
        setCard.addView(faceRow);
        box.addView(setCard);

        // ---- 2. 语音朗读设置 ----
        addSectionTitle(box, "语音朗读设置", null);

        LinearLayout voiceCard = new LinearLayout(this);
        voiceCard.setOrientation(LinearLayout.VERTICAL);
        voiceCard.setBackground(theme.paperCardStatic(this, 10f));
        voiceCard.setPadding(PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 14),
                PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 14));

        voiceCard.addView(makeSettingLabel("朗读音源"));
        LinearLayout vRow = new LinearLayout(this);
        vRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = PaperTheme.dpInt(this, 8);
        vLp.bottomMargin = PaperTheme.dpInt(this, 12);
        vRow.setLayoutParams(vLp);

        vRow.addView(makeChoiceBtn("智能（本地优先）", theme.uiTypeface(),
                theme.voiceMode == PaperTheme.VOICE_AUTO, true, v -> {
                    PaperTheme.saveVoiceMode(this, PaperTheme.VOICE_AUTO);
                    renderUi();
                }));
        vRow.addView(makeChoiceBtn("始终在线标准音", theme.uiTypeface(),
                theme.voiceMode == PaperTheme.VOICE_ONLINE, false, v -> {
                    PaperTheme.saveVoiceMode(this, PaperTheme.VOICE_ONLINE);
                    renderUi();
                }));
        voiceCard.addView(vRow);

        TextView vHint = new TextView(this);
        vHint.setText("智能模式下优先调用手机离线中文语音，若未安装本地语音引擎将自动使用在线普通话朗读。");
        vHint.setTextSize(12f);
        vHint.setTextColor(theme.inkMuted);
        vHint.setLineSpacing(0f, 1.4f);
        voiceCard.addView(vHint);

        View vLine = PaperViews.hairline(this, theme);
        LinearLayout.LayoutParams vlLp = (LinearLayout.LayoutParams) vLine.getLayoutParams();
        vlLp.topMargin = PaperTheme.dpInt(this, 12);
        vLine.setLayoutParams(vlLp);
        voiceCard.addView(vLine);

        LinearLayout sysTtsRow = new LinearLayout(this);
        sysTtsRow.setOrientation(LinearLayout.HORIZONTAL);
        sysTtsRow.setGravity(Gravity.CENTER_VERTICAL);
        sysTtsRow.setBackground(theme.listItemRipple());
        sysTtsRow.setPadding(0, PaperTheme.dpInt(this, 12), 0, PaperTheme.dpInt(this, 2));

        TextView stLbl = new TextView(this);
        stLbl.setText("打开系统「文字转语音」设置");
        stLbl.setTextSize(14f);
        stLbl.setTextColor(theme.ink);
        stLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sysTtsRow.addView(stLbl);

        ImageView chev0 = new ImageView(this);
        chev0.setImageResource(R.drawable.ic_chevron_right);
        chev0.setColorFilter(theme.inkMuted);
        int cSz = PaperTheme.dpInt(this, 18);
        chev0.setLayoutParams(new LinearLayout.LayoutParams(cSz, cSz));
        sysTtsRow.addView(chev0);

        sysTtsRow.setOnClickListener(v -> {
            try {
                startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
            } catch (Exception e) {
                Toast.makeText(this, "无法直接跳转，请在手机系统设置中搜索「文字转语音」", Toast.LENGTH_SHORT).show();
            }
        });
        voiceCard.addView(sysTtsRow);
        box.addView(voiceCard);

        // ---- 3. 辞书卷首与说明 ----
        addSectionTitle(box, "辞书卷首与使用说明", null);

        LinearLayout fmCard = new LinearLayout(this);
        fmCard.setOrientation(LinearLayout.VERTICAL);
        fmCard.setBackground(theme.paperCardStatic(this, 10f));

        String[][] chapters = {
                {"检索与使用技巧", "通配符模糊查（*人、?人、不*不*）、拼音首字母与页码直达"},
                {"第7版说明", "2016年修订要点"},
                {"凡例", "体例、注音、词类方框与符号说明"},
                {"历版前言与说明", "1978年第1版至第6版"},
                {"编纂与审订名录", "中国社会科学院语言研究所词典编辑室"},
                {"开源项目与数据说明", "CNMan/XDHYCD7th · 70,661 条全量词库致谢"}
        };
        for (int i = 0; i < chapters.length; i++) {
            final int chIdx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(theme.listItemRipple());
            row.setPadding(PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 13),
                    PaperTheme.dpInt(this, 14), PaperTheme.dpInt(this, 13));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView t = new TextView(this);
            t.setText(chapters[i][0]);
            t.setTextSize(15f);
            t.setTextColor(theme.ink);
            t.setTypeface(theme.headTypeface(), Typeface.BOLD);
            col.addView(t);

            TextView s = new TextView(this);
            s.setText(chapters[i][1]);
            s.setTextSize(12f);
            s.setTextColor(theme.inkMuted);
            col.addView(s);
            row.addView(col);

            ImageView chev = new ImageView(this);
            chev.setImageResource(R.drawable.ic_chevron_right);
            chev.setColorFilter(theme.inkMuted);
            chev.setLayoutParams(new LinearLayout.LayoutParams(cSz, cSz));
            row.addView(chev);

            row.setOnClickListener(v -> {
                Intent it = new Intent(this, FrontmatterActivity.class);
                it.putExtra(FrontmatterActivity.EXTRA_CHAPTER, chIdx);
                startActivity(it);
            });
            fmCard.addView(row);
            if (i < chapters.length - 1) {
                fmCard.addView(PaperViews.hairline(this, theme));
            }
        }
        box.addView(fmCard);

        // Colophon version footer
        TextView ver = new TextView(this);
        ver.setText("《现代汉语词典》第7版 · 现代极简纸书版 v1.2.0\n全量词库 70,661 条 · 100% 完整释义");
        ver.setTextSize(11.5f);
        ver.setTextColor(theme.inkMuted);
        ver.setGravity(Gravity.CENTER);
        ver.setLineSpacing(0f, 1.45f);
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        verLp.topMargin = PaperTheme.dpInt(this, 24);
        ver.setLayoutParams(verLp);
        box.addView(ver);

        scroll.addView(box);
        root.addView(scroll);
        setContentView(root);
    }

    private void addSectionTitle(LinearLayout parent, String title, String meta) {
        TextView hdr = PaperViews.sectionHeader(this, title, meta, theme);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = PaperTheme.dpInt(this, 20);
        lp.bottomMargin = PaperTheme.dpInt(this, 10);
        hdr.setLayoutParams(lp);
        parent.addView(hdr);
    }

    private TextView makeSettingLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTextColor(theme.inkSecondary);
        tv.setTypeface(theme.uiTypeface(), Typeface.BOLD);
        return tv;
    }

    private View makeThemeSwatch(String label, int swatchBg, int swatchText, int mode, boolean marginRight) {
        boolean active = (theme.mode == mode);
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setTextColor(swatchText);
        tv.setTypeface(theme.headTypeface(), active ? Typeface.BOLD : Typeface.NORMAL);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, PaperTheme.dpInt(this, 11), 0, PaperTheme.dpInt(this, 11));

        GradientDrawable gd = new GradientDrawable();
        gd.setColor(swatchBg);
        gd.setCornerRadius(PaperTheme.dp(this, 8f));
        gd.setStroke(
                PaperTheme.dpInt(this, active ? 2.0f : 0.9f),
                active ? theme.accent : theme.ruleStrong);
        tv.setBackground(gd);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (marginRight) lp.rightMargin = PaperTheme.dpInt(this, 8);
        tv.setLayoutParams(lp);

        tv.setOnClickListener(v -> {
            PaperTheme.saveThemeMode(this, mode);
            renderUi();
        });
        return tv;
    }

    private View makeChoiceBtn(String label, Typeface tf, boolean active, boolean marginRight, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setTypeface(tf, active ? Typeface.BOLD : Typeface.NORMAL);
        tv.setTextColor(active ? theme.accent : theme.inkSecondary);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(theme.outlineChip(this, active));
        tv.setPadding(0, PaperTheme.dpInt(this, 9), 0, PaperTheme.dpInt(this, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (marginRight) lp.rightMargin = PaperTheme.dpInt(this, 8);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(l);
        return tv;
    }
}
