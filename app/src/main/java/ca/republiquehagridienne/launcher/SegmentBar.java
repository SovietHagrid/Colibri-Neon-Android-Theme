package ca.republiquehagridienne.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Jauge à segments façon chargeur pixel de l'écran de démarrage. */
final class SegmentBar extends View {
    private static final int SEGMENTS = 12;
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private int percent = 100;

    SegmentBar(Context c) {
        super(c);
        paint.setAntiAlias(false);
    }

    void setPercent(int p) {
        percent = Math.max(0, Math.min(100, p));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float gap = Theme.dp(getContext(), 2);
        float seg = (w - gap * (SEGMENTS - 1)) / SEGMENTS;
        int lit = Math.round(percent / 100f * SEGMENTS);
        int color = percent <= 15 ? Theme.RED : (percent <= 40 ? Theme.GOLD : Theme.LIME);
        for (int i = 0; i < SEGMENTS; i++) {
            float x = i * (seg + gap);
            rect.set(x, 0, x + seg, h);
            paint.setColor(i < lit ? color : Theme.withAlpha(Theme.DIM, 60));
            canvas.drawRect(rect, paint);
        }
    }
}
