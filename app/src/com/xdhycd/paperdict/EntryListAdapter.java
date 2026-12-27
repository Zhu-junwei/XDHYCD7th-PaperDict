package com.xdhycd.paperdict;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public final class EntryListAdapter extends BaseAdapter {
    private final Context ctx;
    private PaperTheme theme;
    private final List<DictEntry> items = new ArrayList<>();

    public EntryListAdapter(Context ctx, PaperTheme theme) {
        this.ctx = ctx;
        this.theme = theme;
    }

    public void setTheme(PaperTheme theme) {
        this.theme = theme;
        notifyDataSetChanged();
    }

    public void setItems(List<DictEntry> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public DictEntry getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id;
    }

    private static final class Holder {
        LinearLayout root;
        TextView headword;
        TextView trad;
        TextView pinyin;
        TextView page;
        TextView preview;
        View divider;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            h = new Holder();
            LinearLayout root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            int padH = PaperTheme.dpInt(ctx, 20);
            int padTop = PaperTheme.dpInt(ctx, 13);
            root.setPadding(padH, padTop, padH, 0);

            LinearLayout topRow = new LinearLayout(ctx);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            h.headword = new TextView(ctx);
            h.headword.setMaxLines(1);
            h.headword.setEllipsize(TextUtils.TruncateAt.END);
            topRow.addView(h.headword);

            h.trad = new TextView(ctx);
            h.trad.setMaxLines(1);
            h.trad.setPadding(PaperTheme.dpInt(ctx, 4), 0, 0, 0);
            topRow.addView(h.trad);

            h.pinyin = new TextView(ctx);
            h.pinyin.setMaxLines(1);
            h.pinyin.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams pyLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            pyLp.leftMargin = PaperTheme.dpInt(ctx, 10);
            pyLp.rightMargin = PaperTheme.dpInt(ctx, 8);
            h.pinyin.setLayoutParams(pyLp);
            topRow.addView(h.pinyin);

            h.page = new TextView(ctx);
            h.page.setMaxLines(1);
            h.page.setTypeface(Typeface.MONOSPACE);
            topRow.addView(h.page);

            root.addView(topRow);

            h.preview = new TextView(ctx);
            h.preview.setMaxLines(1);
            h.preview.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            prevLp.topMargin = PaperTheme.dpInt(ctx, 5);
            prevLp.bottomMargin = PaperTheme.dpInt(ctx, 13);
            h.preview.setLayoutParams(prevLp);
            root.addView(h.preview);

            h.divider = new View(ctx);
            h.divider.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    Math.max(1, PaperTheme.dpInt(ctx, 0.7f))));
            root.addView(h.divider);

            h.root = root;
            root.setTag(h);
            convertView = root;
        } else {
            h = (Holder) convertView.getTag();
        }

        DictEntry e = items.get(position);
        h.root.setBackground(theme.listItemRipple());

        String hwText = e.headword + (e.homograph.isEmpty() ? "" : e.homograph);
        h.headword.setText(hwText);
        h.headword.setTextSize(18.5f);
        h.headword.setTextColor(theme.ink);
        h.headword.setTypeface(theme.headTypeface(), Typeface.BOLD);

        if (!e.traditional.isEmpty()) {
            h.trad.setVisibility(View.VISIBLE);
            h.trad.setText("（" + e.traditional + "）");
            h.trad.setTextSize(13f);
            h.trad.setTextColor(theme.inkMuted);
            h.trad.setTypeface(theme.headTypeface());
        } else {
            h.trad.setVisibility(View.GONE);
        }

        if (!e.pinyin.isEmpty()) {
            h.pinyin.setVisibility(View.VISIBLE);
            h.pinyin.setText(e.pinyin);
            h.pinyin.setTextSize(13.5f);
            h.pinyin.setTextColor(theme.accent);
            h.pinyin.setTypeface(theme.uiTypeface());
        } else {
            h.pinyin.setVisibility(View.INVISIBLE);
        }

        h.page.setText(e.pageLabel());
        h.page.setTextSize(11.5f);
        h.page.setTextColor(theme.inkMuted);

        h.preview.setText(e.displayPreview());
        h.preview.setTextSize(13.5f);
        h.preview.setTextColor(e.hasDef ? theme.inkSecondary : theme.inkMuted);
        h.preview.setTypeface(theme.bodyTypeface());

        h.divider.setBackgroundColor(theme.rule);

        return convertView;
    }
}
