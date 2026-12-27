package com.xdhycd.paperdict;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class MainActivity extends Activity {

    private static final int TAB_SEARCH = 0;
    private static final int TAB_BROWSE = 1;
    private static final int TAB_BOOKMARKS = 2;

    private static final int BROWSE_PINYIN = 0;
    private static final int BROWSE_PAGE = 1;
    private static final int BROWSE_WESTERN = 2;

    private PaperTheme theme;
    private DictRepository repo;
    private VoicePlayer voicePlayer;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger searchSeq = new AtomicInteger(0);

    // State
    private boolean dbReady = false;
    private int currentTab = TAB_SEARCH;
    private int browseMode = BROWSE_PINYIN;
    private int searchMode = DictRepository.SEARCH_HEADWORD;
    private String currentQuery = "";
    private int dailyOffset = 0;
    private DictEntry currentDaily;

    private String selectedLetter = "A";
    private String selectedSyllable = "a";
    private int currentPage = 1;
    private String pendingExternalQuery = null;

    // Root views
    private FrameLayout rootFrame;
    private LinearLayout loadingOverlay;
    private LinearLayout mainShell;
    private FrameLayout tabContentFrame;

    // Tab views
    private LinearLayout searchTabView;
    private LinearLayout browseTabView;
    private LinearLayout bookmarkTabView;

    // Search tab subviews
    private LinearLayout brandHeader;
    private EditText searchInput;
    private ImageView clearBtn;
    private LinearLayout searchModeBar;
    private TextView modeHeadwordPill;
    private TextView modeFuzzyPill;
    private TextView modeBodyPill;
    private TextView searchStatusTv;
    private ScrollView homeCoverScroll;
    private LinearLayout homeCoverBox;
    private ListView searchResultList;
    private EntryListAdapter searchAdapter;

    // Browse tab subviews
    private TextView segPinyinBtn;
    private TextView segPageBtn;
    private TextView segWestBtn;
    private LinearLayout pinyinControlsBox;
    private LinearLayout syllableChipRow;
    private LinearLayout pageControlsBox;
    private TextView pageIndicatorTv;
    private SeekBar pageSeekBar;
    private ListView browseListView;
    private EntryListAdapter browseAdapter;
    private PaperViews.AlphabetThumbBar thumbBar;

    // Bookmarks tab subviews
    private TextView bmCountTv;
    private LinearLayout bmListBox;

    // Bottom navigation views
    private ImageView[] navIcons = new ImageView[3];
    private TextView[] navLabels = new TextView[3];

    private Runnable pendingSearchRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        theme = PaperTheme.load(this);
        theme.applySystemBars(this);
        repo = DictRepository.get(this);
        voicePlayer = new VoicePlayer(this);

        captureExternalIntent(getIntent());
        buildWholeUi();
        initializeDatabase();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureExternalIntent(intent);
        if (dbReady && pendingExternalQuery != null) {
            applyExternalQuery();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        PaperTheme latest = PaperTheme.load(this);
        if (latest.mode != theme.mode || latest.fontLevel != theme.fontLevel || latest.useSerif != theme.useSerif) {
            rebuildWithNewTheme();
            return;
        }
        if (dbReady) {
            if (currentTab == TAB_SEARCH && currentQuery.isEmpty()) {
                refreshHomeCover();
            } else if (currentTab == TAB_BOOKMARKS) {
                refreshBookmarksTab();
            }
        }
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
        if (currentTab == TAB_SEARCH && !currentQuery.isEmpty()) {
            searchInput.setText("");
            return;
        }
        if (currentTab != TAB_SEARCH) {
            switchTab(TAB_SEARCH);
            return;
        }
        super.onBackPressed();
    }

    private void captureExternalIntent(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_PROCESS_TEXT.equals(intent.getAction())) {
            CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            if (cs != null && cs.length() > 0) {
                pendingExternalQuery = cs.toString().trim();
            }
        }
    }

    private void applyExternalQuery() {
        String q = pendingExternalQuery;
        pendingExternalQuery = null;
        if (q == null || q.isEmpty()) return;
        switchTab(TAB_SEARCH);
        searchInput.setText(q);
        searchInput.setSelection(q.length());
        bg.execute(() -> {
            List<DictEntry> res = repo.search(q, DictRepository.SEARCH_HEADWORD, false, 10);
            if (!res.isEmpty() && res.get(0).cleanHw.equalsIgnoreCase(q)) {
                int id = res.get(0).id;
                mainHandler.post(() -> openDetail(id));
            }
        });
    }

    private void initializeDatabase() {
        if (repo.isReady()) {
            dbReady = true;
            loadingOverlay.setVisibility(View.GONE);
            mainShell.setVisibility(View.VISIBLE);
            onDatabaseReady();
            return;
        }
        loadingOverlay.setVisibility(View.VISIBLE);
        mainShell.setVisibility(View.INVISIBLE);

        bg.execute(() -> {
            try {
                repo.ensureReady();
                DictEntry daily = repo.getDailyWord(dailyOffset);
                mainHandler.post(() -> {
                    dbReady = true;
                    currentDaily = daily;
                    loadingOverlay.setVisibility(View.GONE);
                    mainShell.setVisibility(View.VISIBLE);
                    onDatabaseReady();
                });
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(
                        this, "词库初始化失败：" + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void onDatabaseReady() {
        refreshHomeCover();
        if (currentTab == TAB_BROWSE) {
            loadBrowseData();
        } else if (currentTab == TAB_BOOKMARKS) {
            refreshBookmarksTab();
        }
        if (pendingExternalQuery != null) {
            applyExternalQuery();
        }
    }

    private void rebuildWithNewTheme() {
        theme = PaperTheme.load(this);
        theme.applySystemBars(this);
        buildWholeUi();
        if (dbReady) {
            loadingOverlay.setVisibility(View.GONE);
            mainShell.setVisibility(View.VISIBLE);
            switchTab(currentTab);
            if (!currentQuery.isEmpty() && searchInput != null) {
                searchInput.setText(currentQuery);
                searchInput.setSelection(currentQuery.length());
            }
            refreshHomeCover();
            if (currentTab == TAB_BROWSE) loadBrowseData();
            if (currentTab == TAB_BOOKMARKS) refreshBookmarksTab();
        }
    }

    private void buildWholeUi() {
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(theme.bg);

        mainShell = new LinearLayout(this);
        mainShell.setOrientation(LinearLayout.VERTICAL);
        mainShell.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        tabContentFrame = new FrameLayout(this);
        tabContentFrame.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        buildSearchTab();
        buildBrowseTab();
        buildBookmarksTab();

        tabContentFrame.addView(searchTabView);
        tabContentFrame.addView(browseTabView);
        tabContentFrame.addView(bookmarkTabView);

        mainShell.addView(tabContentFrame);
        mainShell.addView(PaperViews.hairline(this, theme));
        mainShell.addView(buildBottomNav());

        rootFrame.addView(mainShell);

        buildLoadingOverlay();
        rootFrame.addView(loadingOverlay);

        setContentView(rootFrame);
        switchTab(currentTab);
    }

    private void buildLoadingOverlay() {
        loadingOverlay = new LinearLayout(this);
        loadingOverlay.setOrientation(LinearLayout.VERTICAL);
        loadingOverlay.setGravity(Gravity.CENTER);
        loadingOverlay.setBackgroundColor(theme.bg);
        loadingOverlay.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout slip = new LinearLayout(this);
        slip.setOrientation(LinearLayout.VERTICAL);
        slip.setGravity(Gravity.CENTER);
        slip.setPadding(PaperTheme.dpInt(this, 26), PaperTheme.dpInt(this, 28),
                PaperTheme.dpInt(this, 26), PaperTheme.dpInt(this, 28));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(theme.card);
        gd.setCornerRadius(PaperTheme.dp(this, 4f));
        gd.setStroke(Math.max(2, PaperTheme.dpInt(this, 1.2f)), theme.ruleStrong);
        slip.setBackground(gd);

        TextView title = new TextView(this);
        title.setText("现代汉语词典");
        title.setTextSize(26f);
        title.setTextColor(theme.ink);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        title.setLetterSpacing(0.14f);
        slip.addView(title);

        TextView badge = PaperViews.sealBadge(this, "第 7 版 · 纸书典藏", theme);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = PaperTheme.dpInt(this, 14);
        badge.setLayoutParams(bLp);
        slip.addView(badge);

        loadingOverlay.addView(slip);

        ProgressBar pb = new ProgressBar(this);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                PaperTheme.dpInt(this, 26), PaperTheme.dpInt(this, 26));
        pbLp.topMargin = PaperTheme.dpInt(this, 32);
        pb.setLayoutParams(pbLp);
        loadingOverlay.addView(pb);

        TextView hint = new TextView(this);
        hint.setText(R.string.loading_db);
        hint.setTextSize(13f);
        hint.setTextColor(theme.inkMuted);
        hint.setTypeface(theme.headTypeface());
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hLp.topMargin = PaperTheme.dpInt(this, 10);
        hint.setLayoutParams(hLp);
        loadingOverlay.addView(hint);
    }

    private View buildBottomNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(theme.navBg);
        nav.setPadding(0, PaperTheme.dpInt(this, 7), 0, PaperTheme.dpInt(this, 9));

        int[] icons = {R.drawable.ic_search, R.drawable.ic_book, R.drawable.ic_bookmark};
        String[] titles = {"检索", "翻阅", "藏书"};

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            item.setBackground(theme.listItemRipple());
            item.setPadding(0, PaperTheme.dpInt(this, 3), 0, PaperTheme.dpInt(this, 3));

            ImageView iv = new ImageView(this);
            iv.setImageResource(icons[i]);
            int sz = PaperTheme.dpInt(this, 22);
            iv.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            item.addView(iv);

            TextView tv = new TextView(this);
            tv.setText(titles[i]);
            tv.setTextSize(11f);
            tv.setTypeface(theme.uiTypeface());
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = PaperTheme.dpInt(this, 2);
            tv.setLayoutParams(tLp);
            item.addView(tv);

            navIcons[i] = iv;
            navLabels[i] = tv;

            item.setOnClickListener(v -> switchTab(idx));
            nav.addView(item);
        }
        return nav;
    }

    private void switchTab(int tab) {
        currentTab = tab;
        searchTabView.setVisibility(tab == TAB_SEARCH ? View.VISIBLE : View.GONE);
        browseTabView.setVisibility(tab == TAB_BROWSE ? View.VISIBLE : View.GONE);
        bookmarkTabView.setVisibility(tab == TAB_BOOKMARKS ? View.VISIBLE : View.GONE);

        if (tab != TAB_SEARCH) {
            hideKeyboard();
        }

        for (int i = 0; i < 3; i++) {
            boolean active = (i == tab);
            navIcons[i].setColorFilter(active ? theme.accent : theme.inkMuted);
            navLabels[i].setTextColor(active ? theme.accent : theme.inkMuted);
            navLabels[i].setTypeface(theme.uiTypeface(), active ? Typeface.BOLD : Typeface.NORMAL);
        }

        if (dbReady) {
            if (tab == TAB_SEARCH && currentQuery.isEmpty()) {
                refreshHomeCover();
            } else if (tab == TAB_BROWSE) {
                loadBrowseData();
            } else if (tab == TAB_BOOKMARKS) {
                refreshBookmarksTab();
            }
        }
    }

    // ==================== TAB 1: ULTRA-CLEAN SEARCH & HOME ====================

    private void buildSearchTab() {
        searchTabView = new LinearLayout(this);
        searchTabView.setOrientation(LinearLayout.VERTICAL);
        searchTabView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        int hPad = PaperTheme.dpInt(this, 20);

        // Minimalist Editorial Brand Header
        brandHeader = new LinearLayout(this);
        brandHeader.setOrientation(LinearLayout.HORIZONTAL);
        brandHeader.setGravity(Gravity.CENTER_VERTICAL);
        brandHeader.setPadding(hPad, PaperTheme.dpInt(this, 18), hPad, PaperTheme.dpInt(this, 12));

        TextView brandTitle = new TextView(this);
        brandTitle.setText("现代汉语词典");
        brandTitle.setTextSize(23f);
        brandTitle.setTextColor(theme.ink);
        brandTitle.setTypeface(theme.headTypeface(), Typeface.BOLD);
        brandTitle.setLetterSpacing(0.06f);
        brandHeader.addView(brandTitle);

        TextView edBadge = PaperViews.sealBadge(this, "第7版", theme);
        LinearLayout.LayoutParams ebLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ebLp.leftMargin = PaperTheme.dpInt(this, 10);
        edBadge.setLayoutParams(ebLp);
        brandHeader.addView(edBadge);

        searchTabView.addView(brandHeader);

        // Minimalist Paper Search Bar
        LinearLayout searchCard = new LinearLayout(this);
        searchCard.setOrientation(LinearLayout.HORIZONTAL);
        searchCard.setGravity(Gravity.CENTER_VERTICAL);
        searchCard.setBackground(theme.paperCardStatic(this, 10f));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, PaperTheme.dpInt(this, 48));
        scLp.leftMargin = hPad;
        scLp.rightMargin = hPad;
        scLp.topMargin = PaperTheme.dpInt(this, 4);
        scLp.bottomMargin = PaperTheme.dpInt(this, 10);
        searchCard.setLayoutParams(scLp);
        searchCard.setPadding(PaperTheme.dpInt(this, 14), 0, PaperTheme.dpInt(this, 8), 0);

        ImageView magIcon = new ImageView(this);
        magIcon.setImageResource(R.drawable.ic_search);
        magIcon.setColorFilter(theme.inkMuted);
        int icSz = PaperTheme.dpInt(this, 20);
        magIcon.setLayoutParams(new LinearLayout.LayoutParams(icSz, icSz));
        searchCard.addView(magIcon);

        searchInput = new EditText(this);
        searchInput.setHint(R.string.search_hint);
        searchInput.setHintTextColor(theme.inkMuted);
        searchInput.setTextColor(theme.ink);
        searchInput.setTextSize(15.5f);
        searchInput.setTypeface(theme.uiTypeface());
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setBackground(null);
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        inLp.leftMargin = PaperTheme.dpInt(this, 10);
        searchInput.setLayoutParams(inLp);
        searchCard.addView(searchInput);

        clearBtn = new ImageView(this);
        clearBtn.setImageResource(R.drawable.ic_clear);
        clearBtn.setColorFilter(theme.inkMuted);
        int clrSz = PaperTheme.dpInt(this, 36);
        int clrPad = PaperTheme.dpInt(this, 8);
        clearBtn.setPadding(clrPad, clrPad, clrPad, clrPad);
        clearBtn.setLayoutParams(new LinearLayout.LayoutParams(clrSz, clrSz));
        clearBtn.setVisibility(View.GONE);
        clearBtn.setOnClickListener(v -> {
            searchInput.setText("");
            searchInput.requestFocus();
        });
        searchCard.addView(clearBtn);

        searchTabView.addView(searchCard);

        // Search Mode Toggle Bar (visible only when typing)
        searchModeBar = new LinearLayout(this);
        searchModeBar.setOrientation(LinearLayout.HORIZONTAL);
        searchModeBar.setGravity(Gravity.CENTER_VERTICAL);
        searchModeBar.setPadding(hPad, 0, hPad, PaperTheme.dpInt(this, 8));
        searchModeBar.setVisibility(View.GONE);

        modeHeadwordPill = makeModePill("词头", searchMode == DictRepository.SEARCH_HEADWORD, v -> {
            searchMode = DictRepository.SEARCH_HEADWORD;
            updateSearchModePills();
            triggerSearch(currentQuery, 0);
        });
        searchModeBar.addView(modeHeadwordPill);

        modeFuzzyPill = makeModePill("模糊 · *结尾", searchMode == DictRepository.SEARCH_FUZZY, v -> {
            searchMode = DictRepository.SEARCH_FUZZY;
            updateSearchModePills();
            triggerSearch(currentQuery, 0);
        });
        LinearLayout.LayoutParams mfLp = (LinearLayout.LayoutParams) modeFuzzyPill.getLayoutParams();
        mfLp.leftMargin = PaperTheme.dpInt(this, 7);
        modeFuzzyPill.setLayoutParams(mfLp);
        searchModeBar.addView(modeFuzzyPill);

        modeBodyPill = makeModePill("释义", searchMode == DictRepository.SEARCH_BODY, v -> {
            searchMode = DictRepository.SEARCH_BODY;
            updateSearchModePills();
            triggerSearch(currentQuery, 0);
        });
        LinearLayout.LayoutParams mbLp = (LinearLayout.LayoutParams) modeBodyPill.getLayoutParams();
        mbLp.leftMargin = PaperTheme.dpInt(this, 7);
        modeBodyPill.setLayoutParams(mbLp);
        searchModeBar.addView(modeBodyPill);

        searchStatusTv = new TextView(this);
        searchStatusTv.setTextSize(12f);
        searchStatusTv.setTextColor(theme.inkMuted);
        searchStatusTv.setGravity(Gravity.END);
        searchStatusTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        searchModeBar.addView(searchStatusTv);

        searchTabView.addView(searchModeBar);

        // Body stack: Home Cover OR Search Result List
        FrameLayout bodyFrame = new FrameLayout(this);
        bodyFrame.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        homeCoverScroll = new ScrollView(this);
        homeCoverScroll.setFillViewport(true);
        homeCoverBox = new LinearLayout(this);
        homeCoverBox.setOrientation(LinearLayout.VERTICAL);
        homeCoverBox.setPadding(hPad, PaperTheme.dpInt(this, 6), hPad, PaperTheme.dpInt(this, 24));
        homeCoverScroll.addView(homeCoverBox);
        bodyFrame.addView(homeCoverScroll);

        searchResultList = new ListView(this);
        searchResultList.setDivider(null);
        searchResultList.setDividerHeight(0);
        searchResultList.setVisibility(View.GONE);
        searchAdapter = new EntryListAdapter(this, theme);
        searchResultList.setAdapter(searchAdapter);
        searchResultList.setOnItemClickListener((parent, view, pos, id) -> {
            hideKeyboard();
            openDetail(searchAdapter.getItem(pos).id);
        });
        bodyFrame.addView(searchResultList);

        searchTabView.addView(bodyFrame);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                currentQuery = s.toString().trim();
                boolean hasQ = !currentQuery.isEmpty();
                clearBtn.setVisibility(hasQ ? View.VISIBLE : View.GONE);
                brandHeader.setVisibility(hasQ ? View.GONE : View.VISIBLE);
                searchModeBar.setVisibility(hasQ ? View.VISIBLE : View.GONE);
                homeCoverScroll.setVisibility(hasQ ? View.GONE : View.VISIBLE);
                searchResultList.setVisibility(hasQ ? View.VISIBLE : View.GONE);

                if (hasQ) {
                    triggerSearch(currentQuery, 75);
                } else {
                    searchSeq.incrementAndGet();
                    searchAdapter.setItems(null);
                    refreshHomeCover();
                }
            }
        });

        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                hideKeyboard();
                triggerSearch(currentQuery, 0);
                return true;
            }
            return false;
        });
    }

    private TextView makeModePill(String label, boolean active, View.OnClickListener listener) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12f);
        tv.setTextColor(active ? 0xFFFDFBF7 : theme.inkSecondary);
        tv.setTypeface(theme.uiTypeface(), active ? Typeface.BOLD : Typeface.NORMAL);
        tv.setBackground(theme.subtlePill(this, active));
        tv.setPadding(PaperTheme.dpInt(this, 11), PaperTheme.dpInt(this, 5),
                PaperTheme.dpInt(this, 11), PaperTheme.dpInt(this, 5));
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        tv.setOnClickListener(listener);
        return tv;
    }

    private void updateSearchModePills() {
        applyModePillStyle(modeHeadwordPill, searchMode == DictRepository.SEARCH_HEADWORD);
        applyModePillStyle(modeFuzzyPill, searchMode == DictRepository.SEARCH_FUZZY);
        applyModePillStyle(modeBodyPill, searchMode == DictRepository.SEARCH_BODY);
    }

    private void applyModePillStyle(TextView tv, boolean active) {
        tv.setBackground(theme.subtlePill(this, active));
        tv.setTextColor(active ? 0xFFFDFBF7 : theme.inkSecondary);
        tv.setTypeface(theme.uiTypeface(), active ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void triggerSearch(String query, long delayMs) {
        if (!dbReady || query == null || query.isEmpty()) return;
        if (pendingSearchRunnable != null) {
            mainHandler.removeCallbacks(pendingSearchRunnable);
        }
        final int seq = searchSeq.incrementAndGet();
        final int mode = searchMode;

        pendingSearchRunnable = () -> {
            searchStatusTv.setText("检索中…");
            bg.execute(() -> {
                List<DictEntry> results = repo.search(query, mode, false, 150);
                mainHandler.post(() -> {
                    if (seq != searchSeq.get()) return;
                    searchAdapter.setItems(results);
                    if (results.isEmpty()) {
                        searchStatusTv.setText("无匹配");
                    } else if (results.size() >= 150) {
                        searchStatusTv.setText("前 150 条");
                    } else {
                        searchStatusTv.setText(results.size() + " 条");
                    }
                });
            });
        };
        mainHandler.postDelayed(pendingSearchRunnable, delayMs);
    }

    private void refreshHomeCover() {
        if (!dbReady) return;
        bg.execute(() -> {
            if (currentDaily == null) {
                currentDaily = repo.getDailyWord(dailyOffset);
            }
            List<DictEntry> history = repo.getRecentHistory(10);
            mainHandler.post(() -> renderHomeCover(currentDaily, history));
        });
    }

    private void renderHomeCover(DictEntry daily, List<DictEntry> history) {
        homeCoverBox.removeAllViews();

        homeCoverBox.addView(PaperViews.editorialDoubleRule(this, theme));

        // ---- 1. 每日一词 (Complete Definition Paper Card) ----
        if (daily != null) {
            LinearLayout cardWrap = new LinearLayout(this);
            cardWrap.setOrientation(LinearLayout.HORIZONTAL);
            cardWrap.setBaselineAligned(false);
            cardWrap.setBackground(theme.paperCardStatic(this, 10f));
            LinearLayout.LayoutParams cwLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cwLp.topMargin = PaperTheme.dpInt(this, 18);
            cardWrap.setLayoutParams(cwLp);

            View ribbon = new View(this);
            ribbon.setMinimumHeight(PaperTheme.dpInt(this, 120));
            ribbon.setLayoutParams(new LinearLayout.LayoutParams(
                    PaperTheme.dpInt(this, 3.5f), LinearLayout.LayoutParams.MATCH_PARENT));
            ribbon.setBackgroundColor(theme.accent);
            cardWrap.addView(ribbon);

            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            inner.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            inner.setPadding(PaperTheme.dpInt(this, 18), PaperTheme.dpInt(this, 16),
                    PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 16));

            // Top badge + Page folio + Speaker + Shuffle
            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            topRow.addView(PaperViews.sealBadge(this, "每日一词", theme));

            TextView pgMeta = new TextView(this);
            pgMeta.setText("第 " + daily.page + " 页");
            pgMeta.setTextSize(11.5f);
            pgMeta.setTextColor(theme.inkMuted);
            pgMeta.setTypeface(Typeface.MONOSPACE);
            LinearLayout.LayoutParams pmLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            pmLp.leftMargin = PaperTheme.dpInt(this, 10);
            pgMeta.setLayoutParams(pmLp);
            topRow.addView(pgMeta);

            int iconBtnSz = PaperTheme.dpInt(this, 34);
            int iconPad = PaperTheme.dpInt(this, 7);

            ImageView speakBtn = new ImageView(this);
            speakBtn.setImageResource(R.drawable.ic_speaker);
            speakBtn.setColorFilter(theme.inkSecondary);
            speakBtn.setPadding(iconPad, iconPad, iconPad, iconPad);
            speakBtn.setLayoutParams(new LinearLayout.LayoutParams(iconBtnSz, iconBtnSz));
            speakBtn.setBackground(theme.listItemRipple());
            speakBtn.setOnClickListener(v -> {
                if (voicePlayer != null) voicePlayer.speak(daily.cleanHw);
            });
            topRow.addView(speakBtn);

            ImageView shuffleBtn = new ImageView(this);
            shuffleBtn.setImageResource(R.drawable.ic_refresh);
            shuffleBtn.setColorFilter(theme.inkMuted);
            shuffleBtn.setPadding(iconPad, iconPad, iconPad, iconPad);
            shuffleBtn.setLayoutParams(new LinearLayout.LayoutParams(iconBtnSz, iconBtnSz));
            shuffleBtn.setBackground(theme.listItemRipple());
            shuffleBtn.setOnClickListener(v -> {
                dailyOffset++;
                bg.execute(() -> {
                    currentDaily = repo.getDailyWord(dailyOffset);
                    mainHandler.post(this::refreshHomeCover);
                });
            });
            topRow.addView(shuffleBtn);
            inner.addView(topRow);

            // Headword + Pinyin (tap to open full detail)
            LinearLayout hwRow = new LinearLayout(this);
            hwRow.setOrientation(LinearLayout.HORIZONTAL);
            hwRow.setGravity(Gravity.BOTTOM);
            LinearLayout.LayoutParams hrLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hrLp.topMargin = PaperTheme.dpInt(this, 12);
            hwRow.setLayoutParams(hrLp);

            TextView hw = new TextView(this);
            hw.setText(daily.headword);
            hw.setTextSize(28f);
            hw.setTextColor(theme.ink);
            hw.setTypeface(theme.headTypeface(), Typeface.BOLD);
            hwRow.addView(hw);

            TextView py = new TextView(this);
            py.setText(daily.pinyin);
            py.setTextSize(14.5f);
            py.setTextColor(theme.accent);
            py.setPadding(PaperTheme.dpInt(this, 10), 0, 0, PaperTheme.dpInt(this, 3));
            hwRow.addView(py);
            hwRow.setOnClickListener(v -> openDetail(daily.id));
            inner.addView(hwRow);

            // COMPLETE formatted definition (untruncated + selectable + clickable cross-refs)
            TextView def = new TextView(this);
            def.setTextSize(theme.bodyTextSp - 0.8f);
            def.setTextColor(theme.ink);
            def.setTypeface(theme.bodyTypeface());
            def.setLineSpacing(0f, 1.50f);
            def.setTextIsSelectable(true);
            def.setHighlightColor(theme.accentSoft);
            def.setOnTouchListener(new SelectableLinkTouchListener(def));
            def.setText(EntryFormatter.formatDefinition(this, daily, theme, (targetHw, pageHint, pyHint) -> {
                bg.execute(() -> {
                    DictEntry target = repo.findCrossRef(targetHw, pageHint, pyHint);
                    if (target != null) {
                        mainHandler.post(() -> openDetail(target.id));
                    }
                });
            }));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dLp.topMargin = PaperTheme.dpInt(this, 10);
            def.setLayoutParams(dLp);
            inner.addView(def);

            // Subtle detail link at bottom-right of Daily Word card
            TextView detailLink = new TextView(this);
            detailLink.setText("细读词条与相关字词  →");
            detailLink.setTextSize(12.5f);
            detailLink.setTextColor(theme.accent);
            detailLink.setGravity(Gravity.END);
            detailLink.setBackground(theme.listItemRipple());
            detailLink.setPadding(PaperTheme.dpInt(this, 6), PaperTheme.dpInt(this, 10),
                    0, PaperTheme.dpInt(this, 2));
            LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlLp.topMargin = PaperTheme.dpInt(this, 4);
            detailLink.setLayoutParams(dlLp);
            detailLink.setOnClickListener(v -> openDetail(daily.id));
            inner.addView(detailLink);

            cardWrap.addView(inner);
            homeCoverBox.addView(cardWrap);
        }

        // ---- 2. 最近查阅 (Only displayed when user has reading history) ----
        if (history != null && !history.isEmpty()) {
            LinearLayout histHdrRow = new LinearLayout(this);
            histHdrRow.setOrientation(LinearLayout.HORIZONTAL);
            histHdrRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams hhLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hhLp.topMargin = PaperTheme.dpInt(this, 24);
            hhLp.bottomMargin = PaperTheme.dpInt(this, 10);
            histHdrRow.setLayoutParams(hhLp);

            TextView hh = PaperViews.sectionHeader(this, "最近查阅", null, theme);
            hh.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            histHdrRow.addView(hh);

            TextView clr = new TextView(this);
            clr.setText("清空");
            clr.setTextSize(12.5f);
            clr.setTextColor(theme.inkMuted);
            clr.setPadding(PaperTheme.dpInt(this, 8), PaperTheme.dpInt(this, 4),
                    PaperTheme.dpInt(this, 4), PaperTheme.dpInt(this, 4));
            clr.setOnClickListener(v -> bg.execute(() -> {
                repo.clearHistory();
                mainHandler.post(this::refreshHomeCover);
            }));
            histHdrRow.addView(clr);
            homeCoverBox.addView(histHdrRow);

            LinearLayout histCard = new LinearLayout(this);
            histCard.setOrientation(LinearLayout.VERTICAL);
            histCard.setBackground(theme.paperCardStatic(this, 10f));

            for (int i = 0; i < history.size(); i++) {
                DictEntry h = history.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(theme.listItemRipple());
                row.setPadding(PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 11),
                        PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 11));

                TextView hw = new TextView(this);
                hw.setText(h.headword);
                hw.setTextSize(16f);
                hw.setTextColor(theme.ink);
                hw.setTypeface(theme.headTypeface(), Typeface.BOLD);
                row.addView(hw);

                TextView py = new TextView(this);
                py.setText(h.pinyin);
                py.setTextSize(13f);
                py.setTextColor(theme.accent);
                LinearLayout.LayoutParams pyLp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                pyLp.leftMargin = PaperTheme.dpInt(this, 10);
                py.setLayoutParams(pyLp);
                row.addView(py);

                TextView pg = new TextView(this);
                pg.setText(h.pageLabel());
                pg.setTextSize(11.5f);
                pg.setTextColor(theme.inkMuted);
                pg.setTypeface(Typeface.MONOSPACE);
                row.addView(pg);

                row.setOnClickListener(v -> openDetail(h.id));
                histCard.addView(row);
                if (i < history.size() - 1) {
                    histCard.addView(PaperViews.hairline(this, theme));
                }
            }
            homeCoverBox.addView(histCard);
        }
    }

    // ==================== TAB 2: BROWSE (音序 / 纸页 / 西文字母词) ====================

    private void buildBrowseTab() {
        browseTabView = new LinearLayout(this);
        browseTabView.setOrientation(LinearLayout.VERTICAL);
        browseTabView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        int hPad = PaperTheme.dpInt(this, 18);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(hPad, PaperTheme.dpInt(this, 14), hPad, PaperTheme.dpInt(this, 10));

        segPinyinBtn = makeSegmentTab("音序 A–Z", v -> {
            browseMode = BROWSE_PINYIN;
            loadBrowseData();
        });
        segPageBtn = makeSegmentTab("纸页 1–1766", v -> {
            browseMode = BROWSE_PAGE;
            loadBrowseData();
        });
        segWestBtn = makeSegmentTab("西文字母词", v -> {
            browseMode = BROWSE_WESTERN;
            loadBrowseData();
        });

        header.addView(segPinyinBtn);
        header.addView(segPageBtn);
        header.addView(segWestBtn);
        browseTabView.addView(header);

        LinearLayout ruleWrap = new LinearLayout(this);
        ruleWrap.setPadding(hPad, 0, hPad, 0);
        ruleWrap.addView(PaperViews.editorialDoubleRule(this, theme));
        browseTabView.addView(ruleWrap);

        // 1) Pinyin syllable bar
        pinyinControlsBox = new LinearLayout(this);
        pinyinControlsBox.setOrientation(LinearLayout.VERTICAL);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        syllableChipRow = new LinearLayout(this);
        syllableChipRow.setOrientation(LinearLayout.HORIZONTAL);
        syllableChipRow.setPadding(hPad, PaperTheme.dpInt(this, 10), hPad, PaperTheme.dpInt(this, 10));
        hsv.addView(syllableChipRow);
        pinyinControlsBox.addView(hsv);
        pinyinControlsBox.addView(PaperViews.hairline(this, theme));
        browseTabView.addView(pinyinControlsBox);

        // 2) Page flipper controls (1..1766)
        pageControlsBox = new LinearLayout(this);
        pageControlsBox.setOrientation(LinearLayout.VERTICAL);
        pageControlsBox.setPadding(hPad, PaperTheme.dpInt(this, 10), hPad, PaperTheme.dpInt(this, 10));

        LinearLayout pageNavRow = new LinearLayout(this);
        pageNavRow.setOrientation(LinearLayout.HORIZONTAL);
        pageNavRow.setGravity(Gravity.CENTER_VERTICAL);

        pageNavRow.addView(makeSmallOutlineBtn("← 上一页", v -> {
            if (currentPage > 1) {
                currentPage--;
                loadPageEntries(currentPage);
            }
        }));

        pageIndicatorTv = new TextView(this);
        pageIndicatorTv.setText("第 1 页 / 1766");
        pageIndicatorTv.setTextSize(15f);
        pageIndicatorTv.setTextColor(theme.ink);
        pageIndicatorTv.setTypeface(theme.headTypeface(), Typeface.BOLD);
        pageIndicatorTv.setGravity(Gravity.CENTER);
        pageIndicatorTv.setBackground(theme.listItemRipple());
        pageIndicatorTv.setPadding(0, PaperTheme.dpInt(this, 6), 0, PaperTheme.dpInt(this, 6));
        pageIndicatorTv.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        pageIndicatorTv.setOnClickListener(v -> showJumpPageDialog());
        pageNavRow.addView(pageIndicatorTv);

        pageNavRow.addView(makeSmallOutlineBtn("下一页 →", v -> {
            if (currentPage < 1766) {
                currentPage++;
                loadPageEntries(currentPage);
            }
        }));
        pageControlsBox.addView(pageNavRow);

        pageSeekBar = new SeekBar(this);
        pageSeekBar.setMax(1765);
        pageSeekBar.setProgress(currentPage - 1);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = PaperTheme.dpInt(this, 8);
        pageSeekBar.setLayoutParams(sbLp);
        pageSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    currentPage = progress + 1;
                    pageIndicatorTv.setText("第 " + currentPage + " 页 / 1766");
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                loadPageEntries(currentPage);
            }
        });
        pageControlsBox.addView(pageSeekBar);
        browseTabView.addView(pageControlsBox);

        LinearLayout contentRow = new LinearLayout(this);
        contentRow.setOrientation(LinearLayout.HORIZONTAL);
        contentRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        browseListView = new ListView(this);
        browseListView.setDivider(null);
        browseListView.setDividerHeight(0);
        browseListView.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        browseAdapter = new EntryListAdapter(this, theme);
        browseListView.setAdapter(browseAdapter);
        browseListView.setOnItemClickListener((p, v, pos, id) -> openDetail(browseAdapter.getItem(pos).id));
        contentRow.addView(browseListView);

        thumbBar = new PaperViews.AlphabetThumbBar(this, theme);
        thumbBar.setLayoutParams(new LinearLayout.LayoutParams(
                PaperTheme.dpInt(this, 26), LinearLayout.LayoutParams.MATCH_PARENT));
        thumbBar.setSelectedLetter(selectedLetter);
        thumbBar.setOnLetterSelectedListener(letter -> {
            selectedLetter = letter;
            loadLetterSyllables(letter, true);
        });
        contentRow.addView(thumbBar);

        browseTabView.addView(contentRow);
    }

    private TextView makeSegmentTab(String label, View.OnClickListener listener) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(14f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, PaperTheme.dpInt(this, 8), 0, PaperTheme.dpInt(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = PaperTheme.dpInt(this, 3);
        lp.rightMargin = PaperTheme.dpInt(this, 3);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(listener);
        return tv;
    }

    private TextView makeSmallOutlineBtn(String text, View.OnClickListener listener) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(theme.inkSecondary);
        tv.setBackground(theme.outlineChip(this, false));
        tv.setPadding(PaperTheme.dpInt(this, 10), PaperTheme.dpInt(this, 5),
                PaperTheme.dpInt(this, 10), PaperTheme.dpInt(this, 5));
        tv.setOnClickListener(listener);
        return tv;
    }

    private void updateBrowseSegmentStyles() {
        styleSegment(segPinyinBtn, browseMode == BROWSE_PINYIN);
        styleSegment(segPageBtn, browseMode == BROWSE_PAGE);
        styleSegment(segWestBtn, browseMode == BROWSE_WESTERN);

        pinyinControlsBox.setVisibility(browseMode == BROWSE_PINYIN ? View.VISIBLE : View.GONE);
        thumbBar.setVisibility(browseMode == BROWSE_PINYIN ? View.VISIBLE : View.GONE);
        pageControlsBox.setVisibility(browseMode == BROWSE_PAGE ? View.VISIBLE : View.GONE);
    }

    private void styleSegment(TextView tv, boolean active) {
        tv.setBackground(theme.subtlePill(this, active));
        tv.setTextColor(active ? 0xFFFDFBF7 : theme.inkSecondary);
        tv.setTypeface(theme.uiTypeface(), active ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void loadBrowseData() {
        if (!dbReady) return;
        updateBrowseSegmentStyles();
        if (browseMode == BROWSE_PINYIN) {
            thumbBar.setSelectedLetter(selectedLetter);
            loadLetterSyllables(selectedLetter, false);
        } else if (browseMode == BROWSE_PAGE) {
            loadPageEntries(currentPage);
        } else {
            bg.execute(() -> {
                List<DictEntry> list = repo.getWesternEntries();
                mainHandler.post(() -> {
                    browseAdapter.setItems(list);
                    browseListView.setSelection(0);
                });
            });
        }
    }

    private void loadLetterSyllables(String letter, boolean resetSyllable) {
        bg.execute(() -> {
            List<DictRepository.SyllableInfo> syls = repo.getSyllablesForLetter(letter);
            if (syls.isEmpty()) return;
            String targetSyl = selectedSyllable;
            boolean found = false;
            for (DictRepository.SyllableInfo s : syls) {
                if (s.syllable.equals(targetSyl)) {
                    found = true;
                    break;
                }
            }
            if (resetSyllable || !found) {
                targetSyl = syls.get(0).syllable;
            }
            final String chosen = targetSyl;
            selectedSyllable = chosen;
            List<DictEntry> entries = repo.getEntriesBySyllable(letter, chosen, false, 500);

            mainHandler.post(() -> {
                syllableChipRow.removeAllViews();
                for (DictRepository.SyllableInfo s : syls) {
                    boolean active = s.syllable.equals(chosen);
                    TextView chip = new TextView(this);
                    chip.setText(s.syllable + " (" + s.count + ")");
                    chip.setTextSize(12.5f);
                    chip.setTextColor(active ? 0xFFFDFBF7 : theme.inkSecondary);
                    chip.setTypeface(theme.uiTypeface(), active ? Typeface.BOLD : Typeface.NORMAL);
                    chip.setBackground(theme.subtlePill(this, active));
                    chip.setPadding(PaperTheme.dpInt(this, 12), PaperTheme.dpInt(this, 5),
                            PaperTheme.dpInt(this, 12), PaperTheme.dpInt(this, 5));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.rightMargin = PaperTheme.dpInt(this, 7);
                    chip.setLayoutParams(lp);
                    chip.setOnClickListener(v -> {
                        selectedSyllable = s.syllable;
                        loadLetterSyllables(letter, false);
                    });
                    syllableChipRow.addView(chip);
                }
                browseAdapter.setItems(entries);
                browseListView.setSelection(0);
            });
        });
    }

    private void loadPageEntries(int page) {
        currentPage = Math.max(1, Math.min(1766, page));
        pageIndicatorTv.setText("第 " + currentPage + " 页 / 1766");
        pageSeekBar.setProgress(currentPage - 1);
        bg.execute(() -> {
            List<DictEntry> list = repo.getEntriesByPage(currentPage, false);
            mainHandler.post(() -> {
                browseAdapter.setItems(list);
                browseListView.setSelection(0);
            });
        });
    }

    private void showJumpPageDialog() {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setHint("输入页码 1 – 1766");
        et.setText(String.valueOf(currentPage));
        et.setSelection(et.getText().length());
        int pad = PaperTheme.dpInt(this, 20);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(pad, PaperTheme.dpInt(this, 12), pad, 0);
        wrap.addView(et);

        new AlertDialog.Builder(this)
                .setTitle("翻至指定页码")
                .setView(wrap)
                .setPositiveButton("前往", (d, w) -> {
                    String s = et.getText().toString().trim();
                    if (!s.isEmpty()) {
                        try {
                            int pg = Integer.parseInt(s);
                            if (pg >= 1 && pg <= 1766) {
                                loadPageEntries(pg);
                            } else {
                                Toast.makeText(this, "页码范围 1 – 1766", Toast.LENGTH_SHORT).show();
                            }
                        } catch (NumberFormatException ignored) {}
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ==================== TAB 3: CLEAN BOOKMARKS (藏书) + SECONDARY SETTINGS ====================

    private void buildBookmarksTab() {
        bookmarkTabView = new LinearLayout(this);
        bookmarkTabView.setOrientation(LinearLayout.VERTICAL);
        bookmarkTabView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        int hPad = PaperTheme.dpInt(this, 20);

        // Clean Header: 藏书 · 生词书签  +  Top-right Gear icon -> SettingsActivity
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(hPad, PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 12), PaperTheme.dpInt(this, 10));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.HORIZONTAL);
        titleCol.setGravity(Gravity.CENTER_VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("藏书");
        title.setTextSize(22f);
        title.setTextColor(theme.ink);
        title.setTypeface(theme.headTypeface(), Typeface.BOLD);
        titleCol.addView(title);

        bmCountTv = new TextView(this);
        bmCountTv.setText("");
        bmCountTv.setTextSize(12.5f);
        bmCountTv.setTextColor(theme.inkMuted);
        bmCountTv.setPadding(PaperTheme.dpInt(this, 10), PaperTheme.dpInt(this, 2), 0, 0);
        titleCol.addView(bmCountTv);
        header.addView(titleCol);

        // Minimalist Settings gear button -> opens secondary SettingsActivity
        LinearLayout settingsBtn = new LinearLayout(this);
        settingsBtn.setOrientation(LinearLayout.HORIZONTAL);
        settingsBtn.setGravity(Gravity.CENTER_VERTICAL);
        settingsBtn.setBackground(theme.outlineChip(this, false));
        settingsBtn.setPadding(PaperTheme.dpInt(this, 11), PaperTheme.dpInt(this, 6),
                PaperTheme.dpInt(this, 12), PaperTheme.dpInt(this, 6));

        ImageView gear = new ImageView(this);
        gear.setImageResource(R.drawable.ic_settings);
        gear.setColorFilter(theme.inkSecondary);
        int gSz = PaperTheme.dpInt(this, 17);
        gear.setLayoutParams(new LinearLayout.LayoutParams(gSz, gSz));
        settingsBtn.addView(gear);

        TextView gearLbl = new TextView(this);
        gearLbl.setText("设置");
        gearLbl.setTextSize(12.5f);
        gearLbl.setTextColor(theme.inkSecondary);
        gearLbl.setPadding(PaperTheme.dpInt(this, 5), 0, 0, 0);
        settingsBtn.addView(gearLbl);
        settingsBtn.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(settingsBtn);

        bookmarkTabView.addView(header);

        LinearLayout ruleWrap = new LinearLayout(this);
        ruleWrap.setPadding(hPad, 0, hPad, 0);
        ruleWrap.addView(PaperViews.editorialDoubleRule(this, theme));
        bookmarkTabView.addView(ruleWrap);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.setFillViewport(true);

        bmListBox = new LinearLayout(this);
        bmListBox.setOrientation(LinearLayout.VERTICAL);
        bmListBox.setPadding(hPad, PaperTheme.dpInt(this, 16), hPad, PaperTheme.dpInt(this, 32));
        scroll.addView(bmListBox);
        bookmarkTabView.addView(scroll);
    }

    private void refreshBookmarksTab() {
        if (!dbReady) return;
        bg.execute(() -> {
            List<DictEntry> bookmarks = repo.getBookmarks();
            mainHandler.post(() -> renderBookmarks(bookmarks));
        });
    }

    private void renderBookmarks(List<DictEntry> bookmarks) {
        bmCountTv.setText(bookmarks.isEmpty() ? "生词书签" : ("生词书签 · " + bookmarks.size() + " 条"));
        bmListBox.removeAllViews();

        if (bookmarks.isEmpty()) {
            LinearLayout emptyBox = new LinearLayout(this);
            emptyBox.setOrientation(LinearLayout.VERTICAL);
            emptyBox.setGravity(Gravity.CENTER);
            emptyBox.setPadding(PaperTheme.dpInt(this, 24), PaperTheme.dpInt(this, 72),
                    PaperTheme.dpInt(this, 24), PaperTheme.dpInt(this, 36));

            ImageView iv = new ImageView(this);
            iv.setImageResource(R.drawable.ic_bookmark);
            iv.setColorFilter(theme.ruleStrong);
            int sz = PaperTheme.dpInt(this, 38);
            iv.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            emptyBox.addView(iv);

            TextView t1 = new TextView(this);
            t1.setText("书签夹尚为空白");
            t1.setTextSize(16f);
            t1.setTextColor(theme.inkSecondary);
            t1.setTypeface(theme.headTypeface(), Typeface.BOLD);
            LinearLayout.LayoutParams t1Lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            t1Lp.topMargin = PaperTheme.dpInt(this, 14);
            t1.setLayoutParams(t1Lp);
            emptyBox.addView(t1);

            TextView t2 = new TextView(this);
            t2.setText("查阅词条时点击右上角书签即可收入此处");
            t2.setTextSize(13f);
            t2.setTextColor(theme.inkMuted);
            LinearLayout.LayoutParams t2Lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            t2Lp.topMargin = PaperTheme.dpInt(this, 6);
            t2.setLayoutParams(t2Lp);
            emptyBox.addView(t2);

            bmListBox.addView(emptyBox);
            return;
        }

        LinearLayout bmCard = new LinearLayout(this);
        bmCard.setOrientation(LinearLayout.VERTICAL);
        bmCard.setBackground(theme.paperCardStatic(this, 10f));

        for (int i = 0; i < bookmarks.size(); i++) {
            final DictEntry b = bookmarks.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackground(theme.listItemRipple());
            row.setPadding(PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 13),
                    PaperTheme.dpInt(this, 16), PaperTheme.dpInt(this, 13));

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            TextView hw = new TextView(this);
            hw.setText(b.headword);
            hw.setTextSize(17f);
            hw.setTextColor(theme.ink);
            hw.setTypeface(theme.headTypeface(), Typeface.BOLD);
            top.addView(hw);

            TextView py = new TextView(this);
            py.setText(b.pinyin);
            py.setTextSize(13f);
            py.setTextColor(theme.accent);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            pLp.leftMargin = PaperTheme.dpInt(this, 10);
            py.setLayoutParams(pLp);
            top.addView(py);

            TextView pg = new TextView(this);
            pg.setText(b.pageLabel());
            pg.setTextSize(11.5f);
            pg.setTextColor(theme.inkMuted);
            pg.setTypeface(Typeface.MONOSPACE);
            top.addView(pg);

            row.addView(top);

            TextView prev = new TextView(this);
            prev.setText(b.displayPreview());
            prev.setTextSize(13.5f);
            prev.setTextColor(theme.inkSecondary);
            prev.setMaxLines(2);
            prev.setEllipsize(TextUtils.TruncateAt.END);
            prev.setPadding(0, PaperTheme.dpInt(this, 4), 0, 0);
            row.addView(prev);

            row.setOnClickListener(v -> openDetail(b.id));
            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setTitle("移出书签")
                        .setMessage("确定将「" + b.headword + "」移出藏书书签？")
                        .setPositiveButton("移出", (d, w) -> bg.execute(() -> {
                            repo.toggleBookmark(b);
                            mainHandler.post(this::refreshBookmarksTab);
                        }))
                        .setNegativeButton("取消", null)
                        .show();
                return true;
            });

            bmCard.addView(row);
            if (i < bookmarks.size() - 1) {
                bmCard.addView(PaperViews.hairline(this, theme));
            }
        }
        bmListBox.addView(bmCard);
    }

    // ==================== NAVIGATION HELPERS ====================

    private void openDetail(int entryId) {
        Intent it = new Intent(this, DetailActivity.class);
        it.putExtra(DetailActivity.EXTRA_ENTRY_ID, entryId);
        startActivity(it);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            }
        }
    }
}
