package com.xdhycd.paperdict;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;

public final class PaperTheme {
    public static final int THEME_PAPER = 0; // 宣纸 · 素笺
    public static final int THEME_SEPIA = 1; // 古籍 · 笺黄
    public static final int THEME_NIGHT = 2; // 夜读 · 墨砚

    public static final int VOICE_AUTO = 0;   // 优先本地语音，缺失时自动在线朗读
    public static final int VOICE_ONLINE = 1; // 始终使用在线标准普通话朗读

    private static final String PREFS = "paper_dict_prefs";
    private static final String KEY_THEME = "theme_mode";
    private static final String KEY_FONT_LEVEL = "font_level"; // 0..3
    private static final String KEY_SERIF = "use_serif";
    private static final String KEY_HIDE_STUBS = "hide_stubs";
    private static final String KEY_VOICE_MODE = "voice_mode";

    public final int mode;
    public final boolean isDark;
    public final int bg;
    public final int card;
    public final int surfaceSubtle;
    public final int navBg;
    public final int rule;
    public final int ruleStrong;
    public final int ink;
    public final int inkSecondary;
    public final int inkMuted;
    public final int accent;
    public final int accentSoft;
    public final int exampleInk;
    public final int styleTagBg;
    public final int styleTagInk;
    public final int rippleColor;

    public final int fontLevel;
    public final float bodyTextSp;
    public final boolean useSerif;
    public final boolean hideStubs;
    public final int voiceMode;

    private PaperTheme(int mode, int fontLevel, boolean useSerif, boolean hideStubs, int voiceMode) {
        this.mode = mode;
        this.fontLevel = fontLevel;
        this.useSerif = useSerif;
        this.hideStubs = hideStubs;
        this.voiceMode = voiceMode;

        float[] sizes = new float[]{15.0f, 16.8f, 18.8f, 21.0f};
        this.bodyTextSp = sizes[Math.max(0, Math.min(3, fontLevel))];

        if (mode == THEME_SEPIA) {
            isDark = false;
            bg = 0xFFEFE6D5;
            card = 0xFFF7F0E3;
            surfaceSubtle = 0xFFE6DAC4;
            navBg = 0xFFF5EDE0;
            rule = 0xFFD9CBB3;
            ruleStrong = 0xFFBFB097;
            ink = 0xFF2B2118;
            inkSecondary = 0xFF6B5B4A;
            inkMuted = 0xFF968572;
            accent = 0xFF8C2D19;
            accentSoft = 0x188C2D19;
            exampleInk = 0xFF4F5548;
            styleTagBg = 0xFFE8DCC6;
            styleTagInk = 0xFF5D4D3C;
            rippleColor = 0x1A2B2118;
        } else if (mode == THEME_NIGHT) {
            isDark = true;
            bg = 0xFF161513;
            card = 0xFF201E1B;
            surfaceSubtle = 0xFF2A2723;
            navBg = 0xFF1B1917;
            rule = 0xFF312E29;
            ruleStrong = 0xFF4A453E;
            ink = 0xFFE8E2D6;
            inkSecondary = 0xFFA69E91;
            inkMuted = 0xFF70695F;
            accent = 0xFFD16058;
            accentSoft = 0x24D16058;
            exampleInk = 0xFF9FAEA4;
            styleTagBg = 0xFF2C2925;
            styleTagInk = 0xFFB8AFA2;
            rippleColor = 0x22FFFFFF;
        } else {
            // THEME_PAPER: 宣纸 · 素笺 (Default)
            isDark = false;
            bg = 0xFFF8F5EE;
            card = 0xFFFDFBF7;
            surfaceSubtle = 0xFFF0EBE0;
            navBg = 0xFFFDFBF7;
            rule = 0xFFE5DEC9;
            ruleStrong = 0xFFCFC6B0;
            ink = 0xFF1F1D1A;
            inkSecondary = 0xFF666057;
            inkMuted = 0xFF999286;
            accent = 0xFF9E2A2B;
            accentSoft = 0x149E2A2B;
            exampleInk = 0xFF47544E;
            styleTagBg = 0xFFEEE8DA;
            styleTagInk = 0xFF5A5247;
            rippleColor = 0x161F1D1A;
        }
    }

    public static PaperTheme load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int mode = sp.getInt(KEY_THEME, THEME_PAPER);
        int font = sp.getInt(KEY_FONT_LEVEL, 1);
        boolean serif = sp.getBoolean(KEY_SERIF, true);
        boolean hideStubs = sp.getBoolean(KEY_HIDE_STUBS, false);
        int voiceMode = sp.getInt(KEY_VOICE_MODE, VOICE_AUTO);
        return new PaperTheme(mode, font, serif, hideStubs, voiceMode);
    }

    public static void saveVoiceMode(Context ctx, int mode) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_VOICE_MODE, mode).apply();
    }

    public static void saveThemeMode(Context ctx, int mode) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_THEME, mode).apply();
    }

    public static void saveFontLevel(Context ctx, int level) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_FONT_LEVEL, level).apply();
    }

    public static void saveUseSerif(Context ctx, boolean serif) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SERIF, serif).apply();
    }

    public static void saveHideStubs(Context ctx, boolean hide) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_HIDE_STUBS, hide).apply();
    }

    public Typeface headTypeface() {
        return useSerif ? Typeface.SERIF : Typeface.SANS_SERIF;
    }

    public Typeface bodyTypeface() {
        return useSerif ? Typeface.SERIF : Typeface.SANS_SERIF;
    }

    public Typeface uiTypeface() {
        return Typeface.SANS_SERIF;
    }

    public void applySystemBars(Activity activity) {
        Window w = activity.getWindow();
        if (w == null) return;
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(navBg);
        View decor = w.getDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController ctrl = w.getInsetsController();
            if (ctrl != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctrl.setSystemBarsAppearance(isDark ? 0 : mask, mask);
            }
        } else {
            int flags = decor.getSystemUiVisibility();
            if (isDark) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    public Drawable paperCard(Context ctx, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(card);
        gd.setCornerRadius(dp(ctx, radiusDp));
        gd.setStroke(Math.max(1, dpInt(ctx, 0.8f)), rule);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), gd, null);
    }

    public Drawable paperCardStatic(Context ctx, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(card);
        gd.setCornerRadius(dp(ctx, radiusDp));
        gd.setStroke(Math.max(1, dpInt(ctx, 0.8f)), rule);
        return gd;
    }

    public Drawable subtlePill(Context ctx, boolean active) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 18f));
        if (active) {
            gd.setColor(accent);
        } else {
            gd.setColor(surfaceSubtle);
            gd.setStroke(Math.max(1, dpInt(ctx, 0.7f)), rule);
        }
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), gd, null);
    }

    public Drawable outlineChip(Context ctx, boolean active) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(ctx, 6f));
        if (active) {
            gd.setColor(accentSoft);
            gd.setStroke(Math.max(1, dpInt(ctx, 1.0f)), accent);
        } else {
            gd.setColor(card);
            gd.setStroke(Math.max(1, dpInt(ctx, 0.8f)), rule);
        }
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), gd, null);
    }

    public Drawable listItemRipple() {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }

    public static float dp(Context ctx, float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    public static int dpInt(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
