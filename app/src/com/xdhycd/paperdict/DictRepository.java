package com.xdhycd.paperdict;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.zip.GZIPInputStream;

public final class DictRepository {
    private static final int DB_ASSET_VERSION = 3;
    private static final String DB_NAME = "xdhycd7.db";
    private static final String PREF_DB_VER = "db_asset_ver";

    private static final String SELECT_COLS =
            "id, headword, clean_hw, homograph, traditional, pinyin, pinyin_plain, " +
            "letter, syllable, page, section, is_single, has_def, pos_summary, body";

    private static volatile DictRepository INSTANCE;

    private final Context appCtx;
    private SQLiteDatabase dictDb;
    private final UserDbHelper userDbHelper;

    public static final class SyllableInfo {
        public final String letter;
        public final String syllable;
        public final int startPage;
        public final int count;

        public SyllableInfo(String letter, String syllable, int startPage, int count) {
            this.letter = letter;
            this.syllable = syllable;
            this.startPage = startPage;
            this.count = count;
        }
    }

    private static final class UserDbHelper extends SQLiteOpenHelper {
        UserDbHelper(Context ctx) {
            super(ctx, "paperdict_user.db", null, 1);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS bookmarks (" +
                    "entry_id INTEGER PRIMARY KEY, " +
                    "headword TEXT NOT NULL, " +
                    "pinyin TEXT NOT NULL, " +
                    "page INTEGER NOT NULL, " +
                    "preview TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS history (" +
                    "entry_id INTEGER PRIMARY KEY, " +
                    "headword TEXT NOT NULL, " +
                    "pinyin TEXT NOT NULL, " +
                    "page INTEGER NOT NULL, " +
                    "visited_at INTEGER NOT NULL)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {}
    }

    private DictRepository(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.userDbHelper = new UserDbHelper(this.appCtx);
    }

    public static DictRepository get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (DictRepository.class) {
                if (INSTANCE == null) {
                    INSTANCE = new DictRepository(ctx);
                }
            }
        }
        return INSTANCE;
    }

    public boolean isReady() {
        return dictDb != null && dictDb.isOpen();
    }

    public synchronized void ensureReady() throws IOException {
        if (dictDb != null && dictDb.isOpen()) return;
        File dbFile = appCtx.getDatabasePath(DB_NAME);
        SharedPreferences sp = appCtx.getSharedPreferences("paper_dict_prefs", Context.MODE_PRIVATE);
        int installedVer = sp.getInt(PREF_DB_VER, 0);

        if (!dbFile.exists() || dbFile.length() < 1024 * 1024 || installedVer != DB_ASSET_VERSION) {
            File parent = dbFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File tmp = new File(parent, DB_NAME + ".tmp");
            if (tmp.exists()) tmp.delete();

            try (InputStream raw = appCtx.getAssets().open("xdhycd7.db.gz");
                 GZIPInputStream gis = new GZIPInputStream(new BufferedInputStream(raw, 32768));
                 BufferedOutputStream fos = new BufferedOutputStream(new FileOutputStream(tmp), 65536)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = gis.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                }
                fos.flush();
            }
            if (dbFile.exists()) dbFile.delete();
            if (!tmp.renameTo(dbFile)) {
                throw new IOException("Failed to finalize dictionary database file.");
            }
            sp.edit().putInt(PREF_DB_VER, DB_ASSET_VERSION).apply();
        }
        dictDb = SQLiteDatabase.openDatabase(
                dbFile.getAbsolutePath(), null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
    }

    private DictEntry readEntry(Cursor c) {
        return new DictEntry(
                c.getInt(0),
                c.getString(1),
                c.getString(2),
                c.getString(3),
                c.getString(4),
                c.getString(5),
                c.getString(6),
                c.getString(7),
                c.getString(8),
                c.getInt(9),
                c.getInt(10),
                c.getInt(11) == 1,
                c.getInt(12) == 1,
                c.getString(13),
                c.getString(14)
        );
    }

    private List<DictEntry> queryList(String sql, String[] args) {
        List<DictEntry> out = new ArrayList<>();
        if (dictDb == null) return out;
        try (Cursor c = dictDb.rawQuery(sql, args)) {
            while (c.moveToNext()) {
                out.add(readEntry(c));
            }
        }
        return out;
    }

    public DictEntry getById(int id) {
        List<DictEntry> list = queryList("SELECT " + SELECT_COLS + " FROM entries WHERE id = ? LIMIT 1",
                new String[]{String.valueOf(id)});
        return list.isEmpty() ? null : list.get(0);
    }

    public static final int SEARCH_HEADWORD = 0;
    public static final int SEARCH_FUZZY = 1;
    public static final int SEARCH_BODY = 2;

    public List<DictEntry> search(String rawQuery, int searchMode, boolean hideStubs, int limit) {
        if (dictDb == null || rawQuery == null) return new ArrayList<>();
        String q = rawQuery.trim();
        if (q.isEmpty()) return new ArrayList<>();

        String defFilter = hideStubs ? " AND has_def = 1 " : "";

        // 1. Page number jump: e.g. "860", "p860", "P.860", "第860页"
        String pageStr = q.replaceAll("^[pP]\\.?\\s*", "")
                .replace("第", "").replace("页", "").trim();
        if (pageStr.matches("\\d{1,4}")) {
            int pg = Integer.parseInt(pageStr);
            if (pg >= 1 && pg <= 1766) {
                return getEntriesByPage(pg, hideStubs);
            }
        }

        LinkedHashMap<Integer, DictEntry> merged = new LinkedHashMap<>();

        // Normalize full-width wildcards ＊ -> *, ？ -> ?
        String normWild = q.replace('＊', '*').replace('？', '?');
        boolean hasWildcard = normWild.contains("*") || normWild.contains("?");
        boolean hasSpaceSplit = normWild.contains(" ") && !normWild.matches("[a-zA-Z0-9\\s\\-']+");

        if (searchMode == SEARCH_BODY) {
            String likePat = buildLikePattern(normWild, true);
            addAll(merged, queryList(
                    "SELECT " + SELECT_COLS + " FROM entries WHERE has_def = 1 AND body LIKE ? ESCAPE '\\' " +
                    "ORDER BY is_single DESC, length(clean_hw) ASC, id ASC LIMIT ?",
                    new String[]{likePat, String.valueOf(limit)}), limit);
            return new ArrayList<>(merged.values());
        }

        // Explicit wildcard query: e.g. *人, 人*, *人*, ?人, 不*不*, 一 惊
        if (hasWildcard || hasSpaceSplit) {
            String likePat = buildLikePattern(normWild, hasSpaceSplit && !hasWildcard);
            String likePatLower = likePat.toLowerCase(Locale.ROOT);
            boolean asciiWild = normWild.replaceAll("[*?\\s]", "").matches("[a-zA-Z0-9]+");

            if (asciiWild) {
                String pyLike = likePatLower.replace('v', 'u');
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw_lower LIKE ? ESCAPE '\\'" + defFilter +
                        " ORDER BY length(clean_hw) ASC, id ASC LIMIT ?",
                        new String[]{likePatLower, String.valueOf(limit)}), limit);
                if (merged.size() < limit) {
                    addAll(merged, queryList(
                            "SELECT " + SELECT_COLS + " FROM entries WHERE pinyin_plain LIKE ? ESCAPE '\\'" + defFilter +
                            " ORDER BY length(pinyin_plain) ASC, is_single DESC, id ASC LIMIT ?",
                            new String[]{pyLike, String.valueOf(limit - merged.size())}), limit);
                }
            } else {
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw LIKE ? ESCAPE '\\'" + defFilter +
                        " ORDER BY length(clean_hw) ASC, has_def DESC, id ASC LIMIT ?",
                        new String[]{likePat, String.valueOf(limit)}), limit);
                if (merged.size() < limit) {
                    addAll(merged, queryList(
                            "SELECT " + SELECT_COLS + " FROM entries WHERE headword LIKE ? ESCAPE '\\'" + defFilter +
                            " ORDER BY length(headword) ASC, has_def DESC, id ASC LIMIT ?",
                            new String[]{likePat, String.valueOf(limit - merged.size())}), limit);
                }
            }
            return new ArrayList<>(merged.values());
        }

        // Explicit Fuzzy / Suffix / Contains mode (e.g. searching "人" finds "*人" & "*人*")
        if (searchMode == SEARCH_FUZZY) {
            String esc = escapeLike(q);
            // a) Ends with query (e.g. 大人, 工人, 军人, 中国人, 一鸣惊人)
            addAll(merged, queryList(
                    "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw LIKE ? ESCAPE '\\'" + defFilter +
                    " ORDER BY (clean_hw = ?) DESC, length(clean_hw) ASC, id ASC LIMIT ?",
                    new String[]{"%" + esc, q, String.valueOf(limit)}), limit);
            // b) Contains query anywhere
            if (merged.size() < limit) {
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw LIKE ? ESCAPE '\\'" + defFilter +
                        " ORDER BY length(clean_hw) ASC, id ASC LIMIT ?",
                        new String[]{"%" + esc + "%", String.valueOf(limit - merged.size())}), limit);
            }
            return new ArrayList<>(merged.values());
        }

        String qLower = q.toLowerCase(Locale.ROOT);
        boolean isAsciiAlpha = qLower.matches("[a-z0-9\\-\\s'’]+");

        if (isAsciiAlpha) {
            String compact = qLower.replaceAll("[^a-z0-9]", "");
            String pyQuery = compact.replace('v', 'u');

            // a) Exact western headword (e.g. AI, CPU, GDP, B2B)
            addAll(merged, queryList(
                    "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw_lower = ?" + defFilter +
                    " ORDER BY has_def DESC, id ASC LIMIT 20",
                    new String[]{qLower}), limit);

            // b) Exact pinyin match
            if (!pyQuery.isEmpty() && merged.size() < limit) {
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE pinyin_plain = ?" + defFilter +
                        " ORDER BY is_single DESC, has_def DESC, id ASC LIMIT ?",
                        new String[]{pyQuery, String.valueOf(limit)}), limit);
            }

            // c) Western prefix match
            if (merged.size() < limit) {
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE section = 1 AND clean_hw_lower LIKE ?" + defFilter +
                        " ORDER BY length(clean_hw) ASC, id ASC LIMIT 20",
                        new String[]{qLower + "%"}), limit);
            }

            // d) Pinyin prefix match
            if (!pyQuery.isEmpty() && merged.size() < limit) {
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE pinyin_plain >= ? AND pinyin_plain < ?" + defFilter +
                        " ORDER BY has_def DESC, length(pinyin_plain) ASC, is_single DESC, id ASC LIMIT ?",
                        new String[]{pyQuery, nextPrefix(pyQuery), String.valueOf(limit)}), limit);
            }

            // e) Pinyin initials match (e.g. "abss" -> 爱不释手)
            if (pyQuery.length() >= 2 && merged.size() < limit) {
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE pinyin_initials >= ? AND pinyin_initials < ?" + defFilter +
                        " ORDER BY has_def DESC, length(pinyin_initials) ASC, id ASC LIMIT ?",
                        new String[]{pyQuery, nextPrefix(pyQuery), String.valueOf(limit)}), limit);
            }
        } else {
            // Chinese / mixed query
            // a) Exact clean_hw match
            addAll(merged, queryList(
                    "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw_lower = ?" + defFilter +
                    " ORDER BY has_def DESC, id ASC LIMIT 20",
                    new String[]{qLower}), limit);

            // b) Exact traditional / variant / erhua match
            if (merged.size() < limit) {
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE alt_hw != '' AND (alt_hw = ? OR alt_hw LIKE ?)" + defFilter +
                        " ORDER BY has_def DESC, id ASC LIMIT 20",
                        new String[]{q, "%" + q + "%"}), limit);
            }

            // c) Prefix match on clean_hw (cap prefix slice so contains/suffix matches still appear for common chars!)
            int prefixCap = Math.min(limit - merged.size(), Math.max(40, limit * 2 / 3));
            if (prefixCap > 0) {
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw_lower >= ? AND clean_hw_lower < ?" + defFilter +
                        " ORDER BY has_def DESC, length(clean_hw) ASC, id ASC LIMIT ?",
                        new String[]{qLower, nextPrefix(qLower), String.valueOf(prefixCap)}), limit);
            }

            // d) Suffix & Contains match on clean_hw (so typing "人" also surfaces "*人" words below prefix matches!)
            if (merged.size() < limit) {
                String esc = escapeLike(q);
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw LIKE ? ESCAPE '\\'" + defFilter +
                        " ORDER BY has_def DESC, length(clean_hw) ASC, id ASC LIMIT ?",
                        new String[]{"%" + esc, String.valueOf(Math.min(35, limit - merged.size()))}), limit);
            }
            if (merged.size() < limit) {
                String esc = escapeLike(q);
                addAll(merged, queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw LIKE ? ESCAPE '\\'" + defFilter +
                        " ORDER BY has_def DESC, length(clean_hw) ASC, id ASC LIMIT ?",
                        new String[]{"%" + esc + "%", String.valueOf(limit - merged.size())}), limit);
            }
        }

        return new ArrayList<>(merged.values());
    }

    private String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private String buildLikePattern(String normWild, boolean wrapWithPercent) {
        StringBuilder sb = new StringBuilder();
        if (wrapWithPercent) sb.append('%');
        for (int i = 0; i < normWild.length(); i++) {
            char c = normWild.charAt(i);
            if (c == '*' || c == ' ') {
                if (sb.length() == 0 || sb.charAt(sb.length() - 1) != '%') {
                    sb.append('%');
                }
            } else if (c == '?') {
                sb.append('_');
            } else if (c == '\\' || c == '%' || c == '_') {
                sb.append('\\').append(c);
            } else {
                sb.append(c);
            }
        }
        if (wrapWithPercent && (sb.length() == 0 || sb.charAt(sb.length() - 1) != '%')) {
            sb.append('%');
        }
        return sb.toString();
    }

    private void addAll(LinkedHashMap<Integer, DictEntry> map, List<DictEntry> items, int limit) {
        for (DictEntry e : items) {
            if (map.size() >= limit) break;
            if (!map.containsKey(e.id)) {
                map.put(e.id, e);
            }
        }
    }

    private String nextPrefix(String s) {
        if (s.isEmpty()) return "\uffff";
        char last = s.charAt(s.length() - 1);
        return s.substring(0, s.length() - 1) + (char) (last + 1);
    }

    public DictEntry findCrossRef(String targetHw, int pageHint, String pinyinHint) {
        if (dictDb == null) return null;
        if (targetHw != null && !targetHw.isEmpty()) {
            // 1. Pinpoint match: headword + exact pinyin (crucial for polyphonic chars on the same page)
            if (pinyinHint != null && !pinyinHint.isEmpty()) {
                List<DictEntry> withPy = queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw = ? AND pinyin = ? " +
                        "ORDER BY has_def DESC, id ASC LIMIT 1",
                        new String[]{targetHw, pinyinHint});
                if (!withPy.isEmpty()) return withPy.get(0);
            }
            // 2. Headword closest to referenced book page
            if (pageHint > 0) {
                List<DictEntry> exactNear = queryList(
                        "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw = ? " +
                        "ORDER BY ABS(page - ?) ASC, has_def DESC, id ASC LIMIT 1",
                        new String[]{targetHw, String.valueOf(pageHint)});
                if (!exactNear.isEmpty()) return exactNear.get(0);
            }
            // 3. Any exact headword match
            List<DictEntry> exact = queryList(
                    "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw = ? " +
                    "ORDER BY has_def DESC, id ASC LIMIT 1",
                    new String[]{targetHw});
            if (!exact.isEmpty()) return exact.get(0);
        }
        // 4. Fallback: jump to referenced page
        if (pageHint > 0) {
            List<DictEntry> onPage = getEntriesByPage(pageHint, false);
            if (!onPage.isEmpty()) return onPage.get(0);
        }
        return null;
    }

    public List<DictEntry> getHomographs(String cleanHw, int excludeId) {
        return queryList(
                "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw = ? AND id != ? ORDER BY id ASC LIMIT 12",
                new String[]{cleanHw, String.valueOf(excludeId)});
    }

    public List<DictEntry> getCompoundsForChar(String ch, int excludeId, boolean hideStubs, int limit) {
        if (ch == null || ch.isEmpty()) return new ArrayList<>();
        String defFilter = hideStubs ? " AND has_def = 1 " : "";
        return queryList(
                "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw_lower >= ? AND clean_hw_lower < ? " +
                "AND is_single = 0 AND id != ?" + defFilter +
                " ORDER BY has_def DESC, length(clean_hw) ASC, id ASC LIMIT ?",
                new String[]{ch.toLowerCase(Locale.ROOT), nextPrefix(ch.toLowerCase(Locale.ROOT)),
                        String.valueOf(excludeId), String.valueOf(limit)});
    }

    public List<DictEntry> getConstituentChars(String cleanHw) {
        List<DictEntry> out = new ArrayList<>();
        if (dictDb == null || cleanHw == null || cleanHw.length() <= 1) return out;
        LinkedHashMap<String, DictEntry> seen = new LinkedHashMap<>();
        int len = cleanHw.length();
        for (int i = 0; i < len && seen.size() < 8; i++) {
            String ch = cleanHw.substring(i, i + 1);
            if (seen.containsKey(ch)) continue;
            // Only CJK characters
            char c = ch.charAt(0);
            if (c < 0x3400 || c > 0x9FFF) continue;
            List<DictEntry> found = queryList(
                    "SELECT " + SELECT_COLS + " FROM entries WHERE clean_hw = ? AND is_single = 1 " +
                    "ORDER BY has_def DESC, id ASC LIMIT 1",
                    new String[]{ch});
            if (!found.isEmpty()) {
                seen.put(ch, found.get(0));
            }
        }
        out.addAll(seen.values());
        return out;
    }

    public List<SyllableInfo> getSyllablesForLetter(String letter) {
        List<SyllableInfo> out = new ArrayList<>();
        if (dictDb == null) return out;
        try (Cursor c = dictDb.rawQuery(
                "SELECT letter, syllable, start_page, entry_count FROM syllables WHERE letter = ? ORDER BY syllable ASC",
                new String[]{letter})) {
            while (c.moveToNext()) {
                out.add(new SyllableInfo(c.getString(0), c.getString(1), c.getInt(2), c.getInt(3)));
            }
        }
        return out;
    }

    public List<DictEntry> getEntriesBySyllable(String letter, String syllable, boolean hideStubs, int limit) {
        String defFilter = hideStubs ? " AND has_def = 1 " : "";
        return queryList(
                "SELECT " + SELECT_COLS + " FROM entries WHERE section = 0 AND letter = ? AND syllable = ?" +
                defFilter + " ORDER BY id ASC LIMIT ?",
                new String[]{letter, syllable, String.valueOf(limit)});
    }

    public List<DictEntry> getEntriesByPage(int page, boolean hideStubs) {
        String defFilter = hideStubs ? " AND has_def = 1 " : "";
        List<DictEntry> res = queryList(
                "SELECT " + SELECT_COLS + " FROM entries WHERE page = ?" + defFilter + " ORDER BY id ASC",
                new String[]{String.valueOf(page)});
        if (res.isEmpty() && hideStubs) {
            res = queryList("SELECT " + SELECT_COLS + " FROM entries WHERE page = ? ORDER BY id ASC",
                    new String[]{String.valueOf(page)});
        }
        return res;
    }

    public List<DictEntry> getWesternEntries() {
        return queryList("SELECT " + SELECT_COLS + " FROM entries WHERE section = 1 ORDER BY id ASC", null);
    }

    public DictEntry getAdjacentEntry(int currentId, boolean next, boolean hideStubs) {
        String defFilter = hideStubs ? " AND has_def = 1 " : "";
        String sql = next
                ? "SELECT " + SELECT_COLS + " FROM entries WHERE id > ?" + defFilter + " ORDER BY id ASC LIMIT 1"
                : "SELECT " + SELECT_COLS + " FROM entries WHERE id < ?" + defFilter + " ORDER BY id DESC LIMIT 1";
        List<DictEntry> res = queryList(sql, new String[]{String.valueOf(currentId)});
        return res.isEmpty() ? null : res.get(0);
    }

    public DictEntry getDailyWord(int offset) {
        if (dictDb == null) return null;
        int total = 600;
        try (Cursor c = dictDb.rawQuery("SELECT COUNT(*) FROM daily_picks", null)) {
            if (c.moveToFirst()) total = Math.max(1, c.getInt(0));
        }
        Calendar cal = Calendar.getInstance();
        int dayKey = cal.get(Calendar.YEAR) * 366 + cal.get(Calendar.DAY_OF_YEAR) + offset;
        int pickIdx = (Math.abs(dayKey) % total) + 1;
        List<DictEntry> res = queryList(
                "SELECT e.id, e.headword, e.clean_hw, e.homograph, e.traditional, e.pinyin, e.pinyin_plain, " +
                "e.letter, e.syllable, e.page, e.section, e.is_single, e.has_def, e.pos_summary, e.body " +
                "FROM daily_picks d JOIN entries e ON d.entry_id = e.id WHERE d.pick_idx = ? LIMIT 1",
                new String[]{String.valueOf(pickIdx)});
        return res.isEmpty() ? getRandomDailyWord() : res.get(0);
    }

    public DictEntry getRandomDailyWord() {
        if (dictDb == null) return null;
        int pick = new Random().nextInt(600) + 1;
        List<DictEntry> res = queryList(
                "SELECT e.id, e.headword, e.clean_hw, e.homograph, e.traditional, e.pinyin, e.pinyin_plain, " +
                "e.letter, e.syllable, e.page, e.section, e.is_single, e.has_def, e.pos_summary, e.body " +
                "FROM daily_picks d JOIN entries e ON d.entry_id = e.id WHERE d.pick_idx = ? LIMIT 1",
                new String[]{String.valueOf(pick)});
        return res.isEmpty() ? null : res.get(0);
    }

    public int getTotalEntryCount() {
        if (dictDb == null) return 0;
        try (Cursor c = dictDb.rawQuery("SELECT COUNT(*) FROM entries", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    // ---- Bookmarks & History ----

    public boolean isBookmarked(int entryId) {
        SQLiteDatabase db = userDbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT 1 FROM bookmarks WHERE entry_id = ? LIMIT 1",
                new String[]{String.valueOf(entryId)})) {
            return c.moveToFirst();
        }
    }

    public boolean toggleBookmark(DictEntry entry) {
        SQLiteDatabase db = userDbHelper.getWritableDatabase();
        if (isBookmarked(entry.id)) {
            db.delete("bookmarks", "entry_id = ?", new String[]{String.valueOf(entry.id)});
            return false;
        } else {
            ContentValues cv = new ContentValues();
            cv.put("entry_id", entry.id);
            cv.put("headword", entry.headword);
            cv.put("pinyin", entry.pinyin);
            cv.put("page", entry.page);
            cv.put("preview", entry.displayPreview());
            cv.put("created_at", System.currentTimeMillis());
            db.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            return true;
        }
    }

    public List<DictEntry> getBookmarks() {
        List<DictEntry> out = new ArrayList<>();
        SQLiteDatabase db = userDbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT entry_id, headword, pinyin, page, preview FROM bookmarks ORDER BY created_at DESC", null)) {
            while (c.moveToNext()) {
                int id = c.getInt(0);
                DictEntry full = getById(id);
                if (full != null) {
                    out.add(full);
                }
            }
        }
        return out;
    }

    public int getBookmarkCount() {
        SQLiteDatabase db = userDbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM bookmarks", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public void recordHistory(DictEntry entry) {
        if (entry == null) return;
        SQLiteDatabase db = userDbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("entry_id", entry.id);
        cv.put("headword", entry.headword);
        cv.put("pinyin", entry.pinyin);
        cv.put("page", entry.page);
        cv.put("visited_at", System.currentTimeMillis());
        db.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        // Trim to latest 60 items
        db.execSQL("DELETE FROM history WHERE entry_id NOT IN " +
                "(SELECT entry_id FROM history ORDER BY visited_at DESC LIMIT 60)");
    }

    public List<DictEntry> getRecentHistory(int limit) {
        List<DictEntry> out = new ArrayList<>();
        SQLiteDatabase db = userDbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT entry_id FROM history ORDER BY visited_at DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) {
                DictEntry e = getById(c.getInt(0));
                if (e != null) out.add(e);
            }
        }
        return out;
    }

    public void clearHistory() {
        userDbHelper.getWritableDatabase().delete("history", null, null);
    }
}
