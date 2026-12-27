package com.xdhycd.paperdict;

import android.text.Layout;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.TextView;

/**
 * Enables native long-press text selection (setTextIsSelectable(true)) AND crisp single-tap
 * ClickableSpan cross-reference navigation on the same TextView without conflict.
 */
public final class SelectableLinkTouchListener implements View.OnTouchListener {
    private float downX;
    private float downY;
    private long downTime;
    private final int touchSlop;

    public SelectableLinkTouchListener(TextView tv) {
        this.touchSlop = ViewConfiguration.get(tv.getContext()).getScaledTouchSlop();
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if (!(v instanceof TextView)) return false;
        TextView tv = (TextView) v;

        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            downTime = event.getEventTime();
            return false; // Let TextView handle selection/scroll normally
        }

        if (action == MotionEvent.ACTION_UP) {
            long dt = event.getEventTime() - downTime;
            float dx = Math.abs(event.getX() - downX);
            float dy = Math.abs(event.getY() - downY);
            // Only intercept quick single taps that hit a ClickableSpan; long-press/drag stays native selection
            if (dt < ViewConfiguration.getLongPressTimeout() && dx < touchSlop && dy < touchSlop) {
                CharSequence cs = tv.getText();
                Layout layout = tv.getLayout();
                if (cs instanceof Spanned && layout != null) {
                    int x = (int) event.getX() - tv.getTotalPaddingLeft() + tv.getScrollX();
                    int y = (int) event.getY() - tv.getTotalPaddingTop() + tv.getScrollY();
                    if (y >= 0 && y <= layout.getHeight()) {
                        int line = layout.getLineForVertical(y);
                        if (x >= layout.getLineLeft(line) && x <= layout.getLineRight(line)) {
                            int off = layout.getOffsetForHorizontal(line, x);
                            ClickableSpan[] spans = ((Spanned) cs).getSpans(off, off, ClickableSpan.class);
                            if (spans != null && spans.length > 0) {
                                spans[0].onClick(tv);
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }
}
